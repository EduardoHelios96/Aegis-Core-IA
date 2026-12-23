package com.example.domain.device

import com.example.data.model.AuditDecision
import com.example.data.model.AuditOperation
import com.example.domain.connectors.ConnectorsManager
import kotlinx.coroutines.CancellationException

enum class DeviceActionKind(val displayName: String) {
    OPEN_APP("Abrir aplicación"),
    TAP_BUTTON("Tocar botón"),
    SWIPE_SCROLL("Deslizar pantalla"),
    NAVIGATE_BACK("Volver atrás"),
    ADJUST_VOLUME("Ajustar volumen"),
    ADJUST_BRIGHTNESS("Ajustar brillo"),
    OPEN_LIVE_MODE("Activar Modo Live")
}

data class DeviceActionRequest(
    val kind: DeviceActionKind,
    val target: String,
    val rawCommand: String,
    val phoneAction: PhoneActionRequest? = null
)

data class DeviceActionResult(
    val allowed: Boolean,
    val message: String,
    val simulatedNotice: String
)

/**
 * Permission-gated device control bridge.
 * In preview/sandbox mode (without AccessibilityService bound by the user in Android Settings),
 * actions run inside a safe transparent simulator after validating strict user permission toggles.
 */
class DeviceControlBridge(
    private val connectorsManager: ConnectorsManager
) {
    /**
     * Nunca lanza (salvo cancelación): cualquier fallo interno se convierte
     * en un resultado de error amable en español, sin filtrar el mensaje
     * de la excepción al usuario.
     */
    suspend fun execute(
        request: DeviceActionRequest,
        accessibilityPermissionEnabled: Boolean
    ): DeviceActionResult {
        return try {
            executeInternal(request, accessibilityPermissionEnabled)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            DeviceActionResult(
                allowed = false,
                message = "Uy, algo falló por dentro al ejecutar esa acción del dispositivo " +
                    "y no pude completarla. Inténtalo de nuevo en un momento.",
                simulatedNotice = "Error interno"
            )
        }
    }

    private suspend fun executeInternal(
        request: DeviceActionRequest,
        accessibilityPermissionEnabled: Boolean
    ): DeviceActionResult {
        // Opening the in-app Live Mode overlay never requires Android Accessibility permission
        if (request.kind == DeviceActionKind.OPEN_LIVE_MODE) {
            connectorsManager.logAudit(
                service = "Control Dispositivo",
                operation = AuditOperation.WRITE,
                decision = AuditDecision.ALLOWED,
                reason = "Modo Live abierto por orden explícita",
                detail = request.kind.displayName
            )
            return DeviceActionResult(
                allowed = true,
                message = "Abriendo **Modo Live**.",
                simulatedNotice = "Nativo en app"
            )
        }

        if (!accessibilityPermissionEnabled) {
            connectorsManager.logAudit(
                service = "Control Dispositivo",
                operation = AuditOperation.SECURITY,
                decision = AuditDecision.BLOCKED,
                reason = "Permiso Accesibilidad desactivado",
                detail = request.kind.displayName
            )
            return DeviceActionResult(
                allowed = false,
                message = "Acción bloqueada: el permiso **Control de Apps y Botones (Accesibilidad)** está desactivado en **Seguridad**.",
                simulatedNotice = "Bloqueado por permiso"
            )
        }

        val actionDescription = when (request.kind) {
            DeviceActionKind.OPEN_APP -> "Abrir aplicación «${request.target}»"
            DeviceActionKind.TAP_BUTTON -> "Tocar botón «${request.target}»"
            DeviceActionKind.SWIPE_SCROLL -> "Deslizar pantalla (${request.target})"
            DeviceActionKind.NAVIGATE_BACK -> "Ejecutar acción sistema «Volver atrás»"
            DeviceActionKind.ADJUST_VOLUME -> "Ajustar volumen (${request.target})"
            DeviceActionKind.ADJUST_BRIGHTNESS -> "Ajustar brillo (${request.target})"
            DeviceActionKind.OPEN_LIVE_MODE -> "Abrir Modo Live"
        }

        // No hay servicio de accesibilidad real: no fingir ejecución.
        connectorsManager.logAudit(
            service = "Control Dispositivo",
            operation = AuditOperation.WRITE,
            decision = AuditDecision.BLOCKED,
            reason = "Sin control real de otras apps",
            detail = request.kind.displayName
        )

        return DeviceActionResult(
            allowed = false,
            message = "No lo ejecuté: Aegis no tiene control real sobre otras apps " +
                "(sin servicio de accesibilidad), así que no puedo hacer «$actionDescription» por ti. " +
                "El interruptor de Seguridad por sí solo no concede ese control.",
            simulatedNotice = "No ejecutado · sin control real"
        )
    }

    suspend fun verifyCameraAccess(cameraPermissionEnabled: Boolean): Pair<Boolean, String> {
        return if (!cameraPermissionEnabled) {
            connectorsManager.logAudit(
                service = "Cámara",
                operation = AuditOperation.READ,
                decision = AuditDecision.BLOCKED,
                reason = "Permiso de Cámara desactivado en Seguridad",
                detail = "Acceso bloqueado antes de abrir el hardware."
            )
            false to "El permiso **Acceso a Cámara** está desactivado en **Seguridad**."
        } else {
            connectorsManager.logAudit(
                service = "Cámara",
                operation = AuditOperation.READ,
                decision = AuditDecision.ALLOWED,
                reason = "Cámara autorizada por el usuario",
                detail = "Captura/vista previa solicitada explícitamente."
            )
            true to "Cámara autorizada."
        }
    }

    suspend fun verifyScreenReadAccess(screenReadEnabled: Boolean): Pair<Boolean, String> {
        return if (!screenReadEnabled) {
            connectorsManager.logAudit(
                service = "Pantalla",
                operation = AuditOperation.READ,
                decision = AuditDecision.BLOCKED,
                reason = "Permiso Lectura de Pantalla desactivado",
                detail = "Captura MediaProjection rechazada."
            )
            false to "El permiso **Lectura de Pantalla** está desactivado en **Seguridad**."
        } else {
            connectorsManager.logAudit(
                service = "Pantalla",
                operation = AuditOperation.READ,
                decision = AuditDecision.BLOCKED,
                reason = "Sin lectura real de pantalla",
                detail = "Interruptor activado, pero no hay captura de pantalla implementada."
            )
            false to "Aegis no lee tu pantalla: el interruptor está activado, pero esa función no está implementada y no se captura nada."
        }
    }
}

/**
 * Reference blueprint for enabling true system-wide Android Accessibility,
 * MediaProjection Screen Share, and ForegroundService Wake Word when exporting the APK.
 */
object NativeAndroidIntegrationSpec {
    val summaryPoints = listOf(
        "AccessibilityService (`AegisAccessibilityService`): recibe eventos de ventana y ejecuta `performGlobalAction(GLOBAL_ACTION_BACK)` o `node.performAction(ACTION_CLICK)` tras validar el permiso local.",
        "ForegroundService (`type=\"microphone\"`): notificación persistente para escucha continua del wake word 'Oye Aegis' en segundo plano.",
        "MediaProjectionManager: solicita consentimiento explícito del sistema por sesión para leer la pantalla."
    )
}
