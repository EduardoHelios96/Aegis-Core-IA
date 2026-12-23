package com.example.domain.agent

import com.example.domain.knowledge.CompressionUtil
import kotlin.math.abs
import kotlin.math.min

/**
 * Lightweight offline NLP preprocessor and fuzzy intent matcher.
 * Normalizes mobile typing quirks, strips accents/punctuation, corrects frequent
 * Spanish keyboard & voice-dictation typos, and performs bounded Levenshtein matching.
 */
object FuzzyIntentRouter {

    private val typoDictionary = mapOf(
        // Verbs & question words
        "haver" to "hacer",
        "acer" to "hacer",
        "ahcer" to "hacer",
        "hser" to "hacer",
        "hacr" to "hacer",
        "hacerr" to "hacer",
        "aces" to "haces",
        "haves" to "haces",
        "pueds" to "puedes",
        "peudes" to "puedes",
        "pudes" to "puedes",
        "pueeds" to "puedes",
        "puedo" to "puedo",
        "sirbes" to "sirves",
        "sirvees" to "sirves",
        "sribes" to "sirves",
        "q" to "que",
        "k" to "que",
        "ke" to "que",
        "qe" to "que",
        "xq" to "porque",
        "porq" to "porque",
        "cuanto" to "cuanto",
        "kuanto" to "cuanto",
        "qanto" to "cuanto",
        "todo" to "todo",
        "tdoo" to "todo",
        "tdo" to "todo",
        "tod" to "todo",
        // Capabilities / help
        "ayud" to "ayuda",
        "aiuda" to "ayuda",
        "aydaa" to "ayuda",
        "ayudaa" to "ayuda",
        "komandos" to "comandos",
        "comndos" to "comandos",
        "comnados" to "comandos",
        "comandoss" to "comandos",
        "funsiones" to "funciones",
        "funcones" to "funciones",
        "finciones" to "funciones",
        "funcions" to "funciones",
        "capasidades" to "capacidades",
        "capasidad" to "capacidades",
        "capacidads" to "capacidades",
        // Apps / connectors
        "watsap" to "whatsapp",
        "wasap" to "whatsapp",
        "whatsap" to "whatsapp",
        "whasapp" to "whatsapp",
        "wattsap" to "whatsapp",
        "watsapp" to "whatsapp",
        "wsp" to "whatsapp",
        "whastapp" to "whatsapp",
        "gmil" to "gmail",
        "gmal" to "gmail",
        "gamil" to "gmail",
        "gmeil" to "gmail",
        "jimail" to "gmail",
        "driev" to "drive",
        "driv" to "drive",
        "drve" to "drive",
        "draiv" to "drive",
        // Greetings & common commands
        "ola" to "hola",
        "holaa" to "hola",
        "holaaa" to "hola",
        "bunas" to "buenas",
        "bueas" to "buenas",
        "grasis" to "gracias",
        "grasias" to "gracias",
        "gracas" to "gracias",
        "permizo" to "permiso",
        "permizos" to "permisos",
        "permiz" to "permisos",
        "permiss" to "permisos",
        "blokea" to "bloquea",
        "bloqua" to "bloquea",
        "blokear" to "bloquear",
        "bloqear" to "bloquear",
        "taria" to "tarea",
        "tarae" to "tarea",
        "tareaa" to "tarea",
        "notaa" to "nota",
        "notass" to "notas",
        "conbierte" to "convertir",
        "convirte" to "convierte",
        "conviert" to "convierte",
        "tradus" to "traduce",
        "traduse" to "traduce",
        "traducir" to "traduce",
        "ingls" to "ingles",
        "ingel" to "ingles",
        "espaniol" to "espanol",
        "espano" to "espanol",
        "kamara" to "camara",
        "acmara" to "camara",
        "pantaya" to "pantalla",
        "pnatalla" to "pantalla",
        "acsesibilidad" to "accesibilidad",
        "accesivilidad" to "accesibilidad",
        "muetrame" to "muestrame",
        "muestraa" to "muestra",
        "ensename" to "muestrame",
        "enseñame" to "muestrame",
        "ensena" to "muestra",
        "dme" to "dime",
        "dmie" to "dime",
        "onlain" to "online",
        "onli" to "online",
        "oflain" to "offline",
        "ofline" to "offline",
        "offlin" to "offline",
        "aprede" to "aprende",
        "aprener" to "aprender",
        "evolusiona" to "evoluciona",
        "evolucina" to "evoluciona",
        "mejorat" to "mejorate",
        "indeca" to "indexa",
        "indxa" to "indexa"
    )

    private val capabilitiesTokens = listOf(
        "ayuda", "comandos", "funciones", "capacidades", "herramientas", "utilidades", "habilidades"
    )

    private val capabilitiesPhrases = listOf(
        "que puedes hacer",
        "todo lo que puedes hacer",
        "dime todo lo que puedes hacer",
        "que puedes hacer por mi",
        "que sabes hacer",
        "que haces",
        "para que sirves",
        "cuales son tus funciones",
        "cuales son tus capacidades",
        "cuales son tus comandos",
        "que funciones tienes",
        "que herramientas tienes",
        "que utilidades tienes",
        "como te uso",
        "como puedes ayudarme",
        "en que me puedes ayudar",
        "que eres capaz de hacer",
        "muestrame tus funciones",
        "lista de comandos",
        "menu de ayuda"
    )

    /**
     * Full normalization pipeline:
     * lowercase -> strip accents -> repair hyphenated `to-do` -> strip stray punctuation -> dictionary typo repair.
     */
    fun normalizeAndCorrect(rawInput: String): String {
        val pre = rawInput
            .lowercase()
            .replace(Regex("\\bto-?do\\b"), "todo")
        val stripped = CompressionUtil.normalizeText(pre)
            .replace(Regex("[¡!¿?.,;:()\\[\\]{}\"'`«»]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (stripped.isBlank()) return ""
        return stripped.split(" ").joinToString(" ") { token ->
            typoDictionary[token] ?: token
        }
    }

    /**
     * Bounded Levenshtein edit distance (optimized two-row DP).
     */
    fun editDistance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length

        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in a.indices) {
            curr[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                curr[j + 1] = min(
                    min(curr[j] + 1, prev[j + 1] + 1),
                    prev[j] + cost
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }

    fun isFuzzyWordMatch(word: String, target: String, maxDistance: Int = defaultTolerance(target)): Boolean {
        if (word == target) return true
        if (abs(word.length - target.length) > maxDistance) return false
        return editDistance(word, target) <= maxDistance
    }

    private fun defaultTolerance(target: String): Int = when {
        target.length <= 3 -> 0
        target.length <= 5 -> 1
        else -> 2
    }

    fun fuzzyContainsToken(tokens: List<String>, target: String, maxDistance: Int = defaultTolerance(target)): Boolean {
        return tokens.any { isFuzzyWordMatch(it, target, maxDistance) }
    }

    /**
     * Checks whether a normalized input roughly contains a multi-word phrase, allowing 1-2 typos per word.
     */
    fun fuzzyMatchPhrase(tokens: List<String>, phrase: String): Boolean {
        val targetWords = phrase.split(" ").filter { it.isNotBlank() }
        if (targetWords.isEmpty()) return false
        if (tokens.size < targetWords.size) return false

        // Sliding window exact/fuzzy token alignment
        for (start in 0..(tokens.size - targetWords.size)) {
            var matches = 0
            for (offset in targetWords.indices) {
                if (isFuzzyWordMatch(tokens[start + offset], targetWords[offset])) {
                    matches++
                }
            }
            if (matches == targetWords.size) return true
        }
        return false
    }

    /**
     * Returns true when the utterance asks about Aegis Core's capabilities, help, functions, or commands,
     * even with mobile keyboard typos like `"dime Todo lo que puedes haver por mi"`.
     */
    fun isCapabilitiesQuery(normalizedText: String): Boolean {
        if (normalizedText.isBlank()) return false
        val tokens = normalizedText.split(" ").filter { it.isNotBlank() }
        // «no quiero ayuda» / «no me digas tus funciones» no piden el menú.
        if (tokens.firstOrNull() in setOf("no", "nunca", "tampoco")) return false

        // Avoid hijacking specific connector/tool/learn/ToolForge questions
        val specificToolTerms = listOf(
            "nota", "notas", "tarea", "tareas", "permiso", "permisos", "bm25", "aprende", "indexa",
            "toolforge", "crea", "crear", "inventa", "inventar", "activa", "activar", "desactiva", "desactivar", "habilita", "apaga",
            "recuerda", "recuerdame", "recuerdo", "recuerdos", "recuerdas", "olvida", "memoriza"
        )
        if ((tokens.any { it in specificToolTerms } ||
                normalizedText.contains("auto-generar") ||
                normalizedText.contains("generar herramientas") ||
                normalizedText.contains("tool forge")
            ) && !fuzzyContainsToken(tokens, "ayuda", 1)
        ) {
            return false
        }

        // 1) Direct standalone/short capability keywords with fuzzy match (<= 2 edits)
        if (tokens.size <= 5 && capabilitiesTokens.any { kw -> fuzzyContainsToken(tokens, kw) }) {
            return true
        }
        if (normalizedText == "help" || normalizedText == "menu") return true

        // 2) Multi-word capability phrases (fuzzy per word)
        if (capabilitiesPhrases.any { phrase -> fuzzyMatchPhrase(tokens, phrase) }) {
            return true
        }

        // 3) Structural fallback: "puedes" + ("hacer" | "ayudar" | "ofrecer" | "realizar")
        val hasPuedes = fuzzyContainsToken(tokens, "puedes", 1) || fuzzyContainsToken(tokens, "sabes", 1)
        val hasHacer = fuzzyContainsToken(tokens, "hacer", 1) ||
            fuzzyContainsToken(tokens, "ayudar", 1) ||
            fuzzyContainsToken(tokens, "ayudarme", 2) ||
            fuzzyContainsToken(tokens, "ofrecer", 2) ||
            fuzzyContainsToken(tokens, "realizar", 2)
        if (hasPuedes && hasHacer && tokens.size <= 14) {
            return true
        }

        // 4) Structural fallback: "tus" + ("funciones" | "capacidades" | "comandos" | "herramientas")
        if (fuzzyContainsToken(tokens, "tus", 0) &&
            capabilitiesTokens.any { kw -> fuzzyContainsToken(tokens, kw) }
        ) {
            return true
        }

        // 5) "que haces" / "para que sirves" / "como funcionas"
        if (fuzzyMatchPhrase(tokens, "como funcionas") ||
            fuzzyMatchPhrase(tokens, "quien eres") ||
            fuzzyMatchPhrase(tokens, "que eres")
        ) {
            return true
        }

        return false
    }
}
