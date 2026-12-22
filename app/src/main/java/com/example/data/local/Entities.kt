package com.example.data.local

import androidx.room.Entity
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
    val isSeed: Boolean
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
