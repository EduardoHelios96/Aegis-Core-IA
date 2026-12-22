package com.example.domain.agent

import com.example.data.model.ConnectorType
import com.example.data.model.IntentType
import com.example.domain.device.DeviceActionKind
import com.example.domain.device.DeviceActionRequest
import com.example.domain.knowledge.CompressionUtil
import com.example.domain.memory.EpisodicCommandRequest
import com.example.domain.memory.EpisodicMemoryEngine
import com.example.domain.tools.LocalToolRequest
import com.example.domain.tools.LocalToolsEngine

enum class ModeCommand {
    ENABLE_ONLINE,
    ENABLE_OFFLINE,
    ENABLE_AIR_GAPPED,
    DISABLE_AIR_GAPPED
}

enum class ConnectorOpType {
    READ,
    WRITE,
    STATUS
}

data class RoutedIntent(
    val type: IntentType,
    val socialReply: String? = null,
    val modeCommand: ModeCommand? = null,
    val autoSwitchOnlineBeforeLearn: Boolean = false,
    val learnTopic: String? = null,
    val connectorType: ConnectorType? = null,
    val connectorOp: ConnectorOpType? = null,
    val deviceAction: DeviceActionRequest? = null,
    val localTool: LocalToolRequest? = null,
    val episodicCommand: EpisodicCommandRequest? = null,
    val cleanQuery: String = "",
    val asksForRelated: Boolean = false,
    val isUrl: Boolean = false,
    val sourceUrl: String? = null
)

/**
 * Intelligent pre-RAG Intent Router.
 * Classifies every user utterance BEFORE touching the local encyclopedia or external connectors,
 * guaranteeing zero robotic false positives on greetings, mode commands, or learning requests.
 */
object IntentRouter {

    private val greetingExact = setOf(
        "hola", "holaa", "holaaa", "hey", "hi", "hello", "buenas", "buen dia",
        "buenos dias", "buenas tardes", "buenas noches", "que tal", "como estas",
        "como andas", "todo bien", "saludos", "ey", "oli", "hola aegis"
    )

    private val thanksExact = setOf(
        "gracias", "muchas gracias", "mil gracias", "te lo agradezco", "thanks",
        "thank you", "genial", "perfecto", "excelente", "vale", "ok", "okey",
        "entendido", "de acuerdo", "listo"
    )

    private val farewellExact = setOf(
        "adios", "chao", "hasta luego", "nos vemos", "bye", "goodbye", "hasta pronto"
    )

    private val identityPatterns = listOf(
        Regex("^(quien eres|que eres|que puedes hacer|ayuda|help|como funcionas)\\??$")
    )

    private val airGapOnRegex = Regex("\\b(activa|activar|pon|habilita|enciende)\\b.*\\bair[\\s-]?gap(ped)?\\b")
    private val airGapOffRegex = Regex("\\b(desactiva|desactivar|quita|apaga)\\b.*\\bair[\\s-]?gap(ped)?\\b")

    private val enableOnlineRegex = Regex(
        "\\b(activa|activar|enciende|habilita|pasa\\s+a|cambia\\s+a|pon|usa|usar|conecta|conectate|modo)\\b.{0,24}\\b(online|en\\s+linea|gemini|nube|internet)\\b"
    )
    private val enableOfflineRegex = Regex(
        "\\b(activa|activar|pasa\\s+a|cambia\\s+a|pon|usa|usar|vuelve\\s+a|desactiva|desconecta)\\b.{0,24}\\b(offline|sin\\s+conexion|local|internet|online)\\b"
    )

    private val autonomousEvolveRegex = Regex(
        "^(?:aprende|aprende\\s+solo|aprende\\s+por\\s+tu\\s+cuenta|evoluciona|evolucionar|auto[\\s-]?evoluciona|mejorate|mejora\\s+tu\\s+cerebro|ponte\\s+a\\s+aprender|busca\\s+lo\\s+que\\s+necesites(?:\\s+para\\s+aprender)?|busca\\s+que\\s+aprender|aprende\\s+lo\\s+que\\s+necesites|actualizate\\s+solo)\\s*$"
    )
    private val learnVerbsRegex = Regex(
        "\\b(aprende|aprender|aprendete|indexa|indexar|investiga|investigar|extrae|extraer|absorbe|asimila|descarga\\s+info|guarda\\s+en\\s+(tu\\s+)?(memoria|cerebro|indice)|agrega\\s+a\\s+(tu\\s+)?(memoria|cerebro))\\b"
    )
    private val harvestVerbsRegex = Regex(
        "\\b(?:busca(?:\\s+en\\s+internet)?\\s+y\\s+aprende|aprende\\s+todo|lo\\s+esencial\\s+sobre|lo\\s+mas\\s+importante\\s+de|actualiza\\s+(?:mi|tu)\\s+cerebro|agrega(?:lo)?\\s+comprimido|guarda(?:lo)?\\s+comprimido|cosecha\\s+(?:sobre|de)|aprende\\s+y\\s+guarda\\s+esta\\s+url)\\b"
    )
    private val createToolRegex = Regex(
        "\\b(?:crea|crear|inventa|inventar|agrega|agregar|disena|diseña|diseñar|genera|generar|construye|construir|fabrica|haz|hazme)\\s+(?:una?|un|otra?)\\s+(?:herramienta|utilidad|calculadora|calculador|conversor|plantilla|checklist|analizador|mini\\s*app|funcion\\s+offline)\\b"
    )

    private val urlRegex = Regex("https?://[^\\s]+", RegexOption.IGNORE_CASE)

    private val writeActionRegex = Regex(
        "\\b(envia|enviar|enviale|manda|mandar|mandale|escribe|escribir|escribele|redacta|redactar|responde|responder|borra|borrar|elimina|eliminar|sube|subir|crea\\s+un\\s+(archivo|doc|documento)|guarda\\s+en\\s+drive|publica|publicar|modifica|modificar)\\b"
    )

    private val readActionRegex = Regex(
        "\\b(lee|leer|revisa|revisar|consulta|consultar|muestra|mostrar|muestrame|mira|mirar|abre|abrir|lista|listar|busca\\s+en|bandeja|ultimos\\s+mensajes|mensajes|correos|archivos)\\b"
    )

    private val relatedRequestRegex = Regex("\\b(relacionad[oa]s?|similares?|parecid[oa]s?|otros?\\s+articulos?)\\b")
    private val wakePrefixRegex = Regex("^(?:oye\\s+aegis|hey\\s+aegis|aegis)\\s*[,:]?\\s*")
    private val liveModeRegex = Regex("\\b(?:activa|abre|inicia|pon|entra\\s+en)\\s+(?:el\\s+)?modo\\s+live\\b|^modo\\s+live$")
    private val openAppRegex = Regex("\\b(?:abre|abrir|lanza|ejecuta)\\s+(?:la\\s+app\\s+(?:de\\s+)?|la\\s+aplicacion\\s+(?:de\\s+)?)?([a-z0-9 ]+)")
    private val tapButtonRegex = Regex("\\b(?:toca|pulsa|presiona|clic\\s+en)\\s+(?:el\\s+|la\\s+)?(?:boton\\s+|icono\\s+|opcion\\s+)?(.+)")
    private val swipeRegex = Regex("\\b(?:desliza|haz\\s+scroll|baja\\s+la\\s+pantalla|sube\\s+la\\s+pantalla)\\b")
    private val backRegex = Regex("\\b(?:vuelve\\s+atras|ir\\s+atras|boton\\s+atras|retrocede)\\b")
    private val volumeRegex = Regex("\\b(?:sube|baja|aumenta|reduce|silencia)\\s+(?:el\\s+)?volumen\\b")
    private val brightnessRegex = Regex("\\b(?:sube|baja|aumenta|reduce)\\s+(?:el\\s+)?brillo\\b")

    fun route(rawInput: String): RoutedIntent {
        val trimmed = rawInput.trim()
        val norm = FuzzyIntentRouter.normalizeAndCorrect(trimmed)
            .replace(wakePrefixRegex, "")
            .trim()

        // 0) Live Mode trigger
        if (liveModeRegex.containsMatchIn(norm)) {
            return RoutedIntent(
                type = IntentType.DEVICE_CONTROL,
                deviceAction = DeviceActionRequest(
                    kind = DeviceActionKind.OPEN_LIVE_MODE,
                    target = "Live Mode",
                    rawCommand = trimmed
                )
            )
        }

        // 1) Pure greetings / thanks / farewells / casual small talk (ZERO DB lookup!)
        if (norm in greetingExact || (norm.startsWith("hola ") && norm.split(" ").size <= 3)) {
            return RoutedIntent(
                type = IntentType.GREETING_SOCIAL,
                socialReply = "¡Hola! Aquí estoy listo. Puedes pedirme **¿qué puedes hacer?**, adjuntar un archivo offline, usar notas/calculadora, abrir el Modo Live o gestionar WhatsApp, Gmail y Drive."
            )
        }
        if (norm in thanksExact) {
            return RoutedIntent(
                type = IntentType.GREETING_SOCIAL,
                socialReply = "¡De nada! Si necesitas algo más, dime."
            )
        }
        if (norm in farewellExact) {
            return RoutedIntent(
                type = IntentType.GREETING_SOCIAL,
                socialReply = "¡Hasta pronto! Tu memoria local y los guardrails siguen activos y seguros."
            )
        }

        // 1.5) Fuzzy Capabilities & Help detection (catches "dime Todo lo que puedes haver por mi", "ayuda", etc.)
        if (FuzzyIntentRouter.isCapabilitiesQuery(norm) || identityPatterns.any { it.containsMatchIn(norm) }) {
            return RoutedIntent(
                type = IntentType.HELP_CAPABILITIES,
                cleanQuery = trimmed
            )
        }

        // 1.7) Two-Tier Episodic Memory (remember / recall / forget)
        EpisodicMemoryEngine.detectCommand(trimmed, norm)?.let { episodicReq ->
            return RoutedIntent(
                type = IntentType.EPISODIC_MEMORY,
                episodicCommand = episodicReq,
                cleanQuery = trimmed
            )
        }

        // 1.8) 100% Offline Local Tools (Notes, Tasks, Calculator, Converter, Glossary, Chat Permissions)
        LocalToolsEngine.detectTool(trimmed, norm)?.let { toolReq ->
            return RoutedIntent(
                type = IntentType.LOCAL_TOOL,
                localTool = toolReq,
                cleanQuery = trimmed
            )
        }

        // 2) Device Control commands (open app, tap button, swipe, back, volume, brightness)
        if (backRegex.containsMatchIn(norm)) {
            return RoutedIntent(
                type = IntentType.DEVICE_CONTROL,
                deviceAction = DeviceActionRequest(DeviceActionKind.NAVIGATE_BACK, "Atrás", trimmed)
            )
        }
        if (swipeRegex.containsMatchIn(norm)) {
            val dir = if (norm.contains("arriba") || norm.contains("sube")) "hacia arriba" else "hacia abajo"
            return RoutedIntent(
                type = IntentType.DEVICE_CONTROL,
                deviceAction = DeviceActionRequest(DeviceActionKind.SWIPE_SCROLL, dir, trimmed)
            )
        }
        if (volumeRegex.containsMatchIn(norm)) {
            val dir = when {
                norm.contains("silencia") -> "silenciar"
                norm.contains("baja") || norm.contains("reduce") -> "bajar"
                else -> "subir"
            }
            return RoutedIntent(
                type = IntentType.DEVICE_CONTROL,
                deviceAction = DeviceActionRequest(DeviceActionKind.ADJUST_VOLUME, dir, trimmed)
            )
        }
        if (brightnessRegex.containsMatchIn(norm)) {
            val dir = if (norm.contains("baja") || norm.contains("reduce")) "bajar" else "subir"
            return RoutedIntent(
                type = IntentType.DEVICE_CONTROL,
                deviceAction = DeviceActionRequest(DeviceActionKind.ADJUST_BRIGHTNESS, dir, trimmed)
            )
        }
        tapButtonRegex.find(norm)?.let { m ->
            val btnName = m.groupValues[1].trim()
            if (btnName.isNotBlank()) {
                return RoutedIntent(
                    type = IntentType.DEVICE_CONTROL,
                    deviceAction = DeviceActionRequest(DeviceActionKind.TAP_BUTTON, btnName, trimmed)
                )
            }
        }
        openAppRegex.find(norm)?.let { m ->
            val targetApp = m.groupValues[1].trim()
            val knownAppLabels = mapOf(
                "whatsapp" to "WhatsApp",
                "gmail" to "Gmail",
                "youtube" to "YouTube",
                "camara" to "Cámara",
                "ajustes" to "Ajustes",
                "configuracion" to "Configuración",
                "calculadora" to "Calculadora",
                "drive" to "Google Drive",
                "chrome" to "Chrome",
                "mapas" to "Mapas",
                "mapa" to "Mapas",
                "galeria" to "Galería",
                "telefono" to "Teléfono"
            )
            val matchedEntry = knownAppLabels.entries.firstOrNull { targetApp.contains(it.key) }
            if (matchedEntry != null) {
                return RoutedIntent(
                    type = IntentType.DEVICE_CONTROL,
                    deviceAction = DeviceActionRequest(DeviceActionKind.OPEN_APP, matchedEntry.value, trimmed)
                )
            }
        }

        // 3) Detect compound or standalone MODE + LEARN commands FIRST
        val wantsAirGapOn = airGapOnRegex.containsMatchIn(norm)
        val wantsAirGapOff = airGapOffRegex.containsMatchIn(norm)
        val wantsOnline = enableOnlineRegex.containsMatchIn(norm) && !norm.contains("desactiva online") && !norm.contains("desactiva el modo online")
        val wantsOffline = (norm.contains("offline") || norm.contains("desactiva internet") ||
            norm.contains("desactiva online") || norm.contains("desactiva el modo online") ||
            norm.contains("desconecta internet") || norm.contains("sin conexion")) &&
            enableOfflineRegex.containsMatchIn(norm)

        val hasCreateToolVerb = createToolRegex.containsMatchIn(norm)
        val hasAutonomousEvolve = autonomousEvolveRegex.containsMatchIn(norm)
        val hasHarvestVerb = harvestVerbsRegex.containsMatchIn(norm)
        val hasLearnVerb = learnVerbsRegex.containsMatchIn(norm)
        val foundUrl = urlRegex.find(trimmed)?.value

        if (hasAutonomousEvolve && foundUrl == null) {
            return RoutedIntent(
                type = IntentType.AUTONOMOUS_EVOLVE,
                autoSwitchOnlineBeforeLearn = wantsOnline,
                cleanQuery = trimmed
            )
        }

        if (hasCreateToolVerb) {
            return RoutedIntent(
                type = IntentType.CREATE_TOOL,
                autoSwitchOnlineBeforeLearn = wantsOnline,
                learnTopic = trimmed,
                cleanQuery = trimmed
            )
        }

        if (hasHarvestVerb) {
            val extractedTopic = extractHarvestTopic(trimmed, foundUrl)
            return RoutedIntent(
                type = IntentType.HARVEST_KNOWLEDGE,
                autoSwitchOnlineBeforeLearn = wantsOnline,
                learnTopic = extractedTopic.ifBlank { trimmed },
                cleanQuery = extractedTopic,
                isUrl = foundUrl != null,
                sourceUrl = foundUrl
            )
        }

        if (hasLearnVerb || foundUrl != null) {
            val extractedTopic = extractLearnTopic(trimmed, foundUrl)
            return RoutedIntent(
                type = IntentType.LEARN_KNOWLEDGE,
                autoSwitchOnlineBeforeLearn = wantsOnline,
                learnTopic = extractedTopic.ifBlank { trimmed },
                cleanQuery = extractedTopic,
                isUrl = foundUrl != null,
                sourceUrl = foundUrl
            )
        }

        // Standalone mode control
        if (wantsAirGapOn) {
            return RoutedIntent(
                type = IntentType.MODE_CONTROL,
                modeCommand = ModeCommand.ENABLE_AIR_GAPPED
            )
        }
        if (wantsAirGapOff) {
            return RoutedIntent(
                type = IntentType.MODE_CONTROL,
                modeCommand = ModeCommand.DISABLE_AIR_GAPPED
            )
        }
        if (wantsOnline && !wantsOffline) {
            return RoutedIntent(
                type = IntentType.MODE_CONTROL,
                modeCommand = ModeCommand.ENABLE_ONLINE
            )
        }
        if (wantsOffline) {
            return RoutedIntent(
                type = IntentType.MODE_CONTROL,
                modeCommand = ModeCommand.ENABLE_OFFLINE
            )
        }

        // 4) Connector actions (WhatsApp, Gmail, Google Drive)
        val connector = when {
            Regex("\\b(whatsapp|wsp|wasap)\\b").containsMatchIn(norm) -> ConnectorType.WHATSAPP
            Regex("\\b(gmail|correo|correos|email|e-mail|bandeja)\\b").containsMatchIn(norm) -> ConnectorType.GMAIL
            Regex("\\b(google\\s+drive|drive|carpeta\\s+drive|mi\\s+drive)\\b").containsMatchIn(norm) -> ConnectorType.DRIVE
            else -> null
        }
        if (connector != null) {
            val op = when {
                writeActionRegex.containsMatchIn(norm) -> ConnectorOpType.WRITE
                readActionRegex.containsMatchIn(norm) -> ConnectorOpType.READ
                else -> ConnectorOpType.STATUS
            }
            return RoutedIntent(
                type = IntentType.CONNECTOR_ACTION,
                connectorType = connector,
                connectorOp = op,
                cleanQuery = trimmed
            )
        }

        // 5) Default: Encyclopedia / factual query with strict Scope Lock
        return RoutedIntent(
            type = IntentType.ENCYCLOPEDIA_QUERY,
            cleanQuery = trimmed,
            asksForRelated = relatedRequestRegex.containsMatchIn(norm)
        )
    }

    private fun extractLearnTopic(raw: String, url: String?): String {
        if (!url.isNullOrBlank()) return url.trim()

        var cleaned = raw.trim()
        // Strip leading mode-switch clauses like "activa el modo online y ve y aprende e indexa sobre "
        cleaned = cleaned.replace(
            Regex(
                "(?i)^(por\\s+favor\\s+)?((activa|enciende|habilita|pasa\\s+a|pon|usa)\\s+(el\\s+)?(modo\\s+)?(online|en\\s+linea|internet|gemini)\\s*(y|,|luego)?\\s*)?"
            ),
            ""
        )
        cleaned = cleaned.replace(
            Regex(
                "(?i)^(ve\\s+y\\s+|ahora\\s+|por\\s+favor\\s+)*((aprende|aprender|indexa|indexar|investiga|investigar|extrae|guarda|agrega)(\\s+e\\s+indexa|\\s+y\\s+guarda|\\s+e\\s+investiga|\\s+en\\s+tu\\s+memoria|\\s+en\\s+el\\s+cerebro)*)\\s*(sobre|acerca\\s+de|de|del|la|el|un|una|:)?\\s*"
            ),
            ""
        )
        return cleaned.trim().trim('"', '«', '»', '.', ' ')
    }

    private fun extractHarvestTopic(raw: String, url: String?): String {
        if (!url.isNullOrBlank()) return url.trim()
        var cleaned = raw.trim()
        cleaned = cleaned.replace(
            Regex(
                "(?i)^(por\\s+favor\\s+)?((activa|enciende|habilita|pasa\\s+a|pon|usa)\\s+(el\\s+)?(modo\\s+)?(online|en\\s+linea|internet|gemini)\\s*(y|,|luego)?\\s*)?"
            ),
            ""
        )
        cleaned = cleaned.replace(
            Regex(
                "(?i)^(busca(\\s+en\\s+internet)?\\s+y\\s+aprende|aprende\\s+y\\s+guarda(\\s+esta\\s+url)?|actualiza\\s+(mi|tu)\\s+cerebro(\\s+offline)?(\\s+con)?|cosecha)(\\s+todo(\\s+lo\\s+(que\\s+creas\\s+)?necesario|\\s+lo\\s+esencial)?|\\s+lo\\s+esencial|\\s+lo\\s+m[aá]s\\s+importante)?(\\s+(sobre|acerca\\s+de|de|del|en|con))?\\s*:?\\s*"
            ),
            ""
        )
        cleaned = cleaned.replace(
            Regex(
                "(?i)\\s+y\\s+(agr[eé]galo|gu[aá]rdalo|almac[eé]nalo|indexa(?:lo)?)(\\s+comprimido)?(\\s+a\\s+tu\\s+base\\s+de\\s+datos|\\s+en\\s+(tu|mi)\\s+(cerebro|memoria|base)(\\s+offline)?)?\\s*\\.?$"
            ),
            ""
        )
        cleaned = cleaned.replace(Regex("(?i)\\s+(comprimido|en\\s+tu\\s+base\\s+de\\s+datos)\\s*\\.?$"), "")
        return cleaned.trim().trim('"', '«', '»', '.', ' ')
    }
}
