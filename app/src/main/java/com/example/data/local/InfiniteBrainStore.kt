package com.example.data.local

import android.content.Context
import android.os.StatFs
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.CancellationException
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
 * Backed by Room / SQLite (`aegis_core_offline.db`) for virtually unlimited compressed knowledge entries,
 * dynamic custom tools, user notes, episodic memory, delta sync queue, macros, and audit logs —
 * with a clean in-memory fallback if storage is restricted.
 */
class InfiniteBrainStore(
    private val context: Context,
    private val knowledgeDao: KnowledgeDao,
    private val customToolDao: CustomToolDao,
    private val localNoteDao: LocalNoteDao,
    private val auditLogDao: AuditLogDao,
    private val episodicMemoryDao: EpisodicMemoryDao,
    private val pendingSyncDao: PendingSyncDao,
    private val macroDao: MacroDao
) {
    private val fallbackActive = MutableStateFlow(false)
    private val memTools = MutableStateFlow<List<CustomToolEntity>>(emptyList())
    private val memNotes = MutableStateFlow<List<LocalNoteEntity>>(emptyList())
    private val memAudit = MutableStateFlow<List<AuditLogEntity>>(emptyList())
    private val memEpisodic = MutableStateFlow<List<EpisodicMemoryEntity>>(emptyList())
    private val memSync = MutableStateFlow<List<PendingSyncTaskEntity>>(emptyList())
    private val memMacros = MutableStateFlow<List<MacroEntity>>(emptyList())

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

    fun observeEpisodicMemories(): Flow<List<EpisodicMemoryEntity>> =
        episodicMemoryDao.observeAll().catch {
            fallbackActive.value = true
            emit(memEpisodic.value)
        }

    fun observePendingSyncTasks(): Flow<List<PendingSyncTaskEntity>> =
        pendingSyncDao.observeAll().catch {
            fallbackActive.value = true
            emit(memSync.value)
        }

    fun observeMacros(): Flow<List<MacroEntity>> =
        macroDao.observeAll().catch {
            fallbackActive.value = true
            emit(memMacros.value)
        }

    suspend fun getAllCustomToolsOnce(): List<CustomToolEntity> {
        return try {
            customToolDao.getAllOnce()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memTools.value
        }
    }

    suspend fun upsertCustomTool(entity: CustomToolEntity) {
        try {
            customToolDao.upsert(entity)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memTools.value = (memTools.value.filterNot { it.id == entity.id } + entity)
                .sortedByDescending { it.createdAtMs }
        }
    }

    suspend fun incrementToolUsage(id: String) {
        try {
            customToolDao.incrementUsage(id)
        } catch (ce: CancellationException) {
            throw ce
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
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memTools.value = memTools.value.filterNot { it.id == id }
        }
    }

    suspend fun clearCustomTools() {
        try {
            customToolDao.clearAll()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memTools.value = emptyList()
        }
    }

    suspend fun getAllNotesOnce(): List<LocalNoteEntity> {
        return try {
            localNoteDao.getAllOnce()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memNotes.value
        }
    }

    suspend fun insertNote(entity: LocalNoteEntity) {
        try {
            localNoteDao.insert(entity)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            val nextId = (memNotes.value.maxOfOrNull { it.id } ?: 0L) + 1L
            memNotes.value = memNotes.value + entity.copy(id = nextId)
        }
    }

    // --- Episodic Memory ---
    suspend fun getAllEpisodicOnce(): List<EpisodicMemoryEntity> {
        return try {
            episodicMemoryDao.getAllOnce()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memEpisodic.value
        }
    }

    suspend fun insertEpisodic(entity: EpisodicMemoryEntity): Long {
        return try {
            episodicMemoryDao.insert(entity)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            val nextId = (memEpisodic.value.maxOfOrNull { it.id } ?: 0L) + 1L
            memEpisodic.value = listOf(entity.copy(id = nextId)) + memEpisodic.value
            nextId
        }
    }

    suspend fun updateEpisodic(entity: EpisodicMemoryEntity) {
        try {
            episodicMemoryDao.update(entity)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memEpisodic.value = memEpisodic.value.map { if (it.id == entity.id) entity else it }
        }
    }

    suspend fun deleteEpisodic(id: Long) {
        try {
            episodicMemoryDao.deleteById(id)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memEpisodic.value = memEpisodic.value.filterNot { it.id == id }
        }
    }

    suspend fun clearEpisodic() {
        try {
            episodicMemoryDao.clearAll()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memEpisodic.value = emptyList()
        }
    }

    // --- Differential Sync Queue (Delta Sync) ---
    suspend fun getPendingSyncOnce(): List<PendingSyncTaskEntity> {
        return try {
            pendingSyncDao.getPendingOnce()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memSync.value.filter { it.status == "PENDING" }
        }
    }

    suspend fun getAllSyncOnce(): List<PendingSyncTaskEntity> {
        return try {
            pendingSyncDao.getAllOnce()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memSync.value
        }
    }

    suspend fun enqueueSyncTask(entity: PendingSyncTaskEntity): Long {
        return try {
            pendingSyncDao.insert(entity)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            val nextId = (memSync.value.maxOfOrNull { it.id } ?: 0L) + 1L
            memSync.value = memSync.value + entity.copy(id = nextId)
            nextId
        }
    }

    suspend fun updateSyncTaskStatus(id: Long, status: String, resultSummary: String = "") {
        try {
            pendingSyncDao.updateStatus(id, status, resultSummary)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memSync.value = memSync.value.map {
                if (it.id == id) it.copy(status = status, resultSummary = resultSummary) else it
            }
        }
    }

    suspend fun deleteSyncTask(id: Long) {
        try {
            pendingSyncDao.deleteById(id)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memSync.value = memSync.value.filterNot { it.id == id }
        }
    }

    suspend fun clearDoneSyncTasks() {
        try {
            pendingSyncDao.clearDone()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memSync.value = memSync.value.filterNot { it.status == "DONE" }
        }
    }

    suspend fun clearAllSyncTasks() {
        try {
            pendingSyncDao.clearAll()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memSync.value = emptyList()
        }
    }

    // --- One-Tap Macros ---
    suspend fun countMacros(): Int {
        return try {
            macroDao.count()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memMacros.value.size
        }
    }

    suspend fun getAllMacrosOnce(): List<MacroEntity> {
        return try {
            macroDao.getAllOnce()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memMacros.value
        }
    }

    suspend fun insertAllMacros(entities: List<MacroEntity>) {
        try {
            macroDao.insertAll(entities)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            val incoming = entities.associateBy { it.id }
            memMacros.value = memMacros.value.filterNot { it.id in incoming.keys } + entities
        }
    }

    suspend fun upsertMacro(entity: MacroEntity) {
        try {
            macroDao.upsert(entity)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memMacros.value = listOf(entity) + memMacros.value.filterNot { it.id == entity.id }
        }
    }

    suspend fun deleteMacro(id: String) {
        try {
            macroDao.deleteById(id)
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memMacros.value = memMacros.value.filterNot { it.id == id }
        }
    }

    suspend fun clearMacros() {
        try {
            macroDao.clearAll()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            fallbackActive.value = true
            memMacros.value = emptyList()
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

