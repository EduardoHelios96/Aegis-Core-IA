package com.example.domain.files

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.model.AttachedFileSummary
import com.example.domain.security.SafetyEngine
import com.example.domain.web.PublicKnowledgeClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

/**
 * 100% Offline Universal File Reader Engine.
 * Supports .txt, .md, .csv, .json, .html, .pdf, .docx, .xlsx and images
 * using zero-permission Android SAF URIs + pure Kotlin/Android APIs.
 * Every extracted text payload passes through SafetyEngine to catch hidden prompt injections.
 */
class FileReaderEngine(
    context: Context,
    private val safetyEngine: SafetyEngine
) {
    private val context: Context = context.applicationContext
    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            // Redirecciones MANUALES y revalidadas: seguirlas a ciegas
            // permitía que una URL pública redirigiera a la red local
            // (192.168.x.x, localhost) saltándose la validación SSRF.
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    /**
     * Fetches and extracts plain readable text from an http/https URL safely on Dispatchers.IO.
     * Enforces scheme check, 1 MB cap, HTML tag stripping, and SafetyEngine prompt-injection scan.
     */
    suspend fun fetchUrlContent(url: String, strictShield: Boolean = true): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cleanUrl = url.trim()
                if (!cleanUrl.startsWith("http://", ignoreCase = true) &&
                    !cleanUrl.startsWith("https://", ignoreCase = true)
                ) {
                    throw IllegalArgumentException("Solo se permiten URLs con esquema http:// o https://.")
                }
                val extracted = executeWithExponentialBackoff(maxRetries = 2) {
                    var currentUrl = cleanUrl
                    var redirects = 0
                    var resultText: String? = null
                    while (resultText == null) {
                        // SSRF: solo hosts públicos, sin credenciales embebidas
                        // y sin resolver a direcciones privadas/locales. Se
                        // revalida en cada redirección.
                        if (!PublicKnowledgeClient.isSafePublicHttpUrl(currentUrl) ||
                            resolvesToPrivateAddress(currentUrl)
                        ) {
                            throw IllegalArgumentException(
                                "Esa URL apunta a una dirección local o privada y no la descargo por seguridad."
                            )
                        }
                        val request = Request.Builder()
                            .url(currentUrl)
                            .header("User-Agent", "AegisCore-Android/1.0")
                            .header("Accept", "text/html,text/plain,application/json;q=0.9,*/*;q=0.5")
                            .build()
                        httpClient.newCall(request).execute().use { response ->
                            if (response.code in REDIRECT_HTTP_CODES) {
                                val location = response.header("Location")?.trim().orEmpty()
                                if (location.isBlank() || redirects >= MAX_REDIRECTS) {
                                    throw IllegalStateException("La URL redirige demasiadas veces o sin destino válido.")
                                }
                                val next = URI(currentUrl).resolve(location).toString()
                                if (currentUrl.startsWith("https://", ignoreCase = true) &&
                                    next.startsWith("http://", ignoreCase = true)
                                ) {
                                    throw IllegalStateException("La URL intenta bajar de https a http y no la sigo por seguridad.")
                                }
                                currentUrl = next
                                redirects++
                            } else {
                                if (response.code in TRANSIENT_HTTP_CODES) {
                                    throw IOException("HTTP ${response.code} transitorio al consultar la URL.")
                                }
                                if (!response.isSuccessful) {
                                    throw IllegalStateException("HTTP ${response.code} al descargar la URL.")
                                }
                                val body = response.body ?: throw IllegalStateException("La URL devolvió un cuerpo vacío.")
                                val contentType = body.contentType()?.toString().orEmpty().lowercase()
                                if (contentType.isNotBlank() &&
                                    !contentType.startsWith("text/") &&
                                    !contentType.contains("json") &&
                                    !contentType.contains("xml")
                                ) {
                                    throw IllegalStateException("Esa URL no devuelve texto legible.")
                                }
                                val bytes = body.byteStream().use { stream ->
                                    readBytesCapped(stream, maxBytes = 1024 * 1024)
                                }
                                val raw = String(bytes, StandardCharsets.UTF_8)
                                val text = when {
                                    contentType.contains("html") || raw.contains("<html", ignoreCase = true) -> stripHtml(raw)
                                    else -> raw.replace(Regex("\\s+"), " ").trim()
                                }
                                if (text.isBlank()) {
                                    throw IllegalStateException("No se encontró texto legible en la URL.")
                                }
                                resultText = text
                            }
                        }
                    }
                    resultText!!
                }
                val safety = safetyEngine.evaluateInput(
                    rawText = extracted.take(6500),
                    strictShield = strictShield,
                    redactPii = true
                )
                if (!safety.isAllowed) {
                    throw IllegalStateException("Contenido externo bloqueado por SafetyEngine: ${safety.reason}")
                }
                // Fail-closed: si el saneado queda vacío no se devuelve el texto crudo.
                safety.sanitizedText.ifBlank {
                    throw IllegalStateException("El contenido de la URL quedó bloqueado por seguridad.")
                }
            }.onFailure { if (it is CancellationException) throw it }
        }

    private suspend fun <T> executeWithExponentialBackoff(
        maxRetries: Int = 2,
        initialDelayMs: Long = 1000L,
        maxDelayMs: Long = 4000L,
        block: () -> T
    ): T {
        var lastError: Throwable? = null
        var backoffMs = initialDelayMs
        for (attempt in 0..maxRetries) {
            try {
                return block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                lastError = e
                val isTransient = e is SocketTimeoutException ||
                    (e is IOException && (e.message.orEmpty().contains("transitorio", true) ||
                        e.message.orEmpty().contains("timeout", true) ||
                        e.message.orEmpty().contains("reset", true) ||
                        e.message.orEmpty().contains("eof", true)))
                if (!isTransient || attempt >= maxRetries) throw e
                delay(backoffMs.coerceAtMost(maxDelayMs))
                backoffMs = (backoffMs * 2L).coerceAtMost(maxDelayMs)
            }
        }
        throw lastError ?: IOException("Error de red tras reintentos.")
    }

    /** DNS del host no debe caer en red privada/local (fail-closed). */
    private fun resolvesToPrivateAddress(rawUrl: String): Boolean = try {
        val host = URI(rawUrl).host ?: return true
        InetAddress.getAllByName(host).any { addr ->
            addr.isLoopbackAddress || addr.isSiteLocalAddress ||
                addr.isLinkLocalAddress || addr.isAnyLocalAddress ||
                addr.isMulticastAddress
        }
    } catch (_: Exception) {
        true
    }

    private companion object {
        val TRANSIENT_HTTP_CODES = setOf(429, 502, 503, 504)
        val REDIRECT_HTTP_CODES = setOf(301, 302, 303, 307, 308)
        const val MAX_REDIRECTS = 3
        const val MAX_ZIP_ENTRIES = 200
    }

    suspend fun readUriOffline(uri: Uri, strictShield: Boolean = true): Result<AttachedFileSummary> =
        withContext(Dispatchers.IO) {
            runCatching {
                val (fileName, reportedSize) = queryMeta(uri)
                val ext = fileName.substringAfterLast('.', "").lowercase()
                val mime = context.contentResolver.getType(uri).orEmpty().lowercase()

                if (reportedSize > 8L * 1024 * 1024) {
                    throw IllegalStateException("El archivo es demasiado grande para leerlo aquí (máximo 8 MB).")
                }
                val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                    readBytesCapped(stream, maxBytes = 8 * 1024 * 1024, failIfTruncated = true)
                } ?: throw IllegalStateException("No se pudo abrir el archivo seleccionado.")

                val actualSize = maxOf(reportedSize, bytes.size.toLong())

                val (rawText, details) = when {
                    ext in listOf("txt", "md", "log") -> {
                        val txt = String(bytes, StandardCharsets.UTF_8)
                        val lines = txt.lines().size
                        val words = txt.split(Regex("\\s+")).count { it.isNotBlank() }
                        txt to "$lines líneas · $words palabras"
                    }
                    ext == "csv" -> {
                        val txt = String(bytes, StandardCharsets.UTF_8)
                        val rows = txt.lines().filter { it.isNotBlank() }
                        val cols = rows.firstOrNull()?.split(',', ';')?.size ?: 0
                        val preview = rows.take(18).joinToString("\n")
                        preview to "${rows.size} filas · $cols columnas"
                    }
                    ext == "json" -> {
                        val txt = String(bytes, StandardCharsets.UTF_8)
                        val info = summarizeJson(txt)
                        txt.take(6000) to info
                    }
                    ext in listOf("html", "htm") -> {
                        val html = String(bytes, StandardCharsets.UTF_8)
                        val stripped = stripHtml(html)
                        stripped to "HTML limpio (${stripped.length} caracteres)"
                    }
                    ext == "docx" -> {
                        val docText = extractZipXmlText(bytes, targetEntryPrefix = "word/document.xml")
                        val words = docText.split(Regex("\\s+")).count { it.isNotBlank() }
                        docText.ifBlank { "Documento DOCX vacío o protegido." } to "DOCX extraído · $words palabras"
                    }
                    ext == "xlsx" -> {
                        val xlsxText = extractXlsxStrings(bytes)
                        val lines = xlsxText.lines().count { it.isNotBlank() }
                        xlsxText.ifBlank { "Hoja XLSX sin texto compartido." } to "XLSX extraído · $lines celdas/entradas"
                    }
                    ext == "pdf" -> {
                        val pageCount = countPdfPages(uri)
                        val extracted = extractPdfTextBestEffort(bytes)
                        val info = "PDF · $pageCount página(s)" + if (extracted.length > 40) " · texto detectado" else " · vista estructural"
                        (extracted.ifBlank {
                            "PDF de $pageCount página(s) sin texto extraíble con el lector local (puede ser escaneado como imagen). No invento su contenido: prueba con la cámara/OCR si necesitas leerlo."
                        }) to info
                    }
                    mime.startsWith("image/") || ext in listOf("png", "jpg", "jpeg", "webp") -> {
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                        val dims = if (opts.outWidth > 0 && opts.outHeight > 0) {
                            "${opts.outWidth}×${opts.outHeight} px"
                        } else {
                            "dimensiones no legibles"
                        }
                        val text = "Imagen adjunta ($dims, formato ${ext.uppercase().ifBlank { "IMG" }}). " +
                            "Solo leí sus dimensiones en el teléfono; no analicé su contenido. Usa OCR si quieres extraer el texto que se ve en ella."
                        text to "Imagen · $dims"
                    }
                    else -> {
                        // Safe UTF-8 fallback for unknown text files
                        val fallback = String(bytes, StandardCharsets.UTF_8)
                            .filter { it == '\n' || it == '\r' || it == '\t' || it.code in 32..126 || it.code >= 160 }
                        if (fallback.isNotBlank()) {
                            fallback.take(4000) to "Lectura genérica UTF-8 (${ext.ifBlank { "bin" }})"
                        } else {
                            "Archivo '$fileName' (${bytes.size} bytes) leído en contenedor local. Formato no textual." to "Binario · ${ext.uppercase()}"
                        }
                    }
                }

                // Security guardrail scan against prompt injections inside documents
                val safety = safetyEngine.evaluateInput(
                    rawText = rawText.take(6000),
                    strictShield = strictShield,
                    redactPii = true
                )
                // Fail-closed: bloqueado = sin texto extraído (antes se devolvía el crudo).
                val safeText = if (safety.isAllowed) safety.sanitizedText else ""
                val summary = if (safety.isAllowed) {
                    buildCompactSummary(safeText, fileName, details)
                } else {
                    "Contenido bloqueado por seguridad: ${safety.reason.ifBlank { "posible inyección de instrucciones en el archivo" }}."
                }

                AttachedFileSummary(
                    fileName = fileName,
                    extension = ext.uppercase().ifBlank { "FILE" },
                    sizeBytes = actualSize,
                    summary = summary,
                    extractedText = safeText.take(4500),
                    statusLabel = when {
                        !safety.isAllowed -> "BLOQUEADO POR SEGURIDAD"
                        safety.promptInjectionDetected -> "SANITIZADO OFFLINE"
                        else -> "LEÍDO OFFLINE"
                    },
                    detailsLine = details,
                    piiRedactedCount = safety.piiCount,
                    injectionBlocked = safety.promptInjectionDetected || !safety.isAllowed
                )
            }.onFailure { if (it is CancellationException) throw it }
        }

    private fun queryMeta(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "archivo"
        var size = -1L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                        cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                }
            }
        return name.filter { it.code >= 32 }.take(160).ifBlank { "archivo" } to size
    }

    private fun readBytesCapped(
        stream: java.io.InputStream,
        maxBytes: Int,
        failIfTruncated: Boolean = false
    ): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (total < maxBytes) {
            val read = stream.read(buf, 0, minOf(buf.size, maxBytes - total))
            if (read <= 0) break
            out.write(buf, 0, read)
            total += read
        }
        if (failIfTruncated && total >= maxBytes && stream.read() != -1) {
            throw IllegalStateException("El archivo es demasiado grande para leerlo aquí (máximo ${maxBytes / (1024 * 1024)} MB).")
        }
        return out.toByteArray()
    }

    private fun summarizeJson(raw: String): String {
        val t = raw.trim()
        return runCatching {
            when {
                t.startsWith("{") -> {
                    val obj = JSONObject(t)
                    "JSON Objeto · ${obj.length()} clave(s)"
                }
                t.startsWith("[") -> {
                    val arr = JSONArray(t)
                    "JSON Lista · ${arr.length()} elemento(s)"
                }
                else -> "JSON · ${raw.length} caracteres"
            }
        }.getOrDefault("JSON (texto plano)")
    }

    private fun stripHtml(html: String): String {
        // Tope previo: las regex de etiquetas sobre MB de HTML sin cerrar
        // pueden volverse cuadráticas y comerse la batería.
        return html.take(300_000)
            .replace(Regex("(?is)<script.*?</script>"), " ")
            .replace(Regex("(?is)<style.*?</style>"), " ")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun extractZipXmlText(zipBytes: ByteArray, targetEntryPrefix: String): String {
        val sb = StringBuilder()
        runCatching {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                var entry = zis.nextEntry
                var entriesSeen = 0
                while (entry != null && entriesSeen < MAX_ZIP_ENTRIES) {
                    entriesSeen++
                    if (entry.name.startsWith(targetEntryPrefix, ignoreCase = true) && entry.name.endsWith(".xml")) {
                        val xmlBytes = readBytesCapped(zis, 1024 * 1024)
                        val xml = String(xmlBytes, StandardCharsets.UTF_8)
                        val text = xml
                            .replace(Regex("</w:p>"), "\n")
                            .replace(Regex("<[^>]+>"), " ")
                            .replace(Regex("\\s+"), " ")
                            .trim()
                        if (text.isNotBlank()) sb.appendLine(text)
                        if (sb.length > 12_000) break
                    }
                    entry = zis.nextEntry
                }
            }
        }
        return sb.toString().trim().take(6000)
    }

    private fun extractXlsxStrings(zipBytes: ByteArray): String {
        val shared = extractZipXmlText(zipBytes, "xl/sharedStrings.xml")
        return if (shared.isNotBlank()) {
            shared.split(" ").filter { it.isNotBlank() }.take(300).joinToString(" · ")
        } else {
            extractZipXmlText(zipBytes, "xl/worksheets/sheet1.xml")
        }
    }

    private fun countPdfPages(uri: Uri): Int {
        return runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    renderer.pageCount
                }
            } ?: 0
        }.getOrDefault(0)
    }

    private fun extractPdfTextBestEffort(bytes: ByteArray): String {
        val rawLatin = String(bytes, StandardCharsets.ISO_8859_1)
        val matches = Regex("\\(([^()]{3,160})\\)\\s*Tj").findAll(rawLatin)
            .map { it.groupValues[1].replace("\\(", "(").replace("\\)", ")").trim() }
            .filter { it.any { c -> c.isLetterOrDigit() } }
            .take(120)
            .toList()
        return matches.joinToString(" ").take(4000)
    }

    private fun buildCompactSummary(text: String, fileName: String, details: String): String {
        val clean = text.replace(Regex("\\s+"), " ").trim()
        return if (clean.length <= 220) {
            clean.ifBlank { "Archivo $fileName listo ($details)." }
        } else {
            clean.take(217) + "..."
        }
    }
}
