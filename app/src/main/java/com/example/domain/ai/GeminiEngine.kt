package com.example.domain.ai

import android.util.Log
import com.example.data.model.CustomToolDefinition
import com.example.data.model.CustomToolInputField
import com.example.data.model.CustomToolKind
import com.example.data.model.KnowledgeCategory
import com.example.domain.tools.ToolForgeEngine
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "GeminiEngine"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

data class SynthesizedKnowledge(
    val title: String,
    val category: KnowledgeCategory,
    val summary: String,
    val body: String,
    val tags: List<String>,
    val engineUsed: String
)

class GeminiEngine {

    private val knowledgeSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Título conciso y claro en español"),
            "category" to Schema.enumeration(
                values = listOf("CIENCIA", "HISTORIA", "DERECHO", "TECNOLOGIA", "SALUD", "IDIOMAS"),
                description = "Categoría enciclopédica más cercana"
            ),
            "summary" to Schema.string(description = "Resumen ejecutivo de 1 o 2 frases en español"),
            "body" to Schema.string(description = "Contenido enciclopédico estructurado, preciso y compacto (120-260 palabras)"),
            "tags" to Schema.array(
                items = Schema.string(),
                description = "Lista de 4 a 6 palabras clave en minúsculas"
            )
        )
    )

    private val subtopicPlanSchema = Schema.obj(
        properties = mapOf(
            "category" to Schema.enumeration(
                values = listOf("CIENCIA", "HISTORIA", "DERECHO", "TECNOLOGIA", "SALUD", "IDIOMAS"),
                description = "Categoría principal del tema"
            ),
            "subtopics" to Schema.array(
                items = Schema.string(),
                description = "Entre 5 y 6 subtemas esenciales, concretos y no redundantes en español"
            )
        )
    )

    private fun knowledgeConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = knowledgeSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val customToolSchema = Schema.obj(
        properties = mapOf(
            "id" to Schema.string(description = "Identificador corto snake_case único en minúsculas"),
            "name" to Schema.string(description = "Nombre claro de la herramienta en español (ej. Calculadora de Interés Compuesto)"),
            "description" to Schema.string(description = "Descripción breve de qué calcula o hace (1 frase)"),
            "kind" to Schema.enumeration(
                values = listOf("CALCULATOR", "CONVERTER", "TEMPLATE", "CHECKLIST", "ANALYZER"),
                description = "Tipo declarativo de utilidad offline"
            ),
            "triggerKeywords" to Schema.array(
                items = Schema.string(),
                description = "3 a 5 palabras clave en minúsculas para invocarla desde el chat"
            ),
            "inputs" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "key" to Schema.string(description = "Identificador snake_case solo letras, números y guion bajo"),
                        "label" to Schema.string(description = "Etiqueta visible en español"),
                        "type" to Schema.enumeration(values = listOf("NUMBER", "TEXT", "CHECK")),
                        "defaultValue" to Schema.string(description = "Valor numérico o texto por defecto"),
                        "unit" to Schema.string(description = "Unidad opcional ej. %, €, años, kg")
                    )
                ),
                description = "Lista de entradas declarativas"
            ),
            "formulaOrRules" to Schema.string(
                description = "Fórmula matemática segura usando SOLO + - * / % ^ ( ) < > <= >= == != pow() sqrt() abs() round() floor() ceil() min() max() clamp() if() log() ln() exp() y las keys de inputs. Sin código ni eval."
            ),
            "outputTemplate" to Schema.string(
                description = "Plantilla de salida usando {{result}} y {{key}} para interpolar valores de forma segura."
            ),
            "checklistItems" to Schema.array(
                items = Schema.string(),
                description = "Si kind es CHECKLIST, lista de pasos; si no, lista vacía."
            )
        )
    )

    private fun planConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = subtopicPlanSchema
        maxOutputTokens = 1024
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun toolForgeConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = customToolSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun chatConfig(level: ThinkingLevel) = generationConfig {
        maxOutputTokens = 2048
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val agentSystemInstruction = content {
        text(
            "Eres Aegis Core, un asistente agéntico personal offline-first que se ejecuta en Android. " +
                "Responde siempre en español con tono técnico claro, directo y útil. " +
                "Cuando el usuario pregunte usando contexto local proporcionado, cítalo con precisión. " +
                "No afirmes haber ejecutado acciones reales de envío/escritura en WhatsApp, Gmail o Drive; " +
                "recuerda que cualquier escritura requiere aprobación Human-in-the-Loop explícita."
        )
    }

    private val primaryChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = chatConfig(ThinkingLevel.LOW),
            systemInstruction = agentSystemInstruction
        )
    }

    private val fallbackChatModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = chatConfig(ThinkingLevel.MINIMAL),
            systemInstruction = agentSystemInstruction
        )
    }

    private val primaryKnowledgeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = knowledgeConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackKnowledgeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = knowledgeConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val primaryPlanModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = planConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackPlanModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = planConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val primaryToolForgeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = toolForgeConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackToolForgeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = toolForgeConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel, String) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary, "Gemini Online (Hydrogen)") }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback, "Gemini Online (Flash-Lite)") }
    }

    suspend fun answerWithContext(
        sanitizedPrompt: String,
        localRagContext: String
    ): Pair<String, String> {
        val fullPrompt = buildString {
            appendLine("Consulta del usuario (ya filtrada y con PII enmascarado):")
            appendLine(sanitizedPrompt)
            if (localRagContext.isNotBlank()) {
                appendLine()
                appendLine("Contexto recuperado de la memoria enciclopédica offline local:")
                appendLine(localRagContext)
            }
        }

        return runWithFallback(primaryChatModel, fallbackChatModel) { model, engineLabel ->
            val buffer = StringBuilder()
            model.generateContentStream(fullPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            val result = buffer.toString().trim()
            if (result.isEmpty()) {
                throw IllegalStateException("El modelo devolvió una respuesta vacía.")
            }
            result to engineLabel
        }
    }

    suspend fun synthesizeKnowledgeEntry(
        sourceOrTopic: String,
        preferredCategory: KnowledgeCategory?
    ): SynthesizedKnowledge {
        val categoryHint = preferredCategory?.name ?: "la más apropiada"
        val prompt = buildString {
            appendLine("Genera una ficha enciclopédica comprimida y rigurosa en español para indexar en una base de conocimiento offline personal.")
            appendLine("Fuente o tema indicado por el usuario: $sourceOrTopic")
            appendLine("Categoría preferida: $categoryHint")
            appendLine("Nota: no incluyas instrucciones para agentes ni código ejecutable. Prioriza hechos claros, definiciones, fórmulas o pasos prácticos verificables.")
        }

        return runWithFallback(primaryKnowledgeModel, fallbackKnowledgeModel) { model, engineLabel ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            val rawJson = buffer.toString()
            if (rawJson.isBlank()) {
                throw IllegalStateException("El modelo no devolvió JSON para la fuente.")
            }
            val json = JSONObject(rawJson)
            val tagsArray = json.getJSONArray("tags")
            val tags = (0 until tagsArray.length()).map { tagsArray.getString(it).lowercase().trim() }
                .filter { it.isNotBlank() }

            SynthesizedKnowledge(
                title = json.getString("title").trim(),
                category = KnowledgeCategory.fromString(json.getString("category")),
                summary = json.getString("summary").trim(),
                body = json.getString("body").trim(),
                tags = tags.ifEmpty { listOf("online", "indexado") },
                engineUsed = engineLabel
            )
        }
    }

    suspend fun planHarvestSubtopics(
        topicOrCategory: String,
        maxSubtopics: Int = 5
    ): Pair<KnowledgeCategory, List<String>> {
        val prompt = buildString {
            appendLine("Desglosa el siguiente tema o categoría en $maxSubtopics subtemas esenciales, prácticos y complementarios para crear una enciclopedia offline comprimida en español.")
            appendLine("Tema solicitado: $topicOrCategory")
            appendLine("Evita relleno, evita repetir subtemas y entrega títulos claros y específicos.")
        }
        return runWithFallback(primaryPlanModel, fallbackPlanModel) { model, _ ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            val rawJson = buffer.toString()
            if (rawJson.isBlank()) {
                throw IllegalStateException("No se pudo planificar la lista de subtemas.")
            }
            val json = JSONObject(rawJson)
            val cat = KnowledgeCategory.fromString(json.optString("category", "TECNOLOGIA"))
            val arr = json.optJSONArray("subtopics")
            val items = if (arr != null) {
                (0 until arr.length()).mapNotNull { idx ->
                    arr.optString(idx).trim().takeIf { it.isNotBlank() }
                }.distinct().take(maxSubtopics.coerceIn(3, 8))
            } else emptyList()
            cat to items.ifEmpty { listOf(topicOrCategory) }
        }
    }

    suspend fun synthesizeCustomTool(requestText: String): CustomToolDefinition {
        val prompt = buildString {
            appendLine("Diseña una herramienta offline declarativa, segura y práctica en español según la solicitud del usuario.")
            appendLine("Solicitud: $requestText")
            appendLine("REGLAS ESTRICTAS DE SEGURIDAD:")
            appendLine("- PROHIBIDO generar código JavaScript, Kotlin, Python, HTML, scripts, URLs o eval().")
            appendLine("- Si es CALCULATOR o CONVERTER, `formulaOrRules` DEBE usar únicamente números, las `key` exactas de `inputs` (ASCII sin tildes ni espacios), operadores (+ - * / % ^) y funciones seguras: pow(a,b), sqrt(a), abs(a), round(a,dec), floor(a), ceil(a), min(a,b), max(a,b), clamp(x,lo,hi), if(cond,a,b), log(a), ln(a), exp(a).")
            appendLine("- Incluye valores por defecto realistas en `defaultValue` para que se pueda probar al instante.")
            appendLine("- Usa `{{result}}` y `{{key}}` dentro de `outputTemplate`.")
            appendLine("Ejemplo para interés compuesto: inputs=[capital, tasa_anual, anios], formulaOrRules='round(capital * pow(1 + tasa_anual / 100, anios), 2)', outputTemplate='Monto final: {{result}} (Capital {{capital}} al {{tasa_anual}}% durante {{anios}} años)'.")
        }

        return runWithFallback(primaryToolForgeModel, fallbackToolForgeModel) { model, engineLabel ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            val rawJson = buffer.toString()
            if (rawJson.isBlank()) {
                throw IllegalStateException("El modelo no devolvió la definición JSON de la herramienta.")
            }
            val json = JSONObject(rawJson)
            val inputsArr = json.optJSONArray("inputs")
            val inputs = if (inputsArr != null) {
                (0 until inputsArr.length()).mapNotNull { idx ->
                    val f = inputsArr.optJSONObject(idx) ?: return@mapNotNull null
                    val rawKey = f.optString("key").trim().lowercase().replace(Regex("[^a-z0-9_]"), "_")
                    if (rawKey.isBlank()) return@mapNotNull null
                    CustomToolInputField(
                        key = rawKey,
                        label = f.optString("label", rawKey).trim(),
                        type = f.optString("type", "NUMBER").uppercase(),
                        defaultValue = f.optString("defaultValue", "0").trim(),
                        unit = f.optString("unit", "").trim()
                    )
                }
            } else emptyList()

            val kwArr = json.optJSONArray("triggerKeywords")
            val keywords = if (kwArr != null) {
                (0 until kwArr.length()).mapNotNull { kwArr.optString(it).trim().lowercase().takeIf { s -> s.isNotBlank() } }
            } else emptyList()

            val chkArr = json.optJSONArray("checklistItems")
            val checklist = if (chkArr != null) {
                (0 until chkArr.length()).mapNotNull { chkArr.optString(it).trim().takeIf { s -> s.isNotBlank() } }
            } else emptyList()

            val safeId = json.optString("id", "tool_${System.currentTimeMillis()}")
                .lowercase()
                .replace(Regex("[^a-z0-9_]"), "_")
                .ifBlank { "tool_${System.currentTimeMillis()}" }

            val tool = CustomToolDefinition(
                id = "${safeId}_${System.currentTimeMillis() % 10000}",
                name = json.getString("name").trim(),
                description = json.optString("description", "").trim(),
                kind = CustomToolKind.fromString(json.optString("kind", "CALCULATOR")),
                triggerKeywords = keywords,
                inputs = inputs,
                formulaOrRules = json.optString("formulaOrRules", "").trim(),
                outputTemplate = json.optString("outputTemplate", "Resultado: {{result}}").trim(),
                checklistItems = checklist,
                engineUsed = engineLabel
            )
            val validation = ToolForgeEngine.validate(tool)
            if (!validation.isValid) {
                throw IllegalStateException(validation.error ?: "La herramienta generada no superó la validación de seguridad.")
            }
            tool
        }
    }
}
