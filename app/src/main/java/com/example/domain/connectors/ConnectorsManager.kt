package com.example.domain.connectors

import com.example.data.local.AuditLogDao
import com.example.data.local.AuditLogEntity
import com.example.data.local.ConnectorConfigEntity
import com.example.data.local.ConnectorDao
import com.example.data.local.WhatsAppMessageDao
import com.example.data.model.AuditDecision
import com.example.data.model.AuditOperation
import com.example.data.model.ConnectorType
import com.example.data.model.PermissionMode
import com.example.domain.security.CryptoAuditChain
import com.example.domain.security.CryptoChainVerification
import com.example.domain.security.SafetyEngine
import com.example.service.WhatsAppNotificationListener
import kotlinx.coroutines.CancellationException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ConnectorExecutionResult(
    val allowed: Boolean,
    val message: String,
    val itemsRead: List<String> = emptyList(),
    val auditReason: String,
    val isRealData: Boolean = false
)

/**
 * Adapter contract for external connectors.
 *
 * There is NO real Gmail/Drive integration yet (no OAuth2 client) and WhatsApp
 * only has real data through the on-device notification listener. Until a real
 * account is linked, adapters MUST return empty results and an explicit
 * "sin conexión real" message: never invent emails, files or chats.
 */
interface ConnectorAdapter {
    val type: ConnectorType
    suspend fun readSandboxPreview(query: String): List<String>
    suspend fun writeSandboxMessage(target: String, sanitizedPayload: String): String
}

private class WhatsAppSandboxAdapter : ConnectorAdapter {
    override val type: ConnectorType = ConnectorType.WHATSAPP

    // No listener access = no real chats. Return empty, never invented chats.
    override suspend fun readSandboxPreview(query: String): List<String> = emptyList()

    override suspend fun writeSandboxMessage(target: String, sanitizedPayload: String): String =
        "Sin conexión real con WhatsApp: no se envió nada a '$target'. " +
            "Aegis no puede enviar mensajes de WhatsApp; como mucho lee notificaciones locales si activas «Acceso a notificaciones»."
}

private class GmailSandboxAdapter : ConnectorAdapter {
    override val type: ConnectorType = ConnectorType.GMAIL

    // No OAuth2 account linked = no real mail. Return empty, never invented emails.
    override suspend fun readSandboxPreview(query: String): List<String> = emptyList()

    override suspend fun writeSandboxMessage(target: String, sanitizedPayload: String): String =
        "Sin conexión real con Gmail: no se envió ni se guardó ningún borrador para '$target' " +
            "porque no hay una cuenta de Google vinculada (OAuth2 no implementado)."
}

private class DriveSandboxAdapter : ConnectorAdapter {
    override val type: ConnectorType = ConnectorType.DRIVE

    // No OAuth2 account linked = no real files. Return empty, never invented files.
    override suspend fun readSandboxPreview(query: String): List<String> = emptyList()

    override suspend fun writeSandboxMessage(target: String, sanitizedPayload: String): String =
        "Sin conexión real con Google Drive: no se subió ni se modificó '$target' " +
            "porque no hay una cuenta de Google vinculada (OAuth2 no implementado)."
}

class ConnectorsManager(
    private val connectorDao: ConnectorDao,
    private val auditLogDao: AuditLogDao,
    private val safetyEngine: SafetyEngine,
    private val whatsAppMessageDao: WhatsAppMessageDao? = null,
    private val isWhatsAppListenerEnabled: () -> Boolean = { false },
    private val cryptoAuditChain: CryptoAuditChain? = null
) {
    private val adapters: Map<ConnectorType, ConnectorAdapter> = mapOf(
        ConnectorType.WHATSAPP to WhatsAppSandboxAdapter(),
        ConnectorType.GMAIL to GmailSandboxAdapter(),
        ConnectorType.DRIVE to DriveSandboxAdapter()
    )

    suspend fun ensureSeeded() {
        if (connectorDao.count() > 0) return
        // Honest initial state: nothing is connected until the user links it.
        // No invented sync times, counters or audit history.
        connectorDao.insertAll(
            listOf(ConnectorType.WHATSAPP, ConnectorType.GMAIL, ConnectorType.DRIVE).map { type ->
                ConnectorConfigEntity(
                    connectorKey = type.name,
                    isConnected = false,
                    permissionMode = PermissionMode.NONE.name,
                    lastSyncMs = 0L,
                    readCount = 0,
                    writeCount = 0,
                    blockedCount = 0
                )
            }
        )
    }

    suspend fun getConfig(type: ConnectorType): ConnectorConfigEntity {
        ensureSeeded()
        return connectorDao.getByKey(type.name) ?: ConnectorConfigEntity(
            connectorKey = type.name,
            isConnected = false,
            permissionMode = PermissionMode.NONE.name,
            lastSyncMs = 0L,
            readCount = 0,
            writeCount = 0,
            blockedCount = 0
        )
    }

    suspend fun setConnected(type: ConnectorType, connected: Boolean) {
        val current = getConfig(type)
        connectorDao.upsert(
            current.copy(
                isConnected = connected,
                lastSyncMs = System.currentTimeMillis()
            )
        )
        logAudit(
            service = type.displayName,
            operation = AuditOperation.SECURITY,
            decision = if (connected) AuditDecision.ALLOWED else AuditDecision.BLOCKED,
            reason = if (connected) "Conector habilitado por el usuario" else "Conector desconectado manualmente",
            detail = if (connected) {
                "Marcado como conectado por el usuario (${current.permissionMode}); " +
                    "sin cuenta real vinculada todavía (Gmail/Drive sin OAuth2; WhatsApp requiere acceso a notificaciones)."
            } else {
                "Desconectado por el usuario (${current.permissionMode})."
            }
        )
    }

    suspend fun setPermissionMode(type: ConnectorType, mode: PermissionMode) {
        val current = getConfig(type)
        connectorDao.upsert(
            current.copy(
                permissionMode = mode.name,
                lastSyncMs = System.currentTimeMillis()
            )
        )
        logAudit(
            service = type.displayName,
            operation = AuditOperation.SECURITY,
            decision = AuditDecision.ALLOWED,
            reason = "Permiso cambiado a ${mode.displayName}",
            detail = "Política aplicada inmediatamente en el motor de ejecución."
        )
    }

    suspend fun executeRead(type: ConnectorType, query: String): ConnectorExecutionResult {
        val config = getConfig(type)
        val mode = PermissionMode.fromString(config.permissionMode)

        if (!config.isConnected) {
            return blockWithAudit(
                config = config,
                type = type,
                operation = AuditOperation.READ,
                reason = "Conector desconectado",
                detail = "Consulta de lectura rechazada (conector desconectado)."
            )
        }
        if (!mode.allowsRead()) {
            return blockWithAudit(
                config = config,
                type = type,
                operation = AuditOperation.READ,
                reason = "Permiso insuficiente (${mode.displayName})",
                detail = "El modo actual no autoriza operaciones de lectura."
            )
        }

        val dao = whatsAppMessageDao
        if (type == ConnectorType.WHATSAPP && dao != null && isWhatsAppListenerEnabled()) {
            val todayStart = WhatsAppNotificationListener.startOfTodayMs()
            val realMessages = dao.getSinceOnce(todayStart, limit = 25)
            val formatter = SimpleDateFormat("HH:mm", Locale("es", "ES"))
            val items = realMessages.map { msg ->
                val time = formatter.format(Date(msg.timestampMs))
                val label = if (msg.chatTitle.equals(msg.sender, ignoreCase = true) || msg.chatTitle.isBlank()) {
                    msg.sender
                } else {
                    "${msg.chatTitle} (${msg.sender})"
                }
                "[$time] ${label.take(80)}: «${msg.body.take(300)}»"
            }
            connectorDao.upsert(
                config.copy(
                    readCount = config.readCount + 1,
                    lastSyncMs = System.currentTimeMillis()
                )
            )
            logAudit(
                service = type.displayName,
                operation = AuditOperation.READ,
                decision = AuditDecision.ALLOWED,
                reason = "Lectura real local (${mode.displayName})",
                detail = "${items.size} notificación(es) de WhatsApp leídas hoy desde Room local."
            )
            val summaryMsg = if (items.isEmpty()) {
                "Acceso a notificaciones de WhatsApp activo, pero no hay mensajes capturados hoy en el teléfono."
            } else {
                "Últimos ${items.size} mensaje(s) de WhatsApp capturados hoy en el teléfono (sin filtrar por tu consulta)."
            }
            return ConnectorExecutionResult(
                allowed = true,
                message = summaryMsg,
                itemsRead = items,
                auditReason = "Permitido · Real local (${mode.displayName})",
                isRealData = true
            )
        }

        // No real backend for this connector (Gmail/Drive have no OAuth2 account
        // linked; WhatsApp without notification-listener access has no chats).
        // Return empty + explicit "sin conexión real" instead of invented data.
        val items = adapters.getValue(type).readSandboxPreview(query)
        val noRealConnectionMsg = when (type) {
            ConnectorType.WHATSAPP ->
                "Sin conexión real con WhatsApp: no hay acceso a notificaciones activo, " +
                    "así que no tengo chats que leer y no voy a inventarlos. " +
                    "Activa «Acceso a notificaciones» en Conectores si quieres lectura real local."
            ConnectorType.GMAIL ->
                "Sin conexión real con Gmail: no hay una cuenta de Google vinculada " +
                    "(OAuth2 no implementado), así que no tengo correos que leer y no voy a inventarlos."
            ConnectorType.DRIVE ->
                "Sin conexión real con Google Drive: no hay una cuenta de Google vinculada " +
                    "(OAuth2 no implementado), así que no tengo archivos que leer y no voy a inventarlos."
        }
        connectorDao.upsert(
            config.copy(
                blockedCount = config.blockedCount + 1,
                lastSyncMs = System.currentTimeMillis()
            )
        )
        logAudit(
            service = type.displayName,
            operation = AuditOperation.READ,
            decision = AuditDecision.BLOCKED,
            reason = "Sin conexión real",
            detail = "Lectura sin datos: no hay cuenta vinculada ni listener activo; no se devolvió ningún registro inventado."
        )
        return ConnectorExecutionResult(
            allowed = false,
            message = noRealConnectionMsg,
            itemsRead = items,
            // AgentOrchestrator surfaces auditReason to the user on blocked
            // reads, so it carries the full explanation, not just a label.
            auditReason = noRealConnectionMsg,
            isRealData = false
        )
    }

    /**
     * Strict code-level enforcement:
     * Even if called directly after a prompt or UI event, WRITE is impossible
     * when disconnected, in NONE, or in READ_ONLY mode, OR when HITL approval is false.
     */
    suspend fun executeWrite(
        type: ConnectorType,
        target: String,
        payload: String,
        userApprovedHitl: Boolean
    ): ConnectorExecutionResult {
        val config = getConfig(type)
        val mode = PermissionMode.fromString(config.permissionMode)

        if (!config.isConnected) {
            return blockWithAudit(
                config = config,
                type = type,
                operation = AuditOperation.WRITE,
                reason = "Conector desconectado",
                detail = "Escritura bloqueada (conector desconectado)."
            )
        }

        if (!mode.allowsWrite()) {
            return blockWithAudit(
                config = config,
                type = type,
                operation = AuditOperation.WRITE,
                reason = "BLOQUEO DE CÓDIGO: modo ${mode.displayName}",
                detail = "No se permite escribir ni enviar en ${type.displayName} sin permiso Escritura o Ambas."
            )
        }

        if (safetyEngine.requiresHumanApproval(isWriteAction = true) && !userApprovedHitl) {
            logAudit(
                service = type.displayName,
                operation = AuditOperation.WRITE,
                decision = AuditDecision.PENDING_HITL,
                reason = "Confirmación del usuario obligatoria",
                detail = "Acción retenida antes de ejecutarse (destino omitido en auditoría)."
            )
            return ConnectorExecutionResult(
                allowed = false,
                message = "Acción bloqueada hasta tu confirmación explícita.",
                auditReason = "Esperando tu confirmación"
            )
        }

        val safety = safetyEngine.evaluateInput(payload, strictShield = true, redactPii = true)
        if (!safety.isAllowed) {
            return blockWithAudit(
                config = config,
                type = type,
                operation = AuditOperation.WRITE,
                reason = "Guardrail bloqueó el contenido",
                detail = safety.reason
            )
        }

        // Even with HITL approval there is no real backend to write to
        // (no OAuth2 account; WhatsApp sending is not possible). Say so plainly
        // instead of reporting a simulated send as if it had happened.
        val resultMsg = adapters.getValue(type).writeSandboxMessage(target, safety.sanitizedText)
        connectorDao.upsert(
            config.copy(
                blockedCount = config.blockedCount + 1,
                lastSyncMs = System.currentTimeMillis()
            )
        )
        logAudit(
            service = type.displayName,
            operation = AuditOperation.WRITE,
            decision = AuditDecision.BLOCKED,
            reason = "Sin conexión real: escritura no ejecutada",
            detail = "Aprobado por el usuario pero sin cuenta real vinculada; no se envió ni se guardó nada."
        )
        return ConnectorExecutionResult(
            allowed = false,
            message = resultMsg,
            auditReason = "Sin conexión real (${mode.displayName})",
            isRealData = false
        )
    }

    suspend fun canWriteNow(type: ConnectorType): Pair<Boolean, String> {
        val config = getConfig(type)
        val mode = PermissionMode.fromString(config.permissionMode)
        if (!config.isConnected) return false to "El conector ${type.displayName} está desconectado."
        if (!mode.allowsWrite()) {
            return false to "Bloqueado: ${type.displayName} está en modo '${mode.displayName}'."
        }
        return true to "Autorizado para solicitar tu confirmación."
    }

    suspend fun verifyCryptoChain(): CryptoChainVerification? {
        return cryptoAuditChain?.verifyAll()
    }

    /**
     * Nunca lanza: la auditoría es un efecto secundario y un fallo suyo
     * (Room, enmascarado, cadena cripto) no debe tumbar la acción principal
     * ni la respuesta al usuario. Solo se relanza la cancelación de la
     * corrutina, que no es un error y debe propagarse siempre.
     */
    suspend fun logAudit(
        service: String,
        operation: AuditOperation,
        decision: AuditDecision,
        reason: String,
        detail: String
    ) {
        try {
            val now = System.currentTimeMillis()
            // La auditoría es persistente y visible: nunca debe guardar secretos
            // ni PII que un llamador haya metido en reason/detail.
            val safeReason = safetyEngine.maskSensitiveData(reason).first.take(160)
            val safeDetail = safetyEngine.maskSensitiveData(detail).first.take(280)
            val safeService = safetyEngine.maskSensitiveData(service).first.take(80)
            auditLogDao.insert(
                AuditLogEntity(
                    timestampMs = now,
                    service = safeService,
                    operation = operation.name,
                    decision = decision.name,
                    reason = safeReason,
                    detail = safeDetail
                )
            )
            // La cadena cripto es un espejo: si falla, el log principal ya quedó
            // (y el catch envolvente se traga el fallo igual que el de insert).
            cryptoAuditChain?.append(
                timestampMs = now,
                service = safeService,
                operation = operation.name,
                decision = decision.name,
                reason = safeReason,
                detail = safeDetail
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Sin auditoría en esta ocasión; la acción principal sigue su curso.
        }
    }

    private suspend fun blockWithAudit(
        config: ConnectorConfigEntity,
        type: ConnectorType,
        operation: AuditOperation,
        reason: String,
        detail: String
    ): ConnectorExecutionResult {
        connectorDao.upsert(
            config.copy(
                blockedCount = config.blockedCount + 1,
                lastSyncMs = System.currentTimeMillis()
            )
        )
        logAudit(
            service = type.displayName,
            operation = operation,
            decision = AuditDecision.BLOCKED,
            reason = reason,
            detail = detail
        )
        return ConnectorExecutionResult(
            allowed = false,
            message = "Acción bloqueada en ${type.displayName}: $reason.",
            auditReason = reason
        )
    }
}
