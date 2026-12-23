package com.example.domain.tools

import com.example.data.model.CustomToolDefinition
import com.example.data.model.CustomToolInputField
import com.example.data.model.CustomToolKind
import com.example.data.model.LocalUtilityCardSummary
import com.example.domain.knowledge.CompressionUtil
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs

/**
 * ToolForge Engine — Declarative Custom Offline Tool validator, serializer & runner.
 * Security contract:
 *  - ZERO eval(), ZERO new Function(), ZERO dynamic code execution.
 *  - Validates all keys, blocks suspicious script/network keywords, and dry-runs numeric formulas.
 *  - Tools run 100% offline from persisted JSON definitions in Room/SQLite (`custom_tools`).
 */
object ToolForgeEngine {

    private val forbiddenPatterns = listOf(
        "eval(", "function(", "runtime.getruntime", "processbuilder",
        "system.exit", "scriptengine", "<script", "javascript:",
        "http://", "https://", "class.forname", "reflection"
    )

    private const val MAX_INPUTS = 20
    private const val MAX_CHECKLIST = 100
    private const val MAX_KEYWORDS = 20
    private const val MAX_TEMPLATE_CHARS = 4_000

    data class ValidationResult(
        val isValid: Boolean,
        val error: String? = null
    )

    fun validate(tool: CustomToolDefinition): ValidationResult {
        if (tool.id.isBlank() || tool.name.isBlank()) {
            return ValidationResult(false, "La herramienta necesita un identificador y un nombre.")
        }
        val combined = buildString {
            append(tool.name).append(' ')
            append(tool.description).append(' ')
            append(tool.formulaOrRules).append(' ')
            append(tool.outputTemplate)
        }.lowercase()

        forbiddenPatterns.firstOrNull { combined.contains(it) }?.let { hit ->
            return ValidationResult(false, "Bloqueado por seguridad: patrón no permitido ($hit).")
        }

        if (tool.inputs.size > MAX_INPUTS || tool.checklistItems.size > MAX_CHECKLIST ||
            tool.triggerKeywords.size > MAX_KEYWORDS || tool.outputTemplate.length > MAX_TEMPLATE_CHARS ||
            tool.formulaOrRules.length > MAX_TEMPLATE_CHARS || tool.name.length > 120 ||
            tool.id.length > 120 || tool.description.length > 1_000 ||
            tool.checklistItems.any { it.length > 300 } ||
            tool.triggerKeywords.any { it.length > 80 } ||
            tool.inputs.any {
                it.label.length > 120 || it.defaultValue.length > 500 || it.unit.length > 30
            }
        ) {
            return ValidationResult(false, "La definición de la herramienta es demasiado grande.")
        }

        val seenKeys = mutableSetOf<String>()
        for (input in tool.inputs) {
            if (!SafeFormulaEvaluator.isSafeIdentifier(input.key)) {
                return ValidationResult(false, "Clave de entrada inválida: '${input.key}'. Usa letras, números y '_'.")
            }
            if (!seenKeys.add(input.key.lowercase())) {
                return ValidationResult(false, "Clave duplicada: '${input.key}'.")
            }
        }

        when (tool.kind) {
            CustomToolKind.CALCULATOR, CustomToolKind.CONVERTER -> {
                if (tool.inputs.none { it.type.equals("NUMBER", ignoreCase = true) }) {
                    return ValidationResult(false, "Una calculadora o conversor requiere al menos un campo numérico.")
                }
                val numericKeys = tool.inputs
                    .filter { it.type.equals("NUMBER", ignoreCase = true) }
                    .map { it.key }
                    .toSet()
                val syntaxErr = SafeFormulaEvaluator.validateSyntax(tool.formulaOrRules, numericKeys)
                if (syntaxErr != null) {
                    return ValidationResult(false, "Fórmula inválida: $syntaxErr")
                }
            }
            CustomToolKind.TEMPLATE -> {
                if (tool.outputTemplate.isBlank()) {
                    return ValidationResult(false, "La plantilla de texto no puede estar vacía.")
                }
            }
            CustomToolKind.CHECKLIST -> {
                if (tool.checklistItems.isEmpty() && tool.inputs.isEmpty()) {
                    return ValidationResult(false, "El checklist debe incluir al menos un elemento.")
                }
            }
            CustomToolKind.ANALYZER -> {
                if (tool.inputs.isEmpty()) {
                    return ValidationResult(false, "El analizador necesita al menos un campo de entrada.")
                }
            }
        }
        return ValidationResult(true)
    }

    fun execute(
        tool: CustomToolDefinition,
        rawValues: Map<String, String>
    ): LocalUtilityCardSummary {
        val safeCheck = validate(tool)
        if (!safeCheck.isValid) {
            return LocalUtilityCardSummary(
                toolKind = "CUSTOM_TOOL",
                title = tool.name,
                primaryValue = "Bloqueado por seguridad",
                subtitle = safeCheck.error ?: "Definición inválida."
            )
        }

        return when (tool.kind) {
            CustomToolKind.CALCULATOR, CustomToolKind.CONVERTER -> executeNumeric(tool, rawValues)
            CustomToolKind.TEMPLATE -> executeTemplate(tool, rawValues)
            CustomToolKind.CHECKLIST -> executeChecklist(tool, rawValues)
            CustomToolKind.ANALYZER -> executeAnalyzer(tool, rawValues)
        }
    }

    private fun executeNumeric(
        tool: CustomToolDefinition,
        rawValues: Map<String, String>
    ): LocalUtilityCardSummary {
        val numericVars = mutableMapOf<String, Double>()
        val displayValues = mutableMapOf<String, String>()
        tool.inputs.forEach { field ->
            val raw = rawValues[field.key]?.trim().orEmpty().take(500).ifBlank { field.defaultValue }
            if (field.type.equals("NUMBER", ignoreCase = true)) {
                val parsed = raw.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
                    ?: return LocalUtilityCardSummary(
                        toolKind = "CUSTOM_TOOL",
                        title = tool.name,
                        primaryValue = "Valor inválido",
                        subtitle = "El campo «${field.label}» requiere un número válido."
                    )
                numericVars[field.key] = parsed
                displayValues[field.key] = formatNumber(parsed)
            } else {
                displayValues[field.key] = raw
            }
        }

        return when (val eval = SafeFormulaEvaluator.evaluate(tool.formulaOrRules, numericVars)) {
            is SafeFormulaEvaluator.EvalResult.Err -> LocalUtilityCardSummary(
                toolKind = "CUSTOM_TOOL",
                title = tool.name,
                primaryValue = "No se pudo calcular",
                subtitle = eval.message
            )
            is SafeFormulaEvaluator.EvalResult.Ok -> {
                val formatted = formatNumber(eval.value)
                val rendered = interpolateTemplate(
                    template = tool.outputTemplate.ifBlank { "Resultado: {{result}}" },
                    values = displayValues + mapOf("result" to formatted, "resultado" to formatted)
                )
                LocalUtilityCardSummary(
                    toolKind = "CUSTOM_TOOL",
                    title = "${tool.name} · ${tool.kind.displayName}",
                    primaryValue = formatted,
                    subtitle = rendered,
                    bullets = tool.inputs.map { f ->
                        val unitSuffix = if (f.unit.isNotBlank()) " ${f.unit}" else ""
                        "${f.label}: ${displayValues[f.key].orEmpty()}$unitSuffix"
                    },
                    disclaimer = "Fórmula segura: ${tool.formulaOrRules} · 100% offline"
                )
            }
        }
    }

    private fun executeTemplate(
        tool: CustomToolDefinition,
        rawValues: Map<String, String>
    ): LocalUtilityCardSummary {
        val values = tool.inputs.associate { f ->
            f.key to (rawValues[f.key]?.trim().orEmpty().take(1_000).ifBlank { f.defaultValue })
        }
        val rendered = interpolateTemplate(tool.outputTemplate, values)
        return LocalUtilityCardSummary(
            toolKind = "CUSTOM_TOOL",
            title = "${tool.name} · Plantilla",
            primaryValue = "Plantilla lista",
            subtitle = rendered,
            disclaimer = "Generado en el teléfono, sin conexión"
        )
    }

    private fun executeChecklist(
        tool: CustomToolDefinition,
        rawValues: Map<String, String>
    ): LocalUtilityCardSummary {
        val items = if (tool.checklistItems.isNotEmpty()) {
            tool.checklistItems
        } else {
            tool.inputs.map { it.label }
        }
        val doneCount = items.indices.count { idx ->
            val key = if (idx < tool.inputs.size) tool.inputs[idx].key else "item_$idx"
            val v = rawValues[key] ?: rawValues["item_$idx"] ?: "false"
            v.equals("true", ignoreCase = true) || v == "1"
        }
        val bullets = items.mapIndexed { idx, label ->
            val key = if (idx < tool.inputs.size) tool.inputs[idx].key else "item_$idx"
            val rawChecked = rawValues[key] ?: rawValues["item_$idx"] ?: "false"
            val checked = rawChecked.equals("true", ignoreCase = true) || rawChecked == "1"
            "${if (checked) "[✓]" else "[ ]"} $label"
        }
        return LocalUtilityCardSummary(
            toolKind = "CUSTOM_TOOL",
            title = "${tool.name} · Checklist",
            primaryValue = "$doneCount / ${items.size} completados",
            subtitle = interpolateTemplate(
                tool.outputTemplate.ifBlank { "Progreso actual: {{count}} de ${items.size}" },
                mapOf("count" to doneCount.toString(), "total" to items.size.toString())
            ),
            bullets = bullets,
            disclaimer = "Checklist local offline"
        )
    }

    private fun executeAnalyzer(
        tool: CustomToolDefinition,
        rawValues: Map<String, String>
    ): LocalUtilityCardSummary {
        val firstInput = tool.inputs.firstOrNull()
        val rawText = firstInput?.let { rawValues[it.key].orEmpty().take(20_000).ifBlank { it.defaultValue } }.orEmpty()
        val numbers = Regex("-?\\d+(?:[.,]\\d+)?")
            .findAll(rawText)
            .mapNotNull { it.value.replace(',', '.').toDoubleOrNull()?.takeIf { v -> v.isFinite() } }
            .take(5_000)
            .toList()
        if (numbers.isNotEmpty()) {
            val sum = numbers.sum()
            val avg = sum / numbers.size
            val minV = numbers.minOrNull() ?: 0.0
            val maxV = numbers.maxOrNull() ?: 0.0
            val values = mapOf(
                "count" to numbers.size.toString(),
                "sum" to formatNumber(sum),
                "avg" to formatNumber(avg),
                "min" to formatNumber(minV),
                "max" to formatNumber(maxV),
                "result" to formatNumber(avg)
            )
            return LocalUtilityCardSummary(
                toolKind = "CUSTOM_TOOL",
                title = "${tool.name} · Analizador",
                primaryValue = "Media: ${formatNumber(avg)}",
                subtitle = interpolateTemplate(
                    tool.outputTemplate.ifBlank { "Total: {{count}} datos · Suma: {{sum}} · Rango: {{min}} – {{max}}" },
                    values
                ),
                bullets = listOf(
                    "Datos detectados: ${numbers.size}",
                    "Suma total: ${formatNumber(sum)}",
                    "Mínimo: ${formatNumber(minV)} · Máximo: ${formatNumber(maxV)}"
                ),
                disclaimer = "Análisis estadístico en el teléfono, sin conexión"
            )
        }
        val words = rawText.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        val chars = rawText.length
        return LocalUtilityCardSummary(
            toolKind = "CUSTOM_TOOL",
            title = "${tool.name} · Analizador",
            primaryValue = "${words.size} palabras",
            subtitle = "$chars caracteres analizados localmente.",
            disclaimer = "Si ingresas números separados por comas o espacios, calcula suma/media/mín/máx."
        )
    }

    fun matchCustomToolByPrompt(query: String, tools: List<CustomToolDefinition>): CustomToolDefinition? {
        if (tools.isEmpty()) return null
        val norm = CompressionUtil.normalizeText(query)
        if (norm.length < 3) return null
        // «no uses X», «¿cómo funciona X?»: mencionar no es ejecutar.
        val trimmedNorm = norm.trim()
        if (trimmedNorm.startsWith("no ") || trimmedNorm.startsWith("nunca ") ||
            trimmedNorm.startsWith("como ") || trimmedNorm.startsWith("que es ") ||
            trimmedNorm.startsWith("explica") || trimmedNorm.contains("no uses") ||
            trimmedNorm.contains("no ejecutes")
        ) return null
        val padded = " ${norm.replace(Regex("[^a-z0-9 ]"), " ")} "
        fun hitsPhrase(phrase: String): Boolean {
            val pn = CompressionUtil.normalizeText(phrase).trim()
            return pn.length >= 4 && padded.contains(" $pn ")
        }
        return tools.firstOrNull { tool ->
            hitsPhrase(tool.name) || tool.triggerKeywords.any { hitsPhrase(it) }
        }
    }

    fun toJson(tool: CustomToolDefinition): String {
        val inputsArr = JSONArray()
        tool.inputs.forEach { f ->
            inputsArr.put(
                JSONObject()
                    .put("key", f.key)
                    .put("label", f.label)
                    .put("type", f.type)
                    .put("defaultValue", f.defaultValue)
                    .put("unit", f.unit)
            )
        }
        val kwArr = JSONArray().apply { tool.triggerKeywords.forEach { put(it) } }
        val chkArr = JSONArray().apply { tool.checklistItems.forEach { put(it) } }
        return JSONObject()
            .put("id", tool.id)
            .put("name", tool.name)
            .put("description", tool.description)
            .put("kind", tool.kind.name)
            .put("triggerKeywords", kwArr)
            .put("inputs", inputsArr)
            .put("formulaOrRules", tool.formulaOrRules)
            .put("outputTemplate", tool.outputTemplate)
            .put("checklistItems", chkArr)
            .put("engineUsed", tool.engineUsed)
            .put("usageCount", tool.usageCount)
            .put("createdAtMs", tool.createdAtMs)
            .toString()
    }

    fun fromJson(rawJson: String): CustomToolDefinition? {
        if (rawJson.length > 100_000) return null
        return runCatching {
            val obj = JSONObject(rawJson)
            val inputsArr = obj.optJSONArray("inputs") ?: JSONArray()
            val inputs = (0 until minOf(inputsArr.length(), MAX_INPUTS)).mapNotNull { idx ->
                val f = inputsArr.optJSONObject(idx) ?: return@mapNotNull null
                val key = f.optString("key").trim()
                if (key.isBlank()) return@mapNotNull null
                CustomToolInputField(
                    key = key,
                    label = f.optString("label", key).trim().take(120),
                    type = f.optString("type", "NUMBER").uppercase(),
                    defaultValue = f.optString("defaultValue", "").take(500),
                    unit = f.optString("unit", "").take(30)
                )
            }
            val kwArr = obj.optJSONArray("triggerKeywords") ?: JSONArray()
            val keywords = (0 until minOf(kwArr.length(), MAX_KEYWORDS))
                .mapNotNull { kwArr.optString(it).trim().take(80).takeIf { s -> s.isNotBlank() } }
            val chkArr = obj.optJSONArray("checklistItems") ?: JSONArray()
            val checklist = (0 until minOf(chkArr.length(), MAX_CHECKLIST))
                .mapNotNull { chkArr.optString(it).trim().take(300).takeIf { s -> s.isNotBlank() } }

            CustomToolDefinition(
                id = obj.getString("id").trim().take(120),
                name = obj.getString("name").trim().take(120),
                description = obj.optString("description", "").trim().take(1_000),
                kind = CustomToolKind.fromString(obj.optString("kind", "CALCULATOR")),
                triggerKeywords = keywords,
                inputs = inputs,
                formulaOrRules = obj.optString("formulaOrRules", "").trim().take(MAX_TEMPLATE_CHARS),
                outputTemplate = obj.optString("outputTemplate", "Resultado: {{result}}").trim().take(MAX_TEMPLATE_CHARS),
                checklistItems = checklist,
                engineUsed = obj.optString("engineUsed", "ToolForge").take(60),
                usageCount = obj.optInt("usageCount", 0).coerceAtLeast(0),
                createdAtMs = obj.optLong("createdAtMs", System.currentTimeMillis())
            )
        }.getOrNull()
    }

    private fun interpolateTemplate(template: String, values: Map<String, String>): String {
        var out = template
        values.forEach { (k, v) ->
            out = out.replace("{{$k}}", v.take(1_000), ignoreCase = true)
        }
        return out.take(4_000)
    }

    private fun formatNumber(value: Double): String {
        if (!value.isFinite()) return "—"
        if (abs(value) >= 1e15) return String.format(Locale("es", "ES"), "%.6g", value)
        return if (abs(value - value.toLong()) < 1e-6) {
            String.format(Locale("es", "ES"), "%,d", value.toLong())
        } else {
            String.format(Locale("es", "ES"), "%,.2f", value)
        }
    }
}
