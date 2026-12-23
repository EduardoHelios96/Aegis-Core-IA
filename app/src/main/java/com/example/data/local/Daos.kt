package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface KnowledgeDao {
    @Query("SELECT * FROM knowledge_articles WHERE mergedIntoId = 0 ORDER BY isSeed ASC, createdAtMs DESC")
    fun observeAllArticles(): Flow<List<KnowledgeArticleEntity>>

    @Query("SELECT * FROM knowledge_articles WHERE mergedIntoId = 0")
    suspend fun getAllArticlesOnce(): List<KnowledgeArticleEntity>

    @Query("SELECT * FROM knowledge_articles")
    suspend fun getAllIncludingArchivedOnce(): List<KnowledgeArticleEntity>

    @Query("SELECT COUNT(*) FROM knowledge_articles WHERE mergedIntoId = 0")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<KnowledgeArticleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: KnowledgeArticleEntity): Long

    @androidx.room.Update
    suspend fun update(item: KnowledgeArticleEntity)

    @Query("SELECT * FROM knowledge_articles WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): KnowledgeArticleEntity?

    @Query("UPDATE knowledge_articles SET accessCount = accessCount + 1 WHERE id = :id")
    suspend fun incrementAccessCount(id: Long)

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

    @Query("SELECT * FROM chat_messages ORDER BY timestampMs DESC, id DESC LIMIT :limit")
    suspend fun getRecentMessagesOnce(limit: Int = 40): List<ChatMessageEntity>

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

@Dao
interface EpisodicMemoryDao {
    @Query("SELECT * FROM episodic_memories ORDER BY updatedAtMs DESC, id DESC")
    fun observeAll(): Flow<List<EpisodicMemoryEntity>>

    @Query("SELECT * FROM episodic_memories ORDER BY updatedAtMs DESC, id DESC")
    suspend fun getAllOnce(): List<EpisodicMemoryEntity>

    @Query("SELECT COUNT(*) FROM episodic_memories")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: EpisodicMemoryEntity): Long

    @androidx.room.Update
    suspend fun update(entity: EpisodicMemoryEntity)

    @Query("DELETE FROM episodic_memories WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM episodic_memories")
    suspend fun clearAll()
}

@Dao
interface PendingSyncDao {
    @Query("SELECT * FROM pending_sync_queue ORDER BY createdAtMs ASC, id ASC")
    fun observeAll(): Flow<List<PendingSyncTaskEntity>>

    @Query("SELECT * FROM pending_sync_queue WHERE status = 'PENDING' ORDER BY createdAtMs ASC, id ASC")
    suspend fun getPendingOnce(): List<PendingSyncTaskEntity>

    @Query("SELECT * FROM pending_sync_queue ORDER BY createdAtMs ASC, id ASC")
    suspend fun getAllOnce(): List<PendingSyncTaskEntity>

    @Insert
    suspend fun insert(entity: PendingSyncTaskEntity): Long

    @Query("UPDATE pending_sync_queue SET status = :status, resultSummary = :resultSummary WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, resultSummary: String)

    @Query("DELETE FROM pending_sync_queue WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM pending_sync_queue WHERE status = 'DONE'")
    suspend fun clearDone()

    @Query("DELETE FROM pending_sync_queue")
    suspend fun clearAll()
}

@Dao
interface MacroDao {
    @Query("SELECT * FROM macros ORDER BY isBuiltIn DESC, updatedAtMs DESC")
    fun observeAll(): Flow<List<MacroEntity>>

    @Query("SELECT * FROM macros ORDER BY isBuiltIn DESC, updatedAtMs DESC")
    suspend fun getAllOnce(): List<MacroEntity>

    @Query("SELECT COUNT(*) FROM macros")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<MacroEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: MacroEntity)

    @Query("DELETE FROM macros WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM macros")
    suspend fun clearAll()
}

@Dao
interface EvolutionDao {
    @Query("SELECT * FROM evolution_state WHERE id = 1 LIMIT 1")
    fun observeState(): Flow<EvolutionStateEntity?>

    @Query("SELECT * FROM evolution_state WHERE id = 1 LIMIT 1")
    suspend fun getStateOnce(): EvolutionStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: EvolutionStateEntity)
}

@Dao
interface UserTwinDao {
    @Query("SELECT * FROM user_twin_profile WHERE id = 1 LIMIT 1")
    fun observeProfile(): Flow<UserTwinProfileEntity?>

    @Query("SELECT * FROM user_twin_profile WHERE id = 1 LIMIT 1")
    suspend fun getProfileOnce(): UserTwinProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: UserTwinProfileEntity)
}

@Dao
interface ConstitutionDao {
    @Query("SELECT * FROM aegis_constitution ORDER BY isCore DESC, createdAtMs ASC")
    fun observeRules(): Flow<List<AegisConstitutionRuleEntity>>

    @Query("SELECT * FROM aegis_constitution ORDER BY isCore DESC, createdAtMs ASC")
    suspend fun getRulesOnce(): List<AegisConstitutionRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<AegisConstitutionRuleEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AegisConstitutionRuleEntity)

    @Query("DELETE FROM aegis_constitution WHERE id = :id AND isCore = 0")
    suspend fun deleteCustomById(id: String)

    @Query("SELECT COUNT(*) FROM aegis_constitution")
    suspend fun count(): Int
}

@Dao
interface SynapseDao {
    @Query("SELECT * FROM knowledge_synapses ORDER BY strength DESC, updatedAtMs DESC")
    fun observeAll(): Flow<List<KnowledgeSynapseEntity>>

    @Query("SELECT * FROM knowledge_synapses ORDER BY strength DESC, updatedAtMs DESC")
    suspend fun getAllOnce(): List<KnowledgeSynapseEntity>

    @Query("SELECT * FROM knowledge_synapses WHERE sourceArticleId = :articleId OR targetArticleId = :articleId ORDER BY strength DESC")
    suspend fun getForArticle(articleId: Long): List<KnowledgeSynapseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<KnowledgeSynapseEntity>)

    @Query("DELETE FROM knowledge_synapses WHERE sourceArticleId = :articleId OR targetArticleId = :articleId")
    suspend fun deleteForArticle(articleId: Long)

    @Query("DELETE FROM knowledge_synapses")
    suspend fun clearAll()
}

@Dao
interface EvolutionProposalDao {
    @Query("SELECT * FROM evolution_proposals ORDER BY CASE status WHEN 'PENDING' THEN 0 WHEN 'APPROVED' THEN 1 ELSE 2 END, createdAtMs DESC")
    fun observeAll(): Flow<List<EvolutionProposalEntity>>

    @Query("SELECT * FROM evolution_proposals ORDER BY createdAtMs DESC")
    suspend fun getAllOnce(): List<EvolutionProposalEntity>

    @Query("SELECT * FROM evolution_proposals WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): EvolutionProposalEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: EvolutionProposalEntity)

    @Query("DELETE FROM evolution_proposals WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM evolution_proposals")
    suspend fun clearAll()
}

@Dao
interface WhatsAppMessageDao {
    @Query("SELECT * FROM whatsapp_messages ORDER BY timestampMs DESC LIMIT :limit")
    fun observeRecent(limit: Int = 50): Flow<List<WhatsAppMessageEntity>>

    @Query("SELECT * FROM whatsapp_messages WHERE timestampMs >= :sinceMs ORDER BY timestampMs DESC LIMIT :limit")
    suspend fun getSinceOnce(sinceMs: Long, limit: Int = 40): List<WhatsAppMessageEntity>

    @Query("SELECT COUNT(*) FROM whatsapp_messages WHERE timestampMs >= :sinceMs")
    suspend fun countSince(sinceMs: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: WhatsAppMessageEntity): Long

    @Query("DELETE FROM whatsapp_messages WHERE timestampMs < :olderThanMs")
    suspend fun pruneOlderThan(olderThanMs: Long)

    @Query("DELETE FROM whatsapp_messages")
    suspend fun clearAll()
}

@Dao
interface CryptoAuditDao {
    @Query("SELECT * FROM crypto_audit_chain ORDER BY sequenceIndex ASC")
    suspend fun getAllAscOnce(): List<CryptoAuditEntryEntity>

    @Query("SELECT * FROM crypto_audit_chain ORDER BY sequenceIndex DESC LIMIT :limit")
    fun observeRecent(limit: Int = 40): Flow<List<CryptoAuditEntryEntity>>

    @Query("SELECT * FROM crypto_audit_chain ORDER BY sequenceIndex DESC LIMIT 1")
    suspend fun getLatestOnce(): CryptoAuditEntryEntity?

    @Query("SELECT COUNT(*) FROM crypto_audit_chain")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entry: CryptoAuditEntryEntity): Long

    @Query("DELETE FROM crypto_audit_chain")
    suspend fun clearAll()
}

@Dao
interface KnowledgeVectorDao {
    @Query("SELECT * FROM knowledge_vectors")
    suspend fun getAllOnce(): List<KnowledgeVectorEntity>

    @Query("SELECT * FROM knowledge_vectors WHERE articleId = :articleId LIMIT 1")
    suspend fun getByArticleId(articleId: Long): KnowledgeVectorEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: KnowledgeVectorEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(entities: List<KnowledgeVectorEntity>)

    @Query("DELETE FROM knowledge_vectors WHERE articleId = :articleId")
    suspend fun deleteByArticleId(articleId: Long)

    @Query("DELETE FROM knowledge_vectors")
    suspend fun clearAll()
}

@Dao
interface SemanticCacheDao {
    @Query("SELECT * FROM semantic_response_cache WHERE modelId = :modelId AND (expiresAtMs = 0 OR expiresAtMs > :nowMs) ORDER BY lastHitAtMs DESC LIMIT :limit")
    suspend fun getActiveOnce(modelId: String, nowMs: Long, limit: Int = 120): List<SemanticCacheEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: SemanticCacheEntryEntity): Long

    @Query("UPDATE semantic_response_cache SET hitCount = hitCount + 1, lastHitAtMs = :nowMs WHERE id = :id")
    suspend fun recordHit(id: Long, nowMs: Long)

    @Query("DELETE FROM semantic_response_cache WHERE expiresAtMs > 0 AND expiresAtMs <= :nowMs")
    suspend fun deleteExpired(nowMs: Long)

    @Query("DELETE FROM semantic_response_cache WHERE id NOT IN (SELECT id FROM semantic_response_cache ORDER BY lastHitAtMs DESC LIMIT :keepCount)")
    suspend fun pruneExcess(keepCount: Int = 120)

    @Query("DELETE FROM semantic_response_cache")
    suspend fun clearAll()
}

