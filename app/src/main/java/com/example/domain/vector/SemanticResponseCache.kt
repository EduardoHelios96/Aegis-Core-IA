package com.example.domain.vector

import com.example.data.local.SemanticCacheDao
import com.example.data.local.SemanticCacheEntryEntity
import com.example.domain.knowledge.CompressionUtil
import kotlinx.coroutines.CancellationException
import java.security.MessageDigest

data class SemanticCacheHit(
    val responseText: String,
    val engineBadge: String,
    val similarity: Float,
    val hitCount: Int,
    val entryId: Long
)

/**
 * Vector Retrieval & Semantic Response Cache (`cosineSimilarity >= 0.88`).
 *
 * - Evaluates semantic similarity against cached local embeddings BEFORE dispatching
 *   requests to Gemini Online.
 * - Uses a fast in-memory LRU buffer (64 entries) backed persistently by Room
 *   (`semantic_response_cache`) to conserve API quota, battery, and mobile data.
 */
class SemanticResponseCache(
    private val cacheDao: SemanticCacheDao? = null,
    private val vectorEngine: HybridVectorEngine? = null,
    private val similarityThreshold: Float = SIMILARITY_THRESHOLD,
    private val ttlMs: Long = DEFAULT_TTL_MS
) {
    private data class MemoryCacheItem(
        val id: Long,
        val normalizedQuery: String,
        val responseText: String,
        val engineBadge: String,
        val modelId: String,
        val vector: FloatArray,
        var hitCount: Int,
        var lastHitAtMs: Long,
        val expiresAtMs: Long
    )

    private val effectiveThreshold: Float =
        similarityThreshold.takeIf { it.isFinite() }?.coerceIn(0.5f, 1f) ?: SIMILARITY_THRESHOLD

    private val memoryLru = LinkedHashMap<String, MemoryCacheItem>(64, 0.75f, true)
    @Volatile
    private var hydratedFromDb = false

    // Generación de limpieza: si clearMemory/clearAll ocurre mientras una
    // hidratación desde Room está en curso, esa hidratación no debe
    // resucitar entradas ya invalidadas (p. ej. tras una corrección).
    @Volatile
    private var clearGeneration = 0L

    @Synchronized
    private fun putMemoryLru(key: String, item: MemoryCacheItem) {
        memoryLru[key] = item
        while (memoryLru.size > MAX_MEMORY_ENTRIES) {
            val eldestKey = memoryLru.entries.firstOrNull()?.key ?: break
            memoryLru.remove(eldestKey)
        }
    }

    suspend fun lookup(
        rawQuery: String,
        nowMs: Long = System.currentTimeMillis()
    ): SemanticCacheHit? {
        val normQuery = CompressionUtil.normalizeText(rawQuery).trim()
        if (normQuery.length < MIN_QUERY_LEN) return null

        vectorEngine?.warmUpIfAvailable()
        val queryVec = vectorEngine?.embedText(normQuery)
            ?: HybridVectorEngine.computeHashedEmbedding(normQuery)
        // Modelo después de embeber: si ONNX falló, el vector es hash.
        val modelId = vectorEngine?.activeModelId ?: HybridVectorEngine.HASH_MODEL_ID
        if (queryVec.all { it == 0f }) return null

        // Hydrate memory LRU lazily from Room once per session
        val dao = cacheDao
        if (!hydratedFromDb && dao != null) {
            val generationAtStart = clearGeneration
            try {
                dao.deleteExpired(nowMs)
                val rows = dao.getActiveOnce(
                    modelId = modelId, nowMs = nowMs, limit = MAX_MEMORY_ENTRIES
                )
                if (generationAtStart == clearGeneration) {
                    rows.forEach { entity ->
                        val vec = HybridVectorEngine.decodeVectorBase64(entity.vectorBase64)
                        if (vec.isNotEmpty() && vec.size == entity.dimension &&
                            vec.size == queryVec.size
                        ) {
                            putMemoryLru(
                                entity.queryHash,
                                MemoryCacheItem(
                                    id = entity.id,
                                    normalizedQuery = entity.normalizedQuery,
                                    responseText = entity.responseText,
                                    engineBadge = entity.engineBadge,
                                    modelId = entity.modelId,
                                    vector = vec,
                                    hitCount = entity.hitCount,
                                    lastHitAtMs = entity.lastHitAtMs,
                                    expiresAtMs = entity.expiresAtMs
                                )
                            )
                        }
                    }
                    hydratedFromDb = true
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // Sin marcar hidratado: se reintenta en la próxima consulta.
            }
        }

        val hit = findBestInMemory(
            queryVec = queryVec,
            modelId = modelId,
            nowMs = nowMs
        )
        if (hit == null) {
            HudTelemetryTracker.recordCacheLookup(isHit = false, nowMs = nowMs)
            return null
        }

        HudTelemetryTracker.recordCacheLookup(isHit = true, nowMs = nowMs)
        if (dao != null && hit.entryId > 0L) {
            try {
                dao.recordHit(hit.entryId, nowMs)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // El hit en memoria ya es válido aunque falle el contador.
            }
        }
        return hit
    }

    suspend fun store(
        rawQuery: String,
        responseText: String,
        engineBadge: String,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val normQuery = CompressionUtil.normalizeText(rawQuery).trim()
        val cleanResp = responseText.trim()
        if (normQuery.length < MIN_QUERY_LEN || cleanResp.length < MIN_RESPONSE_LEN) return false

        vectorEngine?.warmUpIfAvailable()
        val vec = vectorEngine?.embedText(normQuery)
            ?: HybridVectorEngine.computeHashedEmbedding(normQuery)
        val modelId = vectorEngine?.activeModelId ?: HybridVectorEngine.HASH_MODEL_ID
        if (vec.all { it == 0f }) return false

        val hash = sha256Hex("$modelId|$normQuery").take(32)
        val expiresAt = if (ttlMs > 0L) {
            if (nowMs > Long.MAX_VALUE - ttlMs) Long.MAX_VALUE else nowMs + ttlMs
        } else {
            0L
        }

        var insertedId = 0L
        val dao = cacheDao
        if (dao != null) {
            insertedId = try {
                val entity = SemanticCacheEntryEntity(
                    queryHash = hash,
                    normalizedQuery = normQuery.take(300),
                    responseText = cleanResp.take(6000),
                    engineBadge = engineBadge.take(80),
                    modelId = modelId,
                    vectorBase64 = HybridVectorEngine.encodeVectorBase64(vec),
                    dimension = vec.size,
                    hitCount = 0,
                    createdAtMs = nowMs,
                    lastHitAtMs = nowMs,
                    expiresAtMs = expiresAt
                )
                val id = dao.upsert(entity)
                dao.deleteExpired(nowMs)
                dao.pruneExcess(MAX_DB_ENTRIES)
                id
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                0L
            }
        }

        putMemoryLru(
            hash,
            MemoryCacheItem(
                id = insertedId,
                normalizedQuery = normQuery.take(300),
                responseText = cleanResp.take(6000),
                engineBadge = engineBadge.take(80),
                modelId = modelId,
                vector = vec,
                hitCount = 0,
                lastHitAtMs = nowMs,
                expiresAtMs = expiresAt
            )
        )
        return true
    }

    /**
     * Limpia solo la memoria; la próxima consulta rehidrata desde Room.
     * Para invalidar de verdad (p. ej. tras una corrección del usuario)
     * usar [clearAll] o borrar la tabla antes de llamar a esto.
     */
    @Synchronized
    fun clearMemory() {
        memoryLru.clear()
        hydratedFromDb = false
        clearGeneration++
    }

    /** Invalidación completa: memoria + Room, sin rehidratación posterior. */
    suspend fun clearAll() {
        synchronized(this) {
            memoryLru.clear()
            hydratedFromDb = true
            clearGeneration++
        }
        cacheDao?.clearAll()
    }

    @Synchronized
    private fun findBestInMemory(
        queryVec: FloatArray,
        modelId: String,
        nowMs: Long
    ): SemanticCacheHit? {
        var bestKey: String? = null
        var bestItem: MemoryCacheItem? = null
        var bestSim = -1f

        val iterator = memoryLru.entries.iterator()
        while (iterator.hasNext()) {
            val (key, item) = iterator.next()
            if (item.expiresAtMs in 1..nowMs) {
                iterator.remove()
                continue
            }
            if (item.modelId != modelId) continue
            val sim = HybridVectorEngine.cosineSimilarity(queryVec, item.vector)
            if (sim > bestSim) {
                bestSim = sim
                bestKey = key
                bestItem = item
            }
        }

        if (bestItem == null || bestKey == null || bestSim < effectiveThreshold) return null
        bestItem.hitCount += 1
        bestItem.lastHitAtMs = nowMs
        // Access in LinkedHashMap to refresh LRU order
        memoryLru[bestKey]
        return SemanticCacheHit(
            responseText = bestItem.responseText,
            engineBadge = bestItem.engineBadge,
            similarity = bestSim,
            hitCount = bestItem.hitCount,
            entryId = bestItem.id
        )
    }

    companion object {
        const val SIMILARITY_THRESHOLD: Float = 0.88f
        private const val MAX_MEMORY_ENTRIES = 64
        private const val MAX_DB_ENTRIES = 120
        private const val MIN_QUERY_LEN = 6
        private const val MIN_RESPONSE_LEN = 30
        private const val DEFAULT_TTL_MS = 7L * 24L * 60L * 60L * 1000L

        private fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
