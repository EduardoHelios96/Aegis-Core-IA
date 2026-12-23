package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        KnowledgeArticleEntity::class,
        ConnectorConfigEntity::class,
        AuditLogEntity::class,
        ChatMessageEntity::class,
        LocalNoteEntity::class,
        CustomToolEntity::class,
        EpisodicMemoryEntity::class,
        PendingSyncTaskEntity::class,
        MacroEntity::class,
        EvolutionStateEntity::class,
        UserTwinProfileEntity::class,
        AegisConstitutionRuleEntity::class,
        KnowledgeSynapseEntity::class,
        EvolutionProposalEntity::class,
        WhatsAppMessageEntity::class,
        CryptoAuditEntryEntity::class,
        KnowledgeVectorEntity::class,
        SemanticCacheEntryEntity::class
    ],
    version = 11,
    exportSchema = false
)
abstract class AegisDatabase : RoomDatabase() {
    abstract fun knowledgeDao(): KnowledgeDao
    abstract fun connectorDao(): ConnectorDao
    abstract fun auditLogDao(): AuditLogDao
    abstract fun chatDao(): ChatDao
    abstract fun localNoteDao(): LocalNoteDao
    abstract fun customToolDao(): CustomToolDao
    abstract fun episodicMemoryDao(): EpisodicMemoryDao
    abstract fun pendingSyncDao(): PendingSyncDao
    abstract fun macroDao(): MacroDao
    abstract fun evolutionDao(): EvolutionDao
    abstract fun userTwinDao(): UserTwinDao
    abstract fun constitutionDao(): ConstitutionDao
    abstract fun synapseDao(): SynapseDao
    abstract fun evolutionProposalDao(): EvolutionProposalDao
    abstract fun whatsAppMessageDao(): WhatsAppMessageDao
    abstract fun cryptoAuditDao(): CryptoAuditDao
    abstract fun knowledgeVectorDao(): KnowledgeVectorDao
    abstract fun semanticCacheDao(): SemanticCacheDao

    companion object {
        @Volatile
        private var INSTANCE: AegisDatabase? = null

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS local_notes (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        content TEXT NOT NULL,
                        isTask INTEGER NOT NULL DEFAULT 0,
                        isDone INTEGER NOT NULL DEFAULT 0,
                        createdAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS custom_tools (
                        id TEXT PRIMARY KEY NOT NULL,
                        name TEXT NOT NULL,
                        description TEXT NOT NULL,
                        kind TEXT NOT NULL,
                        triggerKeywordsCsv TEXT NOT NULL,
                        definitionJson TEXT NOT NULL,
                        usageCount INTEGER NOT NULL DEFAULT 0,
                        createdAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS episodic_memories (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        keyLabel TEXT NOT NULL,
                        factText TEXT NOT NULL,
                        category TEXT NOT NULL DEFAULT 'PREFERENCIA',
                        updatedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS pending_sync_queue (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        prompt TEXT NOT NULL,
                        kind TEXT NOT NULL,
                        contextText TEXT NOT NULL DEFAULT '',
                        status TEXT NOT NULL DEFAULT 'PENDING',
                        createdAtMs INTEGER NOT NULL,
                        resultSummary TEXT NOT NULL DEFAULT ''
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS macros (
                        id TEXT PRIMARY KEY NOT NULL,
                        name TEXT NOT NULL,
                        description TEXT NOT NULL,
                        iconKey TEXT NOT NULL DEFAULT 'BOLT',
                        stepsJson TEXT NOT NULL,
                        isBuiltIn INTEGER NOT NULL DEFAULT 0,
                        updatedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumnIfMissing(db, "knowledge_articles", "sourceType", "TEXT NOT NULL DEFAULT 'SEED'")
                addColumnIfMissing(db, "knowledge_articles", "confidenceScore", "REAL NOT NULL DEFAULT 0.9")
                addColumnIfMissing(db, "knowledge_articles", "accessCount", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfMissing(db, "knowledge_articles", "version", "INTEGER NOT NULL DEFAULT 1")
                addColumnIfMissing(db, "knowledge_articles", "updatedAtMs", "INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE knowledge_articles SET sourceType = CASE WHEN isSeed = 1 THEN 'SEED' ELSE 'GEMINI_ONLINE' END, updatedAtMs = createdAtMs WHERE updatedAtMs = 0")
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS evolution_state (
                        id INTEGER PRIMARY KEY NOT NULL,
                        xpTotal INTEGER NOT NULL DEFAULT 0,
                        level INTEGER NOT NULL DEFAULT 1,
                        stageName TEXT NOT NULL DEFAULT 'Nv. 1 Núcleo',
                        knowledgeCreated INTEGER NOT NULL DEFAULT 0,
                        knowledgeMerged INTEGER NOT NULL DEFAULT 0,
                        offlineHits INTEGER NOT NULL DEFAULT 0,
                        onlineAssists INTEGER NOT NULL DEFAULT 0,
                        positiveFeedbackCount INTEGER NOT NULL DEFAULT 0,
                        negativeFeedbackCount INTEGER NOT NULL DEFAULT 0,
                        reflectionsCompleted INTEGER NOT NULL DEFAULT 0,
                        evolutionLogJson TEXT NOT NULL DEFAULT '[]',
                        updatedAtMs INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS user_twin_profile (
                        id INTEGER PRIMARY KEY NOT NULL,
                        stylePreference TEXT NOT NULL DEFAULT 'BALANCEADO',
                        tonePreference TEXT NOT NULL DEFAULT 'TECNICO',
                        preferredLanguage TEXT NOT NULL DEFAULT 'Español',
                        interestsCsv TEXT NOT NULL DEFAULT '',
                        activeProjectsCsv TEXT NOT NULL DEFAULT '',
                        preferredCodeBlocks INTEGER NOT NULL DEFAULT 0,
                        updatedAtMs INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS aegis_constitution (
                        id TEXT PRIMARY KEY NOT NULL,
                        ruleText TEXT NOT NULL,
                        isCore INTEGER NOT NULL DEFAULT 0,
                        isEnabled INTEGER NOT NULL DEFAULT 1,
                        createdAtMs INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS knowledge_synapses (
                        id TEXT PRIMARY KEY NOT NULL,
                        sourceArticleId INTEGER NOT NULL,
                        targetArticleId INTEGER NOT NULL,
                        strength REAL NOT NULL,
                        reasonLabel TEXT NOT NULL,
                        updatedAtMs INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS evolution_proposals (
                        id TEXT PRIMARY KEY NOT NULL,
                        title TEXT NOT NULL,
                        rationale TEXT NOT NULL,
                        kind TEXT NOT NULL,
                        payloadJson TEXT NOT NULL,
                        previousSnapshotJson TEXT NOT NULL DEFAULT '',
                        status TEXT NOT NULL DEFAULT 'PENDING',
                        createdAtMs INTEGER NOT NULL DEFAULT 0,
                        resolvedAtMs INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                addColumnIfMissing(db, "knowledge_articles", "mergedIntoId", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfMissing(db, "knowledge_articles", "reviewed", "INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS whatsapp_messages (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        sender TEXT NOT NULL,
                        chatTitle TEXT NOT NULL,
                        body TEXT NOT NULL,
                        packageName TEXT NOT NULL,
                        timestampMs INTEGER NOT NULL,
                        dedupKey TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_whatsapp_messages_dedupKey ON whatsapp_messages(dedupKey)")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS crypto_audit_chain (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        sequenceIndex INTEGER NOT NULL,
                        timestampMs INTEGER NOT NULL,
                        service TEXT NOT NULL,
                        operation TEXT NOT NULL,
                        decision TEXT NOT NULL,
                        reason TEXT NOT NULL,
                        detail TEXT NOT NULL,
                        ruleDigest TEXT NOT NULL,
                        prevHash TEXT NOT NULL,
                        entryHash TEXT NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_crypto_audit_chain_sequenceIndex ON crypto_audit_chain(sequenceIndex)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS knowledge_vectors (
                        articleId INTEGER PRIMARY KEY NOT NULL,
                        modelId TEXT NOT NULL,
                        vectorBase64 TEXT NOT NULL,
                        dimension INTEGER NOT NULL,
                        updatedAtMs INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS semantic_response_cache (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        queryHash TEXT NOT NULL,
                        normalizedQuery TEXT NOT NULL,
                        responseText TEXT NOT NULL,
                        engineBadge TEXT NOT NULL,
                        modelId TEXT NOT NULL,
                        vectorBase64 TEXT NOT NULL,
                        dimension INTEGER NOT NULL,
                        hitCount INTEGER NOT NULL DEFAULT 0,
                        createdAtMs INTEGER NOT NULL,
                        lastHitAtMs INTEGER NOT NULL,
                        expiresAtMs INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_semantic_response_cache_queryHash ON semantic_response_cache(queryHash)")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // uiMetaJson (y el resto de columnas de chat_messages) se
                // añadieron a la entidad sin migración: en instalaciones
                // existentes la tabla puede no tenerlas y Room crashea al
                // leer/escribir el chat con cualquier pregunta. Idempotente:
                // crea la tabla si falta y añade solo las columnas ausentes,
                // sin tocar los mensajes ya guardados. Los DEFAULT coinciden
                // con la entidad (TEXT NOT NULL -> '', INTEGER NOT NULL -> 0;
                // Entities.kt no declara @ColumnInfo(defaultValue) distinto).
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS chat_messages (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        sender TEXT NOT NULL DEFAULT '',
                        content TEXT NOT NULL DEFAULT '',
                        engineBadge TEXT NOT NULL DEFAULT '',
                        timestampMs INTEGER NOT NULL DEFAULT 0,
                        planStepsJson TEXT NOT NULL DEFAULT '',
                        sourcesCitedCsv TEXT NOT NULL DEFAULT '',
                        pendingActionJson TEXT NOT NULL DEFAULT '',
                        safetyFlagsCsv TEXT NOT NULL DEFAULT '',
                        uiMetaJson TEXT NOT NULL DEFAULT ''
                    )
                    """.trimIndent()
                )
                addColumnIfMissing(db, "chat_messages", "sender", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "chat_messages", "content", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "chat_messages", "engineBadge", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "chat_messages", "timestampMs", "INTEGER NOT NULL DEFAULT 0")
                addColumnIfMissing(db, "chat_messages", "planStepsJson", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "chat_messages", "sourcesCitedCsv", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "chat_messages", "pendingActionJson", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "chat_messages", "safetyFlagsCsv", "TEXT NOT NULL DEFAULT ''")
                addColumnIfMissing(db, "chat_messages", "uiMetaJson", "TEXT NOT NULL DEFAULT ''")
            }
        }

        fun getInstance(context: Context): AegisDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AegisDatabase::class.java,
                    "aegis_core_offline.db"
                ).addMigrations(
                    MIGRATION_2_3,
                    MIGRATION_3_4,
                    MIGRATION_4_5,
                    MIGRATION_5_6,
                    MIGRATION_6_7,
                    MIGRATION_7_8,
                    MIGRATION_8_9,
                    MIGRATION_9_10,
                    MIGRATION_10_11
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}

/**
 * Añade [column] a [table] solo si falta, comprobando `PRAGMA table_info`
 * antes del ALTER: una instalación que ya recibió la columna sin subir la
 * versión de la BD no debe crashear con "duplicate column name" al migrar.
 * [table], [column] y [definition] son literales internos de las
 * migraciones, nunca entrada del usuario.
 */
private fun addColumnIfMissing(
    db: SupportSQLiteDatabase,
    table: String,
    column: String,
    definition: String
) {
    val existingColumns = mutableSetOf<String>()
    db.query("PRAGMA table_info(`$table`)").use { cursor ->
        val nameIndex = cursor.getColumnIndex("name")
        while (cursor.moveToNext()) {
            if (nameIndex >= 0) {
                cursor.getString(nameIndex)?.let { existingColumns.add(it) }
            }
        }
    }
    // Sin tabla no hay ALTER posible: Room detectará la tabla ausente al
    // validar; aquí no se añade un crash de migración encima.
    if (existingColumns.isNotEmpty() && column !in existingColumns) {
        db.execSQL("ALTER TABLE `$table` ADD COLUMN `$column` $definition")
    }
}
