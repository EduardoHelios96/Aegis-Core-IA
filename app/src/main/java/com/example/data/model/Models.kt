package com.example.data.model

/** Normaliza para comparar nombres de categoría: minúsculas y sin acentos. */
internal fun normalizeCategoryName(raw: String): String =
    java.text.Normalizer.normalize(raw.trim().lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")

enum class AppTab(val label: String, val route: String) {
    AGENT("Agente", "agent"),
    KNOWLEDGE("Cerebro", "knowledge"),
    CONNECTORS("Conectores", "connectors"),
    SECURITY("Seguridad", "security")
}

enum class KnowledgeCategory(val displayName: String) {
    CIENCIA("Ciencia"),
    HISTORIA("Historia"),
    DERECHO("Derecho"),
    TECNOLOGIA("Tecnología"),
    SALUD("Salud básica"),
    IDIOMAS("Idiomas");

    companion object {
        fun fromString(raw: String): KnowledgeCategory {
            // «Tecnología», «TECNOLOGÍA» o «Salud» deben caer en su
            // categoría, no en el fallback TECNOLOGIA.
            val norm = normalizeCategoryName(raw)
            return entries.firstOrNull {
                normalizeCategoryName(it.name) == norm ||
                    normalizeCategoryName(it.displayName) == norm ||
                    normalizeCategoryName(it.displayName).substringBefore(' ') == norm
            } ?: TECNOLOGIA
        }
    }
}

enum class ConnectorType(
    val displayName: String,
    val protocolHint: String,
    val scopeHint: String
) {
    WHATSAPP(
        displayName = "WhatsApp",
        protocolHint = "Cloud API / Webhook OAuth2",
        scopeHint = "whatsapp_business_messaging"
    ),
    GMAIL(
        displayName = "Gmail",
        protocolHint = "Google Workspace OAuth2",
        scopeHint = "gmail.readonly / gmail.send"
    ),
    DRIVE(
        displayName = "Google Drive",
        protocolHint = "Google Drive API v3 OAuth2",
        scopeHint = "drive.file / drive.readonly"
    );

    companion object {
        fun fromString(raw: String): ConnectorType {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: GMAIL
        }
    }
}

enum class PermissionMode(val displayName: String, val shortLabel: String) {
    NONE("Ninguno", "Ninguno"),
    READ_ONLY("Solo Lectura", "Lectura"),
    WRITE_ONLY("Solo Escritura", "Escritura"),
    READ_WRITE("Lectura y Escritura", "Ambas");

    fun allowsRead(): Boolean = this == READ_ONLY || this == READ_WRITE
    fun allowsWrite(): Boolean = this == WRITE_ONLY || this == READ_WRITE

    companion object {
        fun fromString(raw: String): PermissionMode {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NONE
        }
    }
}

enum class AuditDecision(val displayName: String) {
    ALLOWED("PERMITIDO"),
    BLOCKED("BLOQUEADO"),
    PENDING_HITL("ESPERANDO TU APROBACIÓN"),
    SANITIZED("SANITIZADO")
}

enum class AuditOperation(val displayName: String) {
    READ("Lectura"),
    WRITE("Escritura"),
    SECURITY("Guardrail"),
    KNOWLEDGE("Índice")
}

enum class PlanStepStatus {
    COMPLETED,
    RUNNING,
    PENDING,
    BLOCKED,
    AWAITING_APPROVAL
}

data class PlanStep(
    val index: Int,
    val title: String,
    val toolUsed: String,
    val status: PlanStepStatus,
    val detail: String = ""
)

data class PendingWriteAction(
    val actionId: String,
    val connector: ConnectorType,
    val target: String,
    val summary: String,
    val payloadPreview: String,
    val sanitizedPayload: String,
    val piiRedactedCount: Int,
    val resolved: Boolean = false,
    val approved: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

enum class PhoneActionKind(val displayName: String) {
    OPEN_APP("Abrir app"),
    TOGGLE_TORCH("Linterna"),
    SET_ALARM("Alarma"),
    SET_TIMER("Temporizador"),
    OPEN_SETTINGS("Ajustes"),
    ADJUST_VOLUME("Volumen"),
    PREPARE_DIAL("Preparar llamada"),
    PREPARE_SMS("Preparar SMS"),
    PREPARE_EMAIL("Preparar correo"),
    DEVICE_STATUS("Estado del teléfono"),
    COPY_CLIPBOARD("Copiar texto"),
    SHARE_TEXT("Compartir texto"),
    OPEN_URL("Abrir enlace"),
    OPEN_MAPS("Abrir mapas"),
    CREATE_CALENDAR_EVENT("Crear evento")
}

data class PendingPhoneAction(
    val actionId: String,
    val kind: PhoneActionKind,
    val recipient: String,
    val subject: String = "",
    val body: String = "",
    val summary: String,
    val warning: String,
    val resolved: Boolean = false,
    val approved: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

enum class MessageSender {
    USER,
    AGENT,
    SYSTEM_SECURITY
}

enum class ExecutionMode(val badgeLabel: String) {
    AIR_GAPPED("AIR-GAPPED"),
    OFFLINE_LOCAL("OFFLINE LOCAL"),
    ONLINE_GEMINI("ONLINE · GEMINI"),
    ONLINE_NO_NETWORK("ONLINE · SIN RED");

    fun canUseCloud(): Boolean = this == ONLINE_GEMINI
}

enum class IntentType {
    GREETING_SOCIAL,
    HELP_CAPABILITIES,
    EPISODIC_MEMORY,
    LOCAL_TOOL,
    MODE_CONTROL,
    LEARN_KNOWLEDGE,
    HARVEST_KNOWLEDGE,
    AUTONOMOUS_EVOLVE,
    CREATE_TOOL,
    RUN_CUSTOM_TOOL,
    CONNECTOR_ACTION,
    DEVICE_CONTROL,
    ENCYCLOPEDIA_QUERY
}

data class HarvestProgressSummary(
    val topic: String,
    val totalSteps: Int,
    val completedSteps: Int,
    val currentLabel: String,
    val addedCount: Int = 0,
    val mergedCount: Int = 0,
    val totalOriginalBytes: Long = 0L,
    val totalCompressedBytes: Long = 0L,
    val ratioPercent: Int = 0,
    val isFinished: Boolean = false,
    val hasError: Boolean = false,
    val completedTitles: List<String> = emptyList()
)

enum class InlineActionType {
    ENABLE_ONLINE_AND_LEARN,
    ENABLE_ONLINE_AND_QUERY,
    ENABLE_ONLINE_AND_HARVEST,
    ENABLE_ONLINE_AND_CREATE_TOOL,
    ENABLE_TOOL_FORGE,
    OPEN_CUSTOM_TOOLS,
    OPEN_TAB_CONNECTORS,
    OPEN_TAB_KNOWLEDGE,
    OPEN_TAB_SECURITY,
    OPEN_LIVE_MODE,
    SAVE_FILE_TO_BRAIN,
    EXPORT_BRAIN,
    OPEN_NOTES,
    OPEN_GLOSSARY,
    QUEUE_FOR_ONLINE,
    OPEN_MACROS
}

data class ChatInlineAction(
    val type: InlineActionType,
    val label: String,
    val payload: String = ""
)

data class CapabilitiesSection(
    val iconKey: String,
    val title: String,
    val detail: String,
    val statusBadge: String = "",
    val isActive: Boolean = true
)

data class CapabilitiesCardSummary(
    val headerSubtitle: String,
    val sections: List<CapabilitiesSection>
)

data class LocalUtilityCardSummary(
    val toolKind: String, // NOTES, CALCULATOR, CONVERTER, GLOSSARY, PERMISSIONS
    val title: String,
    val primaryValue: String,
    val subtitle: String = "",
    val bullets: List<String> = emptyList(),
    val disclaimer: String = ""
)

enum class PermissionTargetKind {
    CONNECTOR,
    CAMERA,
    SCREEN_READ,
    ACCESSIBILITY,
    WAKE_WORD,
    TOOL_FORGE
}

data class PendingPermissionChange(
    val requestId: String,
    val targetKind: PermissionTargetKind,
    val targetName: String,
    val connectorType: ConnectorType? = null,
    val requestedConnectorMode: PermissionMode? = null,
    val requestedEnabled: Boolean = true,
    val summary: String,
    val warning: String,
    val resolved: Boolean = false,
    val approved: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class LearnedCardSummary(
    val title: String,
    val category: String,
    val originalBytes: Int,
    val compressedBytes: Int,
    val ratioPercent: Int,
    val engineUsed: String
)

data class AttachedFileSummary(
    val fileName: String,
    val extension: String,
    val sizeBytes: Long,
    val summary: String,
    val extractedText: String,
    val statusLabel: String = "LEÍDO OFFLINE",
    val detailsLine: String = "",
    val piiRedactedCount: Int = 0,
    val injectionBlocked: Boolean = false
)

data class DevicePermissionsState(
    val cameraAccess: Boolean = false,
    val screenRead: Boolean = false,
    val accessibilityControl: Boolean = false,
    val backgroundWakeWord: Boolean = false,
    val toolForgeEnabled: Boolean = false,
    val phoneActionsEnabled: Boolean = false,
    val wakeWord: String = "Oye Aegis"
)

enum class CustomToolKind(val displayName: String) {
    CALCULATOR("Calculadora"),
    CONVERTER("Conversor"),
    TEMPLATE("Plantilla"),
    CHECKLIST("Checklist"),
    ANALYZER("Analizador");

    companion object {
        fun fromString(raw: String): CustomToolKind {
            return entries.firstOrNull {
                it.name.equals(raw, ignoreCase = true) ||
                    it.displayName.equals(raw, ignoreCase = true)
            } ?: CALCULATOR
        }
    }
}

data class CustomToolInputField(
    val key: String,
    val label: String,
    val type: String = "NUMBER", // NUMBER, TEXT, CHECK
    val defaultValue: String = "",
    val unit: String = ""
)

data class CustomToolDefinition(
    val id: String,
    val name: String,
    val description: String,
    val kind: CustomToolKind,
    val triggerKeywords: List<String> = emptyList(),
    val inputs: List<CustomToolInputField> = emptyList(),
    val formulaOrRules: String,
    val outputTemplate: String,
    val checklistItems: List<String> = emptyList(),
    val engineUsed: String = "ToolForge",
    val usageCount: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis()
)

/**
 * Tarjeta HITL de búsqueda online de auto-aprendizaje: muestra exactamente
 * qué temas se buscarían (máx. 5) y en qué fuentes antes de salir a internet.
 * Sin aprobación no hay búsqueda; caduca como el resto de tarjetas (30 min).
 */
data class PendingEvolutionSearch(
    val requestId: String,
    val topics: List<String>,
    val reasons: List<String> = emptyList(),
    val sourceHints: List<String> = emptyList(),
    val summary: String,
    val warning: String,
    val resolved: Boolean = false,
    val approved: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class PendingCustomToolProposal(
    val proposalId: String,
    val tool: CustomToolDefinition,
    val resolved: Boolean = false,
    val approved: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class ChatMessageUi(
    val id: Long,
    val sender: MessageSender,
    val content: String,
    val engineBadge: String,
    val timestampMs: Long,
    val planSteps: List<PlanStep> = emptyList(),
    val sourcesCited: List<String> = emptyList(),
    val pendingAction: PendingWriteAction? = null,
    val safetyFlags: List<String> = emptyList(),
    val showEngineBadge: Boolean = true,
    val defaultPlanExpanded: Boolean = false,
    val compactSocial: Boolean = false,
    val inlineAction: ChatInlineAction? = null,
    val secondaryActions: List<ChatInlineAction> = emptyList(),
    val learnedCard: LearnedCardSummary? = null,
    val attachedFile: AttachedFileSummary? = null,
    val capabilitiesCard: CapabilitiesCardSummary? = null,
    val utilityCard: LocalUtilityCardSummary? = null,
    val pendingPermissionChange: PendingPermissionChange? = null,
    val harvestProgress: HarvestProgressSummary? = null,
    val pendingToolProposal: PendingCustomToolProposal? = null,
    val pendingEvolutionSearch: PendingEvolutionSearch? = null,
    val pendingPhoneAction: PendingPhoneAction? = null,
    val ragTelemetry: RagTelemetry? = null,
    val userFeedback: Int = 0, // 0 = none, 1 = thumbs up, -1 = thumbs down
    val citedArticleIds: List<Long> = emptyList()
)

enum class KnowledgeSourceType(val displayName: String) {
    SEED("Base"),
    GEMINI_ONLINE("Online"),
    URL("URL"),
    USER_NOTE("Nota"),
    CONVERSATION("Chip Chat");

    companion object {
        fun fromString(raw: String): KnowledgeSourceType {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: GEMINI_ONLINE
        }
    }
}

enum class KnowledgeSourceFilter(val label: String) {
    ALL("Todos"),
    SEED("Base"),
    LEARNED("Aprendido"),
    MERGED("Fusionado")
}

data class KnowledgeArticleUi(
    val id: Long,
    val title: String,
    val category: KnowledgeCategory,
    val summary: String,
    val fullText: String,
    val sourceLabel: String,
    val sourceUrl: String,
    val tags: List<String>,
    val originalBytes: Int,
    val compressedBytes: Int,
    val compressionRatioPercent: Int,
    val createdAtMs: Long,
    val isSeed: Boolean,
    val sourceType: String = if (isSeed) KnowledgeSourceType.SEED.name else KnowledgeSourceType.GEMINI_ONLINE.name,
    val confidenceScore: Float = if (isSeed) 0.92f else 0.85f,
    val accessCount: Int = 0,
    val version: Int = 1,
    val updatedAtMs: Long = createdAtMs,
    val relevanceScore: Double = 0.0
)

data class KnowledgeStats(
    val articleCount: Int = 0,
    val totalOriginalBytes: Long = 0L,
    val totalCompressedBytes: Long = 0L,
    val averageRatioPercent: Int = 0,
    val seedCount: Int = 0,
    val learnedCount: Int = 0,
    val categoryCount: Int = 0,
    val seedVersion: Int = 2,
    val evolvedCount: Int = 0,
    val customToolsCount: Int = 0,
    val episodicCount: Int = 0,
    val pendingSyncCount: Int = 0,
    val deviceFreeBytes: Long = 0L,
    val deviceTotalBytes: Long = 0L,
    val dbFileBytes: Long = 0L,
    val usingInMemoryFallback: Boolean = false
)

data class ConnectorStateUi(
    val type: ConnectorType,
    val isConnected: Boolean,
    val permissionMode: PermissionMode,
    val lastSyncMs: Long,
    val readCount: Int,
    val writeCount: Int,
    val blockedCount: Int
)

data class AuditLogUi(
    val id: Long,
    val timestampMs: Long,
    val service: String,
    val operation: AuditOperation,
    val decision: AuditDecision,
    val reason: String,
    val detail: String
)

enum class SafetySeverity {
    SAFE,
    CAUTION,
    BLOCKED
}

data class SafetyEvaluation(
    val severity: SafetySeverity,
    val isAllowed: Boolean,
    val sanitizedText: String,
    val flags: List<String>,
    val piiCount: Int,
    val promptInjectionDetected: Boolean,
    val harmfulContentDetected: Boolean,
    val reason: String
)

data class DeviceDiagnostics(
    val modelName: String,
    val androidVersion: String,
    val cpuCores: Int,
    val totalRamGb: String,
    val availableRamGb: String,
    val edgeRuntimeTarget: String
)

sealed interface KnowledgeLearnUiState {
    data object Idle : KnowledgeLearnUiState
    data class Processing(val stage: String) : KnowledgeLearnUiState
    data class Success(val articleTitle: String, val ratioPercent: Int, val engineUsed: String) : KnowledgeLearnUiState
    data class Error(val message: String) : KnowledgeLearnUiState
}

enum class EpisodicCategory(val displayName: String) {
    PREFERENCIA("Preferencia"),
    PERFIL("Perfil"),
    PROYECTO("Proyecto"),
    CONTEXTO("Contexto"),
    CORRECCION("Corrección");

    companion object {
        fun fromString(raw: String): EpisodicCategory {
            // «CORRECCIÓN» con acento no debe degradarse a PREFERENCIA:
            // perdería la prioridad máxima de la corrección.
            val norm = normalizeCategoryName(raw)
            return entries.firstOrNull {
                normalizeCategoryName(it.name) == norm ||
                    normalizeCategoryName(it.displayName) == norm
            } ?: PREFERENCIA
        }
    }
}

data class EpisodicMemoryUi(
    val id: Long,
    val keyLabel: String,
    val factText: String,
    val category: EpisodicCategory,
    val updatedAtMs: Long
)

data class RagTelemetry(
    val confidencePercent: Int,
    val sourceLabel: String,
    val engineTag: String, // "LOCAL BM25" or "GEMINI ONLINE"
    val latencyMs: Long,
    val snippet: String = "",
    val indexedAtMs: Long = 0L
)

enum class SyncTaskKind(val displayName: String) {
    QUERY("Consulta"),
    LEARN("Aprender"),
    FILE("Archivo");

    companion object {
        fun fromString(raw: String): SyncTaskKind {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: QUERY
        }
    }
}

data class PendingSyncTaskUi(
    val id: Long,
    val prompt: String,
    val kind: SyncTaskKind,
    val contextText: String = "",
    val status: String = "PENDING",
    val createdAtMs: Long = System.currentTimeMillis(),
    val resultSummary: String = ""
)

enum class MacroActionType(val displayName: String) {
    SET_OFFLINE("Activar Offline"),
    SHOW_NOTES_GLOSSARY("Notas y Glosario"),
    SHOW_STATUS_SUMMARY("Resumen de Estado"),
    RUN_SECURITY_AUDIT("Auditoría de Seguridad"),
    MORNING_BRIEFING("Briefing Matutino"),
    FOCUS_MODE_OFFLINE("Modo Enfoque Offline"),
    SEND_PROMPT("Enviar orden al chat");

    companion object {
        fun fromString(raw: String): MacroActionType {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: SEND_PROMPT
        }
    }
}

data class MacroStep(
    val type: MacroActionType,
    val param: String = ""
)

data class MacroDefinitionUi(
    val id: String,
    val name: String,
    val description: String,
    val iconKey: String = "BOLT",
    val steps: List<MacroStep>,
    val isBuiltIn: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

