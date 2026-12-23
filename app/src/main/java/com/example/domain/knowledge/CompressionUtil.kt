package com.example.domain.knowledge

import android.util.Base64
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.text.Normalizer
import java.util.zip.Deflater
import java.util.zip.Inflater
import kotlin.math.abs
import kotlin.math.ln

data class CompressedBundle(
    val base64Data: String,
    val originalBytes: Int,
    val compressedBytes: Int,
    val ratioPercent: Int
)

object CompressionUtil {
    // Nota: "nombre", "resumen", "online", "offline", "modo" y "buscar" NO son
    // stopwords a propósito: son términos reales de consulta ("modo offline",
    // "buscar resumen", "cuál es tu nombre") y filtrarlos dañaba el ranking.
    private val spanishStopWords = setOf(
        // Spanish function words
        "de", "la", "que", "el", "en", "y", "a", "los", "del", "se", "las", "por", "un",
        "para", "con", "no", "una", "su", "al", "lo", "como", "mas", "pero", "sus", "le",
        "ya", "o", "este", "si", "porque", "esta", "entre", "cuando", "muy", "sin", "sobre",
        "es", "son", "me", "mi", "tu", "te", "qué", "cómo", "cuál", "cuáles", "dónde",
        "que", "cual", "cuales", "como", "donde", "quien", "quienes", "cuanto", "cuanta",
        "cuantos", "cuantas", "llamas", "llamo", "eres", "soy", "dices", "dijiste",
        "resumelo", "resumeme", "resumir", "explicalo", "explicar", "mejor",
        "detalles", "detalle", "anterior", "antes", "ultimo", "ultima", "mas", "menos",
        "todo", "todos", "toda", "todas", "algo", "nada", "unos", "unas", "ese", "esa",
        "eso", "esto", "estos", "estas", "aqui", "alli", "alla", "hay", "fue", "era",
        "ser", "estar", "esta", "estan", "tener", "tiene", "tienen", "hacer", "hace",
        "puede", "puedes", "puedo", "quiero", "necesito", "dime", "dame", "muestra",
        "muestrame", "explica", "explicame", "habla", "hablame", "acerca", "buscame",
        "busca", "encuentra", "encontrar", "aprende", "aprender", "indexa",
        "indexar", "activa", "activar", "desactiva", "desactivar", "pasa", "pasar",
        "internet", "ve", "ir", "hola", "hey", "buenas",
        "buenos", "dias", "tardes", "noches", "gracias", "adios", "chao", "favor",
        // English common stopwords
        "the", "is", "are", "was", "were", "and", "or", "of", "to", "in", "for", "on",
        "with", "about", "what", "how", "why", "who", "where", "when", "can", "you",
        "me", "my", "please", "hello", "hi", "thanks", "bye", "tell"
    )

    fun compress(text: String): CompressedBundle {
        val inputBytes = text.toByteArray(StandardCharsets.UTF_8)
        val deflater = Deflater(Deflater.BEST_COMPRESSION)
        try {
            deflater.setInput(inputBytes)
            deflater.finish()

            val outputStream = ByteArrayOutputStream(inputBytes.size.coerceAtLeast(32))
            val buffer = ByteArray(1024)
            while (!deflater.finished()) {
                val count = deflater.deflate(buffer)
                // Sin progreso no se itera para siempre.
                if (count == 0) break
                outputStream.write(buffer, 0, count)
            }
            return finishBundle(inputBytes, outputStream)
        } finally {
            deflater.end()
        }
    }

    private fun finishBundle(
        inputBytes: ByteArray,
        outputStream: ByteArrayOutputStream
    ): CompressedBundle {

        val compressed = outputStream.toByteArray()
        val encoded = Base64.encodeToString(compressed, Base64.NO_WRAP)
        val orig = inputBytes.size.coerceAtLeast(1)
        val comp = compressed.size
        val savings = (((orig - comp).toFloat() / orig.toFloat()) * 100f).toInt().coerceIn(0, 95)
        return CompressedBundle(
            base64Data = encoded,
            originalBytes = orig,
            compressedBytes = comp,
            ratioPercent = savings
        )
    }

    fun decompress(base64Data: String): String {
        // Tope anti zip-bomb: un payload importado/corrupto no debe
        // descomprimir sin límite hasta agotar la memoria.
        if (base64Data.length > MAX_BASE64_CHARS) return ""
        var inflater: Inflater? = null
        return try {
            val input = Base64.decode(base64Data, Base64.NO_WRAP)
            val inf = Inflater().also { inflater = it }
            inf.setInput(input)

            val outputStream = ByteArrayOutputStream(minOf(input.size * 2, 8192))
            val buffer = ByteArray(1024)
            while (!inf.finished()) {
                val count = inf.inflate(buffer)
                // Sin progreso (needsInput, needsDictionary o payload
                // corrupto) seguir iterando sería un bucle infinito que
                // cuelga el hilo: se corta y se devuelve lo descomprimido.
                if (count == 0) break
                if (outputStream.size() + count > MAX_DECOMPRESSED_BYTES) {
                    outputStream.write(buffer, 0, MAX_DECOMPRESSED_BYTES - outputStream.size())
                    break
                }
                outputStream.write(buffer, 0, count)
            }
            String(outputStream.toByteArray(), StandardCharsets.UTF_8)
        } catch (_: Exception) {
            ""
        } finally {
            inflater?.end()
        }
    }

    private const val MAX_DECOMPRESSED_BYTES = 1_000_000
    private const val MAX_BASE64_CHARS = 2_000_000

    fun normalizeText(raw: String): String {
        val normalized = Normalizer.normalize(raw.take(100_000).lowercase(), Normalizer.Form.NFD)
        return normalized.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
    }

    fun tokenize(text: String): List<String> {
        // Tope de entrada: tokenizar un texto enorme en cada búsqueda
        // bloqueaba el hilo; para indexar/buscar bastan los primeros KB.
        return normalizeText(text.take(24_000))
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.length >= 2 && it !in spanishStopWords }
    }

    private fun tokensMatch(queryToken: String, docToken: String): Boolean {
        if (docToken == queryToken) return true
        // Strict stem-like prefix match only for meaningful words (>= 5 chars) to prevent false positives
        if (queryToken.length >= 5 && docToken.length >= 5) {
            val diff = abs(docToken.length - queryToken.length)
            if (diff <= 3 && (docToken.startsWith(queryToken) || queryToken.startsWith(docToken))) {
                return true
            }
        }
        return false
    }

    private fun phraseContainsWord(normalizedText: String, token: String): Boolean {
        // Búsqueda manual de palabra completa: compilar un Regex por token
        // y por ficha era el coste dominante del ranking local.
        if (token.isEmpty()) return false
        var from = 0
        while (true) {
            val idx = normalizedText.indexOf(token, from)
            if (idx < 0) return false
            val beforeOk = idx == 0 || !normalizedText[idx - 1].isLetterOrDigit()
            val end = idx + token.length
            val afterOk = end >= normalizedText.length || !normalizedText[end].isLetterOrDigit()
            if (beforeOk && afterOk) return true
            from = idx + 1
        }
    }

    fun buildIndexString(title: String, summary: String, body: String, tags: List<String>): String {
        val all = tokenize("$title $title ${tags.joinToString(" ")} $summary $body")
        return all.distinct().take(140).joinToString(" ")
    }

    /**
     * Strict BM25-inspired local relevance scorer with word-boundary matching
     * to eliminate spurious matches like "hola" or "deshidratación".
     */
    fun scoreBm25(
        query: String,
        title: String,
        tagsCsv: String,
        indexTokens: String,
        summary: String,
        totalDocs: Int,
        docFrequencyProvider: (String) -> Int
    ): Double {
        val qTokens = tokenize(query).distinct().take(32)
        if (qTokens.isEmpty()) return 0.0

        val titleNorm = normalizeText(title)
        val tagsNorm = normalizeText(tagsCsv)
        val summaryNorm = normalizeText(summary)
        val docTokens = indexTokens.take(8_000).split(" ").filter { it.isNotBlank() }.take(500)
        val docLen = docTokens.size.coerceAtLeast(1)
        val avgDl = 48.0
        val k1 = 1.4
        val b = 0.72

        var matchedQueryTerms = 0
        var score = 0.0
        for (qt in qTokens) {
            val tf = docTokens.count { tokensMatch(qt, it) }
            val inTitle = if (phraseContainsWord(titleNorm, qt)) 4.0 else 0.0
            val inTags = if (phraseContainsWord(tagsNorm, qt)) 2.6 else 0.0
            val inSummary = if (phraseContainsWord(summaryNorm, qt)) 1.3 else 0.0
            if (tf == 0 && inTitle == 0.0 && inTags == 0.0 && inSummary == 0.0) continue

            matchedQueryTerms++
            val df = docFrequencyProvider(qt).coerceAtLeast(1)
            val idf = ln(((totalDocs - df + 0.5) / (df + 0.5)) + 1.0).coerceAtLeast(0.25)
            val bm25Tf = if (tf > 0) {
                (tf * (k1 + 1.0)) / (tf + k1 * (1.0 - b + b * (docLen / avgDl)))
            } else {
                0.0
            }
            score += idf * (bm25Tf + inTitle + inTags + inSummary)
        }

        // Coverage factor rewards docs matching most meaningful query terms
        val coverage = matchedQueryTerms.toDouble() / qTokens.size.toDouble()
        return if (matchedQueryTerms == 0) 0.0 else score * (0.45 + 0.55 * coverage)
    }

    /**
     * Prevents spurious single-word FTS5 hits: requires at least 2 distinct relevant query
     * tokens matching the article, OR a strong direct title match when the query is 1 token
     * (or explicitly matches the article title word-boundary).
     */
    fun hasMinimumLocalMatch(
        query: String,
        title: String,
        tagsCsv: String,
        indexTokens: String,
        summary: String,
        score: Double
    ): Boolean {
        if (score < MIN_RELEVANCE_THRESHOLD) return false
        val qTokens = tokenize(query).distinct().take(32)
        if (qTokens.isEmpty()) return false

        val titleNorm = normalizeText(title)
        val tagsNorm = normalizeText(tagsCsv)
        val summaryNorm = normalizeText(summary)
        val docTokens = indexTokens.take(8_000).split(" ").filter { it.isNotBlank() }.take(500)

        var matchedCount = 0
        var titleMatchedCount = 0
        for (qt in qTokens) {
            val inTitle = phraseContainsWord(titleNorm, qt)
            val inTags = phraseContainsWord(tagsNorm, qt)
            val inSummary = phraseContainsWord(summaryNorm, qt)
            val inBody = docTokens.any { tokensMatch(qt, it) }
            if (inTitle) titleMatchedCount++
            if (inTitle || inTags || inSummary || inBody) matchedCount++
        }

        if (matchedCount >= 2) return true
        // Single-token queries must match the title directly (strong exact title match)
        if (qTokens.size == 1 && titleMatchedCount >= 1) return true
        // Multi-token queries with only 1 match require an unambiguous strong title hit
        val normalizedQuery = normalizeText(query).trim()
        return normalizedQuery.length >= 4 && titleNorm.contains(normalizedQuery)
    }

    const val MIN_RELEVANCE_THRESHOLD: Double = 2.6

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format("%.1f KB", safe / 1024.0)
            safe < 1024L * 1024L * 1024L ->
                String.format("%.2f MB", safe / (1024.0 * 1024.0))
            else -> String.format("%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
        }
    }
}
