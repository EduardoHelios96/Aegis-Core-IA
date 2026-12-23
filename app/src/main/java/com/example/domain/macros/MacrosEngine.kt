package com.example.domain.macros

import com.example.data.local.MacroEntity
import com.example.data.model.MacroActionType
import com.example.data.model.MacroDefinitionUi
import com.example.data.model.MacroStep
import org.json.JSONArray
import org.json.JSONObject

/**
 * One-Tap Macros engine with 3 editable built-in routines.
 * Macros NEVER bypass HITL permissions or execute silent external writes.
 */
object MacrosEngine {

    fun defaultMacros(nowMs: Long = System.currentTimeMillis()): List<MacroDefinitionUi> = listOf(
        MacroDefinitionUi(
            id = "macro_morning_briefing",
            name = "Briefing Matutino",
            description = "Resume los mensajes de WhatsApp capturados hoy en el teléfono (si activaste ese acceso), el estado de auto-aprendizaje y una recomendación.",
            iconKey = "DASHBOARD",
            steps = listOf(
                MacroStep(MacroActionType.MORNING_BRIEFING)
            ),
            isBuiltIn = true,
            updatedAtMs = nowMs
        ),
        MacroDefinitionUi(
            id = "macro_focus_offline",
            name = "Modo Enfoque Offline",
            description = "Cambia el motor a modo sin conexión y pausa las consultas de red en segundo plano.",
            iconKey = "SCHOOL",
            steps = listOf(
                MacroStep(MacroActionType.FOCUS_MODE_OFFLINE)
            ),
            isBuiltIn = true,
            updatedAtMs = nowMs
        ),
        MacroDefinitionUi(
            id = "macro_quick_audit",
            name = "Auditoría Rápida",
            description = "Revisa el tamaño de los datos locales, las propuestas pendientes y los permisos.",
            iconKey = "SHIELD",
            steps = listOf(
                MacroStep(MacroActionType.RUN_SECURITY_AUDIT)
            ),
            isBuiltIn = true,
            updatedAtMs = nowMs
        )
    )

    private const val MAX_STEPS = 20
    private const val MAX_PARAM_CHARS = 1_000

    fun encodeSteps(steps: List<MacroStep>): String {
        val arr = JSONArray()
        steps.take(MAX_STEPS).forEach { step ->
            arr.put(
                JSONObject()
                    .put("type", step.type.name)
                    .put("param", step.param.take(MAX_PARAM_CHARS))
            )
        }
        return arr.toString()
    }

    fun decodeSteps(stepsJson: String): List<MacroStep> {
        if (stepsJson.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(stepsJson)
            (0 until minOf(arr.length(), MAX_STEPS)).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                val typeRaw = obj.optString("type").ifBlank { return@mapNotNull null }
                // Tipo desconocido = paso descartado. fromString() caía a SEND_PROMPT,
                // convirtiendo un paso corrupto/futuro en «enviar orden al chat».
                val type = MacroActionType.entries
                    .firstOrNull { it.name.equals(typeRaw, ignoreCase = true) }
                    ?: return@mapNotNull null
                MacroStep(
                    type = type,
                    param = obj.optString("param", "").take(MAX_PARAM_CHARS)
                )
            }
        }.getOrDefault(emptyList())
    }

    fun toEntity(macro: MacroDefinitionUi): MacroEntity = MacroEntity(
        id = macro.id.trim().take(80),
        name = macro.name.trim().take(120),
        description = macro.description.trim().take(500),
        iconKey = macro.iconKey.trim().take(40),
        stepsJson = encodeSteps(macro.steps),
        isBuiltIn = macro.isBuiltIn,
        updatedAtMs = macro.updatedAtMs
    )

    fun toUi(entity: MacroEntity): MacroDefinitionUi = MacroDefinitionUi(
        id = entity.id,
        name = entity.name,
        description = entity.description,
        iconKey = entity.iconKey,
        steps = decodeSteps(entity.stepsJson),
        isBuiltIn = entity.isBuiltIn,
        updatedAtMs = entity.updatedAtMs
    )
}
