package com.example.domain.tools

import com.example.data.model.ConnectorType
import com.example.data.model.LocalUtilityCardSummary
import com.example.data.model.PermissionMode
import com.example.data.model.PermissionTargetKind
import com.example.domain.agent.FuzzyIntentRouter
import com.example.domain.knowledge.CompressionUtil
import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow

enum class LocalToolKind {
    NOTE_ADD,
    TASK_ADD,
    NOTES_LIST,
    NOTE_DELETE,
    TASK_COMPLETE,
    CALCULATE,
    CONVERT_UNIT,
    TRANSLATE_GLOSSARY,
    PERMISSIONS_SHOW,
    PERMISSIONS_LOCK_ALL,
    PERMISSION_CHANGE_REQUEST
}

data class LocalToolRequest(
    val kind: LocalToolKind,
    val payload: String = "",
    val indexOneBased: Int? = null,
    val connectorType: ConnectorType? = null,
    val permissionMode: PermissionMode? = null,
    val hardwareKind: PermissionTargetKind? = null,
    val hardwareEnabled: Boolean? = null
)

data class GlossaryEntry(
    val es: String,
    val en: String,
    val category: String
)

/**
 * 100% Offline practical utilities engine:
 * - Local persistent Notes & Tasks parser
 * - Safe arithmetic & percentage calculator
 * - Offline length/weight/temperature/reference-currency unit converter
 * - Essential Spanish <-> English offline glossary
 * - Chat-driven permission inspection & zero-trust control parser
 */
object LocalToolsEngine {

    private val noteAddRegex = Regex(
        "^(?:guarda(?:r)?(?:me)?\\s+(?:una\\s+)?nota|anota(?:r)?|nueva\\s+nota|apunta(?:r)?|crea(?:r)?\\s+(?:una\\s+)?nota)\\s*[:\\-]?\\s+(.+)$",
        RegexOption.IGNORE_CASE
    )
    private val taskAddRegex = Regex(
        "^(?:anade|añade|agrega|agregar|nueva|crea|crear|pon)\\s+(?:una\\s+)?tarea\\s*[:\\-]?\\s+(.+)$",
        RegexOption.IGNORE_CASE
    )
    private val notesListRegex = Regex(
        "^(?:mis\\s+(?:notas|tareas)|ver\\s+(?:mis\\s+)?(?:notas|tareas)|muestra(?:me)?\\s+(?:mis\\s+)?(?:notas|tareas)|lista(?:r)?\\s+(?:de\\s+)?(?:notas|tareas)|leer\\s+(?:mis\\s+)?notas)$"
    )
    private val noteDeleteRegex = Regex(
        "^(?:borra|borrar|elimina|eliminar|quita|quitar)\\s+(?:la\\s+)?(?:nota|tarea)\\s+(?:numero\\s+|num\\s+|#)?(\\d+)$"
    )
    private val taskDoneRegex = Regex(
        "^(?:completa|completar|marca|marcar|termina|terminar|hecha)\\s+(?:la\\s+)?(?:tarea|nota)\\s+(?:numero\\s+|num\\s+|#)?(\\d+)$"
    )

    private val permissionsShowRegex = Regex(
        "\\b(?:muestra(?:me)?|ver|lista(?:r)?|estado\\s+de|que|cuales\\s+son)\\b.*\\bpermisos\\b|^permisos$|^mis\\s+permisos$"
    )
    private val lockAllRegex = Regex(
        "\\b(?:bloquea\\s+todo|bloquear\\s+todo|desactiva\\s+todos\\s+los\\s+permisos|cierra\\s+todos\\s+los\\s+permisos|apaga\\s+todos\\s+los\\s+permisos|modo\\s+seguro\\s+maximo|bloqueo\\s+total)\\b"
    )
    private val connectorPermSetRegex = Regex(
        "\\b(?:pon|poner|cambia|cambiar|configura|configurar|deja|dejar|ajusta|ajustar)\\s+(?:a\\s+|el\\s+)?(whatsapp|gmail|google\\s+drive|drive)\\s+(?:en|a|como|con\\s+permiso)?\\s*(ninguno|desconectado|apagado|solo\\s+lectura|lectura\\s+y\\s+escritura|ambas|solo\\s+escritura|escritura|lectura)\\b"
    )
    private val hardwarePermSetRegex = Regex(
        "\\b(activa|activar|enciende|encender|habilita|habilitar|desactiva|desactivar|apaga|apagar|bloquea|bloquear)\\s+(?:la\\s+|el\\s+|los\\s+)?(camara|lectura\\s+de\\s+pantalla|pantalla|accesibilidad|control\\s+de\\s+apps|wake\\s+word|escucha\\s+en\\s+segundo\\s+plano|auto\\s*-?\\s*generar\\s+herramientas|generar\\s+herramientas|tool\\s*forge|toolforge)\\b"
    )

    private val negatedPermRegex = Regex(
        // Incluye infinitivos: «no quiero bloquear todo» ejecutaba el bloqueo.
        "\\b(?:no|nunca|jamas|tampoco)\\s+(?:\\w+\\s+){0,3}?(?:bloquea|bloquees|bloquear|desactiva|desactives|desactivar|apaga|apagues|apagar|cierra|cierres|cerrar|activa|actives|activar|enciende|enciendas|encender|pon|pongas|poner|cambia|cambies|cambiar)\\b" +
            "|\\bque\\s+(?:pasa|pasaria|ocurre)\\s+si\\b" +
            "|\\bcomo\\s+(?:se\\s+)?(?:bloquea|bloquear|activa|activar|desactiva|desactivar|apaga|apagar)\\b" +
            "|^(?:por\\s+que|que\\s+es|explica|explicame|quiero\\s+saber)\\b"
    )

    private val translatePrefixRegex = Regex(
        "^(?:traduce(?:me)?|traducir|como\\s+se\\s+dice|en\\s+ingles|en\\s+espanol)\\s+(.+?)(?:\\s+en\\s+(?:ingles|espanol))?$"
    )
    private val glossaryTriggerRegex = Regex("^(?:glosario|frases\\s+utiles(?:\\s+en\\s+ingles)?|diccionario\\s+offline|frases\\s+es\\s+en)$")

    private val pctOfRegex = Regex(
        "(\\d+(?:[.,]\\d+)?)\\s*%\\s*(?:de|del)\\s*(-?\\d+(?:[.,]\\d+)?)"
    )
    private val pctAddSubRegex = Regex(
        "(-?\\d+(?:[.,]\\d+)?)\\s*([+\\-])\\s*(\\d+(?:[.,]\\d+)?)\\s*%"
    )
    private val unitConvertRegex = Regex(
        "(?:convierte|convertir|cuanto\\s+(?:es|son)|pasa(?:r)?)?\\s*(-?\\d+(?:[.,]\\d+)?)\\s*°?\\s*(km|kilometros?|m|metros?|cm|centimetros?|mm|milimetros?|mi|millas?|ft|pies?|in|pulgadas?|kg|kilos?|kilogramos?|g|gramos?|mg|miligramos?|lb|libras?|oz|onzas?|c|celsius|f|fahrenheit|k|kelvin|usd|dolares?|eur|euros?|aed|dirhams?|mxn|pesos\\s+mexicanos|cop|ars|clp|pen)\\s+(?:a|en|to)\\s+°?\\s*(km|kilometros?|m|metros?|cm|centimetros?|mm|milimetros?|mi|millas?|ft|pies?|in|pulgadas?|kg|kilos?|kilogramos?|g|gramos?|mg|miligramos?|lb|libras?|oz|onzas?|c|celsius|f|fahrenheit|k|kelvin|usd|dolares?|eur|euros?|aed|dirhams?|mxn|pesos\\s+mexicanos|cop|ars|clp|pen)\\b"
    )
    private val rawMathLeadRegex = Regex(
        "^(?:calcula(?:r)?|cuanto\\s+es|cuanto\\s+da|resuelve|resultado\\s+de)?\\s*([\\d\\s+\\-*/×÷^().,]+)$"
    )

    private val glossaryEntries = listOf(
        GlossaryEntry("hola", "hello / hi", "Saludos"),
        GlossaryEntry("buenos dias", "good morning", "Saludos"),
        GlossaryEntry("buenas tardes", "good afternoon", "Saludos"),
        GlossaryEntry("buenas noches", "good evening / good night", "Saludos"),
        GlossaryEntry("como estas", "how are you?", "Saludos"),
        GlossaryEntry("gracias", "thank you", "Cortesía"),
        GlossaryEntry("muchas gracias", "thank you very much", "Cortesía"),
        GlossaryEntry("por favor", "please", "Cortesía"),
        GlossaryEntry("de nada", "you're welcome", "Cortesía"),
        GlossaryEntry("disculpa", "excuse me / sorry", "Cortesía"),
        GlossaryEntry("necesito ayuda", "I need help", "Emergencia"),
        GlossaryEntry("donde esta el hospital", "where is the hospital?", "Emergencia"),
        GlossaryEntry("llama a emergencias", "call emergency services", "Emergencia"),
        GlossaryEntry("donde esta el bano", "where is the restroom?", "Viaje"),
        GlossaryEntry("cuanto cuesta esto", "how much does this cost?", "Viaje"),
        GlossaryEntry("la cuenta por favor", "the check / bill, please", "Restaurante"),
        GlossaryEntry("no hablo mucho ingles", "I don't speak much English", "Viaje"),
        GlossaryEntry("puedes repetir mas despacio", "can you repeat that more slowly?", "Viaje"),
        GlossaryEntry("tengo una reserva", "I have a reservation", "Hotel"),
        GlossaryEntry("clave del wifi", "Wi-Fi password", "Tecnología"),
        GlossaryEntry("sin conexion", "offline", "Tecnología"),
        GlossaryEntry("copia de seguridad", "backup", "Tecnología"),
        GlossaryEntry("permisos", "permissions", "Seguridad"),
        GlossaryEntry("cifrado", "encryption", "Seguridad"),
        GlossaryEntry("contraseña", "password", "Seguridad"),
        GlossaryEntry("reunion", "meeting", "Trabajo"),
        GlossaryEntry("fecha limite", "deadline", "Trabajo"),
        GlossaryEntry("archivo adjunto", "attachment", "Trabajo"),
        GlossaryEntry("agua por favor", "water, please", "Restaurante"),
        GlossaryEntry("a la derecha", "to the right", "Direcciones"),
        GlossaryEntry("a la izquierda", "to the left", "Direcciones"),
        GlossaryEntry("todo recto", "straight ahead", "Direcciones"),
        GlossaryEntry("aeropuerto", "airport", "Viaje"),
        GlossaryEntry("estacion de tren", "train station", "Viaje")
    )

    // Static offline reference rates relative to 1 USD (explicitly labeled as approximate
    // offline reference, dic. 2026). AED is pegged to the USD at 3.6725 AED = 1 USD,
    // so 1 AED = 0.2723 USD approx.
    private val currencyToUsd = mapOf(
        "usd" to 1.0,
        "eur" to 1.08,
        "aed" to 0.2723,
        "mxn" to 0.058,
        "cop" to 0.00025,
        "ars" to 0.0010,
        "clp" to 0.0011,
        "pen" to 0.27
    )

    fun detectTool(rawInput: String, normalized: String): LocalToolRequest? {
        val trimmedRaw = rawInput.trim()

        // 1) Notes & Tasks (keep raw case/punctuation for saved note content!)
        noteAddRegex.find(trimmedRaw)?.let { m ->
            val content = m.groupValues[1].trim()
            if (content.isNotBlank()) return LocalToolRequest(LocalToolKind.NOTE_ADD, payload = content)
        }
        taskAddRegex.find(trimmedRaw)?.let { m ->
            val content = m.groupValues[1].trim()
            if (content.isNotBlank()) return LocalToolRequest(LocalToolKind.TASK_ADD, payload = content)
        }
        // Fallback matching on normalized text (fixes missing accent in "añade"/"anade")
        noteAddRegex.find(normalized)?.let { m ->
            val content = extractContentAfterDelimiter(trimmedRaw, m.groupValues[1])
            if (content.isNotBlank()) return LocalToolRequest(LocalToolKind.NOTE_ADD, payload = content)
        }
        taskAddRegex.find(normalized)?.let { m ->
            val content = extractContentAfterDelimiter(trimmedRaw, m.groupValues[1])
            if (content.isNotBlank()) return LocalToolRequest(LocalToolKind.TASK_ADD, payload = content)
        }
        if (notesListRegex.containsMatchIn(normalized)) {
            return LocalToolRequest(LocalToolKind.NOTES_LIST)
        }
        noteDeleteRegex.find(normalized)?.let { m ->
            return LocalToolRequest(LocalToolKind.NOTE_DELETE, indexOneBased = m.groupValues[1].toIntOrNull())
        }
        taskDoneRegex.find(normalized)?.let { m ->
            return LocalToolRequest(LocalToolKind.TASK_COMPLETE, indexOneBased = m.groupValues[1].toIntOrNull())
        }

        // 2) Permission management from chat
        // Negaciones y preguntas hipotéticas no ejecutan cambios de permisos.
        val permGuarded = negatedPermRegex.containsMatchIn(normalized)
        if (!permGuarded && lockAllRegex.containsMatchIn(normalized)) {
            return LocalToolRequest(LocalToolKind.PERMISSIONS_LOCK_ALL)
        }
        if (permissionsShowRegex.containsMatchIn(normalized)) {
            return LocalToolRequest(LocalToolKind.PERMISSIONS_SHOW)
        }
        if (!permGuarded) connectorPermSetRegex.find(normalized)?.let { m ->
            val conn = when {
                m.groupValues[1].contains("whatsapp") -> ConnectorType.WHATSAPP
                m.groupValues[1].contains("gmail") -> ConnectorType.GMAIL
                else -> ConnectorType.DRIVE
            }
            val mode = when (m.groupValues[2].trim()) {
                "ninguno", "desconectado", "apagado" -> PermissionMode.NONE
                "solo lectura", "lectura" -> PermissionMode.READ_ONLY
                "solo escritura", "escritura" -> PermissionMode.WRITE_ONLY
                "lectura y escritura", "ambas" -> PermissionMode.READ_WRITE
                else -> PermissionMode.NONE
            }
            return LocalToolRequest(
                kind = LocalToolKind.PERMISSION_CHANGE_REQUEST,
                connectorType = conn,
                permissionMode = mode
            )
        }
        if (!permGuarded) hardwarePermSetRegex.find(normalized)?.let { m ->
            val verb = m.groupValues[1]
            val enable = verb.startsWith("activa") || verb.startsWith("enc") || verb.startsWith("habilit")
            val hwKind = when {
                m.groupValues[2].contains("camara") -> PermissionTargetKind.CAMERA
                m.groupValues[2].contains("pantalla") -> PermissionTargetKind.SCREEN_READ
                m.groupValues[2].contains("accesibilidad") || m.groupValues[2].contains("apps") -> PermissionTargetKind.ACCESSIBILITY
                m.groupValues[2].contains("herramienta") || m.groupValues[2].contains("forge") -> PermissionTargetKind.TOOL_FORGE
                else -> PermissionTargetKind.WAKE_WORD
            }
            return LocalToolRequest(
                kind = LocalToolKind.PERMISSION_CHANGE_REQUEST,
                hardwareKind = hwKind,
                hardwareEnabled = enable
            )
        }

        // 3) Offline Glossary / Translator
        if (glossaryTriggerRegex.containsMatchIn(normalized)) {
            return LocalToolRequest(LocalToolKind.TRANSLATE_GLOSSARY, payload = "")
        }
        translatePrefixRegex.find(normalized)?.let { m ->
            val phrase = m.groupValues[1].trim()
            if (phrase.isNotBlank()) {
                return LocalToolRequest(LocalToolKind.TRANSLATE_GLOSSARY, payload = phrase)
            }
        }

        // 4) Unit Converter (preserve raw expression with punctuation/decimals)
        val lowerRaw = CompressionUtil.normalizeText(trimmedRaw)
        unitConvertRegex.find(lowerRaw)?.let { m ->
            return LocalToolRequest(LocalToolKind.CONVERT_UNIT, payload = m.value.trim())
        }

        // 5) Percentage & Math Calculator (must contain digits AND an operator or `%`)
        if (pctOfRegex.containsMatchIn(lowerRaw) || pctAddSubRegex.containsMatchIn(lowerRaw)) {
            return LocalToolRequest(LocalToolKind.CALCULATE, payload = lowerRaw)
        }
        val mathCandidate = rawMathLeadRegex.find(lowerRaw)?.groupValues?.getOrNull(1)?.trim().orEmpty()
        if (mathCandidate.isNotBlank() &&
            mathCandidate.any { it.isDigit() } &&
            mathCandidate.any { it in "+-*/×÷^" } &&
            Regex("\\d\\s*[+\\-*/×÷^]\\s*[\\d(]").containsMatchIn(mathCandidate)
        ) {
            return LocalToolRequest(LocalToolKind.CALCULATE, payload = mathCandidate)
        }

        return null
    }

    private fun extractContentAfterDelimiter(raw: String, fallback: String): String {
        val colonIdx = raw.indexOf(':')
        if (colonIdx in 1 until raw.length - 1) {
            return raw.substring(colonIdx + 1).trim()
        }
        return fallback.trim()
    }

    fun calculate(rawExpr: String): LocalUtilityCardSummary? {
        val clean = rawExpr.replace(',', '.').lowercase().trim()

        // Case A: "15% de 200"
        pctOfRegex.find(clean)?.let { m ->
            val pct = m.groupValues[1].toDoubleOrNull() ?: return null
            val base = m.groupValues[2].toDoubleOrNull() ?: return null
            val res = (pct / 100.0) * base
            if (!res.isFinite() || !(base + res).isFinite() || !(base - res).isFinite()) return null
            return LocalUtilityCardSummary(
                toolKind = "CALCULATOR",
                title = "Calculadora Offline · Porcentaje",
                primaryValue = formatNumber(res),
                subtitle = "${formatNumber(pct)}% de ${formatNumber(base)}",
                bullets = listOf(
                    "Sumado (+${formatNumber(pct)}%): ${formatNumber(base + res)}",
                    "Descontado (-${formatNumber(pct)}%): ${formatNumber(base - res)}"
                )
            )
        }

        // Case B: "500 + 21%" or "500 - 15%"
        pctAddSubRegex.find(clean)?.let { m ->
            val base = m.groupValues[1].toDoubleOrNull() ?: return null
            val op = m.groupValues[2]
            val pct = m.groupValues[3].toDoubleOrNull() ?: return null
            val delta = base * (pct / 100.0)
            val res = if (op == "+") base + delta else base - delta
            if (!res.isFinite() || !delta.isFinite()) return null
            return LocalUtilityCardSummary(
                toolKind = "CALCULATOR",
                title = "Calculadora Offline · Variación %",
                primaryValue = formatNumber(res),
                subtitle = "${formatNumber(base)} $op ${formatNumber(pct)}% (${if (op == "+") "+" else "-"}${formatNumber(delta)})"
            )
        }

        // Case C: Arithmetic expression
        if (clean.length > 300) return null
        val expr = clean
            .replace("×", "*")
            .replace("÷", "/")
            .replace(Regex("[^0-9.+\\-*/^() ]"), "")
            .trim()
        if (expr.isBlank()) return null

        val value = runCatching { ArithmeticParser(expr).parse() }.getOrNull() ?: return null
        if (value.isNaN() || value.isInfinite()) return null
        return LocalUtilityCardSummary(
            toolKind = "CALCULATOR",
            title = "Calculadora Offline",
            primaryValue = formatNumber(value),
            subtitle = expr
        )
    }

    fun convertUnit(rawExpr: String): LocalUtilityCardSummary? {
        val m = unitConvertRegex.find(rawExpr.lowercase()) ?: return null
        val amount = m.groupValues[1].replace(',', '.').toDoubleOrNull()
            ?.takeIf { it.isFinite() && abs(it) <= 1e15 } ?: return null
        val from = canonicalUnit(m.groupValues[2])
        val to = canonicalUnit(m.groupValues[3])
        if (from == to) {
            return LocalUtilityCardSummary(
                toolKind = "CONVERTER",
                title = "Conversor Offline",
                primaryValue = "${formatNumber(amount)} ${unitDisplay(to)}",
                subtitle = "Misma unidad origen y destino"
            )
        }

        // Temperature
        if (from in setOf("c", "f", "k") && to in setOf("c", "f", "k")) {
            val belowAbsoluteZero = when (from) {
                "c" -> amount < -273.15
                "f" -> amount < -459.67
                else -> amount < 0.0
            }
            if (belowAbsoluteZero) return null
            val celsius = when (from) {
                "c" -> amount
                "f" -> (amount - 32.0) * 5.0 / 9.0
                else -> amount - 273.15
            }
            val result = when (to) {
                "c" -> celsius
                "f" -> (celsius * 9.0 / 5.0) + 32.0
                else -> celsius + 273.15
            }
            return LocalUtilityCardSummary(
                toolKind = "CONVERTER",
                title = "Conversor Offline · Temperatura",
                primaryValue = "${formatNumber(result)} ${unitDisplay(to)}",
                subtitle = "${formatNumber(amount)} ${unitDisplay(from)} → ${unitDisplay(to)}"
            )
        }

        // Length (base: meters)
        val lengthToMeters = mapOf(
            "mm" to 0.001, "cm" to 0.01, "m" to 1.0, "km" to 1000.0,
            "in" to 0.0254, "ft" to 0.3048, "mi" to 1609.344
        )
        if (from in lengthToMeters && to in lengthToMeters) {
            val result = amount * lengthToMeters.getValue(from) / lengthToMeters.getValue(to)
            return LocalUtilityCardSummary(
                toolKind = "CONVERTER",
                title = "Conversor Offline · Longitud",
                primaryValue = "${formatNumber(result)} ${unitDisplay(to)}",
                subtitle = "${formatNumber(amount)} ${unitDisplay(from)} → ${unitDisplay(to)}"
            )
        }

        // Weight (base: grams)
        val weightToGrams = mapOf(
            "mg" to 0.001, "g" to 1.0, "kg" to 1000.0,
            "oz" to 28.349523125, "lb" to 453.59237
        )
        if (from in weightToGrams && to in weightToGrams) {
            val result = amount * weightToGrams.getValue(from) / weightToGrams.getValue(to)
            return LocalUtilityCardSummary(
                toolKind = "CONVERTER",
                title = "Conversor Offline · Peso",
                primaryValue = "${formatNumber(result)} ${unitDisplay(to)}",
                subtitle = "${formatNumber(amount)} ${unitDisplay(from)} → ${unitDisplay(to)}"
            )
        }

        // Currency (offline approximate reference)
        if (from in currencyToUsd && to in currencyToUsd) {
            val usd = amount * currencyToUsd.getValue(from)
            val result = usd / currencyToUsd.getValue(to)
            return LocalUtilityCardSummary(
                toolKind = "CONVERTER",
                title = "Conversor Offline · Moneda Base",
                primaryValue = "${formatNumber(result)} ${to.uppercase()}",
                subtitle = "${formatNumber(amount)} ${from.uppercase()} → ${to.uppercase()}",
                disclaimer = if (from == "aed" || to == "aed") {
                    "Tasa de referencia aproximada (dic. 2026): el dírham (AED) está fijo al dólar, ≈3,6725 AED por USD. No es tipo de cambio en tiempo real."
                } else {
                    "Tasa de referencia offline aproximada (dic. 2026); activa Online para tipo de cambio en tiempo real."
                }
            )
        }

        return null
    }

    fun lookupGlossary(query: String): LocalUtilityCardSummary {
        val query = query.take(120)
        val norm = FuzzyIntentRouter.normalizeAndCorrect(query)
        if (norm.isBlank()) {
            val highlights = glossaryEntries.take(8).map { "${it.es.replaceFirstChar { c -> c.uppercase() }} → ${it.en}" }
            return LocalUtilityCardSummary(
                toolKind = "GLOSSARY",
                title = "Glosario Esencial ES ↔ EN (Offline)",
                primaryValue = "${glossaryEntries.size} frases listas",
                subtitle = "Usa «traduce [frase]» o consulta la categoría Idiomas en Cerebro.",
                bullets = highlights
            )
        }

        val matches = glossaryEntries.mapNotNull { entry ->
            val esNorm = CompressionUtil.normalizeText(entry.es)
            val enNorm = CompressionUtil.normalizeText(entry.en)
            val score = when {
                esNorm == norm || enNorm == norm -> 10
                esNorm.contains(norm) || enNorm.contains(norm) -> 7
                norm.contains(esNorm) || norm.contains(enNorm) -> 6
                FuzzyIntentRouter.editDistance(esNorm, norm) <= 2 -> 5
                FuzzyIntentRouter.editDistance(enNorm, norm) <= 2 -> 5
                else -> 0
            }
            if (score > 0) entry to score else null
        }.sortedByDescending { it.second }.map { it.first }

        if (matches.isNotEmpty()) {
            val best = matches.first()
            val isEnToEs = CompressionUtil.normalizeText(best.en).contains(norm) && !CompressionUtil.normalizeText(best.es).contains(norm)
            return LocalUtilityCardSummary(
                toolKind = "GLOSSARY",
                title = "Glosario Offline · ${best.category}",
                primaryValue = if (isEnToEs) best.es.replaceFirstChar { it.uppercase() } else best.en,
                subtitle = "Origen: «$query»",
                bullets = matches.drop(1).take(4).map { "${it.es.replaceFirstChar { c -> c.uppercase() }} → ${it.en}" }
            )
        }

        return LocalUtilityCardSummary(
            toolKind = "GLOSSARY",
            title = "Glosario Esencial ES ↔ EN (Offline)",
            primaryValue = "Sin frase exacta local",
            subtitle = "No está «$query» en el diccionario rápido de bolsillo.",
            bullets = glossaryEntries.take(5).map { "${it.es.replaceFirstChar { c -> c.uppercase() }} → ${it.en}" },
            disclaimer = "Puedes abrir la categoría Idiomas en Cerebro o activar Online para traducir textos largos."
        )
    }

    private fun canonicalUnit(raw: String): String = when {
        raw.startsWith("kilometro") || raw == "km" -> "km"
        raw.startsWith("centimetro") || raw == "cm" -> "cm"
        raw.startsWith("milimetro") || raw == "mm" -> "mm"
        raw.startsWith("metro") || raw == "m" -> "m"
        raw.startsWith("milla") || raw == "mi" -> "mi"
        raw.startsWith("pie") || raw == "ft" -> "ft"
        raw.startsWith("pulgada") || raw == "in" -> "in"
        raw.startsWith("kilo") || raw == "kg" -> "kg"
        raw.startsWith("miligramo") || raw == "mg" -> "mg"
        raw.startsWith("gramo") || raw == "g" -> "g"
        raw.startsWith("libra") || raw == "lb" -> "lb"
        raw.startsWith("onza") || raw == "oz" -> "oz"
        raw.startsWith("celsius") || raw == "c" -> "c"
        raw.startsWith("fahrenheit") || raw == "f" -> "f"
        raw.startsWith("kelvin") || raw == "k" -> "k"
        raw.startsWith("dolar") || raw == "usd" -> "usd"
        raw.startsWith("euro") || raw == "eur" -> "eur"
        raw.startsWith("dirham") || raw == "aed" -> "aed"
        raw.startsWith("pesos mexicanos") || raw == "mxn" -> "mxn"
        else -> raw
    }

    private fun unitDisplay(u: String): String = when (u) {
        "c" -> "°C"
        "f" -> "°F"
        "k" -> "K"
        "usd", "eur", "aed", "mxn", "cop", "ars", "clp", "pen" -> u.uppercase()
        else -> u
    }

    private fun formatNumber(value: Double): String {
        if (!value.isFinite()) return "—"
        if (abs(value) >= 1e15) return String.format(Locale.US, "%.6g", value)
        val rounded = kotlin.math.round(value * 10000.0) / 10000.0
        return if (abs(rounded - rounded.toLong()) < 1e-9) {
            rounded.toLong().toString()
        } else {
            String.format(Locale.US, "%.4f", rounded).trimEnd('0').trimEnd('.')
        }
    }

    /**
     * Safe recursive-descent arithmetic expression parser (no eval, zero injection risk).
     */
    private class ArithmeticParser(private val input: String) {
        private var pos = -1
        private var ch = 0
        private var depth = 0

        private fun nextChar() {
            ch = if (++pos < input.length) input[pos].code else -1
        }

        private fun eat(charToEat: Int): Boolean {
            while (ch == ' '.code) nextChar()
            if (ch == charToEat) {
                nextChar()
                return true
            }
            return false
        }

        fun parse(): Double {
            nextChar()
            val x = parseExpression()
            while (ch == ' '.code) nextChar()
            if (pos < input.length) throw IllegalArgumentException("Unexpected char: ${ch.toChar()}")
            return x
        }

        private fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                x = when {
                    eat('+'.code) -> x + parseTerm()
                    eat('-'.code) -> x - parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (true) {
                x = when {
                    eat('*'.code) -> x * parseFactor()
                    eat('/'.code) -> {
                        val denom = parseFactor()
                        if (abs(denom) < 1e-12) throw ArithmeticException("Division by zero")
                        x / denom
                    }
                    else -> return x
                }
            }
        }

        private fun parseFactor(): Double {
            if (++depth > 64) throw IllegalArgumentException("Expresión demasiado anidada")
            try {
                return parseFactorInner()
            } finally {
                depth--
            }
        }

        private fun parseFactorInner(): Double {
            if (eat('+'.code)) return parseFactor()
            if (eat('-'.code)) return -parseFactor()

            var x: Double
            val startPos = pos
            when {
                eat('('.code) -> {
                    x = parseExpression()
                    if (!eat(')'.code)) throw IllegalArgumentException("Missing closing paren")
                }
                (ch in '0'.code..'9'.code) || ch == '.'.code -> {
                    while ((ch in '0'.code..'9'.code) || ch == '.'.code) nextChar()
                    x = input.substring(startPos, pos).toDouble()
                }
                else -> throw IllegalArgumentException("Unexpected char")
            }

            if (eat('^'.code)) x = x.pow(parseFactor())
            return x
        }
    }
}
