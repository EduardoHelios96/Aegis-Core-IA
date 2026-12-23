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
 * Production-ready adapter contract.
 * Replace sandbox implementations with OAuth2/Webhook REST clients once credentials are linked.
 */
interface ConnectorAdapter {
    val type: ConnectorType
    suspend fun readSandboxPreview(query: String): List<String>
    suspend fun writeSandboxMessage(target: String, sanitizedPayload: String): String
}

private class WhatsAppSandboxAdapter : ConnectorAdapter {
    override val type: ConnectorType = ConnectorType.WHATSAPP
    override suspend fun readSandboxPreview(query: String): List<String> = listOf(
        "Simulador WhatsApp · Chat 'Equipo Campo': «Confirmado el dossier técnico offline para la salida del viernes.»",
        "Simulador WhatsApp · Chat 'Familia': «Recordatorio: llevar batería externa cargada.»"
    )

    override suspend fun writeSandboxMessage(target: String, sanitizedPayload: String): String =
        "Simulador seguro: mensaje preparado y registrado para '$target' (${sanitizedPayload.take(70)})."
}

private class GmailSandboxAdapter : ConnectorAdapter {
    override val type: ConnectorType = ConnectorType.GMAIL
    override suspend fun readSandboxPreview(query: String): List<String> = listOf(
        "Simulador Gmail · Asunto: 'Resumen de Arquitectura Edge AI' — Adjunto de referencia técnica (sin datos sensibles).",
        "Simulador Gmail · Asunto: 'Checklist de Seguridad Mobile' — Revisar permisos OAuth2 y política de cifrado."
    )

    override suspend fun writeSandboxMessage(target: String, sanitizedPayload: String): String =
        "Simulador seguro: borrador/envío validado para '$target' (${sanitizedPayload.take(70)})."
}

private class DriveSandboxAdapter : ConnectorAdapter {
    override val type: ConnectorType = ConnectorType.DRIVE
    override suspend fun readSandboxPreview(query: String): List<String> = listOf(
        "Simulador Drive · '/Notas/Plan_Offline_2026.md' — Estrategia de empaquetado RAG local comprimido.",
        "Simulador Drive · '/Legal/Guia_RGPD_Basica.pdf' — Principios de minimización de datos."
    )

    override suspend fun writeSandboxMessage(target: String, sanitizedPayload: String): String =
        "Simulador seguro: archivo actualizado en Drive '$target' (${sanitizedPayload.take(70)})."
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
        val now = System.currentTimeMillis()
        connectorDao.insertAll(
            listOf(
                ConnectorConfigEntity(
                    connectorKey = ConnectorType.WHATSAPP.name,
                    isConnected = true,
                    permissionMode = PermissionMode.READ_ONLY.name,
                    lastSyncMs = now - 420_000L,
                    readCount = 2,
                    writeCount = 0,
                    blockedCount = 1
                ),
                ConnectorConfigEntity(
                    connectorKey = ConnectorType.GMAIL.name,
                    isConnected = true,
                    permissionMode = PermissionMode.READ_WRITE.name,
                    lastSyncMs = now - 180_000L,
                    readCount = 4,
                    writeCount = 1,
                    blockedCount = 0
                ),
                ConnectorConfigEntity(
                    connectorKey = ConnectorType.DRIVE.name,
                    isConnected = true,
                    permissionMode = PermissionMode.READ_ONLY.name,
                    lastSyncMs = now - 900_000L,
                    readCount = 3,
                    writeCount = 0,
                    blockedCount = 0
                )
            )
        )
        auditLogDao.insert(
            AuditLogEntity(
                timestampMs = now - 360_000L,
                service = ConnectorType.WHATSAPP.displayName,
                operation = AuditOperation.WRITE.name,
                decision = AuditDecision.BLOCKED.name,
                reason = "Permiso insuficiente (Solo Lectura)",
                detail = "Intento de envío automático bloqueado en capa de código."
            )
        )
        auditLogDao.insert(
            AuditLogEntity(
                timestampMs = now - 180_000L,
                service = ConnectorType.GMAIL.displayName,
                operation = AuditOperation.READ.name,
                decision = AuditDecision.ALLOWED.name,
                reason = "Permiso Lectura y Escritura activo",
                detail = "Sincronización de metadatos en simulador local OAuth2."
            )
        )
    }

    suspend fun getConfig(type: ConnectorType): ConnectorConfigEntity {
        ensureSeeded()
        return connectorDao.getByKey(type.name) ?: ConnectorConfigEntity(
            connectorKey = type.name,
            isConnected = false,
            permissionMode = PermissionMode.NONE.name,
            lastSyncMs = System.currentTimeMillis(),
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
            detail = "Estado OAuth2 local actualizado (${current.permissionMode})."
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
                detail = "Consulta de lectura rechazada: '${query.take(60)}'."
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
                "[$time] $label: «${msg.body}»"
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
                "Acceso real a notificaciones de WhatsApp ACTIVO, pero no hay mensajes nuevos capturados hoy en Room."
            } else {
                "Lectura real de WhatsApp completada (${items.size} mensaje(s) de hoy en almacenamiento local)."
            }
            return ConnectorExecutionResult(
                allowed = true,
                message = summaryMsg,
                itemsRead = items,
                auditReason = "Permitido · Real local (${mode.displayName})",
                isRealData = true
            )
        }

        val items = adapters.getValue(type).readSandboxPreview(query)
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
            reason = "Lectura autorizada (${mode.displayName})",
            detail = "${items.size} registro(s) leídos en sandbox local."
        )
        val sandboxNote = if (type == ConnectorType.WHATSAPP && dao != null && !isWhatsAppListenerEnabled()) {
            "Lectura en simulador local (activa «Acceso a notificaciones» en Conectores para leer WhatsApp real)."
        } else {
            "Lectura completada en ${type.displayName} (simulador local seguro)."
        }
        return ConnectorExecutionResult(
            allowed = true,
            message = sandboxNote,
            itemsRead = items,
            auditReason = "Permitido (${mode.displayName})",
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
                detail = "Escritura hacia '$target' bloqueada."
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
                reason = "Aprobación Human-in-the-Loop obligatoria",
                detail = "Acción retenida antes de ejecutarse hacia '$target'."
            )
            return ConnectorExecutionResult(
                allowed = false,
                message = "Acción bloqueada hasta confirmación explícita del usuario (HITL).",
                auditReason = "Esperando aprobación HITL"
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

        val resultMsg = adapters.getValue(type).writeSandboxMessage(target, safety.sanitizedText)
        connectorDao.upsert(
            config.copy(
                writeCount = config.writeCount + 1,
                lastSyncMs = System.currentTimeMillis()
            )
        )
        logAudit(
            service = type.displayName,
            operation = AuditOperation.WRITE,
            decision = if (safety.piiCount > 0) AuditDecision.SANITIZED else AuditDecision.ALLOWED,
            reason = if (safety.piiCount > 0) {
                "Escritura aprobada (HITL) · ${safety.piiCount} PII ocultados"
            } else {
                "Escritura aprobada por usuario (HITL)"
            },
            detail = "Destino: '$target' · ${safety.sanitizedText.take(80)}"
        )
        return ConnectorExecutionResult(
            allowed = true,
            message = resultMsg,
            auditReason = "Aprobado por HITL (${mode.displayName})"
        )
    }

    suspend fun canWriteNow(type: ConnectorType): Pair<Boolean, String> {
        val config = getConfig(type)
        val mode = PermissionMode.fromString(config.permissionMode)
        if (!config.isConnected) return false to "El conector ${type.displayName} está desconectado."
        if (!mode.allowsWrite()) {
            return false to "Bloqueado: ${type.displayName} está en modo '${mode.displayName}'."
        }
        return true to "Autorizado para solicitar confirmación HITL."
    }

    suspend fun verifyCryptoChain(): CryptoChainVerification? {
        return cryptoAuditChain?.verifyAll()
    }

    suspend fun logAudit(
        service: String,
        operation: AuditOperation,
        decision: AuditDecision,
        reason: String,
        detail: String
    ) {
        val now = System.currentTimeMillis()
        auditLogDao.insert(
            AuditLogEntity(
                timestampMs = now,
                service = service,
                operation = operation.name,
                decision = decision.name,
                reason = reason,
                detail = detail
            )
        )
        runCatching {
            cryptoAuditChain?.append(
                timestampMs = now,
                service = service,
                operation = operation.name,
                decision = decision.name,
                reason = reason,
                detail = detail
            )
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
