package com.example

import com.example.data.local.SeedKnowledge
import com.example.data.model.ConnectorType
import com.example.data.model.IntentType
import com.example.data.model.KnowledgeCategory
import com.example.data.model.PermissionMode
import com.example.data.model.PermissionTargetKind
import com.example.domain.agent.ConnectorOpType
import com.example.domain.agent.FuzzyIntentRouter
import com.example.domain.agent.IntentRouter
import com.example.domain.agent.ModeCommand
import com.example.domain.device.DeviceActionKind
import com.example.domain.knowledge.CompressionUtil
import com.example.domain.tools.LocalToolKind
import com.example.domain.tools.LocalToolsEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntentRouterAndRagTest {

    @Test
    fun greetingsRouteWithoutEncyclopediaLookup() {
        listOf("hola", "¡Hola!", "hey", "buenos días", "gracias", "adiós", "qué tal").forEach { msg ->
            val routed = IntentRouter.route(msg)
            assertEquals("Expected GREETING_SOCIAL for '$msg'", IntentType.GREETING_SOCIAL, routed.type)
            assertFalse(routed.socialReply.isNullOrBlank())
        }
    }

    @Test
    fun modeControlRoutesAccurately() {
        assertEquals(ModeCommand.ENABLE_ONLINE, IntentRouter.route("activa el modo online").modeCommand)
        assertEquals(ModeCommand.ENABLE_OFFLINE, IntentRouter.route("desactiva el modo online").modeCommand)
        assertEquals(ModeCommand.ENABLE_OFFLINE, IntentRouter.route("pasa a offline").modeCommand)
        assertEquals(ModeCommand.ENABLE_AIR_GAPPED, IntentRouter.route("activa air-gapped").modeCommand)
        assertEquals(ModeCommand.DISABLE_AIR_GAPPED, IntentRouter.route("desactiva air-gapped").modeCommand)
    }

    @Test
    fun compoundOnlineAndLearnExtractsCleanTopic() {
        val routed = IntentRouter.route("activa el modo online y ve y aprende e indexa sobre computación cuántica")
        assertEquals(IntentType.LEARN_KNOWLEDGE, routed.type)
        assertTrue(routed.autoSwitchOnlineBeforeLearn)
        assertEquals("computación cuántica", routed.learnTopic)
    }

    @Test
    fun connectorWriteAndReadAreDetectedStrictly() {
        val writeWsp = IntentRouter.route("Envía un mensaje por WhatsApp diciendo hola")
        assertEquals(IntentType.CONNECTOR_ACTION, writeWsp.type)
        assertEquals(ConnectorType.WHATSAPP, writeWsp.connectorType)
        assertEquals(ConnectorOpType.WRITE, writeWsp.connectorOp)

        val readGmail = IntentRouter.route("Lee mis correos en Gmail")
        assertEquals(IntentType.CONNECTOR_ACTION, readGmail.type)
        assertEquals(ConnectorType.GMAIL, readGmail.connectorType)
        assertEquals(ConnectorOpType.READ, readGmail.connectorOp)
    }

    @Test
    fun stopwordsDoNotCreateFalsePositiveTokens() {
        val tokens = CompressionUtil.tokenize("hola activa el modo online y aprende sobre todo")
        assertTrue("Expected empty tokens but got $tokens", tokens.isEmpty())
    }

    @Test
    fun bm25RejectsUnrelatedQueriesAndMatchesExactTopic() {
        val bm25Tokens = CompressionUtil.buildIndexString(
            title = "RAG Local y Búsqueda Léxica BM25",
            summary = "Recuperación aumentada offline con índices invertidos y puntuación BM25.",
            body = "Combinar resúmenes comprimidos y BM25 permite buscar en pocos milisegundos.",
            tags = listOf("rag", "bm25", "offline")
        )
        val dehydrationTokens = CompressionUtil.buildIndexString(
            title = "Hidratación y Signos de Deshidratación",
            summary = "Reconocimiento rápido de déficit hídrico y rehidratación oral segura.",
            body = "Los signos tempranos incluyen sed intensa, boca seca, fatiga y mareos.",
            tags = listOf("salud", "hidratación", "agua")
        )

        val scoreHit = CompressionUtil.scoreBm25(
            query = "¿Qué es BM25?",
            title = "RAG Local y Búsqueda Léxica BM25",
            tagsCsv = "rag,bm25,offline",
            indexTokens = bm25Tokens,
            summary = "Recuperación aumentada offline con índices invertidos y puntuación BM25.",
            totalDocs = 18,
            docFrequencyProvider = { 1 }
        )
        val scoreMiss = CompressionUtil.scoreBm25(
            query = "aprende sobre computacion cuantica",
            title = "Hidratación y Signos de Deshidratación",
            tagsCsv = "salud,hidratación,agua",
            indexTokens = dehydrationTokens,
            summary = "Reconocimiento rápido de déficit hídrico y rehidratación oral segura.",
            totalDocs = 18,
            docFrequencyProvider = { 1 }
        )

        assertTrue("BM25 exact match should exceed threshold: $scoreHit", scoreHit >= CompressionUtil.MIN_RELEVANCE_THRESHOLD)
        assertTrue("Unrelated dehydration article must be rejected: $scoreMiss", scoreMiss < CompressionUtil.MIN_RELEVANCE_THRESHOLD)
    }

    @Test
    fun deviceControlAndWakeWordRouteAccurately() {
        val openWsp = IntentRouter.route("Oye Aegis, abre WhatsApp")
        assertEquals(IntentType.DEVICE_CONTROL, openWsp.type)
        assertEquals(DeviceActionKind.OPEN_APP, openWsp.deviceAction?.kind)
        assertEquals("WhatsApp", openWsp.deviceAction?.target)

        val openAppPhrase = IntentRouter.route("abre la app de cámara")
        assertEquals(IntentType.DEVICE_CONTROL, openAppPhrase.type)
        assertEquals(DeviceActionKind.OPEN_APP, openAppPhrase.deviceAction?.kind)
        assertEquals("Cámara", openAppPhrase.deviceAction?.target)

        val tapBtn = IntentRouter.route("Toca el botón enviar")
        assertEquals(IntentType.DEVICE_CONTROL, tapBtn.type)
        assertEquals(DeviceActionKind.TAP_BUTTON, tapBtn.deviceAction?.kind)
        assertEquals("enviar", tapBtn.deviceAction?.target)

        val swipeDown = IntentRouter.route("Desliza hacia abajo")
        assertEquals(IntentType.DEVICE_CONTROL, swipeDown.type)
        assertEquals(DeviceActionKind.SWIPE_SCROLL, swipeDown.deviceAction?.kind)

        val goBack = IntentRouter.route("Vuelve atrás")
        assertEquals(IntentType.DEVICE_CONTROL, goBack.type)
        assertEquals(DeviceActionKind.NAVIGATE_BACK, goBack.deviceAction?.kind)

        val volUp = IntentRouter.route("Sube el volumen")
        assertEquals(IntentType.DEVICE_CONTROL, volUp.type)
        assertEquals(DeviceActionKind.ADJUST_VOLUME, volUp.deviceAction?.kind)

        val brightDown = IntentRouter.route("Baja el brillo")
        assertEquals(IntentType.DEVICE_CONTROL, brightDown.type)
        assertEquals(DeviceActionKind.ADJUST_BRIGHTNESS, brightDown.deviceAction?.kind)

        val live = IntentRouter.route("Activa modo Live")
        assertEquals(IntentType.DEVICE_CONTROL, live.type)
        assertEquals(DeviceActionKind.OPEN_LIVE_MODE, live.deviceAction?.kind)
    }

    @Test
    fun fuzzyCapabilitiesDetectsMobileTyposAndVoiceErrors() {
        val inputs = listOf(
            "dime Todo lo que puedes haver por mi",
            "q pueds acer",
            "cuales son tus funsiones",
            "komandos",
            "comndos",
            "para q sirbes",
            "aiuda",
            "ayuda",
            "muestrame to-do lo q puedes ahcer",
            "tus capasidades"
        )
        inputs.forEach { text ->
            val routed = IntentRouter.route(text)
            assertEquals("Expected HELP_CAPABILITIES for '$text' (norm='${FuzzyIntentRouter.normalizeAndCorrect(text)}')", IntentType.HELP_CAPABILITIES, routed.type)
        }
    }

    @Test
    fun localToolsDoNotInterfereAndParseAccurately() {
        // Notes & tasks
        val addNote = IntentRouter.route("guarda una nota: revisar permisos")
        assertEquals(IntentType.LOCAL_TOOL, addNote.type)
        assertEquals(LocalToolKind.NOTE_ADD, addNote.localTool?.kind)
        assertEquals("revisar permisos", addNote.localTool?.payload)

        val addTask = IntentRouter.route("añade tarea: exportar cerebro")
        assertEquals(IntentType.LOCAL_TOOL, addTask.type)
        assertEquals(LocalToolKind.TASK_ADD, addTask.localTool?.kind)
        assertEquals("exportar cerebro", addTask.localTool?.payload)

        val listNotes = IntentRouter.route("mis notas")
        assertEquals(IntentType.LOCAL_TOOL, listNotes.type)
        assertEquals(LocalToolKind.NOTES_LIST, listNotes.localTool?.kind)

        val delNote = IntentRouter.route("borra nota 1")
        assertEquals(IntentType.LOCAL_TOOL, delNote.type)
        assertEquals(LocalToolKind.NOTE_DELETE, delNote.localTool?.kind)
        assertEquals(1, delNote.localTool?.indexOneBased)

        // Calculator & percentages
        val pctRoute = IntentRouter.route("15% de 200")
        assertEquals(IntentType.LOCAL_TOOL, pctRoute.type)
        assertEquals("30", LocalToolsEngine.calculate(pctRoute.localTool!!.payload)?.primaryValue)

        val addPct = LocalToolsEngine.calculate("500 + 21%")
        assertEquals("605", addPct?.primaryValue)

        val math = LocalToolsEngine.calculate("(120 + 45) * 2")
        assertEquals("330", math?.primaryValue)

        // Unit converter
        val temp = LocalToolsEngine.convertUnit("100 c a f")
        assertEquals("212 °F", temp?.primaryValue)

        val dist = LocalToolsEngine.convertUnit("10 km a millas")
        assertNotNull(dist)
        assertTrue(dist!!.primaryValue.startsWith("6.2137"))

        val fx = LocalToolsEngine.convertUnit("100 usd a eur")
        assertNotNull(fx)
        assertTrue(fx!!.disclaimer.contains("aproximada", ignoreCase = true))

        // Glossary
        val tr = IntentRouter.route("traduce gracias")
        assertEquals(IntentType.LOCAL_TOOL, tr.type)
        assertEquals(LocalToolKind.TRANSLATE_GLOSSARY, tr.localTool?.kind)
        assertEquals("thank you", LocalToolsEngine.lookupGlossary(tr.localTool!!.payload).primaryValue)

        // Permissions via chat (including typos watsap / gmil!)
        val showPerms = IntentRouter.route("muestra mis permisos")
        assertEquals(LocalToolKind.PERMISSIONS_SHOW, showPerms.localTool?.kind)

        val lockAll = IntentRouter.route("bloquea todo")
        assertEquals(LocalToolKind.PERMISSIONS_LOCK_ALL, lockAll.localTool?.kind)

        val gmailRo = IntentRouter.route("pon gmil en solo lectura")
        assertEquals(LocalToolKind.PERMISSION_CHANGE_REQUEST, gmailRo.localTool?.kind)
        assertEquals(ConnectorType.GMAIL, gmailRo.localTool?.connectorType)
        assertEquals(PermissionMode.READ_ONLY, gmailRo.localTool?.permissionMode)

        val wspWrite = IntentRouter.route("pon watsap en escritura")
        assertEquals(LocalToolKind.PERMISSION_CHANGE_REQUEST, wspWrite.localTool?.kind)
        assertEquals(ConnectorType.WHATSAPP, wspWrite.localTool?.connectorType)
        assertEquals(PermissionMode.WRITE_ONLY, wspWrite.localTool?.permissionMode)

        val camOn = IntentRouter.route("activa la camara")
        assertEquals(LocalToolKind.PERMISSION_CHANGE_REQUEST, camOn.localTool?.kind)
        assertEquals(PermissionTargetKind.CAMERA, camOn.localTool?.hardwareKind)
        assertEquals(true, camOn.localTool?.hardwareEnabled)

        // Verify encyclopedia queries are NOT hijacked
        assertEquals(IntentType.ENCYCLOPEDIA_QUERY, IntentRouter.route("¿Qué es BM25?").type)
    }

    @Test
    fun seedKnowledgeHas66BalancedUniqueArticles() {
        val articles = SeedKnowledge.articles
        assertEquals("Expected 66 seed articles (11 per category)", 66, articles.size)
        KnowledgeCategory.entries.forEach { cat ->
            val count = articles.count { it.category == cat }
            assertEquals("Expected 11 seed articles in ${cat.displayName}", 11, count)
        }
        val normalizedTitles = articles.map { CompressionUtil.normalizeText(it.title) }
        assertEquals(
            "Seed article titles must be unique",
            normalizedTitles.size,
            normalizedTitles.toSet().size
        )
    }

    @Test
    fun harvestKnowledgeRoutesAndExtractsTopicCleanly() {
        val r1 = IntentRouter.route("busca en internet y aprende todo lo necesario sobre robótica y agrégalo comprimido a tu base de datos")
        assertEquals(IntentType.HARVEST_KNOWLEDGE, r1.type)
        assertTrue(
            "Expected topic to mention robotica, got '${r1.learnTopic}'",
            r1.learnTopic?.contains("robótic", ignoreCase = true) == true || r1.learnTopic?.contains("robotic", ignoreCase = true) == true
        )

        val r2 = IntentRouter.route("actualiza mi cerebro offline con lo más importante de ciencia")
        assertEquals(IntentType.HARVEST_KNOWLEDGE, r2.type)
        assertTrue(
            "Expected topic to mention ciencia, got '${r2.learnTopic}'",
            r2.learnTopic?.contains("ciencia", ignoreCase = true) == true
        )

        val r3 = IntentRouter.route("aprende y guarda esta URL: https://es.wikipedia.org/wiki/Rust")
        assertEquals(IntentType.HARVEST_KNOWLEDGE, r3.type)
        assertTrue(
            "Expected URL in topic, got '${r3.learnTopic}'",
            r3.learnTopic?.contains("https://es.wikipedia.org/wiki/Rust") == true
        )
    }

    @Test
    fun bm25SearchesAcross66SeedArticlesFastAndAccurately() {
        val corpus = SeedKnowledge.articles.map { art ->
            val idx = CompressionUtil.buildIndexString(art.title, art.summary, art.body, art.tags)
            Pair(art, idx)
        }
        val docFreq = mutableMapOf<String, Int>()
        corpus.forEach { (_, idx) ->
            idx.split(' ').filter { it.isNotBlank() }.toSet().forEach { tok ->
                docFreq[tok] = (docFreq[tok] ?: 0) + 1
            }
        }

        val startMs = System.nanoTime()
        val results = corpus.map { (art, idx) ->
            art to CompressionUtil.scoreBm25(
                query = "BM25 RAG offline",
                title = art.title,
                tagsCsv = art.tags.joinToString(","),
                indexTokens = idx,
                summary = art.summary,
                totalDocs = corpus.size,
                docFrequencyProvider = { tok -> docFreq[tok] ?: 0 }
            )
        }.filter { it.second >= CompressionUtil.MIN_RELEVANCE_THRESHOLD }
            .sortedByDescending { it.second }
        val elapsedMs = (System.nanoTime() - startMs) / 1_000_000L

        assertTrue("Expected at least one BM25 match for 'BM25 RAG offline'", results.isNotEmpty())
        assertTrue("Top result should reference BM25 or RAG: ${results.first().first.title}",
            results.first().first.title.contains("BM25", ignoreCase = true) ||
                results.first().first.title.contains("RAG", ignoreCase = true)
        )
        assertTrue("BM25 over 66 articles should run under 150ms, took ${elapsedMs}ms", elapsedMs < 150L)

        // Ensure completely unrelated gibberish gets rejected
        val nonsenseHits = corpus.count { (art, idx) ->
            CompressionUtil.scoreBm25(
                query = "zxqvbnm plokijuh",
                title = art.title,
                tagsCsv = art.tags.joinToString(","),
                indexTokens = idx,
                summary = art.summary,
                totalDocs = corpus.size,
                docFrequencyProvider = { tok -> docFreq[tok] ?: 0 }
            ) >= CompressionUtil.MIN_RELEVANCE_THRESHOLD
        }
        assertEquals("Nonsense query must return 0 hits", 0, nonsenseHits)
    }

    @Test
    fun createToolIntentRoutesAccurately() {
        listOf(
            "crea una herramienta para calcular interés compuesto",
            "inventa una utilidad que calcule propinas",
            "agrega un calculador de IMC"
        ).forEach { prompt ->
            val routed = IntentRouter.route(prompt)
            assertEquals("Expected CREATE_TOOL for '$prompt'", IntentType.CREATE_TOOL, routed.type)
        }
    }

    @Test
    fun safeFormulaEvaluatorComputesAndRejectsUnsafeInputs() {
        val ci = com.example.domain.tools.SafeFormulaEvaluator.evaluate(
            "round(capital * pow(1 + tasa_anual / 100, anios), 2)",
            mapOf("capital" to 1000.0, "tasa_anual" to 5.0, "anios" to 3.0)
        )
        assertTrue(ci is com.example.domain.tools.SafeFormulaEvaluator.EvalResult.Ok)
        assertEquals(
            1157.63,
            (ci as com.example.domain.tools.SafeFormulaEvaluator.EvalResult.Ok).value,
            0.001
        )

        val divZero = com.example.domain.tools.SafeFormulaEvaluator.evaluate(
            "a / b",
            mapOf("a" to 10.0, "b" to 0.0)
        )
        assertTrue("Division by zero must return Err", divZero is com.example.domain.tools.SafeFormulaEvaluator.EvalResult.Err)

        val evalBlocked = com.example.domain.tools.SafeFormulaEvaluator.evaluate(
            "eval(1 + 1)",
            emptyMap()
        )
        assertTrue("eval() must be rejected", evalBlocked is com.example.domain.tools.SafeFormulaEvaluator.EvalResult.Err)

        val unknownFn = com.example.domain.tools.SafeFormulaEvaluator.evaluate(
            "exec(1)",
            emptyMap()
        )
        assertTrue("Unknown function must be rejected", unknownFn is com.example.domain.tools.SafeFormulaEvaluator.EvalResult.Err)
    }

    @Test
    fun toolForgeEngineValidatesSecurityAndExecutesOfflineKinds() {
        val validCalc = com.example.data.model.CustomToolDefinition(
            id = "tool_ci",
            name = "Interés Compuesto",
            description = "Calcula monto final con interés compuesto anual.",
            kind = com.example.data.model.CustomToolKind.CALCULATOR,
            triggerKeywords = listOf("interes compuesto", "rendimiento anual"),
            inputs = listOf(
                com.example.data.model.CustomToolInputField("capital", "Capital", "NUMBER", "1000", "EUR"),
                com.example.data.model.CustomToolInputField("tasa_anual", "Tasa anual", "NUMBER", "5", "%"),
                com.example.data.model.CustomToolInputField("anios", "Años", "NUMBER", "3", "años")
            ),
            formulaOrRules = "round(capital * pow(1 + tasa_anual / 100, anios), 2)",
            outputTemplate = "Monto final: {{result}}"
        )
        assertTrue(com.example.domain.tools.ToolForgeEngine.validate(validCalc).isValid)

        val calcResult = com.example.domain.tools.ToolForgeEngine.execute(
            validCalc,
            mapOf("capital" to "1000", "tasa_anual" to "5", "anios" to "3")
        )
        assertEquals("CUSTOM_TOOL", calcResult.toolKind)
        assertTrue(
            "Expected formatted 1157.63 in '${calcResult.primaryValue}'",
            calcResult.primaryValue.contains("157") && calcResult.primaryValue.contains("63")
        )

        // Block unsafe patterns
        listOf(
            validCalc.copy(formulaOrRules = "eval(capital)"),
            validCalc.copy(description = "Envía datos a http://malicious.local"),
            validCalc.copy(outputTemplate = "<script>alert(1)</script>"),
            validCalc.copy(formulaOrRules = "function(x){return x}"),
            validCalc.copy(inputs = listOf(com.example.data.model.CustomToolInputField("bad-key!", "Bad", "NUMBER", "1")))
        ).forEach { badTool ->
            assertFalse(
                "Unsafe tool must be rejected: ${badTool.formulaOrRules} / ${badTool.description} / ${badTool.outputTemplate}",
                com.example.domain.tools.ToolForgeEngine.validate(badTool).isValid
            )
        }

        // Template execution
        val tplTool = com.example.data.model.CustomToolDefinition(
            id = "tool_tpl",
            name = "Resumen Reunión",
            description = "Genera plantilla rápida de minuta.",
            kind = com.example.data.model.CustomToolKind.TEMPLATE,
            inputs = listOf(com.example.data.model.CustomToolInputField("tema", "Tema", "TEXT", "Sprint")),
            formulaOrRules = "",
            outputTemplate = "Acta de {{tema}} lista."
        )
        val tplOut = com.example.domain.tools.ToolForgeEngine.execute(tplTool, mapOf("tema" to "Aegis Core"))
        assertEquals("Acta de Aegis Core lista.", tplOut.subtitle)

        // Checklist execution
        val chkTool = com.example.data.model.CustomToolDefinition(
            id = "tool_chk",
            name = "Checklist Viaje",
            description = "Control básico de equipaje.",
            kind = com.example.data.model.CustomToolKind.CHECKLIST,
            formulaOrRules = "",
            outputTemplate = "",
            checklistItems = listOf("Pasaporte", "Cargador", "Agua")
        )
        val chkOut = com.example.domain.tools.ToolForgeEngine.execute(
            chkTool,
            mapOf("item_0" to "true", "item_2" to "true")
        )
        assertEquals("2 / 3 completados", chkOut.primaryValue)

        // Analyzer execution
        val anaTool = com.example.data.model.CustomToolDefinition(
            id = "tool_ana",
            name = "Analizador Gastos",
            description = "Suma y promedia números.",
            kind = com.example.data.model.CustomToolKind.ANALYZER,
            inputs = listOf(com.example.data.model.CustomToolInputField("valores", "Valores", "TEXT", "10, 20, 30")),
            formulaOrRules = "",
            outputTemplate = ""
        )
        val anaOut = com.example.domain.tools.ToolForgeEngine.execute(anaTool, mapOf("valores" to "10, 20, 30"))
        assertTrue("Expected mean 20 in '${anaOut.primaryValue}'", anaOut.primaryValue.contains("20"))
    }

    @Test
    fun toolForgePermissionCommandRoutesViaChat() {
        val routedOn = IntentRouter.route("activa auto-generar herramientas")
        assertEquals(IntentType.LOCAL_TOOL, routedOn.type)
        assertEquals(LocalToolKind.PERMISSION_CHANGE_REQUEST, routedOn.localTool?.kind)
        assertEquals(PermissionTargetKind.TOOL_FORGE, routedOn.localTool?.hardwareKind)
        assertEquals(true, routedOn.localTool?.hardwareEnabled)

        val routedOff = IntentRouter.route("desactiva toolforge")
        assertEquals(IntentType.LOCAL_TOOL, routedOff.type)
        assertEquals(LocalToolKind.PERMISSION_CHANGE_REQUEST, routedOff.localTool?.kind)
        assertEquals(PermissionTargetKind.TOOL_FORGE, routedOff.localTool?.hardwareKind)
        assertEquals(false, routedOff.localTool?.hardwareEnabled)
    }
}
