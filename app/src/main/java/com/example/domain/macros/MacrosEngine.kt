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
            id = "macro_study_mode",
            name = "Modo Estudio",
            description = "Pasa a Offline local y muestra tus notas y glosario rápido.",
            iconKey = "SCHOOL",
            steps = listOf(
                MacroStep(MacroActionType.SET_OFFLINE),
                MacroStep(MacroActionType.SHOW_NOTES_GLOSSARY)
            ),
            isBuiltIn = true,
            updatedAtMs = nowMs
        ),
        MacroDefinitionUi(
            id = "macro_status_summary",
            name = "Resumen de Estado",
            description = "Reúne estado del Cerebro, herramientas, recuerdos, cola sync y permisos en 1 tarjeta HUD.",
            iconKey = "DASHBOARD",
            steps = listOf(
                MacroStep(MacroActionType.SHOW_STATUS_SUMMARY)
            ),
            isBuiltIn = true,
            updatedAtMs = nowMs
        ),
        MacroDefinitionUi(
            id = "macro_quick_audit",
            name = "Auditoría Rápida",
            description = "Comprueba permisos de escritura, cámara, pantalla, accesibilidad, wake word y ToolForge.",
            iconKey = "SHIELD",
            steps = listOf(
                MacroStep(MacroActionType.RUN_SECURITY_AUDIT)
            ),
            isBuiltIn = true,
            updatedAtMs = nowMs
        )
    )

    fun encodeSteps(steps: List<MacroStep>): String {
        val arr = JSONArray()
        steps.forEach { step ->
            arr.put(
                JSONObject()
                    .put("type", step.type.name)
                    .put("param", step.param)
            )
        }
        return arr.toString()
    }

    fun decodeSteps(stepsJson: String): List<MacroStep> {
        if (stepsJson.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(stepsJson)
            (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                val typeRaw = obj.optString("type").ifBlank { return@mapNotNull null }
                MacroStep(
                    type = MacroActionType.fromString(typeRaw),
                    param = obj.optString("param", "")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun toEntity(macro: MacroDefinitionUi): MacroEntity = MacroEntity(
        id = macro.id,
        name = macro.name.trim(),
        description = macro.description.trim(),
        iconKey = macro.iconKey,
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
