package com.example.domain.device

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.Settings
import com.example.data.model.AuditDecision
import com.example.data.model.AuditOperation
import com.example.data.model.PendingPhoneAction
import com.example.data.model.PhoneActionKind
import com.example.domain.connectors.ConnectorsManager
import com.example.domain.knowledge.CompressionUtil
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
    val body: String = ""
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
 */
class PhoneActionExecutor(
    private val context: Context,
    private val connectorsManager: ConnectorsManager
) {
    suspend fun execute(
        request: PhoneActionRequest,
        phoneActionsEnabled: Boolean,
        airGappedMode: Boolean
    ): PhoneActionExecutionResult {
        if (airGappedMode) {
            connectorsManager.logAudit(
                service = "Acciones Teléfono",
                operation = AuditOperation.SECURITY,
                decision = AuditDecision.BLOCKED,
                reason = "Bloqueado por Constitución Aegis (Air-Gap activo)",
                detail = request.rawCommand.take(80)
            )
            return PhoneActionExecutionResult(
                allowed = false,
                executed = false,
                message = "Acción bloqueada por **Constitución Aegis** y modo **Air-Gap**: desactívalo en **Seguridad** para permitir acciones del teléfono.",
                badge = "Bloqueado · Air-Gap"
            )
        }

        if (!phoneActionsEnabled) {
            connectorsManager.logAudit(
                service = "Acciones Teléfono",
                operation = AuditOperation.SECURITY,
                decision = AuditDecision.BLOCKED,
                reason = "Permiso «Permitir acciones del teléfono» en OFF",
                detail = request.rawCommand.take(80)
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
        }
    }

    private suspend fun prepareConfirmedCommunication(request: PhoneActionRequest): PhoneActionExecutionResult {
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
            detail = "${request.kind.displayName}: ${request.target}"
        )
        return PhoneActionExecutionResult(
            allowed = true,
            executed = false,
            message = "Preparé la acción **${request.kind.displayName}**. Por seguridad y Constitución Aegis, **confirma antes** de abrir la app del sistema:",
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
                    val digitsOnly = action.recipient.filter { it.isDigit() || it == '+' || it == '#' || it == '*' }
                    val uri = if (digitsOnly.isNotBlank()) Uri.parse("tel:$digitsOnly") else Uri.parse("tel:")
                    Intent(Intent.ACTION_DIAL, uri)
                }
                PhoneActionKind.PREPARE_SMS -> {
                    val digitsOnly = action.recipient.filter { it.isDigit() || it == '+' }
                    val uri = if (digitsOnly.isNotBlank()) Uri.parse("smsto:$digitsOnly") else Uri.parse("smsto:")
                    Intent(Intent.ACTION_SENDTO, uri).apply {
                        if (action.body.isNotBlank()) putExtra("sms_body", action.body)
                    }
                }
                PhoneActionKind.PREPARE_EMAIL -> {
                    val email = action.recipient.trim()
                    val uri = Uri.parse("mailto:$email")
                    Intent(Intent.ACTION_SENDTO, uri).apply {
                        if (action.subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, action.subject)
                        if (action.body.isNotBlank()) putExtra(Intent.EXTRA_TEXT, action.body)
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
                PhoneActionKind.ADJUST_VOLUME -> "Acción abierta."
            }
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
        val normTarget = CompressionUtil.normalizeText(appName)

        // 1) Check common curated package aliases (covered by <queries> in AndroidManifest.xml)
        val knownPkg = KNOWN_PACKAGES.entries.firstOrNull { (alias, _) ->
            normTarget.contains(alias) || alias.contains(normTarget)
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
                label == normTarget || label.contains(normTarget) || normTarget.contains(label)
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
                detail = resolvedLabel
            )
            PhoneActionExecutionResult(true, true, "Abriendo **$resolvedLabel**.", "Sistema · App")
        } catch (e: Exception) {
            failAndLog("Abrir App", "No pude abrir **$resolvedLabel**: ${e.localizedMessage ?: "error"}.")
        }
    }

    private suspend fun executeSetAlarm(request: PhoneActionRequest): PhoneActionExecutionResult {
        val hour = (request.hour ?: return failAndLog("Alarma", "No entendí la hora de la alarma.")).coerceIn(0, 23)
        val minute = (request.minute ?: 0).coerceIn(0, 59)
        val label = request.body.ifBlank { "Alarma Aegis Core" }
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
        val secs = (request.durationSeconds ?: return failAndLog("Temporizador", "No entendí la duración del temporizador.")).coerceAtLeast(1)
        val label = request.body.ifBlank { "Temporizador Aegis Core" }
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
            norm.contains("wifi") || norm.contains("wi-fi") || norm.contains("red") ->
                Settings.ACTION_WIFI_SETTINGS to "Ajustes de Wi-Fi"
            norm.contains("bluetooth") || norm.contains("bt") ->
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
                else -> {
                    am.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                    "Volumen multimedia **aumentado**."
                }
            }
            connectorsManager.logAudit(
                service = "Volumen",
                operation = AuditOperation.WRITE,
                decision = AuditDecision.ALLOWED,
                reason = "Volumen ajustado por orden explícita",
                detail = direction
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
                detail = successMsg.replace("**", "")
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
            detail = msg.replace("**", "").take(90)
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

        /**
         * Pure-Kotlin intent detector for explicit phone actions (unit-testable without Robolectric).
         */
        fun detectCommand(rawInput: String, norm: String): PhoneActionRequest? {
            val trimmed = rawInput.trim()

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
                val ampm = m.groupValues[3].lowercase()
                if (ampm == "pm" && hour in 1..11) hour += 12
                if (ampm == "am" && hour == 12) hour = 0
                val label = m.groupValues[4].trim()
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

            // Safe confirmed communication: Dial (ACTION_DIAL), SMS (ACTION_SENDTO smsto:), Email (ACTION_SENDTO mailto:)
            smsRegex.find(trimmed)?.let { rm ->
                val recipient = rm.groupValues[1].trim()
                val body = rm.groupValues[2].trim()
                if (recipient.isNotBlank()) {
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
                    return PhoneActionRequest(
                        kind = PhoneActionKind.PREPARE_DIAL,
                        target = target,
                        rawCommand = trimmed
                    )
                }
            }

            return null
        }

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
