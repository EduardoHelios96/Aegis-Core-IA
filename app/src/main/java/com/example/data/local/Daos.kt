package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface KnowledgeDao {
    @Query("SELECT * FROM knowledge_articles ORDER BY isSeed ASC, createdAtMs DESC")
    fun observeAllArticles(): Flow<List<KnowledgeArticleEntity>>

    @Query("SELECT * FROM knowledge_articles")
    suspend fun getAllArticlesOnce(): List<KnowledgeArticleEntity>

    @Query("SELECT COUNT(*) FROM knowledge_articles")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<KnowledgeArticleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: KnowledgeArticleEntity): Long

    @androidx.room.Update
    suspend fun update(item: KnowledgeArticleEntity)

    @Query("DELETE FROM knowledge_articles WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM knowledge_articles")
    suspend fun clearAll()
}

@Dao
interface ConnectorDao {
    @Query("SELECT * FROM connector_configs ORDER BY connectorKey ASC")
    fun observeAll(): Flow<List<ConnectorConfigEntity>>

    @Query("SELECT * FROM connector_configs WHERE connectorKey = :key LIMIT 1")
    suspend fun getByKey(key: String): ConnectorConfigEntity?

    @Query("SELECT COUNT(*) FROM connector_configs")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ConnectorConfigEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<ConnectorConfigEntity>)
}

@Dao
interface AuditLogDao {
    @Query("SELECT * FROM audit_logs ORDER BY timestampMs DESC LIMIT 200")
    fun observeRecent(): Flow<List<AuditLogEntity>>

    @Query("SELECT * FROM audit_logs ORDER BY timestampMs DESC")
    suspend fun getAllOnce(): List<AuditLogEntity>

    @Insert
    suspend fun insert(entry: AuditLogEntity): Long

    @Query("DELETE FROM audit_logs")
    suspend fun clearAll()
}

@Dao
interface ChatDao {
    @Query("SELECT * FROM chat_messages ORDER BY timestampMs ASC, id ASC")
    fun observeMessages(): Flow<List<ChatMessageEntity>>

    @Query("SELECT COUNT(*) FROM chat_messages")
    suspend fun count(): Int

    @Insert
    suspend fun insert(message: ChatMessageEntity): Long

    @Query("UPDATE chat_messages SET pendingActionJson = :pendingJson, planStepsJson = :planJson WHERE id = :messageId")
    suspend fun updateActionAndPlan(messageId: Long, pendingJson: String, planJson: String)

    @Query("UPDATE chat_messages SET uiMetaJson = :uiMetaJson WHERE id = :messageId")
    suspend fun updateUiMetaJson(messageId: Long, uiMetaJson: String)

    @Query("DELETE FROM chat_messages")
    suspend fun clearAll()
}

@Dao
interface LocalNoteDao {
    @Query("SELECT * FROM local_notes ORDER BY createdAtMs ASC, id ASC")
    fun observeAll(): Flow<List<LocalNoteEntity>>

    @Query("SELECT * FROM local_notes ORDER BY createdAtMs ASC, id ASC")
    suspend fun getAllOnce(): List<LocalNoteEntity>

    @Insert
    suspend fun insert(note: LocalNoteEntity): Long

    @Query("UPDATE local_notes SET isDone = :isDone WHERE id = :id")
    suspend fun updateDone(id: Long, isDone: Boolean)

    @Query("DELETE FROM local_notes WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM local_notes")
    suspend fun clearAll()
}

@Dao
interface CustomToolDao {
    @Query("SELECT * FROM custom_tools ORDER BY createdAtMs DESC")
    fun observeAll(): Flow<List<CustomToolEntity>>

    @Query("SELECT * FROM custom_tools ORDER BY createdAtMs DESC")
    suspend fun getAllOnce(): List<CustomToolEntity>

    @Query("SELECT COUNT(*) FROM custom_tools")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(tool: CustomToolEntity)

    @Query("UPDATE custom_tools SET usageCount = usageCount + 1 WHERE id = :id")
    suspend fun incrementUsage(id: String)

    @Query("DELETE FROM custom_tools WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM custom_tools")
    suspend fun clearAll()
}
