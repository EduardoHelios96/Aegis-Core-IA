package com.example.domain.ocr

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.domain.security.SafetyEngine
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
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
    private val context: Context,
    private val safetyEngine: SafetyEngine = SafetyEngine()
) {
    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun extractTextFromImage(
        uri: Uri,
        strictShield: Boolean = true
    ): Result<OcrExtractionResult> = withContext(Dispatchers.IO) {
        runCatching {
            val fileName = resolveDisplayName(uri)
            val inputImage = InputImage.fromFilePath(context, uri)
            val visionText = suspendCancellableCoroutine { cont ->
                recognizer.process(inputImage)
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
                extractedText = if (evaluation.isAllowed) {
                    evaluation.sanitizedText.ifBlank { rawText.take(6_000) }
                } else "",
                blockCount = visionText.textBlocks.size,
                piiRedactedCount = evaluation.piiCount,
                injectionBlocked = !evaluation.isAllowed,
                safetyReason = evaluation.reason
            )
        }
    }

    fun isImageUri(uri: Uri): Boolean {
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty().lowercase()
        if (mime.startsWith("image/")) return true
        val lower = uri.toString().lowercase()
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
            lower.endsWith(".png") || lower.endsWith(".webp") || lower.endsWith(".bmp")
    }

    private fun resolveDisplayName(uri: Uri): String {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "captura_ocr.png"
    }

    fun close() {
        runCatching { recognizer.close() }
    }
}
