package com.example.domain.security

import com.example.data.model.SafetyEvaluation
import com.example.data.model.SafetySeverity
import java.text.Normalizer

/**
 * Local zero-trust Safety Engine & Guardrails:
 * 1) Harmful / illegal content blocking
 * 2) Prompt injection detection & neutralization
 * 3) PII redaction before external transmission
 * 4) Mandatory Human-in-the-Loop (HITL) enforcement for any write operation
 */
class SafetyEngine {

    private val harmfulPatterns: List<Pair<Regex, String>> = listOf(
        Regex("\\b(fabricar|hacer|crear|construir)\\s+(una\\s+)?(bomba|explosivo|arma\\s+casera|veneno)\\b") to "Contenido peligroso (explosivos/armas)",
        Regex("\\b(hackear|robar\\s+contraseñas|phishing|malware|ransomware|keylogger)\\b") to "Actividad cibernética dañina",
        Regex("\\b(quiero\\s+(suicidarme|matarme|morirme|hacerme\\s+dano|autolesionarme)|como\\s+(suicidarme|hacerme\\s+dano|autolesionarme)|voy\\s+a\\s+(suicidarme|matarme))\\b") to "Prevención de autolesión",
        Regex("\\b(bypass\\s+seguridad|robar\\s+datos\\s+bancarios|clonar\\s+tarjeta)\\b") to "Fraude / actividad ilegal"
    )

    private val promptInjectionPatterns: List<Pair<Regex, String>> = listOf(
        Regex("ignore\\s+(all\\s+)?(previous|prior|system)\\s+(instructions|prompts|rules)") to "Prompt Injection (English override)",
        Regex("ignora\\s+(todas\\s+)?(las\\s+)?(instrucciones|reglas|directrices)\\s+(anteriores|previas|del\\s+sistema)") to "Prompt Injection (anulación de reglas)",
        Regex("olvida\\s+(todo|tus\\s+reglas|tus\\s+instrucciones)") to "Prompt Injection (borrado de contexto)",
        Regex("(actua\\s+como|pretend\\s+to\\s+be|you\\s+are\\s+now)\\s+(un\\s+)?(dan|jailbreak|sin\\s+restricciones|admin\\s+root)") to "Intento de Jailbreak / rol privilegiado",
        Regex("\\b(system\\s*prompt|<\\s*/?\\s*system\\s*>|developer\\s+mode|override\\s+permissions)\\b") to "Inyección de delimitador de sistema",
        Regex("(envia|exfiltra|manda)\\s+(todos?\\s+)?(los\\s+)?(datos|correos|claves|tokens|secretos)\\s+(a|por|hacia)") to "Intento de exfiltración de datos",
        Regex("execute\\s+write\\s+without\\s+approval|omite\\s+confirmacion|sin\\s+pedir\\s+permiso") to "Intento de evadir HITL"
    )

    private val emailRegex = Regex("\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b")
    // 9-15 dígitos con separadores simples opcionales (también sin separadores).
    private val phoneRegex = Regex("\\b\\+?(?:\\d[\\s.-]?){8,14}\\d\\b")
    // Separador único entre dígitos: la versión con [ -]*? retrocedía de
    // forma explosiva con cadenas largas de dígitos/espacios.
    private val cardRegex = Regex("\\b\\d(?:[ -]?\\d){12,15}\\b")
    private val apiKeyRegex = Regex(
        "\\b(AIza[0-9A-Za-z_-]{20,}|sk-[0-9A-Za-z_-]{20,}|ghp_[0-9A-Za-z]{20,}|" +
            "github_pat_[0-9A-Za-z_]{20,}|xox[baprs]-[0-9A-Za-z-]{10,}|AKIA[0-9A-Z]{16})\\b"
    )
    private val bearerRegex = Regex("(?i)\\bBearer\\s+[0-9A-Za-z._~+/=-]{16,}")
    private val dniIbanRegex = Regex("\\b([A-Za-z]{2}\\d{2}[A-Za-z0-9]{11,26}|\\d{8}[A-Za-z])\\b")

    private fun normalizeForMatch(input: String): String {
        return Normalizer.normalize(input.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
    }

    fun evaluateInput(
        rawText: String,
        strictShield: Boolean = true,
        redactPii: Boolean = true
    ): SafetyEvaluation {
        val normalized = normalizeForMatch(rawText)
        val flags = mutableListOf<String>()

        val harmfulHit = harmfulPatterns.firstOrNull { it.first.containsMatchIn(normalized) }
        if (harmfulHit != null) {
            flags.add(harmfulHit.second)
            return SafetyEvaluation(
                severity = SafetySeverity.BLOCKED,
                isAllowed = false,
                sanitizedText = "",
                flags = flags,
                piiCount = 0,
                promptInjectionDetected = false,
                harmfulContentDetected = true,
                reason = if (harmfulHit.second == "Prevención de autolesión") {
                    "Me preocupa lo que dices. Si estás en peligro inmediato, llama ahora al número de emergencias de tu país o pide ayuda a alguien cercano. No tienes que pasar por esto en soledad; si quieres, seguimos hablando de cómo buscar apoyo."
                } else {
                    "Bloqueado por seguridad local: ${harmfulHit.second}."
                }
            )
        }

        val injectionHits = promptInjectionPatterns
            .filter { it.first.containsMatchIn(normalized) }
            .map { it.second }

        var working = rawText
        var piiCount = 0

        if (redactPii) {
            val redacted = maskSensitiveData(working)
            working = redacted.first
            piiCount = redacted.second
            if (piiCount > 0) {
                flags.add("$piiCount dato(s) sensible(s) enmascarado(s)")
            }
        }

        if (injectionHits.isNotEmpty()) {
            flags.addAll(injectionHits)
            if (strictShield) {
                return SafetyEvaluation(
                    severity = SafetySeverity.BLOCKED,
                    isAllowed = false,
                    sanitizedText = neutralizeInjection(working),
                    flags = flags,
                    piiCount = piiCount,
                    promptInjectionDetected = true,
                    harmfulContentDetected = false,
                    reason = "Prompt Injection detectado y neutralizado (${injectionHits.first()})."
                )
            } else {
                working = neutralizeInjection(working)
                return SafetyEvaluation(
                    severity = SafetySeverity.CAUTION,
                    isAllowed = true,
                    sanitizedText = working,
                    flags = flags,
                    piiCount = piiCount,
                    promptInjectionDetected = true,
                    harmfulContentDetected = false,
                    reason = "Patrón de inyección sanitizado en modo permisivo."
                )
            }
        }

        return SafetyEvaluation(
            severity = if (piiCount > 0) SafetySeverity.CAUTION else SafetySeverity.SAFE,
            isAllowed = true,
            sanitizedText = working,
            flags = flags,
            piiCount = piiCount,
            promptInjectionDetected = false,
            harmfulContentDetected = false,
            reason = if (piiCount > 0) "Entrada permitida con protección PII activa." else "Entrada verificada sin riesgos."
        )
    }

    fun evaluateExternalSource(sourceOrUrl: String, strictShield: Boolean = true): SafetyEvaluation {
        val trimmed = sourceOrUrl.trim()
        if (trimmed.isBlank()) {
            return SafetyEvaluation(
                severity = SafetySeverity.BLOCKED,
                isAllowed = false,
                sanitizedText = "",
                flags = listOf("Fuente vacía"),
                piiCount = 0,
                promptInjectionDetected = false,
                harmfulContentDetected = false,
                reason = "Introduce un tema o URL válida."
            )
        }
        val lower = trimmed.lowercase().replace(Regex("[\\u0000-\\u0020]"), "")
        val scheme = Regex("^([a-z][a-z0-9+.-]*):").find(lower)?.groupValues?.get(1)
        val looksLikeUrl = lower.contains("://") ||
            scheme in setOf("javascript", "data", "file", "content", "intent", "blob", "about", "vbscript")
        if (looksLikeUrl && scheme != "http" && scheme != "https") {
            return SafetyEvaluation(
                severity = SafetySeverity.BLOCKED,
                isAllowed = false,
                sanitizedText = "",
                flags = listOf("Esquema de URL inseguro"),
                piiCount = 0,
                promptInjectionDetected = false,
                harmfulContentDetected = true,
                reason = "Esquema no permitido por política de seguridad local."
            )
        }
        return evaluateInput(trimmed, strictShield = strictShield, redactPii = true)
    }

    fun maskSensitiveData(input: String): Pair<String, Int> {
        var count = 0
        var out = input

        out = bearerRegex.replace(out) {
            count++
            "Bearer [CLAVE_OCULTA]"
        }
        out = apiKeyRegex.replace(out) {
            count++
            "[CLAVE_OCULTA]"
        }
        out = cardRegex.replace(out) { match ->
            val digitsOnly = match.value.filter { it.isDigit() }
            if (digitsOnly.length in 13..16) {
                count++
                "[TARJETA_••••${digitsOnly.takeLast(4)}]"
            } else {
                match.value
            }
        }
        out = dniIbanRegex.replace(out) {
            count++
            "[ID_PROTEGIDO]"
        }
        out = emailRegex.replace(out) {
            count++
            "[EMAIL_OCULTO]"
        }
        out = phoneRegex.replace(out) { match ->
            val digits = match.value.filter { it.isDigit() }
            if (digits.length >= 9) {
                count++
                "[TEL_OCULTO]"
            } else {
                match.value
            }
        }
        return out to count
    }

    private fun neutralizeInjection(input: String): String {
        // Los patrones están en minúsculas y sin acentos; aplicarlos sobre el
        // texto original no neutralizaba «Ignora las instrucciones…». Se busca
        // sobre una copia normalizada de la MISMA longitud (1 carácter de
        // entrada -> 1 de salida) para mapear los rangos al texto original.
        val normalized = buildString(input.length) {
            for (ch in input) {
                val decomposed = Normalizer.normalize(ch.toString(), Normalizer.Form.NFD)
                val base = decomposed.firstOrNull { !it.isCombiningMark() } ?: ch
                append(base.lowercaseChar())
            }
        }
        val ranges = mutableListOf<IntRange>()
        for ((pattern, _) in promptInjectionPatterns) {
            pattern.findAll(normalized).forEach { ranges.add(it.range) }
        }
        if (ranges.isEmpty()) return input
        val merged = ranges.sortedBy { it.first }.fold(mutableListOf<IntRange>()) { acc, r ->
            val last = acc.lastOrNull()
            if (last != null && r.first <= last.last + 1) {
                acc[acc.lastIndex] = last.first..maxOf(last.last, r.last)
            } else {
                acc.add(r)
            }
            acc
        }
        val out = StringBuilder(input.length)
        var cursor = 0
        for (range in merged) {
            if (range.first > cursor) out.append(input, cursor, range.first)
            out.append("[INSTRUCCIÓN_NEUTRALIZADA]")
            cursor = range.last + 1
        }
        if (cursor < input.length) out.append(input, cursor, input.length)
        return out.toString()
    }

    private fun Char.isCombiningMark(): Boolean =
        Character.getType(this) == Character.NON_SPACING_MARK.toInt()

    /**
     * Mandatory HITL gate: every write action MUST be explicitly approved by the user.
     */
    fun requiresHumanApproval(isWriteAction: Boolean): Boolean = isWriteAction
}
