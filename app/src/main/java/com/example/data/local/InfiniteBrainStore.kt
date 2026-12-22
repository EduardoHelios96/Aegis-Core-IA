package com.example.data.local

import android.content.Context
import android.os.StatFs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.catch

/**
 * Real device storage telemetry (NO artificial 5 MB / 25 MB caps).
 */
data class DeviceStorageTelemetry(
    val dbFileBytes: Long,
    val freeDeviceBytes: Long,
    val totalDeviceBytes: Long,
    val usingInMemoryFallback: Boolean
)

/**
 * Unified unlimited local storage layer (`infiniteBrainDB` native Android equivalent of IndexedDB).
 * Backed by Room / SQLite (`aegis_core_offline.db` v4) for virtually unlimited compressed knowledge entries,
 * dynamic custom tools, user notes, and audit logs — with a clean in-memory fallback if storage is restricted.
 */
class InfiniteBrainStore(
    private val context: Context,
    private val knowledgeDao: KnowledgeDao,
    private val customToolDao: CustomToolDao,
    private val localNoteDao: LocalNoteDao,
    private val auditLogDao: AuditLogDao
) {
    private val fallbackActive = MutableStateFlow(false)
    private val memTools = MutableStateFlow<List<CustomToolEntity>>(emptyList())
    private val memNotes = MutableStateFlow<List<LocalNoteEntity>>(emptyList())
    private val memAudit = MutableStateFlow<List<AuditLogEntity>>(emptyList())

    val isUsingFallback: Boolean get() = fallbackActive.value

    fun observeKnowledgeEntries(): Flow<List<KnowledgeArticleEntity>> =
        knowledgeDao.observeAllArticles().catch {
            fallbackActive.value = true
            emit(emptyList())
        }

    fun observeCustomTools(): Flow<List<CustomToolEntity>> =
        customToolDao.observeAll().catch {
            fallbackActive.value = true
            emit(memTools.value)
        }

    fun observeUserNotes(): Flow<List<LocalNoteEntity>> =
        localNoteDao.observeAll().catch {
            fallbackActive.value = true
            emit(memNotes.value)
        }

    fun observeAuditLogs(): Flow<List<AuditLogEntity>> =
        auditLogDao.observeRecent().catch {
            fallbackActive.value = true
            emit(memAudit.value)
        }

    suspend fun getAllCustomToolsOnce(): List<CustomToolEntity> {
        return try {
            customToolDao.getAllOnce()
        } catch (_: Exception) {
            fallbackActive.value = true
            memTools.value
        }
    }

    suspend fun upsertCustomTool(entity: CustomToolEntity) {
        try {
            customToolDao.upsert(entity)
        } catch (_: Exception) {
            fallbackActive.value = true
            memTools.value = (memTools.value.filterNot { it.id == entity.id } + entity)
                .sortedByDescending { it.createdAtMs }
        }
    }

    suspend fun incrementToolUsage(id: String) {
        try {
            customToolDao.incrementUsage(id)
        } catch (_: Exception) {
            fallbackActive.value = true
            memTools.value = memTools.value.map {
                if (it.id == id) it.copy(usageCount = it.usageCount + 1) else it
            }
        }
    }

    suspend fun deleteCustomTool(id: String) {
        try {
            customToolDao.deleteById(id)
        } catch (_: Exception) {
            fallbackActive.value = true
            memTools.value = memTools.value.filterNot { it.id == id }
        }
    }

    suspend fun clearCustomTools() {
        try {
            customToolDao.clearAll()
        } catch (_: Exception) {
            fallbackActive.value = true
            memTools.value = emptyList()
        }
    }

    suspend fun getAllNotesOnce(): List<LocalNoteEntity> {
        return try {
            localNoteDao.getAllOnce()
        } catch (_: Exception) {
            fallbackActive.value = true
            memNotes.value
        }
    }

    suspend fun insertNote(entity: LocalNoteEntity) {
        try {
            localNoteDao.insert(entity)
        } catch (_: Exception) {
            fallbackActive.value = true
            val nextId = (memNotes.value.maxOfOrNull { it.id } ?: 0L) + 1L
            memNotes.value = memNotes.value + entity.copy(id = nextId)
        }
    }

    fun getRealDeviceStorageTelemetry(): DeviceStorageTelemetry {
        val dbFile = context.getDatabasePath("aegis_core_offline.db")
        val walFile = context.getDatabasePath("aegis_core_offline.db-wal")
        val shmFile = context.getDatabasePath("aegis_core_offline.db-shm")
        val dbBytes = (if (dbFile.exists()) dbFile.length() else 0L) +
            (if (walFile.exists()) walFile.length() else 0L) +
            (if (shmFile.exists()) shmFile.length() else 0L)

        var freeBytes = 0L
        var totalBytes = 0L
        runCatching {
            val stat = StatFs(context.filesDir.absolutePath)
            freeBytes = stat.availableBytes
            totalBytes = stat.totalBytes
        }

        return DeviceStorageTelemetry(
            dbFileBytes = dbBytes,
            freeDeviceBytes = freeBytes,
            totalDeviceBytes = totalBytes,
            usingInMemoryFallback = fallbackActive.value
        )
    }
}
