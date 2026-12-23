package com.example.domain.agent

import com.example.data.model.ConnectorType
import com.example.data.model.IntentType
import com.example.data.model.PhoneActionKind
import com.example.domain.device.DeviceActionKind
import com.example.domain.device.DeviceActionRequest
import com.example.domain.device.PhoneActionExecutor
import com.example.domain.device.PhoneActionRequest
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
    val sourceUrl: String? = null,
    val needsConversationMemory: Boolean = false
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

    private val identityNameRegex = Regex(
        "\\b(como te llamas|cual es tu nombre|tu nombre|quien eres|que eres|quien te creo|como te dicen)\\b"
    )

    private val conversationalFollowUpRegex = Regex(
        "(?i)^(dame\\s+(el|un)\\s+resumen|resumelo|resumeme(\\s+eso|\\s+lo\\s+anterior)?|hazme\\s+un\\s+resumen|" +
            "explicalo\\s+(mejor|mas\\s+claro|simple|paso\\s+a\\s+paso)|explicame\\s+(mejor|eso|mas)|" +
            "mas\\s+detalles|amplia(\\s+eso)?|profundiza(\\s+en\\s+eso)?|y\\s+eso|que\\s+dijiste|" +
            "repitelo|repite\\s+eso|sigue|continua|dime\\s+mas|sobre\\s+eso|lo\\s+anterior)\\??$"
    )

    private val identityPatterns = listOf(
        Regex("^(que puedes hacer|que sabes hacer|ayuda|help|como funcionas)\\??$")
    )

    private val airGapOnRegex = Regex("\\b(activa|activar|pon|habilita|enciende)\\b.*\\bair[\\s-]?gap(ped)?\\b")
    private val airGapOffRegex = Regex("\\b(desactiva|desactivar|quita|apaga)\\b.*\\bair[\\s-]?gap(ped)?\\b")

    private val enableOnlineRegex = Regex(
        "\\b(activa|activar|enciende|habilita|pasa\\s+a|cambia\\s+a|pon|usa|usar|conecta|conectate|modo)\\b.{0,24}\\b(online|en\\s+linea|gemini|nube|internet)\\b"
    )
    private val enableOfflineRegex = Regex(
        "\\b(activa|activar|pasa\\s+a|cambia\\s+a|pon|usa|usar|vuelve\\s+a|desactiva|desconecta)\\b.{0,24}\\b(offline|sin\\s+conexion|local|internet|online)\\b"
    )

    // Comando de evolución/auto-aprendizaje. Anclado a la frase completa para
    // no secuestrar «aprende todo sobre X» (eso es cosecha de un tema).
    // El texto ya viene normalizado sin acentos ni puntuación.
    private val autonomousEvolveRegex = Regex(
        "^(?:aprende|aprende\\s+solo|aprende\\s+por\\s+tu\\s+cuenta|" +
            "aprende\\s+todo\\s+lo\\s+que\\s+(?:creas\\s+que\\s+)?necesites(?:\\s+aprender)?|" +
            "aprende\\s+todo\\s+lo\\s+necesario|aprende\\s+lo\\s+que\\s+necesites|" +
            "evoluciona|evolucionar|quiero\\s+que\\s+evoluciones|auto[\\s-]?evoluciona|" +
            "mejorate|auto[\\s-]?mejorate|mejora\\s+tu\\s+cerebro|ponte\\s+a\\s+aprender|" +
            "revisate(?:\\s+y\\s+(?:mejora|mejorate))?|revisa\\s+tus\\s+(?:carencias|errores|fallos)(?:\\s+y\\s+(?:errores|carencias|fallos))?|" +
            "busca\\s+tus\\s+(?:carencias|errores|fallos)(?:\\s+y\\s+(?:errores|carencias|fallos))?|" +
            "encuentra\\s+tus\\s+(?:carencias|errores|fallos)|" +
            "busca\\s+lo\\s+que\\s+necesites(?:\\s+para\\s+aprender)?|busca\\s+que\\s+aprender|" +
            "actualizate\\s+solo)\\s*$"
    )
    // Negación o pregunta delante del comando: «no evoluciones»,
    // «no quiero que aprendas todo…», «¿puedes evolucionar?» no disparan.
    private val negatedEvolveRegex = Regex(
        "\\b(?:no|nunca|jamas|tampoco)\\s+(?:\\w+\\s+){0,3}?(?:evoluciones|evoluciona|aprendas|aprende|mejores|mejorate|revises|revisate|busques)\\b" +
            "|^(?:puedes|podrias|quieres|sabes)\\b.*\\b(?:evolucionar|aprender|mejorarte)\\b" +
            "|\\b(?:que|como)\\s+(?:pasa|pasaria|ocurre|funciona)\\b.*\\b(?:evoluciona|aprende)\\b"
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

    // Negación delante de un verbo de acción: «no quiero activar el modo
    // online», «sin usar internet», «no debes desactivar el air gap» o
    // «no quiero aprender sobre X» NO son órdenes de ejecutar eso. Sin esta
    // guarda, el infinitivo tras la negación disparaba el cambio de modo
    // (salida a internet incluida), el aprendizaje o la creación.
    private val negatedCommandRegex = Regex(
        "\\b(?:no|nunca|jamas|tampoco|sin)\\s+" +
            "(?:quiero\\s+(?:que\\s+)?|debes\\s+|deberias\\s+|puedes\\s+|hay\\s+que\\s+|vayas\\s+a\\s+)?" +
            "(?:\\w+\\s+){0,2}?" +
            "(?:activar|activa|actives|desactivar|desactiva|desactives|encender|enciende|enciendas|" +
            "apagar|apaga|apagues|aprender|aprende|aprendas|indexar|indexa|investigar|investiga|" +
            "crear|crea|crees|inventar|inventa|abrir|abre|abras|usar|usa|uses|conecta|conectes|" +
            "desconectar|desconecta|desconectes|pasar|pasa|pases|cambiar|cambia|cambies|poner|pon|pongas|" +
            "entrar|entra|entres|iniciar|inicia|inicies|tocar|toca|toques|pulsar|pulsa|subir|sube|subas|" +
            "bajar|baja|bajes|volver|vuelve|deslizar|desliza|buscar|busca|cosechar|guardar|guarda)\\b"
    )

    // Pregunta informativa («¿cómo se activa el modo online?», «¿cómo
    // aprende una IA?»): pide explicación, no ejecución. Las peticiones
    // corteses («¿puedes abrir WhatsApp?») sí son órdenes y no entran aquí.
    private val informationalQuestionRegex = Regex(
        "^(?:como|que|por\\s+que|cuando|donde|quien|cual|cuales)\\b"
    )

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

    // Anchored phone commands whose payload is literal text or a specific
    // target (copy/share text, SMS/email body, calendar title, maps place).
    // These are checked BEFORE local tools so e.g. "copia esto: bloquea todo"
    // or "envía un sms al 612… diciendo 100 usd a eur" is never reinterpreted
    // as a permission lock or a unit conversion. Matched on normalized text.
    private val anchoredPhonePrefixRegex = Regex(
        "^(?:copia(?:r)?(?:me)?\\s+(?:esto|este\\s+texto|lo\\s+siguiente|al\\s+portapapeles|en\\s+el\\s+portapapeles)\\b" +
            "|comparte(?:r)?(?:me)?\\b" +
            "|(?:envia|manda|redacta)\\s+(?:un\\s+)?(?:sms|email|correo)\\b" +
            "|(?:llama|llamar|marca|marcar)\\s+(?:a|al)\\b" +
            "|(?:crea|anade|agrega|programa|pon)\\s+(?:un\\s+|una\\s+)?(?:evento|cita)\\b" +
            "|(?:abre|abrir|visita|entra\\s+en|ve\\s+a)\\s+https?\\b" +
            "|busca(?:r)?\\s+en\\s+(?:el\\s+)?mapas?\\b" +
            "|busca(?:r)?\\b.*\\ben\\s+mapas?$" +
            "|como\\s+lleg(?:o|ar)\\s+a\\b" +
            "|llevame\\s+a\\b" +
            "|ruta\\s+(?:a|hasta)\\b)"
    )

    fun route(rawInput: String): RoutedIntent {
        val trimmed = rawInput.trim()
        val norm = FuzzyIntentRouter.normalizeAndCorrect(trimmed)
            .replace(wakePrefixRegex, "")
            .trim()
        val negatedCommand = negatedCommandRegex.containsMatchIn(norm)
        val informationalQuestion = (trimmed.contains('?') || trimmed.contains('¿')) &&
            informationalQuestionRegex.containsMatchIn(norm) &&
            !norm.contains("puedes") && !norm.contains("podrias")
        // Una orden negada o una pregunta informativa nunca ejecuta acciones:
        // cae a consulta normal para que se responda/explique sin actuar.
        val actionBlocked = negatedCommand || informationalQuestion

        // 0) Live Mode trigger
        if (!actionBlocked && liveModeRegex.containsMatchIn(norm)) {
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
        // «hola borra todo» no es un saludo: solo saludo corto con vocativo.
        if (norm in greetingExact ||
            (norm.startsWith("hola ") && norm.split(" ").size <= 3 &&
                norm.split(" ").last() in setOf("aegis", "amigo", "amiga", "buenas", "gracias"))
        ) {
            return RoutedIntent(
                type = IntentType.GREETING_SOCIAL,
                socialReply = "¡Hola! Aquí estoy. Puedes preguntarme algo, pedirme **¿qué puedes hacer?**, adjuntar un archivo o usar notas y calculadora sin conexión."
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
                socialReply = "¡Hasta pronto! Todo queda guardado en tu teléfono."
            )
        }
        if (!norm.startsWith("no ") && identityNameRegex.containsMatchIn(norm) && norm.split(" ").size <= 7) {
            return RoutedIntent(
                type = IntentType.GREETING_SOCIAL,
                socialReply = "Soy **Aegis Core**, tu asistente personal. Trabajo con lo guardado en tu teléfono y, solo cuando lo autorizas, también puedo consultar internet."
            )
        }

        // 1.5) Fuzzy Capabilities & Help detection (catches "dime Todo lo que puedes haver por mi", "ayuda", etc.)
        if (FuzzyIntentRouter.isCapabilitiesQuery(norm) || identityPatterns.any { it.containsMatchIn(norm) }) {
            return RoutedIntent(
                type = IntentType.HELP_CAPABILITIES,
                cleanQuery = trimmed
            )
        }

        // 1.6) Short referential follow-ups ("dame el resumen", "resúmelo", "explícalo mejor")
        // -> bypass random FTS5 hits and inject recent chat history into the prompt.
        if (conversationalFollowUpRegex.matches(norm)) {
            return RoutedIntent(
                type = IntentType.ENCYCLOPEDIA_QUERY,
                cleanQuery = trimmed,
                needsConversationMemory = true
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

        // 1.75) Anchored phone commands with literal payloads (copy/share/SMS/
        // email/calendar/maps/link) before local tools can reinterpret them.
        if (anchoredPhonePrefixRegex.containsMatchIn(norm)) {
            PhoneActionExecutor.detectCommand(trimmed, norm)?.let { phoneReq ->
                return deviceControlIntent(phoneReq, trimmed)
            }
        }

        // 1.8) 100% Offline Local Tools (Notes, Tasks, Calculator, Converter, Glossary, Chat Permissions)
        LocalToolsEngine.detectTool(trimmed, norm)?.let { toolReq ->
            return RoutedIntent(
                type = IntentType.LOCAL_TOOL,
                localTool = toolReq,
                cleanQuery = trimmed
            )
        }

        // 2) Device Control & Explicit Safe Phone Actions (torch, alarm, timer, settings, dial/SMS/email prep, volume, apps)
        PhoneActionExecutor.detectCommand(trimmed, norm)?.let { phoneReq ->
            return deviceControlIntent(phoneReq, trimmed)
        }
        if (!actionBlocked && backRegex.containsMatchIn(norm)) {
            return RoutedIntent(
                type = IntentType.DEVICE_CONTROL,
                deviceAction = DeviceActionRequest(DeviceActionKind.NAVIGATE_BACK, "Atrás", trimmed)
            )
        }
        if (!actionBlocked && swipeRegex.containsMatchIn(norm)) {
            val dir = if (norm.contains("arriba") || norm.contains("sube")) "hacia arriba" else "hacia abajo"
            return RoutedIntent(
                type = IntentType.DEVICE_CONTROL,
                deviceAction = DeviceActionRequest(DeviceActionKind.SWIPE_SCROLL, dir, trimmed)
            )
        }
        if (!actionBlocked && volumeRegex.containsMatchIn(norm)) {
            val dir = when {
                norm.contains("silencia") -> "silenciar"
                norm.contains("baja") || norm.contains("reduce") -> "bajar"
                else -> "subir"
            }
            return RoutedIntent(
                type = IntentType.DEVICE_CONTROL,
                deviceAction = DeviceActionRequest(
                    kind = DeviceActionKind.ADJUST_VOLUME,
                    target = dir,
                    rawCommand = trimmed,
                    phoneAction = PhoneActionRequest(PhoneActionKind.ADJUST_VOLUME, dir, trimmed)
                )
            )
        }
        if (!actionBlocked && brightnessRegex.containsMatchIn(norm)) {
            val dir = if (norm.contains("baja") || norm.contains("reduce")) "bajar" else "subir"
            return RoutedIntent(
                type = IntentType.DEVICE_CONTROL,
                deviceAction = DeviceActionRequest(DeviceActionKind.ADJUST_BRIGHTNESS, dir, trimmed)
            )
        }
        (if (actionBlocked) null else tapButtonRegex.find(norm))?.let { m ->
            val btnName = m.groupValues[1].trim()
            if (btnName.isNotBlank()) {
                return RoutedIntent(
                    type = IntentType.DEVICE_CONTROL,
                    deviceAction = DeviceActionRequest(DeviceActionKind.TAP_BUTTON, btnName, trimmed)
                )
            }
        }
        (if (actionBlocked) null else openAppRegex.find(norm))?.let { m ->
            val targetApp = m.groupValues[1].trim()
            val excludedTargets = setOf("notas", "mis notas", "cerebro", "conectores", "seguridad", "modo live", "el modo live", "live", "macros", "glosario")
            val knownAppLabels = mapOf(
                "whatsapp" to "WhatsApp",
                "gmail" to "Gmail",
                "youtube" to "YouTube",
                "spotify" to "Spotify",
                "camara" to "Cámara",
                "ajustes" to "Ajustes",
                "configuracion" to "Configuración",
                "calculadora" to "Calculadora",
                "drive" to "Google Drive",
                "chrome" to "Chrome",
                "mapas" to "Mapas",
                "maps" to "Maps",
                "mapa" to "Mapas",
                "galeria" to "Galería",
                "telefono" to "Teléfono"
            )
            // Palabra completa (no «spotifyx») y la primera mencionada
            // («abre la cámara de WhatsApp» abre la cámara, no WhatsApp).
            val matchedEntry = knownAppLabels.entries
                .mapNotNull { entry ->
                    Regex("\\b${Regex.escape(entry.key)}\\b").find(targetApp)
                        ?.let { match -> match.range.first to entry }
                }
                .minByOrNull { it.first }
                ?.second
            if (matchedEntry != null) {
                return RoutedIntent(
                    type = IntentType.DEVICE_CONTROL,
                    deviceAction = DeviceActionRequest(
                        kind = DeviceActionKind.OPEN_APP,
                        target = matchedEntry.value,
                        rawCommand = trimmed,
                        phoneAction = PhoneActionRequest(PhoneActionKind.OPEN_APP, matchedEntry.value, trimmed)
                    )
                )
            }
            if (targetApp.isNotBlank() &&
                targetApp !in excludedTargets &&
                !targetApp.contains("archivo") &&
                !targetApp.contains("url") &&
                targetApp.split(" ").none {
                    it in setOf("puerta", "ventana", "foto", "imagen", "video", "enlace", "link")
                } &&
                (norm.startsWith("abre la app") || norm.startsWith("abre la aplicacion") || targetApp.split(" ").size <= 2)
            ) {
                val pretty = targetApp.replaceFirstChar { it.uppercase() }
                return RoutedIntent(
                    type = IntentType.DEVICE_CONTROL,
                    deviceAction = DeviceActionRequest(
                        kind = DeviceActionKind.OPEN_APP,
                        target = pretty,
                        rawCommand = trimmed,
                        phoneAction = PhoneActionRequest(PhoneActionKind.OPEN_APP, pretty, trimmed)
                    )
                )
            }
        }

        // 3) Detect compound or standalone MODE + LEARN commands FIRST
        val wantsAirGapOn = !actionBlocked && airGapOnRegex.containsMatchIn(norm)
        val wantsAirGapOff = !actionBlocked && airGapOffRegex.containsMatchIn(norm)
        val wantsOnline = !actionBlocked && enableOnlineRegex.containsMatchIn(norm) && !norm.contains("desactiva online") && !norm.contains("desactiva el modo online")
        val wantsOffline = !actionBlocked && (norm.contains("offline") || norm.contains("desactiva internet") ||
            norm.contains("desactiva online") || norm.contains("desactiva el modo online") ||
            norm.contains("desconecta internet") || norm.contains("sin conexion")) &&
            enableOfflineRegex.containsMatchIn(norm)

        val hasCreateToolVerb = !actionBlocked && createToolRegex.containsMatchIn(norm)
        val hasAutonomousEvolve = autonomousEvolveRegex.containsMatchIn(norm) &&
            !negatedEvolveRegex.containsMatchIn(norm) &&
            !trimmed.contains('?') && !trimmed.contains('¿')
        val hasHarvestVerb = !actionBlocked && harvestVerbsRegex.containsMatchIn(norm)
        val hasLearnVerb = !actionBlocked && learnVerbsRegex.containsMatchIn(norm)
        val foundUrl = urlRegex.find(trimmed)?.value
        // Pegar un enlace dentro de una pregunta no autoriza a descargarlo e
        // indexarlo: solo una URL sola (o con verbo de aprender) se aprende.
        val isBareUrl = foundUrl != null && trimmed.trim('¿', '?', '¡', '!', ' ') == foundUrl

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

        if (hasLearnVerb || isBareUrl) {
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
        if (connector != null && !actionBlocked &&
            !Regex("^(?:que es|que significa|como funciona|para que sirve|quien creo|historia de)\\b")
                .containsMatchIn(norm)
        ) {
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

    private fun deviceControlIntent(phoneReq: PhoneActionRequest, trimmed: String): RoutedIntent {
        // DeviceActionKind has no entries for the newer phone actions; the real
        // kind travels in phoneAction and AgentOrchestrator executes it through
        // PhoneActionExecutor whenever phoneAction != null, so the mapped kind
        // is only a placeholder for those.
        val mappedKind = when (phoneReq.kind) {
            PhoneActionKind.OPEN_APP -> DeviceActionKind.OPEN_APP
            PhoneActionKind.ADJUST_VOLUME -> DeviceActionKind.ADJUST_VOLUME
            else -> DeviceActionKind.OPEN_APP
        }
        return RoutedIntent(
            type = IntentType.DEVICE_CONTROL,
            deviceAction = DeviceActionRequest(
                kind = mappedKind,
                target = phoneReq.target,
                rawCommand = trimmed,
                phoneAction = phoneReq
            )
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
