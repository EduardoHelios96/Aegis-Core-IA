package com.example.domain.ocr

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.domain.security.SafetyEngine
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import android.graphics.BitmapFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class OcrExtractionResult(
    val uri: Uri,
    val fileName: String,
    val extractedText: String,
    val blockCount: Int,
    val piiRedactedCount: Int,
    val injectionBlocked: Boolean,
    val safetyReason: String = ""
)

/**
 * Motor de ingesta multimodal 100% OFFLINE basado en ML Kit Text Recognition.
 *
 * - Extrae texto de imágenes o capturas seleccionadas desde el botón de clip del chat
 *   o compartidas hacia Aegis Core mediante `ACTION_SEND`.
 * - Pasa el texto extraído por [SafetyEngine] antes de devolverlo a la UI o indexarlo en Room FTS5.
 */
class OcrIngestionEngine(
    context: Context,
    private val safetyEngine: SafetyEngine = SafetyEngine()
) {
    // Nunca retener la Activity que crea el motor.
    private val context: Context = context.applicationContext

    @Volatile
    private var recognizerInstance: com.google.mlkit.vision.text.TextRecognizer? = null

    // Creación/cierre sincronizados: dos corrutinas (o close() durante un
    // OCR) no deben crear dos clientes ni cerrar el que se está creando.
    private fun recognizer(): com.google.mlkit.vision.text.TextRecognizer =
        synchronized(this) {
            recognizerInstance ?: TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                .also { recognizerInstance = it }
        }

    suspend fun extractTextFromImage(
        uri: Uri,
        strictShield: Boolean = true
    ): Result<OcrExtractionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = resolveDisplayName(uri)
            checkImageSize(uri)
            val inputImage = InputImage.fromFilePath(context, uri)
            val visionText = suspendCancellableCoroutine { cont ->
                recognizer().process(inputImage)
                    .addOnSuccessListener { result ->
                        if (cont.isActive) cont.resume(result)
                    }
                    .addOnFailureListener { error ->
                        if (cont.isActive) cont.resumeWithException(error)
                    }
            }

            val rawText = visionText.text.trim()
            if (rawText.isBlank()) {
                throw IllegalStateException("No se detectó texto legible en la imagen seleccionada.")
            }

            val evaluation = safetyEngine.evaluateInput(
                rawText = rawText.take(8_000),
                strictShield = strictShield,
                redactPii = true
            )

            OcrExtractionResult(
                uri = uri,
                fileName = fileName,
                // Fail-closed: sin fallback al texto crudo sin redactar.
                extractedText = if (evaluation.isAllowed) evaluation.sanitizedText else "",
                blockCount = visionText.textBlocks.size,
                piiRedactedCount = evaluation.piiCount,
                injectionBlocked = !evaluation.isAllowed,
                safetyReason = evaluation.reason
            )
        }.onFailure { if (it is CancellationException) throw it }
    }

    /** Evita decodificar imágenes gigantes (OOM) en ML Kit. */
    private fun checkImageSize(uri: Uri) {
        val sizeBytes = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else -1L
                } ?: -1L
        }.getOrDefault(-1L)
        if (sizeBytes > MAX_IMAGE_BYTES) {
            throw IllegalStateException("La imagen es demasiado grande para OCR (máximo 20 MB).")
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
        }
        if (bounds.outWidth > MAX_IMAGE_DIMENSION || bounds.outHeight > MAX_IMAGE_DIMENSION) {
            throw IllegalStateException("La imagen es demasiado grande para OCR (máximo $MAX_IMAGE_DIMENSION px por lado).")
        }
    }

    fun isImageUri(uri: Uri): Boolean {
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty().lowercase()
        if (mime.startsWith("image/")) return true
        val lower = uri.toString().lowercase()
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
            lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".bmp") ||
            lower.endsWith(".heic") || lower.endsWith(".heif")
    }

    private fun resolveDisplayName(uri: Uri): String {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
                }
        }.getOrNull()?.takeIf { it.isNotBlank() }?.take(120) ?: "captura_ocr.png"
    }

    fun close() {
        // Tras close() el motor puede reutilizarse: el siguiente uso crea otro cliente.
        synchronized(this) {
            runCatching { recognizerInstance?.close() }
            recognizerInstance = null
        }
    }

    private companion object {
        const val MAX_IMAGE_BYTES = 20L * 1024 * 1024
        const val MAX_IMAGE_DIMENSION = 8_192
    }
}
