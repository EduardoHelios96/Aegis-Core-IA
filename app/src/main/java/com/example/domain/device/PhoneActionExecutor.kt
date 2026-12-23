package com.example.domain.device

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.Settings
import com.example.data.model.AuditDecision
import com.example.data.model.AuditOperation
import com.example.data.model.PendingPhoneAction
import com.example.data.model.PhoneActionKind
import com.example.domain.connectors.ConnectorsManager
import com.example.domain.knowledge.CompressionUtil
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.UUID

data class PhoneActionRequest(
    val kind: PhoneActionKind,
    val target: String,
    val rawCommand: String,
    val enableFlag: Boolean? = null,
    val hour: Int? = null,
    val minute: Int? = null,
    val durationSeconds: Int? = null,
    val subject: String = "",
    val body: String = "",
    /** Days from today for CREATE_CALENDAR_EVENT (0 = hoy, 1 = mañana). */
    val dayOffset: Int? = null,
    /**
     * When set, the command is missing a datum (e.g. a phone number or the
     * event time): nothing is prepared or executed, the user is just asked
     * for that datum. Asking is not a phone action, so it is answered even
     * if the phone-actions toggle is OFF or Air-Gap is active.
     */
    val clarificationMessage: String? = null
)

data class PhoneActionExecutionResult(
    val allowed: Boolean,
    val executed: Boolean,
    val message: String,
    val badge: String,
    val pendingConfirmation: PendingPhoneAction? = null
)

/**
 * Explicit, zero-silent-abuse Android device action executor.
 * - Requires user toggle "Permitir acciones del teléfono" (OFF by default, forced OFF on Air-Gap Total).
 * - Never requests CALL_PHONE, SEND_SMS, or QUERY_ALL_PACKAGES.
 * - Communication intents (ACTION_DIAL / ACTION_SENDTO) ALWAYS return a PendingPhoneAction
 *   requiring explicit user confirmation before launching the system app.
 * - New no-permission tools follow the same rule: read-only status is answered
 *   directly; share/calendar open the system app where the user confirms;
 *   clipboard copy only writes (never reads) the text the user dictated;
 *   links are https-only and maps use geo: intents.
 */
class PhoneActionExecutor(
    context: Context,
    private val connectorsManager: ConnectorsManager
) {
    // Nunca retener una Activity: solo el contexto de aplicación.
    private val context: Context = context.applicationContext
    suspend fun execute(
        request: PhoneActionRequest,
        phoneActionsEnabled: Boolean,
        airGappedMode: Boolean
    ): PhoneActionExecutionResult = try {
        executeInternal(request, phoneActionsEnabled, airGappedMode)
    } catch (ce: kotlinx.coroutines.CancellationException) {
        throw ce
    } catch (_: Exception) {
        // Ningún fallo de hardware/intent debe tumbar la respuesta.
        PhoneActionExecutionResult(
            allowed = true,
            executed = false,
            message = "No pude completar esa acción del teléfono. Inténtalo otra vez en un momento.",
            badge = "Acción no disponible"
        )
    }

    private suspend fun executeInternal(
        request: PhoneActionRequest,
        phoneActionsEnabled: Boolean,
        airGappedMode: Boolean
    ): PhoneActionExecutionResult {
        request.clarificationMessage?.let { question ->
            connectorsManager.logAudit(
                service = "Acciones Teléfono",
                operation = AuditOperation.SECURITY,
                decision = AuditDecision.BLOCKED,
                reason = "Falta un dato: acción no preparada",
                detail = request.kind.displayName
            )
            return PhoneActionExecutionResult(
                allowed = true,
                executed = false,
                message = question,
                badge = "Falta un dato"
            )
        }

        if (airGappedMode) {
            connectorsManager.logAudit(
                service = "Acciones Teléfono",
                operation = AuditOperation.SECURITY,
                decision = AuditDecision.BLOCKED,
                reason = "Bloqueado por modo sin red activo",
                detail = request.kind.displayName
            )
            return PhoneActionExecutionResult(
                allowed = false,
                executed = false,
                message = "Acción bloqueada porque el **modo sin red** está activo: desactívalo en **Seguridad** para permitir acciones del teléfono.",
                badge = "Bloqueado · Sin red"
            )
        }

        if (!phoneActionsEnabled) {
            connectorsManager.logAudit(
                service = "Acciones Teléfono",
                operation = AuditOperation.SECURITY,
                decision = AuditDecision.BLOCKED,
                reason = "Permiso «Permitir acciones del teléfono» en OFF",
                detail = request.kind.displayName
            )
            return PhoneActionExecutionResult(
                allowed = false,
                executed = false,
                message = "Acción bloqueada: el interruptor **Permitir acciones del teléfono** está en **OFF** en **Seguridad**.",
                badge = "Permiso en OFF"
            )
        }

        return when (request.kind) {
            PhoneActionKind.PREPARE_DIAL,
            PhoneActionKind.PREPARE_SMS,
            PhoneActionKind.PREPARE_EMAIL -> prepareConfirmedCommunication(request)

            PhoneActionKind.TOGGLE_TORCH -> executeTorch(request.enableFlag ?: true)
            PhoneActionKind.OPEN_APP -> executeOpenApp(request.target)
            PhoneActionKind.SET_ALARM -> executeSetAlarm(request)
            PhoneActionKind.SET_TIMER -> executeSetTimer(request)
            PhoneActionKind.OPEN_SETTINGS -> executeOpenSettings(request.target)
            PhoneActionKind.ADJUST_VOLUME -> executeAdjustVolume(request.target)
            PhoneActionKind.DEVICE_STATUS -> executeDeviceStatus(request.target)
            PhoneActionKind.COPY_CLIPBOARD -> executeCopyClipboard(request.body.ifBlank { request.target })
            PhoneActionKind.SHARE_TEXT -> executeShareText(request.body.ifBlank { request.target })
            PhoneActionKind.OPEN_URL -> executeOpenUrl(request.target)
            PhoneActionKind.OPEN_MAPS -> executeOpenMaps(request.target)
            PhoneActionKind.CREATE_CALENDAR_EVENT -> executeCreateCalendarEvent(request)
        }
    }

    private suspend fun prepareConfirmedCommunication(request: PhoneActionRequest): PhoneActionExecutionResult {
        if ((request.kind == PhoneActionKind.PREPARE_DIAL || request.kind == PhoneActionKind.PREPARE_SMS) &&
            phoneDigits(request.target).length < MIN_PHONE_DIGITS
        ) {
            connectorsManager.logAudit(
                service = "Acciones Teléfono",
                operation = AuditOperation.SECURITY,
                decision = AuditDecision.BLOCKED,
                reason = "Falta número válido: acción no preparada",
                detail = request.kind.displayName
            )
            return PhoneActionExecutionResult(
                allowed = true,
                executed = false,
                message = missingNumberMessage(request.kind, request.target),
                badge = "Falta el número"
            )
        }
        if (request.kind == PhoneActionKind.PREPARE_EMAIL && !EMAIL_REGEX.matches(request.target.trim())) {
            connectorsManager.logAudit(
                service = "Acciones Teléfono",
                operation = AuditOperation.SECURITY,
                decision = AuditDecision.BLOCKED,
                reason = "Correo no válido: acción no preparada",
                detail = request.kind.displayName
            )
            return PhoneActionExecutionResult(
                allowed = true,
                executed = false,
                message = "«${request.target.trim()}» no parece un correo válido. Dime la dirección completa, por ejemplo **envía un correo a nombre@ejemplo.com diciendo hola**.",
                badge = "Falta el correo"
            )
        }
        val summary = when (request.kind) {
            PhoneActionKind.PREPARE_DIAL -> "Abrir marcador para llamar a «${request.target}» (no llama automáticamente)"
            PhoneActionKind.PREPARE_SMS -> "Abrir app de SMS para «${request.target}»${if (request.body.isNotBlank()) " con borrador" else ""}"
            PhoneActionKind.PREPARE_EMAIL -> "Abrir cliente de correo para «${request.target}»"
            else -> request.rawCommand
        }
        val warning = when (request.kind) {
            PhoneActionKind.PREPARE_DIAL -> "Usa Intent.ACTION_DIAL sin CALL_PHONE: tú decides si pulsas llamar."
            PhoneActionKind.PREPARE_SMS -> "Usa Intent.ACTION_SENDTO (smsto:) sin SEND_SMS: revisa antes de enviar."
            PhoneActionKind.PREPARE_EMAIL -> "Usa Intent.ACTION_SENDTO (mailto:): revisa destinatario y texto antes de enviar."
            else -> "Requiere tu confirmación explícita."
        }
        val pending = PendingPhoneAction(
            actionId = UUID.randomUUID().toString(),
            kind = request.kind,
            recipient = request.target,
            subject = request.subject,
            body = request.body,
            summary = summary,
            warning = warning
        )
        connectorsManager.logAudit(
            service = "Acciones Teléfono",
            operation = AuditOperation.SECURITY,
            decision = AuditDecision.PENDING_HITL,
            reason = "Comunicación preparada (esperando confirmación)",
            detail = request.kind.displayName
        )
        return PhoneActionExecutionResult(
            allowed = true,
            executed = false,
            message = "Preparé la acción **${request.kind.displayName}**. Por seguridad, **confirma antes** de abrir la app del sistema:",
            badge = "Confirmación Requerida",
            pendingConfirmation = pending
        )
    }

    /**
     * Launches a previously confirmed communication Intent (ACTION_DIAL / ACTION_SENDTO).
     * Never called automatically without explicit user approval.
     */
    fun launchConfirmedAction(action: PendingPhoneAction): Result<String> {
        return runCatching {
            val intent = when (action.kind) {
                PhoneActionKind.PREPARE_DIAL -> {
                    val digitsOnly = sanitizePhoneForUri(action.recipient, allowHashStar = true)
                    // Uri.fromParts codifica '#'/'*': con Uri.parse, '#' empezaba el fragmento y truncaba el número.
                    val uri = Uri.fromParts("tel", digitsOnly, null)
                    Intent(Intent.ACTION_DIAL, uri)
                }
                PhoneActionKind.PREPARE_SMS -> {
                    val digitsOnly = sanitizePhoneForUri(action.recipient, allowHashStar = false)
                    val uri = Uri.fromParts("smsto", digitsOnly, null)
                    Intent(Intent.ACTION_SENDTO, uri).apply {
                        if (action.body.isNotBlank()) putExtra("sms_body", action.body.take(MAX_PAYLOAD_CHARS))
                    }
                }
                PhoneActionKind.PREPARE_EMAIL -> {
                    val email = action.recipient.trim()
                    require(EMAIL_REGEX.matches(email)) { "Correo no válido." }
                    // fromParts codifica '?'/'&': sin esto el destinatario podía inyectar ?subject= oculto.
                    val uri = Uri.fromParts("mailto", email, null)
                    Intent(Intent.ACTION_SENDTO, uri).apply {
                        if (action.subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, action.subject.take(300))
                        if (action.body.isNotBlank()) putExtra(Intent.EXTRA_TEXT, action.body.take(MAX_PAYLOAD_CHARS))
                    }
                }
                else -> throw IllegalArgumentException("Tipo de acción no confirmable.")
            }.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }

            if (intent.resolveActivity(context.packageManager) == null) {
                throw IllegalStateException("No hay una app instalada para manejar esta acción.")
            }
            context.startActivity(intent)
            when (action.kind) {
                PhoneActionKind.PREPARE_DIAL -> "Marcador abierto para «${action.recipient}»."
                PhoneActionKind.PREPARE_SMS -> "Borrador SMS abierto para «${action.recipient}»."
                PhoneActionKind.PREPARE_EMAIL -> "Borrador de correo abierto para «${action.recipient}»."
                PhoneActionKind.OPEN_APP,
                PhoneActionKind.TOGGLE_TORCH,
                PhoneActionKind.SET_ALARM,
                PhoneActionKind.SET_TIMER,
                PhoneActionKind.OPEN_SETTINGS,
                PhoneActionKind.ADJUST_VOLUME,
                PhoneActionKind.DEVICE_STATUS,
                PhoneActionKind.COPY_CLIPBOARD,
                PhoneActionKind.SHARE_TEXT,
                PhoneActionKind.OPEN_URL,
                PhoneActionKind.OPEN_MAPS,
                PhoneActionKind.CREATE_CALENDAR_EVENT -> "Acción abierta."
            }
        }
    }

    /** '+' solo al principio; sin inyección de parámetros en el URI. */
    private fun sanitizePhoneForUri(recipient: String, allowHashStar: Boolean): String {
        val trimmed = recipient.trim()
        val prefix = if (trimmed.startsWith("+")) "+" else ""
        val rest = trimmed.removePrefix("+").filter {
            it.isDigit() || (allowHashStar && (it == '#' || it == '*'))
        }
        return (prefix + rest).take(32)
    }

    // ---------------------------------------------------------------------
    // No-permission tools (P1). All of them run only after the Air-Gap and
    // "Permitir acciones del teléfono" gates in execute(), and all are audited.
    // ---------------------------------------------------------------------

    /** Read-only device status: battery / storage / network. No permission needed
     *  beyond ACCESS_NETWORK_STATE, which is already declared. */
    private suspend fun executeDeviceStatus(which: String): PhoneActionExecutionResult {
        val lines = buildList {
            if (which == "bateria" || which == "todo") add(batteryLine())
            if (which == "almacenamiento" || which == "todo") add(storageLine())
            if (which == "red" || which == "todo") add(networkLine())
        }.ifEmpty { listOf(batteryLine(), storageLine(), networkLine()) }

        val message = lines.joinToString("\n")
        connectorsManager.logAudit(
            service = "Estado Teléfono",
            operation = AuditOperation.READ,
            decision = AuditDecision.ALLOWED,
            reason = "Estado del dispositivo leído por orden explícita",
            detail = message.replace("**", "").replace("\n", " · ").take(140)
        )
        return PhoneActionExecutionResult(true, true, message, "Estado · Teléfono")
    }

    private fun batteryLine(): String {
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val capacity = batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        if (capacity !in 0..100) return "🔋 Batería: no disponible en este dispositivo."
        val charging = batteryManager?.isCharging == true
        val state = if (charging) "cargando" else "sin cargar"
        return "🔋 Batería: **$capacity%** ($state)."
    }

    private fun storageLine(): String {
        return try {
            val stat = StatFs(Environment.getDataDirectory().absolutePath)
            val total = stat.totalBytes
            val free = stat.availableBytes
            if (total <= 0L) return "💾 Almacenamiento: no disponible en este dispositivo."
            val freePct = (free * 100 / total).toInt()
            "💾 Almacenamiento: **${formatGb(free)} libres** de ${formatGb(total)} ($freePct% libre)."
        } catch (e: Exception) {
            "💾 Almacenamiento: no disponible en este dispositivo."
        }
    }

    private fun networkLine(): String {
        val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return "📶 Red: no disponible en este dispositivo."
        val network = connectivity.activeNetwork
            ?: return "📶 Red: **sin conexión activa**."
        val caps = connectivity.getNetworkCapabilities(network)
            ?: return "📶 Red: **sin conexión activa**."
        val transport = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "datos móviles"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "otra red"
        }
        val internet = when {
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) -> "internet validado"
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> "sin validar internet todavía"
            else -> "sin salida a internet"
        }
        return "📶 Red: **$transport** ($internet)."
    }

    private fun formatGb(bytes: Long): String =
        String.format(Locale("es", "ES"), "%.1f GB", bytes / 1_000_000_000.0)

    /** Writes the user-dictated text to the clipboard. Never reads it. */
    private suspend fun executeCopyClipboard(text: String): PhoneActionExecutionResult {
        val clean = text.trim()
        if (clean.length > MAX_PAYLOAD_CHARS) {
            return failAndLog("Portapapeles", "El texto es demasiado largo para copiarlo de una vez (${clean.length} caracteres; máximo $MAX_PAYLOAD_CHARS).")
        }
        if (clean.isBlank()) {
            return failAndLog("Portapapeles", "No me diste texto para copiar. Prueba: **copia esto: tu texto**.")
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return failAndLog("Portapapeles", "Portapapeles no disponible en este dispositivo.")
        return try {
            clipboard.setPrimaryClip(ClipData.newPlainText("Aegis Core", clean))
            connectorsManager.logAudit(
                service = "Portapapeles",
                operation = AuditOperation.WRITE,
                decision = AuditDecision.ALLOWED,
                reason = "Texto copiado por orden explícita",
                detail = "${clean.length} caracteres (contenido no registrado en auditoría)"
            )
            val preview = if (clean.length > 120) clean.take(120) + "…" else clean
            PhoneActionExecutionResult(
                true, true,
                "Copiado al portapapeles: «$preview»",
                "Portapapeles"
            )
        } catch (e: Exception) {
            failAndLog("Portapapeles", "No pude copiar el texto: ${e.localizedMessage ?: "error"}.")
        }
    }

    /** Opens the system share chooser; the user picks the app and confirms there. */
    private suspend fun executeShareText(text: String): PhoneActionExecutionResult {
        val clean = text.trim()
        if (clean.length > MAX_PAYLOAD_CHARS) {
            return failAndLog("Compartir", "El texto es demasiado largo para compartirlo de una vez (${clean.length} caracteres; máximo $MAX_PAYLOAD_CHARS).")
        }
        if (clean.isBlank()) {
            return failAndLog("Compartir", "No me diste texto para compartir. Prueba: **comparte esto: tu texto**.")
        }
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, clean)
        }
        if (sendIntent.resolveActivity(context.packageManager) == null) {
            return failAndLog("Compartir", "No hay ninguna app instalada para compartir texto.")
        }
        return try {
            val chooser = Intent.createChooser(sendIntent, "Compartir con…").apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)
            connectorsManager.logAudit(
                service = "Compartir",
                operation = AuditOperation.WRITE,
                decision = AuditDecision.ALLOWED,
                reason = "Menú de compartir abierto por orden explícita",
                detail = "${clean.length} caracteres (contenido no registrado en auditoría)"
            )
            PhoneActionExecutionResult(
                true, true,
                "Abriendo el menú para compartir. Elige la app y confirma allí: no envío nada automáticamente.",
                "Sistema · Compartir"
            )
        } catch (e: Exception) {
            failAndLog("Compartir", "No pude abrir el menú de compartir: ${e.localizedMessage ?: "error"}.")
        }
    }

    /** Opens an https link in the browser. Other schemes are refused. */
    private suspend fun executeOpenUrl(rawUrl: String): PhoneActionExecutionResult {
        val uri = Uri.parse(rawUrl.trim())
        if (rawUrl.trim().length > 2_048 || !uri.userInfo.isNullOrBlank() ||
            !uri.scheme.equals("https", ignoreCase = true) || uri.host.isNullOrBlank()
        ) {
            return failAndLog(
                "Abrir Enlace",
                "Solo abro enlaces **https** por seguridad, y «${rawUrl.trim()}» no lo es."
            )
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(context.packageManager) == null) {
            return failAndLog("Abrir Enlace", "No hay un navegador instalado para abrir el enlace.")
        }
        return try {
            context.startActivity(intent)
            connectorsManager.logAudit(
                service = "Abrir Enlace",
                operation = AuditOperation.WRITE,
                decision = AuditDecision.ALLOWED,
                reason = "Enlace https abierto por orden explícita",
                // Host only: full URLs may carry tokens in query strings.
                detail = uri.host ?: "https"
            )
            PhoneActionExecutionResult(
                true, true,
                "Abriendo **${uri.host}** en tu navegador.",
                "Sistema · Enlace"
            )
        } catch (e: Exception) {
            failAndLog("Abrir Enlace", "No pude abrir el enlace: ${e.localizedMessage ?: "error"}.")
        }
    }

    /** Opens a place search in maps via geo: (https web fallback if no maps app). */
    private suspend fun executeOpenMaps(place: String): PhoneActionExecutionResult {
        val clean = place.trim().take(200)
        if (clean.isBlank()) {
            return failAndLog("Mapas", "¿Qué lugar busco en mapas? Prueba: **busca en mapas Torre Eiffel**.")
        }
        val geoIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("geo:0,0?q=" + Uri.encode(clean))
        ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

        val (intent, message) = if (geoIntent.resolveActivity(context.packageManager) != null) {
            geoIntent to "Abriendo mapas con «$clean»."
        } else {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.google.com/maps/search/?api=1&query=" + Uri.encode(clean))
            ).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (webIntent.resolveActivity(context.packageManager) == null) {
                return failAndLog("Mapas", "No hay app de mapas ni navegador para buscar «$clean».")
            }
            webIntent to "No hay app de mapas instalada; abro la búsqueda web de mapas para «$clean»."
        }

        return try {
            context.startActivity(intent)
            connectorsManager.logAudit(
                service = "Mapas",
                operation = AuditOperation.WRITE,
                decision = AuditDecision.ALLOWED,
                reason = "Búsqueda en mapas abierta por orden explícita",
                detail = "Lugar no registrado en auditoría"
            )
            PhoneActionExecutionResult(true, true, message, "Sistema · Mapas")
        } catch (e: Exception) {
            failAndLog("Mapas", "No pude abrir mapas: ${e.localizedMessage ?: "error"}.")
        }
    }

    /**
     * Opens the user's calendar app pre-filled with the event (ACTION_INSERT).
     * No calendar permission is needed and nothing is saved until the user
     * taps Save in that app: that tap is the confirmation.
     */
    private suspend fun executeCreateCalendarEvent(request: PhoneActionRequest): PhoneActionExecutionResult {
        val title = request.body.ifBlank { request.target }.trim().take(200)
        val hour = request.hour
        val minute = request.minute ?: 0
        if (title.isBlank() || hour == null) {
            return failAndLog(
                "Calendario",
                "Me falta el título o la hora del evento. Prueba: **crea un evento mañana a las 12 dentista**."
            )
        }
        if (hour !in 0..23 || minute !in 0..59 || (request.dayOffset ?: 0) !in 0..366) {
            return failAndLog("Calendario", "Esa fecha u hora no es válida. Prueba: **crea un evento mañana a las 12 dentista**.")
        }
        val cal = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, request.dayOffset ?: 0)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val beginMs = cal.timeInMillis
        val endMs = beginMs + 60L * 60L * 1000L

        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, beginMs)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMs)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(context.packageManager) == null) {
            return failAndLog("Calendario", "No hay una app de calendario instalada para crear el evento.")
        }

        val dateLabel = SimpleDateFormat("EEEE d 'de' MMMM", Locale("es", "ES")).format(cal.time)
        val timeLabel = String.format(Locale("es", "ES"), "%02d:%02d", hour, minute)
        val pastWarning = if (beginMs < System.currentTimeMillis()) {
            " Ojo: esa hora ya pasó; ajústala en la app si hace falta."
        } else {
            ""
        }
        return try {
            context.startActivity(intent)
            connectorsManager.logAudit(
                service = "Calendario",
                operation = AuditOperation.WRITE,
                decision = AuditDecision.ALLOWED,
                reason = "Editor de evento abierto por orden explícita (guardado pendiente del usuario)",
                detail = "Evento $dateLabel $timeLabel (título no registrado)"
            )
            PhoneActionExecutionResult(
                true, true,
                "Abriendo tu calendario con «$title» el $dateLabel a las $timeLabel (1 h). " +
                    "Revisa y pulsa **Guardar** allí: sin tu confirmación no se crea nada.$pastWarning",
                "Sistema · Calendario"
            )
        } catch (e: Exception) {
            failAndLog("Calendario", "No pude abrir el calendario: ${e.localizedMessage ?: "error"}.")
        }
    }

    private suspend fun executeTorch(turnOn: Boolean): PhoneActionExecutionResult {
        return try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return failAndLog("Linterna", "Servicio de cámara no disponible en este dispositivo.")
            val torchCameraId = cameraManager.cameraIdList.firstOrNull { id ->
                runCatching {
                    val chars = cameraManager.getCameraCharacteristics(id)
                    chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                        chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                }.getOrDefault(false)
            } ?: cameraManager.cameraIdList.firstOrNull { id ->
                runCatching {
                    cameraManager.getCameraCharacteristics(id)
                        .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                }.getOrDefault(false)
            }

            if (torchCameraId == null) {
                return failAndLog("Linterna", "Este dispositivo/emulador no reporta flash de linterna.")
            }
            cameraManager.setTorchMode(torchCameraId, turnOn)
            val msg = if (turnOn) "Linterna **encendida**." else "Linterna **apagada**."
            connectorsManager.logAudit(
                service = "Linterna",
                operation = AuditOperation.WRITE,
                decision = AuditDecision.ALLOWED,
                reason = "Torch actualizado por orden explícita",
                detail = if (turnOn) "ON" else "OFF"
            )
            PhoneActionExecutionResult(true, true, msg, "Hardware · Linterna")
        } catch (e: Exception) {
            failAndLog("Linterna", "No se pudo cambiar la linterna: ${e.localizedMessage ?: "error de hardware"}.")
        }
    }

    private suspend fun executeOpenApp(appName: String): PhoneActionExecutionResult {
        val pm = context.packageManager
        val normTarget = CompressionUtil.normalizeText(appName).trim()
        if (normTarget.length < 2) {
            return failAndLog("Abrir App", "¿Qué aplicación quieres que abra? Prueba: **abre WhatsApp**.")
        }

        // 1) Check common curated package aliases (covered by <queries> in AndroidManifest.xml)
        val knownPkg = KNOWN_PACKAGES.entries.firstOrNull { (alias, _) ->
            normTarget == alias || normTarget.split(Regex("\\s+")).contains(alias)
        }?.value

        var launchIntent: Intent? = knownPkg?.let { pkg ->
            pm.getLaunchIntentForPackage(pkg)
        }
        var resolvedLabel = appName

        // 2) Fallback: scan launcher intents visible under <queries> without QUERY_ALL_PACKAGES
        if (launchIntent == null) {
            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val activities = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(mainIntent, 0)
            }
            val match = activities.firstOrNull { ri ->
                val label = CompressionUtil.normalizeText(ri.loadLabel(pm).toString())
                label == normTarget || (normTarget.length >= 3 && label.contains(normTarget))
            }
            if (match != null) {
                resolvedLabel = match.loadLabel(pm).toString()
                launchIntent = pm.getLaunchIntentForPackage(match.activityInfo.packageName)
            }
        }

        // 3) Special shortcut for Settings / Camera / Phone
        if (launchIntent == null) {
            launchIntent = when {
                normTarget.contains("ajuste") || normTarget.contains("configuracion") ->
                    Intent(Settings.ACTION_SETTINGS)
                normTarget.contains("telefono") || normTarget.contains("marcador") ->
                    Intent(Intent.ACTION_DIAL)
                else -> null
            }
        }

        if (launchIntent == null) {
            return failAndLog("Abrir App", "No encontré la app **«$appName»** instalada (o no está disponible en este dispositivo).")
        }

        return try {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            connectorsManager.logAudit(
                service = "Abrir App",
                operation = AuditOperation.WRITE,
                decision = AuditDecision.ALLOWED,
                reason = "Aplicación lanzada por orden explícita",
                detail = "App no registrada en auditoría"
            )
            PhoneActionExecutionResult(true, true, "Abriendo **$resolvedLabel**.", "Sistema · App")
        } catch (e: Exception) {
            failAndLog("Abrir App", "No pude abrir **$resolvedLabel**: ${e.localizedMessage ?: "error"}.")
        }
    }

    private suspend fun executeSetAlarm(request: PhoneActionRequest): PhoneActionExecutionResult {
        val hour = request.hour ?: return failAndLog("Alarma", "No entendí la hora de la alarma.")
        val minute = request.minute ?: 0
        if (hour !in 0..23 || minute !in 0..59) {
            return failAndLog("Alarma", "Esa hora no es válida (${hour}:${minute}). Prueba: **pon una alarma a las 7:30**.")
        }
        val label = request.body.trim().take(120).ifBlank { "Alarma Aegis Core" }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchSystemIntent(
            intent = intent,
            service = "Alarma",
            successMsg = String.format("Alarma preparada a las **%02d:%02d** (%s).", hour, minute, label),
            badge = "Sistema · Alarma"
        )
    }

    private suspend fun executeSetTimer(request: PhoneActionRequest): PhoneActionExecutionResult {
        val secs = request.durationSeconds ?: return failAndLog("Temporizador", "No entendí la duración del temporizador.")
        if (secs !in 1..86_400) {
            return failAndLog("Temporizador", "La duración debe estar entre 1 segundo y 24 horas. Prueba: **pon un temporizador de 10 minutos**.")
        }
        val label = request.body.trim().take(120).ifBlank { "Temporizador Aegis Core" }
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, secs)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pretty = formatDuration(secs)
        return launchSystemIntent(
            intent = intent,
            service = "Temporizador",
            successMsg = "Temporizador preparado de **$pretty** ($label).",
            badge = "Sistema · Timer"
        )
    }

    private suspend fun executeOpenSettings(target: String): PhoneActionExecutionResult {
        val norm = CompressionUtil.normalizeText(target)
        val (action, label) = when {
            norm.contains("wifi") || norm.contains("wi-fi") || norm.trim() == "red" ->
                Settings.ACTION_WIFI_SETTINGS to "Ajustes de Wi-Fi"
            norm.contains("bluetooth") || norm.trim() == "bt" ->
                Settings.ACTION_BLUETOOTH_SETTINGS to "Ajustes de Bluetooth"
            norm.contains("pantalla") || norm.contains("brillo") ->
                Settings.ACTION_DISPLAY_SETTINGS to "Ajustes de Pantalla"
            norm.contains("bateria") || norm.contains("energia") ->
                Settings.ACTION_BATTERY_SAVER_SETTINGS to "Ajustes de Batería"
            else -> Settings.ACTION_SETTINGS to "Ajustes del sistema"
        }
        val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return launchSystemIntent(intent, "Ajustes", "Abriendo **$label**.", "Sistema · Ajustes")
    }

    private suspend fun executeAdjustVolume(direction: String): PhoneActionExecutionResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return failAndLog("Volumen", "AudioManager no disponible.")
        return try {
            val norm = CompressionUtil.normalizeText(direction)
            val msg = when {
                norm.contains("silencia") || norm.contains("mute") -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                        am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                    }
                    "Volumen multimedia **silenciado**."
                }
                norm.contains("baja") || norm.contains("reduce") -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                    "Volumen multimedia **reducido**."
                }
                norm.contains("sube") || norm.contains("subir") || norm.contains("aumenta") || norm.contains("mas") || norm.contains("desmute") || norm.contains("activa el sonido") -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                    "Volumen multimedia **aumentado**."
                }
                else -> return failAndLog("Volumen", "¿Quieres que **suba**, **baje** o **silencie** el volumen?")
            }
            connectorsManager.logAudit(
                service = "Volumen",
                operation = AuditOperation.WRITE,
                decision = AuditDecision.ALLOWED,
                reason = "Volumen ajustado por orden explícita",
                detail = "Dirección de volumen"
            )
            PhoneActionExecutionResult(true, true, msg, "Sistema · Volumen")
        } catch (e: Exception) {
            failAndLog("Volumen", "No pude ajustar el volumen: ${e.localizedMessage ?: "restringido por el sistema"}.")
        }
    }

    private suspend fun launchSystemIntent(
        intent: Intent,
        service: String,
        successMsg: String,
        badge: String
    ): PhoneActionExecutionResult {
        return try {
            if (intent.resolveActivity(context.packageManager) == null) {
                return failAndLog(service, "No hay una app del sistema para manejar **$service**.")
            }
            context.startActivity(intent)
            connectorsManager.logAudit(
                service = service,
                operation = AuditOperation.WRITE,
                decision = AuditDecision.ALLOWED,
                reason = "Intent de sistema ejecutado por orden explícita",
                detail = service
            )
            PhoneActionExecutionResult(true, true, successMsg, badge)
        } catch (e: Exception) {
            failAndLog(service, "Error al abrir **$service**: ${e.localizedMessage ?: "error"}.")
        }
    }

    private suspend fun failAndLog(service: String, msg: String): PhoneActionExecutionResult {
        connectorsManager.logAudit(
            service = service,
            operation = AuditOperation.WRITE,
            decision = AuditDecision.BLOCKED,
            reason = "No se pudo ejecutar la acción",
            detail = service
        )
        return PhoneActionExecutionResult(
            allowed = true,
            executed = false,
            message = msg,
            badge = "Acción no disponible"
        )
    }

    companion object {
        private val KNOWN_PACKAGES = mapOf(
            "spotify" to "com.spotify.music",
            "whatsapp" to "com.whatsapp",
            "youtube" to "com.google.android.youtube",
            "chrome" to "com.android.chrome",
            "mapas" to "com.google.android.apps.maps",
            "maps" to "com.google.android.apps.maps",
            "gmail" to "com.google.android.gm",
            "drive" to "com.google.android.apps.docs"
        )

        private val torchOnRegex = Regex("\\b(?:enciende|activa|prende|habilita|pon)\\s+(?:la\\s+)?linterna\\b|^linterna\\s+on$")
        private val torchOffRegex = Regex("\\b(?:apaga|desactiva|quita)\\s+(?:la\\s+)?linterna\\b|^linterna\\s+off$")
        private val alarmRegex = Regex("(?i)\\b(?:pon|crea|configura|programa|activa)\\s+(?:una\\s+)?alarma\\s+(?:a\\s+las?\\s+|para\\s+las?\\s+)?(\\d{1,2})(?:[:h\\s](\\d{2}))?(?:\\s*(am|pm))?(?:\\s+(?:llamada|etiqueta|de|para)\\s+(.+))?$")
        private val timerRegex = Regex("\\b(?:pon|crea|inicia|activa)\\s+(?:un\\s+)?(?:temporizador|timer|cronometro)\\s+(?:de\\s+|por\\s+)?(\\d{1,3})\\s*(segundos?|seg|s|minutos?|min|m|horas?|h)(?:\\s+(?:para|llamado)\\s+(.+))?$")
        private val settingsRegex = Regex("\\b(?:abre|abrir|ir\\s+a|muestra)\\s+(?:los\\s+)?ajustes(?:\\s+de)?\\s*(wifi|wi-fi|bluetooth|pantalla|bateria)?\\b")
        private val dialRegex = Regex("\\b(?:llama|llamar|marca|marcar)\\s+(?:a|al)\\s+(.+)")
        private val smsRegex = Regex("(?i)\\b(?:env[ií]a|enviar|manda|mandar)\\s+(?:un\\s+)?sms\\s+(?:a|al)\\s+([^:,]+?)(?:\\s+(?:diciendo|con\\s+texto|mensaje|:)\\s+(.+))?$")
        private val emailRegex = Regex("(?i)\\b(?:env[ií]a|enviar|manda|mandar|redacta)\\s+(?:un\\s+)?(?:email|correo(?:\\s+electr[oó]nico)?)\\s+(?:a|para)\\s+([^\\s,]+)(?:\\s+asunto\\s+([^:,]+?))?(?:\\s+(?:diciendo|cuerpo|texto|:)\\s+(.+))?$")

        // --- No-permission tools (P1) ---
        // Copy/share payloads are anchored and checked first so the dictated
        // text is never reinterpreted as another command.
        private val copyRegex = Regex(
            "(?is)^copia(?:r)?(?:me)?\\s+(?:esto|este\\s+texto|lo\\s+siguiente|al\\s+portapapeles|en\\s+el\\s+portapapeles)(?:\\s*[:\\-]\\s*|\\s+)(.+)$"
        )
        private val shareRegex = Regex(
            "(?is)^comparte(?:r)?(?:me)?(?:\\s+(?:esto|este\\s+texto|lo\\s+siguiente)(?:\\s*[:\\-]\\s*|\\s+)|\\s*[:\\-]\\s*)(.+)$"
        )
        private val emptyPayloadRegex = Regex(
            "(?i)^(copia(?:r)?|comparte(?:r)?)(?:\\s+(?:esto|este\\s+texto|lo\\s+siguiente))?\\s*[:\\-]?\\s*$"
        )
        private val calendarPrefixRegex = Regex(
            "(?is)^(?:crea(?:r)?|añade|anade|agrega(?:r)?|programa(?:r)?|pon)\\s+(?:un\\s+|una\\s+)?(?:evento|cita)\\b\\s*[:\\-]?\\s*(.*)$"
        )
        private val calendarDateRegex = Regex("(?i)\\b(pasado\\s+mañana|pasado\\s+manana|mañana|manana|hoy)\\b")
        private val calendarTimeRegex = Regex(
            "(?i)\\b(?:a\\s+las?\\s+(\\d{1,2})(?:[:h](\\d{2})|h)?|(\\d{1,2}):(\\d{2}))\\s*(am|pm)?\\b"
        )
        private val openUrlRegex = Regex(
            "(?i)^(?:abre|abrir|visita(?:r)?|entra\\s+en|ve\\s+a)\\s+(https://\\S+)\\s*$"
        )
        private val openHttpRegex = Regex(
            "(?i)^(?:abre|abrir|visita(?:r)?|entra\\s+en|ve\\s+a)\\s+(http://\\S+)\\s*$"
        )
        private val mapsPrefixRegex = Regex(
            "(?i)^(?:busca(?:r)?\\s+en\\s+(?:el\\s+)?mapas?|abre\\s+en\\s+(?:el\\s+)?mapas?|como\\s+llego\\s+a|cómo\\s+llego\\s+a|como\\s+llegar\\s+a|cómo\\s+llegar\\s+a|llevame\\s+a|llévame\\s+a|ruta\\s+(?:a|hasta)|direcciones\\s+(?:a|para\\s+ir\\s+a))\\s+(.+)$"
        )
        private val mapsSuffixRegex = Regex(
            "(?i)^busca(?:r)?\\s+(.+?)\\s+en\\s+(?:el\\s+)?mapas?\\s*$"
        )
        private val batteryStatusRegex = Regex(
            "\\b(?:como\\s+esta|cuanta|cuanto|nivel|estado|porcentaje|queda|tengo)\\b[^?]{0,25}\\bbateria\\b" +
                "|\\bbateria\\b[^?]{0,25}\\b(?:queda|nivel|porcentaje|estado|restante)\\b|^bateria\\??$"
        )
        private val storageStatusRegex = Regex(
            "\\b(?:como\\s+esta|cuanto|cuanta|nivel|estado|espacio|queda|tengo|libre)\\b[^?]{0,25}\\b(?:almacenamiento|espacio|memoria\\s+interna)\\b" +
                "|\\b(?:almacenamiento|espacio\\s+libre)\\b[^?]{0,25}\\b(?:queda|libre|disponible|estado)\\b" +
                "|^(?:almacenamiento|espacio\\s+libre)\\??$"
        )
        private val networkStatusRegex = Regex(
            "\\b(?:como\\s+esta|estado|hay|tengo|estoy)\\b[^?]{0,25}\\b(?:red|conexion|internet|wifi|wi-fi|datos\\s+moviles)\\b" +
                "|\\b(?:red|conexion|internet|wifi)\\b[^?]{0,25}\\b(?:funciona|activa|disponible|estado)\\b"
        )
        private val generalStatusRegex = Regex(
            "\\b(?:estado\\s+del?\\s+(?:telefono|dispositivo|movil|celular)|como\\s+esta\\s+(?:el\\s+)?(?:telefono|dispositivo|movil|celular))\\b"
        )

        /** Minimum digits to prepare a call/SMS (allows short codes like 112). */
        private const val MIN_PHONE_DIGITS = 3

        private const val MAX_PAYLOAD_CHARS = 50_000

        private val EMAIL_REGEX = Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")

        // Negación o pregunta explicativa delante del verbo de acción (texto ya normalizado, sin acentos).
        private val negatedOrQuestionRegex = Regex(
            "\\b(?:no|nunca|jamas|tampoco|sin)\\s+(?:\\w+\\s+){0,3}?(?:enciende|enciendas|encender|apaga|apagues|apagar|pon|pongas|poner|crea|crees|crear|llama|llames|llamar|envia|envies|enviar|manda|mandes|mandar|abre|abras|abrir|activa|actives|activar|desactiva|desactivar|programa|programar|configura|configurar|marca|marcar|comparte|compartir|copia|copiar|busca|buscar)\\b" +
                "|\\bcomo\\s+se\\s+(?:llama|hace|pone|crea|envia|manda|abre|enciende|apaga|activa|desactiva)\\b" +
                "|^(?:por\\s+que|que\\s+es|explica|explicame|quiero\\s+saber)\\b" +
                "|\\bque\\s+(?:pasa|pasaria|ocurre)\\s+si\\b" +
                "|\\bse\\s+llama\\s+(?:a|al)\\b"
        )

        internal fun phoneDigits(target: String): String = target.filter { it.isDigit() }

        internal fun missingNumberMessage(kind: PhoneActionKind, target: String): String {
            val name = target.trim().ifBlank { "esa persona" }
            return if (kind == PhoneActionKind.PREPARE_SMS) {
                "Para enviar un SMS a «$name» necesito su número: no tengo acceso a tus contactos. " +
                    "Dime por ejemplo **envía un sms al 612 34 56 78 diciendo hola** y te preparo el borrador (sin enviarlo automáticamente)."
            } else {
                "Para llamar a «$name» necesito su número: no tengo acceso a tus contactos. " +
                    "Dime por ejemplo **llama al 612 34 56 78** y te preparo el marcador (sin llamar automáticamente)."
            }
        }

        /**
         * Anchored copy/share commands whose payload must never be reinterpreted
         * as another command. IntentRouter checks these before local tools.
         */
        fun detectPayloadCommand(rawInput: String): PhoneActionRequest? {
            val trimmed = stripWakePrefix(rawInput.trim())
            copyRegex.find(trimmed)?.let { m ->
                val text = m.groupValues[1].trim()
                if (text.isNotBlank()) {
                    return PhoneActionRequest(PhoneActionKind.COPY_CLIPBOARD, text, trimmed, body = text)
                }
            }
            shareRegex.find(trimmed)?.let { m ->
                val text = m.groupValues[1].trim()
                if (text.isNotBlank()) {
                    return PhoneActionRequest(PhoneActionKind.SHARE_TEXT, text, trimmed, body = text)
                }
            }
            emptyPayloadRegex.find(trimmed)?.let { m ->
                val isCopy = m.groupValues[1].startsWith("copia", ignoreCase = true)
                val kind = if (isCopy) PhoneActionKind.COPY_CLIPBOARD else PhoneActionKind.SHARE_TEXT
                val verb = if (isCopy) "copie" else "comparta"
                val example = if (isCopy) "copia esto: tu texto" else "comparte esto: tu texto"
                return PhoneActionRequest(
                    kind = kind,
                    target = "",
                    rawCommand = trimmed,
                    clarificationMessage = "¿Qué texto quieres que $verb? Dímelo así: **$example**."
                )
            }
            return null
        }

        /**
         * "crea un evento mañana a las 12 dentista" / "crea un evento hoy a las 18:30 cena".
         * If day, time or title is missing, asks only for that datum.
         */
        private fun detectCalendarEvent(trimmed: String): PhoneActionRequest? {
            val prefix = calendarPrefixRegex.find(trimmed) ?: return null
            val rest = prefix.groupValues[1].trim()

            val dateMatch = calendarDateRegex.find(rest)
            val dayOffset = dateMatch?.let { m ->
                val d = m.groupValues[1].lowercase()
                when {
                    d.startsWith("pasado") -> 2
                    d.startsWith("ma") -> 1
                    else -> 0
                }
            }
            val dayLabel = when (dayOffset) {
                0 -> "hoy"
                1 -> "mañana"
                2 -> "pasado mañana"
                else -> null
            }

            val timeMatch = calendarTimeRegex.find(rest)
            var hour: Int? = null
            var minute = 0
            if (timeMatch != null) {
                val rawHour = timeMatch.groupValues[1].ifBlank { timeMatch.groupValues[3] }.toIntOrNull()
                val rawMinute = timeMatch.groupValues[2].ifBlank { timeMatch.groupValues[4] }.toIntOrNull() ?: 0
                val ampm = timeMatch.groupValues[5].lowercase()
                if (rawHour != null) {
                    var h = rawHour
                    if (ampm == "pm" && h in 1..11) h += 12
                    if (ampm == "am" && h == 12) h = 0
                    if (h in 0..23 && rawMinute in 0..59) {
                        hour = h
                        minute = rawMinute
                    }
                }
            }

            val title = rest
                .replace(calendarDateRegex, " ")
                .replace(calendarTimeRegex, " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .trim(':', '-', ',', ' ')
                .replace(Regex("(?i)^(para|de|llamado|titulado)\\s+"), "")
                .trim()

            fun clarification(question: String) = PhoneActionRequest(
                kind = PhoneActionKind.CREATE_CALENDAR_EVENT,
                target = title,
                rawCommand = trimmed,
                body = title,
                clarificationMessage = question
            )

            val titlePart = if (title.isNotBlank()) " «$title»" else ""
            if (dayOffset == null && hour == null) {
                return clarification(
                    "Claro, te preparo el evento$titlePart. Solo me falta cuándo: " +
                        "dime el día y la hora, por ejemplo **mañana a las 12**."
                )
            }
            if (dayOffset == null) {
                return clarification(
                    "Claro, te preparo el evento$titlePart a las ${String.format("%02d:%02d", hour, minute)}. " +
                        "Solo me falta el día: ¿hoy o mañana?"
                )
            }
            if (hour == null) {
                return clarification(
                    "Claro, te preparo el evento$titlePart para $dayLabel. " +
                        "Solo me falta la hora: ¿a qué hora? Por ejemplo **a las 12** o **a las 18:30**."
                )
            }
            if (title.isBlank()) {
                return clarification(
                    "Solo me falta el título del evento para $dayLabel a las " +
                        "${String.format("%02d:%02d", hour, minute)}: ¿cómo se llama?"
                )
            }
            return PhoneActionRequest(
                kind = PhoneActionKind.CREATE_CALENDAR_EVENT,
                target = title,
                rawCommand = trimmed,
                hour = hour,
                minute = minute,
                body = title,
                dayOffset = dayOffset
            )
        }

        /**
         * Pure-Kotlin intent detector for explicit phone actions (unit-testable without Robolectric).
         */
        fun detectCommand(rawInput: String, norm: String): PhoneActionRequest? {
            val trimmed = stripWakePrefix(rawInput.trim())
            // «no enciendas la linterna», «¿cómo se llama a…?», «qué pasa si llamas a…»:
            // son negaciones o preguntas, no órdenes. Sin esto, las regex sin anclar
            // disparaban la acción dentro de cualquier frase.
            if (negatedOrQuestionRegex.containsMatchIn(norm)) return null

            // Copy/share first: their payload is literal text, never a command.
            detectPayloadCommand(trimmed)?.let { return it }

            // Calendar event (opens the calendar app; user confirms saving there)
            detectCalendarEvent(trimmed)?.let { return it }

            // Open https link (http is refused with an explanation)
            openUrlRegex.find(trimmed)?.let { m ->
                val url = m.groupValues[1].trim().trimEnd('.', ',', ')', '»', '"')
                return PhoneActionRequest(PhoneActionKind.OPEN_URL, url, trimmed)
            }
            openHttpRegex.find(trimmed)?.let { m ->
                val url = m.groupValues[1].trim().trimEnd('.', ',', ')', '»', '"')
                return PhoneActionRequest(
                    kind = PhoneActionKind.OPEN_URL,
                    target = url,
                    rawCommand = trimmed,
                    clarificationMessage = "Solo abro enlaces **https** por seguridad. " +
                        "Si tienes la versión https de ese enlace, pégamela con **abre https://…**."
                )
            }

            // Maps place search (geo: intent)
            mapsPrefixRegex.find(trimmed)?.let { m ->
                val place = m.groupValues[1].trim().trimEnd('?', '.', '!')
                if (place.isNotBlank()) {
                    return PhoneActionRequest(PhoneActionKind.OPEN_MAPS, place, trimmed)
                }
            }
            mapsSuffixRegex.find(trimmed)?.let { m ->
                val place = m.groupValues[1].trim().trimEnd('?', '.', '!')
                if (place.isNotBlank()) {
                    return PhoneActionRequest(PhoneActionKind.OPEN_MAPS, place, trimmed)
                }
            }

            // Torch
            if (torchOnRegex.containsMatchIn(norm)) {
                return PhoneActionRequest(PhoneActionKind.TOGGLE_TORCH, "Linterna", trimmed, enableFlag = true)
            }
            if (torchOffRegex.containsMatchIn(norm)) {
                return PhoneActionRequest(PhoneActionKind.TOGGLE_TORCH, "Linterna", trimmed, enableFlag = false)
            }

            // Alarm (match against trimmed input so ":" and label casing are preserved)
            alarmRegex.find(trimmed)?.let { m ->
                var hour = m.groupValues[1].toIntOrNull() ?: return@let
                val min = m.groupValues[2].toIntOrNull() ?: 0
                if (hour !in 0..23 || min !in 0..59) return@let
                val ampm = m.groupValues[3].lowercase()
                if (ampm == "pm" && hour in 1..11) hour += 12
                if (ampm == "am" && hour == 12) hour = 0
                var label = m.groupValues[4].trim()
                val labelNorm = CompressionUtil.normalizeText(label)
                when {
                    labelNorm.startsWith("la tarde") || labelNorm.startsWith("la noche") -> {
                        if (hour in 1..11) hour += 12
                        label = label.drop(8).trim().trimStart(',', ' ')
                    }
                    labelNorm.startsWith("la manana") -> label = label.drop(9).trim().trimStart(',', ' ')
                    labelNorm.startsWith("la madrugada") -> label = label.drop(12).trim().trimStart(',', ' ')
                }
                return PhoneActionRequest(
                    kind = PhoneActionKind.SET_ALARM,
                    target = String.format("%02d:%02d", hour, min),
                    rawCommand = trimmed,
                    hour = hour,
                    minute = min,
                    body = label
                )
            }

            // Timer
            timerRegex.find(norm)?.let { m ->
                val amount = m.groupValues[1].toIntOrNull() ?: return@let
                val unit = m.groupValues[2]
                val secs = when {
                    unit.startsWith("h") -> amount * 3600
                    unit.startsWith("m") -> amount * 60
                    else -> amount
                }
                if (secs !in 1..86_400) return@let
                val label = m.groupValues[3].trim()
                return PhoneActionRequest(
                    kind = PhoneActionKind.SET_TIMER,
                    target = formatDuration(secs),
                    rawCommand = trimmed,
                    durationSeconds = secs,
                    body = label
                )
            }

            // Settings shortcuts
            settingsRegex.find(norm)?.let { m ->
                val sub = m.groupValues[1].trim().ifBlank { "ajustes" }
                return PhoneActionRequest(
                    kind = PhoneActionKind.OPEN_SETTINGS,
                    target = sub,
                    rawCommand = trimmed
                )
            }

            // Read-only device status (battery / storage / network)
            val wantsBattery = batteryStatusRegex.containsMatchIn(norm)
            val wantsStorage = storageStatusRegex.containsMatchIn(norm)
            val wantsNetwork = networkStatusRegex.containsMatchIn(norm)
            val specificCount = listOf(wantsBattery, wantsStorage, wantsNetwork).count { it }
            if (generalStatusRegex.containsMatchIn(norm) || specificCount > 1) {
                return PhoneActionRequest(PhoneActionKind.DEVICE_STATUS, "todo", trimmed)
            }
            if (wantsBattery) {
                return PhoneActionRequest(PhoneActionKind.DEVICE_STATUS, "bateria", trimmed)
            }
            if (wantsStorage) {
                return PhoneActionRequest(PhoneActionKind.DEVICE_STATUS, "almacenamiento", trimmed)
            }
            if (wantsNetwork) {
                return PhoneActionRequest(PhoneActionKind.DEVICE_STATUS, "red", trimmed)
            }

            // Safe confirmed communication: Dial (ACTION_DIAL), SMS (ACTION_SENDTO smsto:), Email (ACTION_SENDTO mailto:)
            smsRegex.find(trimmed)?.let { rm ->
                val recipient = rm.groupValues[1].trim()
                val body = rm.groupValues[2].trim()
                if (recipient.isNotBlank()) {
                    if (phoneDigits(recipient).length < MIN_PHONE_DIGITS) {
                        return PhoneActionRequest(
                            kind = PhoneActionKind.PREPARE_SMS,
                            target = recipient,
                            rawCommand = trimmed,
                            body = body,
                            clarificationMessage = missingNumberMessage(PhoneActionKind.PREPARE_SMS, recipient)
                        )
                    }
                    return PhoneActionRequest(
                        kind = PhoneActionKind.PREPARE_SMS,
                        target = recipient,
                        rawCommand = trimmed,
                        body = body
                    )
                }
            }

            // Match email against trimmed input so '@' and '.' in addresses are preserved
            emailRegex.find(trimmed)?.let { m ->
                val recipient = m.groupValues[1].trim()
                if (recipient.contains("@")) {
                    return PhoneActionRequest(
                        kind = PhoneActionKind.PREPARE_EMAIL,
                        target = recipient,
                        rawCommand = trimmed,
                        subject = m.groupValues[2].trim(),
                        body = m.groupValues[3].trim()
                    )
                }
            }

            dialRegex.find(norm)?.let { m ->
                val target = m.groupValues[1].trim().trimEnd('.', '?', '!')
                // Avoid matching generic phrases like "llama a la api"
                if (target.isNotBlank() && !target.startsWith("la api") && !target.startsWith("el metodo")) {
                    if (phoneDigits(target).length < MIN_PHONE_DIGITS) {
                        return PhoneActionRequest(
                            kind = PhoneActionKind.PREPARE_DIAL,
                            target = target,
                            rawCommand = trimmed,
                            clarificationMessage = missingNumberMessage(PhoneActionKind.PREPARE_DIAL, target)
                        )
                    }
                    return PhoneActionRequest(
                        kind = PhoneActionKind.PREPARE_DIAL,
                        target = target,
                        rawCommand = trimmed
                    )
                }
            }

            return null
        }

        private val wakePrefixRegex = Regex("(?i)^(?:oye\\s+aegis|hey\\s+aegis|aegis)\\s*[,:]?\\s*")

        private fun stripWakePrefix(input: String): String = input.replace(wakePrefixRegex, "").trim()

        private fun formatDuration(totalSeconds: Int): String {
            val h = totalSeconds / 3600
            val m = (totalSeconds % 3600) / 60
            val s = totalSeconds % 60
            return buildList {
                if (h > 0) add("${h}h")
                if (m > 0) add("${m}m")
                if (s > 0 || isEmpty()) add("${s}s")
            }.joinToString(" ")
        }
    }
}
