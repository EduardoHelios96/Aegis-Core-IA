package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "knowledge_articles")
data class KnowledgeArticleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val category: String,
    val summary: String,
    val compressedPayloadBase64: String,
    val searchTokens: String,
    val tagsCsv: String,
    val sourceLabel: String,
    val sourceUrl: String,
    val originalBytes: Int,
    val compressedBytes: Int,
    val compressionRatioPercent: Int,
    val createdAtMs: Long,
    val isSeed: Boolean,
    val sourceType: String = if (isSeed) "SEED" else "GEMINI_ONLINE",
    val confidenceScore: Float = if (isSeed) 0.92f else 0.85f,
    val accessCount: Int = 0,
    val version: Int = 1,
    val updatedAtMs: Long = createdAtMs,
    val mergedIntoId: Long = 0L,
    val reviewed: Boolean = false
)

@Entity(tableName = "connector_configs")
data class ConnectorConfigEntity(
    @PrimaryKey val connectorKey: String,
    val isConnected: Boolean,
    val permissionMode: String,
    val lastSyncMs: Long,
    val readCount: Int,
    val writeCount: Int,
    val blockedCount: Int
)

@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long,
    val service: String,
    val operation: String,
    val decision: String,
    val reason: String,
    val detail: String
)

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val content: String,
    val engineBadge: String,
    val timestampMs: Long,
    val planStepsJson: String,
    val sourcesCitedCsv: String,
    val pendingActionJson: String,
    val safetyFlagsCsv: String,
    val uiMetaJson: String = ""
)

@Entity(tableName = "local_notes")
data class LocalNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val content: String,
    val isTask: Boolean = false,
    val isDone: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "custom_tools")
data class CustomToolEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val kind: String,
    val triggerKeywordsCsv: String,
    val definitionJson: String,
    val usageCount: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "episodic_memories")
data class EpisodicMemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val keyLabel: String,
    val factText: String,
    val category: String = "PREFERENCIA",
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "pending_sync_queue")
data class PendingSyncTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val prompt: String,
    val kind: String, // QUERY, LEARN, FILE
    val contextText: String = "",
    val status: String = "PENDING", // PENDING, PROCESSING, DONE, ERROR
    val createdAtMs: Long = System.currentTimeMillis(),
    val resultSummary: String = ""
)

@Entity(tableName = "macros")
data class MacroEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val iconKey: String = "BOLT",
    val stepsJson: String,
    val isBuiltIn: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "evolution_state")
data class EvolutionStateEntity(
    @PrimaryKey val id: Int = 1,
    val xpTotal: Int = 0,
    val level: Int = 1,
    val stageName: String = "Nv. 1 Núcleo",
    val knowledgeCreated: Int = 0,
    val knowledgeMerged: Int = 0,
    val offlineHits: Int = 0,
    val onlineAssists: Int = 0,
    val positiveFeedbackCount: Int = 0,
    val negativeFeedbackCount: Int = 0,
    val reflectionsCompleted: Int = 0,
    val evolutionLogJson: String = "[]",
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "user_twin_profile")
data class UserTwinProfileEntity(
    @PrimaryKey val id: Int = 1,
    val stylePreference: String = "BALANCEADO",
    val tonePreference: String = "TECNICO",
    val preferredLanguage: String = "Español",
    val interestsCsv: String = "",
    val activeProjectsCsv: String = "",
    val preferredCodeBlocks: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "aegis_constitution")
data class AegisConstitutionRuleEntity(
    @PrimaryKey val id: String,
    val ruleText: String,
    val isCore: Boolean = false,
    val isEnabled: Boolean = true,
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "knowledge_synapses")
data class KnowledgeSynapseEntity(
    @PrimaryKey val id: String,
    val sourceArticleId: Long,
    val targetArticleId: Long,
    val strength: Float,
    val reasonLabel: String,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "evolution_proposals")
data class EvolutionProposalEntity(
    @PrimaryKey val id: String,
    val title: String,
    val rationale: String,
    val kind: String,
    val payloadJson: String,
    val previousSnapshotJson: String = "",
    val status: String = "PENDING",
    val createdAtMs: Long = System.currentTimeMillis(),
    val resolvedAtMs: Long = 0L
)

@Entity(
    tableName = "whatsapp_messages",
    indices = [Index(value = ["dedupKey"], unique = true)]
)
data class WhatsAppMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sender: String,
    val chatTitle: String,
    val body: String,
    val packageName: String,
    val timestampMs: Long,
    val dedupKey: String
)

@Entity(
    tableName = "crypto_audit_chain",
    indices = [Index(value = ["sequenceIndex"], unique = true)]
)
data class CryptoAuditEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sequenceIndex: Long,
    val timestampMs: Long,
    val service: String,
    val operation: String,
    val decision: String,
    val reason: String,
    val detail: String,
    val ruleDigest: String,
    val prevHash: String,
    val entryHash: String
)

@Entity(tableName = "knowledge_vectors")
data class KnowledgeVectorEntity(
    @PrimaryKey val articleId: Long,
    val modelId: String,
    val vectorBase64: String,
    val dimension: Int,
    val updatedAtMs: Long
)

@Entity(
    tableName = "semantic_response_cache",
    indices = [Index(value = ["queryHash"], unique = true)]
)
data class SemanticCacheEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val queryHash: String,
    val normalizedQuery: String,
    val responseText: String,
    val engineBadge: String,
    val modelId: String,
    val vectorBase64: String,
    val dimension: Int,
    val hitCount: Int = 0,
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastHitAtMs: Long = System.currentTimeMillis(),
    val expiresAtMs: Long = 0L
)

