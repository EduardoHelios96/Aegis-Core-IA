package com.example.domain.vector

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.util.Base64
import com.example.data.local.KnowledgeArticleEntity
import com.example.data.local.KnowledgeVectorDao
import com.example.data.local.KnowledgeVectorEntity
import com.example.domain.knowledge.CompressionUtil
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.LongBuffer
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException

data class HybridRankEntry(
    val articleId: Long,
    val bm25Rank: Int,
    val vectorRank: Int,
    val cosineSimilarity: Float,
    val rrfScore: Double
)

/**
 * Hybrid Local Vector Engine powered by Microsoft ONNX Runtime (`onnxruntime-android`).
 *
 * - When a quantized MiniLM model file is placed at `assets/models/all-MiniLM-L6-v2.onnx`
 *   or `<filesDir>/models/all-MiniLM-L6-v2.onnx`, it initializes a real ONNX `OrtSession`
 *   (optionally loading `vocab.txt` alongside it).
 * - Otherwise, it seamlessly uses a deterministic 128-dim L2-normalized local embedding
 *   (word + character tri-gram signed feature hashing) cached in Room (`knowledge_vectors`).
 * - Combines vector cosine ranking with Room BM25/FTS5 ranking using Reciprocal Rank Fusion (RRF).
 */
class HybridVectorEngine(
    private val context: Context? = null,
    private val vectorDao: KnowledgeVectorDao? = null
) {
    @Volatile
    private var onnxInitialized = false

    @Volatile
    private var ortEnv: OrtEnvironment? = null

    @Volatile
    private var ortSession: OrtSession? = null

    @Volatile
    private var vocabMap: Map<String, Long>? = null

    val isOnnxModelLoaded: Boolean
        get() = ortSession != null

    val activeModelId: String
        get() = if (ortSession != null) ONNX_MODEL_ID else HASH_MODEL_ID

    val backendLabel: String
        get() = if (ortSession != null) "ONNX MiniLM" else "Vector Hash-128"

    fun warmUpIfAvailable() {
        if (onnxInitialized || context == null) return
        synchronized(this) {
            if (onnxInitialized) return
            val ctx = context ?: return
            onnxInitialized = true
            runCatching {
                val externalModel = File(ctx.filesDir, "models/$ONNX_MODEL_FILENAME")
                val externalVocab = File(ctx.filesDir, "models/$VOCAB_FILENAME")
                // Sin vocab.txt real la tokenización sería ids hash aleatorios:
                // embeddings sin sentido presentados como MiniLM. Exigir vocab
                // con [CLS]/[SEP]/[UNK] para cargar ONNX; si no, hash-128.
                fun usableVocab(vocab: Map<String, Long>?): Boolean =
                    vocab != null && vocab.size > 100 &&
                        "[CLS]" in vocab && "[SEP]" in vocab && "[UNK]" in vocab
                val session = when {
                    externalModel.exists() && externalModel.length() in 1025..MAX_MODEL_BYTES &&
                        externalVocab.exists() && externalVocab.length() in 1..MAX_VOCAB_BYTES -> {
                        val vocab = loadVocab(externalVocab.readLines())
                        if (!usableVocab(vocab)) {
                            null
                        } else {
                            val env = OrtEnvironment.getEnvironment()
                            ortEnv = env
                            vocabMap = vocab
                            val options = OrtSession.SessionOptions()
                            try {
                                env.createSession(externalModel.absolutePath, options)
                            } finally {
                                runCatching { options.close() }
                            }
                        }
                    }
                    assetExists(ctx, "models/$ONNX_MODEL_FILENAME") &&
                        assetExists(ctx, "models/$VOCAB_FILENAME") -> {
                        val vocab = ctx.assets.open("models/$VOCAB_FILENAME").bufferedReader().useLines {
                            loadVocab(it.take(MAX_VOCAB_LINES + 1).toList())
                        }
                        if (!usableVocab(vocab)) {
                            null
                        } else {
                            val bytes = ctx.assets.open("models/$ONNX_MODEL_FILENAME").use { input ->
                                val data = input.readBytes()
                                check(data.size in 1025..MAX_MODEL_BYTES) { "Modelo ONNX fuera de tamaño seguro" }
                                data
                            }
                            val env = OrtEnvironment.getEnvironment()
                            ortEnv = env
                            vocabMap = vocab
                            val options = OrtSession.SessionOptions()
                            try {
                                env.createSession(bytes, options)
                            } finally {
                                runCatching { options.close() }
                            }
                        }
                    }
                    else -> null
                }
                ortSession = session
            }
        }
    }

    fun embedText(text: String): FloatArray {
        val safeText = text.take(8_000)
        warmUpIfAvailable()
        val session = ortSession
        val env = ortEnv
        if (session != null && env != null) {
            try {
                // Serializado con close()/desactivación: cerrar la sesión
                // mientras otro hilo la usa puede crashear en nativo.
                val vec = synchronized(this) { runMiniLmOnnx(env, session, safeText) }
                if (vec.isNotEmpty() && vec.all { it.isFinite() } &&
                    vec.any { it != 0f }
                ) {
                    return vec
                }
                throw IllegalStateException("Salida ONNX inválida")
            } catch (e: Throwable) {
                // ONNX puede lanzar Error (p. ej. UnsatisfiedLinkError al
                // cargar la librería nativa), no solo Exception: eso tampoco
                // debe tumbar la app. La cancelación sí se propaga.
                if (e is CancellationException) throw e
                // Desactivar la sesión: devolver vectores hash-128 mientras
                // activeModelId dice ONNX contaminaba Room/caché semántica
                // con vectores de otra dimensión bajo el modelo equivocado.
                synchronized(this) {
                    if (ortSession === session) {
                        runCatching { session.close() }
                        ortSession = null
                        ortEnv = null
                        vocabMap = null
                    }
                }
            }
        }
        return computeHashedEmbedding(safeText, HASH_DIMENSION)
    }

    suspend fun getOrComputeArticleVector(article: KnowledgeArticleEntity): FloatArray {
        val dao = vectorDao
        // Calentar ANTES de leer activeModelId: si no, el primer vector ONNX
        // se guardaba etiquetado como hash-128 (y viceversa en la caché).
        warmUpIfAvailable()
        val currentModel = activeModelId
        if (dao != null && article.id > 0L) {
            val cached = dao.getByArticleId(article.id)
            if (cached != null &&
                cached.modelId == currentModel &&
                cached.updatedAtMs >= article.updatedAtMs &&
                cached.vectorBase64.isNotBlank()
            ) {
                val decoded = decodeVectorBase64(cached.vectorBase64)
                if (decoded.size == cached.dimension && decoded.isNotEmpty() &&
                    decoded.any { it != 0f }
                ) {
                    return decoded
                }
            }
        }

        val combinedText = "${article.title} ${article.tagsCsv} ${article.summary} ${article.searchTokens}"
        val vec = embedText(combinedText)
        if (dao != null && article.id > 0L) {
            // Etiqueta del modelo DESPUÉS de embeber: si ONNX falló en esta
            // llamada, el vector es hash-128 y no debe guardarse como MiniLM.
            // updatedAtMs = el de la ficha (no «ahora»): si no, un vector
            // viejo parecía fresco tras editar la ficha con reloj atrasado.
            val modelAfterEmbed = activeModelId
            try {
                dao.upsert(
                    KnowledgeVectorEntity(
                        articleId = article.id,
                        modelId = modelAfterEmbed,
                        vectorBase64 = encodeVectorBase64(vec),
                        dimension = vec.size,
                        updatedAtMs = article.updatedAtMs
                    )
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // La caché de vectores es opcional; el vector ya está calculado.
            }
        }
        return vec
    }

    suspend fun rankHybrid(
        query: String,
        articles: List<KnowledgeArticleEntity>,
        bm25Scores: Map<Long, Double>
    ): List<HybridRankEntry> {
        if (articles.isEmpty()) return emptyList()
        val uniqueArticles = articles.distinctBy { it.id }
        val queryVec = embedText(query)
        val cachedMap = vectorDao?.getAllOnce()?.associateBy { it.articleId }.orEmpty()
        val currentModel = activeModelId

        val vectorPairs = uniqueArticles.map { art ->
            val cached = cachedMap[art.id]
            val vec = if (cached != null &&
                cached.modelId == currentModel &&
                cached.updatedAtMs >= art.updatedAtMs
            ) {
                decodeVectorBase64(cached.vectorBase64)
                    .takeIf {
                        it.isNotEmpty() && it.size == cached.dimension &&
                            it.size == queryVec.size && it.any { v -> v != 0f }
                    }
                    ?: getOrComputeArticleVector(art)
            } else {
                getOrComputeArticleVector(art)
            }
            art.id to cosineSimilarity(queryVec, vec)
        }

        return fuseReciprocalRank(
            bm25Scores = bm25Scores.filterKeys { id -> uniqueArticles.any { it.id == id } },
            cosineSimilarities = vectorPairs.toMap()
        )
    }

    private fun runMiniLmOnnx(
        env: OrtEnvironment,
        session: OrtSession,
        text: String
    ): FloatArray {
        val tokens = tokenizeForMiniLm(text, vocabMap, MAX_SEQ_LEN)
        val seqLen = tokens.size.toLong()
        val attentionMask = LongArray(tokens.size) { 1L }
        val tokenTypeIds = LongArray(tokens.size) { 0L }

        val inputNames = session.inputNames
        val feeds = mutableMapOf<String, OnnxTensor>()
        val shape = longArrayOf(1L, seqLen)
        try {
            if ("input_ids" in inputNames) {
                feeds["input_ids"] = OnnxTensor.createTensor(env, LongBuffer.wrap(tokens), shape)
            }
            if ("attention_mask" in inputNames) {
                feeds["attention_mask"] = OnnxTensor.createTensor(env, LongBuffer.wrap(attentionMask), shape)
            }
            if ("token_type_ids" in inputNames) {
                feeds["token_type_ids"] = OnnxTensor.createTensor(env, LongBuffer.wrap(tokenTypeIds), shape)
            }
            session.run(feeds).use { result ->
                val raw = result[0].value
                val pooled = when (raw) {
                    is Array<*> -> {
                        val firstBatch = raw.firstOrNull()
                        when (firstBatch) {
                            is Array<*> -> meanPool(firstBatch)
                            is FloatArray -> firstBatch.copyOf()
                            else -> throw IllegalStateException("Forma de salida ONNX no soportada")
                        }
                    }
                    else -> throw IllegalStateException("Forma de salida ONNX no soportada")
                }
                return l2Normalize(pooled)
            }
        } finally {
            feeds.values.forEach { runCatching { it.close() } }
        }
    }

    private fun meanPool(seqMatrix: Array<*>): FloatArray {
        val firstRow = seqMatrix.firstOrNull() as? FloatArray ?: return FloatArray(HASH_DIMENSION)
        val dim = firstRow.size
        val acc = FloatArray(dim)
        var count = 0
        for (row in seqMatrix) {
            val f = row as? FloatArray ?: continue
            for (i in 0 until minOf(dim, f.size)) acc[i] += f[i]
            count++
        }
        if (count > 0) {
            val inv = 1f / count.toFloat()
            for (i in acc.indices) acc[i] *= inv
        }
        return acc
    }

    private fun assetExists(ctx: Context, path: String): Boolean {
        val dir = path.substringBeforeLast('/', "")
        val name = path.substringAfterLast('/')
        return runCatching { ctx.assets.list(dir)?.contains(name) == true }.getOrDefault(false)
    }

    private fun loadVocab(lines: List<String>): Map<String, Long> {
        // Vocabulario gigante = no es un vocab.txt de MiniLM: se rechaza
        // entero en vez de cargarlo en memoria.
        if (lines.size > MAX_VOCAB_LINES) return emptyMap()
        val map = HashMap<String, Long>(lines.size.coerceAtLeast(16))
        lines.forEachIndexed { idx, token ->
            val clean = token.trim().take(64)
            if (clean.isNotEmpty()) map[clean] = idx.toLong()
        }
        return map
    }

    private fun tokenizeForMiniLm(text: String, vocab: Map<String, Long>?, maxLen: Int): LongArray {
        val words = CompressionUtil.normalizeText(text)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() }
            .take((maxLen - 2).coerceAtLeast(1))
        val ids = ArrayList<Long>(words.size + 2)
        ids.add(vocab?.get("[CLS]") ?: 101L)
        for (w in words) {
            ids.add(vocab?.get(w) ?: vocab?.get("[UNK]") ?: 100L)
        }
        ids.add(vocab?.get("[SEP]") ?: 102L)
        return ids.toLongArray()
    }

    fun close() {
        synchronized(this) {
            runCatching { ortSession?.close() }
            ortSession = null
            ortEnv = null
            vocabMap = null
            onnxInitialized = false
        }
    }

    companion object {
        const val ONNX_MODEL_FILENAME = "all-MiniLM-L6-v2.onnx"
        const val VOCAB_FILENAME = "vocab.txt"
        const val ONNX_MODEL_ID = "onnx-minilm-l6-v2"
        const val HASH_MODEL_ID = "local-hash-ngram-128-v1"
        const val HASH_DIMENSION = 128
        private const val MAX_SEQ_LEN = 96
        private const val MAX_MODEL_BYTES = 256L * 1024L * 1024L
        private const val MAX_VOCAB_BYTES = 8L * 1024L * 1024L
        private const val MAX_VOCAB_LINES = 120_000
        private const val RRF_K = 60.0

        /**
         * Deterministic signed feature-hashing dense embedding combining word tokens
         * and character 3-grams, L2-normalized for cosine similarity.
         */
        fun computeHashedEmbedding(text: String, dimension: Int = HASH_DIMENSION): FloatArray {
            val vector = FloatArray(dimension.coerceIn(8, 4096))
            val norm = CompressionUtil.normalizeText(text)
            val tokens = CompressionUtil.tokenize(norm)
            if (tokens.isEmpty()) return vector

            for (tok in tokens) {
                addSignedHash(vector, "w:$tok", 1.8f)
                if (tok.length >= 4) {
                    for (i in 0..tok.length - 3) {
                        addSignedHash(vector, "g:${tok.substring(i, i + 3)}", 0.55f)
                    }
                }
            }
            return l2Normalize(vector)
        }

        private fun addSignedHash(vec: FloatArray, feature: String, weight: Float) {
            val h = fnv1a32(feature)
            val idx = (h and 0x7FFFFFFF) % vec.size
            val sign = if ((h and 1) == 0) 1f else -1f
            vec[idx] += sign * weight
        }

        private fun fnv1a32(value: String): Int {
            var hash = -0x7ee3623b // 0x811c9dc5
            for (ch in value) {
                hash = hash xor ch.code
                hash *= 0x01000193
            }
            return hash
        }

        fun l2Normalize(vec: FloatArray): FloatArray {
            var sumSq = 0.0
            for (v in vec) sumSq += (v * v).toDouble()
            val norm = sqrt(sumSq).toFloat()
            if (!norm.isFinite()) return FloatArray(vec.size)
            if (norm <= 1e-6f) return vec
            val inv = 1f / norm
            return FloatArray(vec.size) { vec[it] * inv }
        }

        fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
            // Dimensiones distintas = modelos distintos: comparar el
            // prefijo daría similitudes falsas entre hash y MiniLM.
            if (a.size != b.size || a.isEmpty()) return 0f
            val len = a.size
            var dot = 0.0
            var na = 0.0
            var nb = 0.0
            for (i in 0 until len) {
                dot += a[i] * b[i]
                na += a[i] * a[i]
                nb += b[i] * b[i]
            }
            val denom = sqrt(na * nb)
            if (!denom.isFinite() || denom <= 1e-6 || !dot.isFinite()) return 0f
            return (dot / denom).toFloat().coerceIn(-1f, 1f)
        }

        /**
         * Reciprocal Rank Fusion (RRF) combining BM25 lexical rank and vector cosine rank.
         */
        fun fuseReciprocalRank(
            bm25Scores: Map<Long, Double>,
            cosineSimilarities: Map<Long, Float>,
            bm25Weight: Double = 0.60,
            vectorWeight: Double = 0.40
        ): List<HybridRankEntry> {
            val allIds = (bm25Scores.keys + cosineSimilarities.keys).distinct()
            if (allIds.isEmpty()) return emptyList()

            val safeBm25Weight = bm25Weight.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.60
            val safeVectorWeight = vectorWeight.takeIf { it.isFinite() }?.coerceIn(0.0, 1.0) ?: 0.40
            fun bm25Of(id: Long): Double =
                bm25Scores[id]?.takeIf { it.isFinite() } ?: 0.0
            fun simOf(id: Long): Float =
                cosineSimilarities[id]?.takeIf { it.isFinite() } ?: 0f
            val bm25Order = allIds
                .sortedByDescending { bm25Of(it) }
                .withIndex()
                .associate { it.value to (it.index + 1) }
            val vecOrder = allIds
                .sortedByDescending { simOf(it) }
                .withIndex()
                .associate { it.value to (it.index + 1) }

            return allIds.map { id ->
                val bRank = bm25Order.getValue(id)
                val vRank = vecOrder.getValue(id)
                val bScore = bm25Of(id)
                val vSim = simOf(id)
                val rrf = (if (bScore > 0.0) safeBm25Weight / (RRF_K + bRank) else 0.0) +
                    (if (vSim > 0.08f) safeVectorWeight / (RRF_K + vRank) else 0.0)
                HybridRankEntry(
                    articleId = id,
                    bm25Rank = bRank,
                    vectorRank = vRank,
                    cosineSimilarity = vSim,
                    rrfScore = rrf
                )
            }.sortedByDescending { it.rrfScore }
        }

        fun encodeVectorBase64(vec: FloatArray): String {
            val buffer = ByteBuffer.allocate(vec.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (v in vec) buffer.putFloat(v)
            return Base64.encodeToString(buffer.array(), Base64.NO_WRAP)
        }

        fun decodeVectorBase64(encoded: String): FloatArray {
            return runCatching {
                // Tope de dimensión: un vector corrupto/importado no debe
                // asignar memoria sin límite ni meter NaN en el ranking.
                if (encoded.length > MAX_VECTOR_BASE64_CHARS) return@runCatching FloatArray(0)
                val bytes = Base64.decode(encoded, Base64.NO_WRAP)
                if (bytes.size % 4 != 0) return@runCatching FloatArray(0)
                val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                val count = bytes.size / 4
                val vec = FloatArray(count) { buffer.float }
                if (vec.any { !it.isFinite() }) FloatArray(0) else vec
            }.getOrDefault(FloatArray(0))
        }

        private const val MAX_VECTOR_BASE64_CHARS = 4096 * 4 * 4 / 3 + 16
    }
}
