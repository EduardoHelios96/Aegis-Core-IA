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

    @Test
    fun episodicMemoryEngineDetectsRememberListAndForgetCommands() {
        val pSave = "recuerda que prefiero respuestas cortas"
        val saveCmd = com.example.domain.memory.EpisodicMemoryEngine.detectCommand(
            pSave,
            CompressionUtil.normalizeText(pSave)
        )
        assertNotNull("Expected REMEMBER command", saveCmd)
        assertEquals(com.example.domain.memory.EpisodicCommandKind.REMEMBER, saveCmd!!.kind)
        assertTrue(saveCmd.factText.contains("respuestas cortas", ignoreCase = true))

        val routedSave = IntentRouter.route(pSave)
        assertEquals(IntentType.EPISODIC_MEMORY, routedSave.type)
        assertFalse(
            "FuzzyIntentRouter must not hijack episodic save command",
            FuzzyIntentRouter.isCapabilitiesQuery(pSave)
        )

        val pList = "¿qué recuerdas de mí?"
        val listCmd = com.example.domain.memory.EpisodicMemoryEngine.detectCommand(
            pList,
            CompressionUtil.normalizeText(pList)
        )
        assertNotNull("Expected RECALL command", listCmd)
        assertEquals(com.example.domain.memory.EpisodicCommandKind.RECALL, listCmd!!.kind)
        assertEquals(IntentType.EPISODIC_MEMORY, IntentRouter.route(pList).type)

        val pForget = "olvida que prefiero respuestas cortas"
        val forgetFact = com.example.domain.memory.EpisodicMemoryEngine.detectCommand(
            pForget,
            CompressionUtil.normalizeText(pForget)
        )
        assertNotNull("Expected FORGET command", forgetFact)
        assertEquals(com.example.domain.memory.EpisodicCommandKind.FORGET, forgetFact!!.kind)
        assertTrue(forgetFact.queryOrId.contains("respuestas cortas", ignoreCase = true))

        val pForgetIdx = "borra el recuerdo 1"
        val forgetIdx = com.example.domain.memory.EpisodicMemoryEngine.detectCommand(
            pForgetIdx,
            CompressionUtil.normalizeText(pForgetIdx)
        )
        assertNotNull("Expected FORGET index command", forgetIdx)
        assertEquals(com.example.domain.memory.EpisodicCommandKind.FORGET, forgetIdx!!.kind)
        assertEquals("1", forgetIdx.queryOrId)
    }

    @Test
    fun episodicMemoryEngineFormatsContextAndDetectsShortAnswerPreference() {
        val memories = listOf(
            com.example.data.model.EpisodicMemoryUi(
                id = 1L,
                keyLabel = "Estilo de respuesta",
                factText = "prefiero respuestas cortas",
                category = com.example.data.model.EpisodicCategory.PREFERENCIA,
                updatedAtMs = 1L
            ),
            com.example.data.model.EpisodicMemoryUi(
                id = 2L,
                keyLabel = "Actividad",
                factText = "trabajo con Kotlin y Android",
                category = com.example.data.model.EpisodicCategory.CONTEXTO,
                updatedAtMs = 2L
            )
        )

        assertTrue(com.example.domain.memory.EpisodicMemoryEngine.prefersShortAnswers(memories))
        val context = com.example.domain.memory.EpisodicMemoryEngine.formatRelevantContext(memories, "kotlin android")
        assertTrue(context.contains("respuestas cortas", ignoreCase = true))
        assertTrue(context.contains("Kotlin", ignoreCase = true))

        val matched = com.example.domain.memory.EpisodicMemoryEngine.findBestMatchToForget(memories, "1")
        assertEquals(1L, matched?.id)
    }

    @Test
    fun macrosEngineSeedsThreeDefaultRoutines() {
        val defaults = com.example.domain.macros.MacrosEngine.defaultMacros()
        assertEquals(3, defaults.size)
        val names = defaults.map { it.name }
        assertTrue("Expected Modo Estudio in $names", names.any { it.contains("Modo Estudio", ignoreCase = true) })
        assertTrue("Expected Resumen de Estado in $names", names.any { it.contains("Resumen de Estado", ignoreCase = true) })
        assertTrue("Expected Auditoría Rápida in $names", names.any { it.contains("Auditoría Rápida", ignoreCase = true) })
        assertTrue("All default macros must have at least one step", defaults.all { it.steps.isNotEmpty() })
    }

    @Test
    fun geminiErrorDiagnosticsSurfacesRealCauseAndClassifiesTransience() {
        val opaque403 = RuntimeException(
            "Something unexpected happened.",
            IllegalStateException("HTTP 403: Firebase App Check token is invalid.")
        )
        val diag403 = com.example.domain.ai.GeminiErrorDiagnostics.format(opaque403)
        assertTrue("Expected HTTP 403 in '$diag403'", diag403.contains("403"))
        assertTrue("Expected App Check detail in '$diag403'", diag403.contains("App Check", ignoreCase = true))
        assertFalse(
            "Generic 'Something unexpected happened.' should be filtered when cause exists: '$diag403'",
            diag403.contains("Something unexpected happened.", ignoreCase = true)
        )
        assertFalse("403 App Check must NOT be retried as transient", com.example.domain.ai.GeminiErrorDiagnostics.isTransient(opaque403))

        val rateLimit429 = RuntimeException("HTTP 429 Resource Exhausted")
        assertTrue("429 must be transient", com.example.domain.ai.GeminiErrorDiagnostics.isTransient(rateLimit429))

        val dnsMiss = java.net.UnknownHostException("Unable to resolve host")
        assertFalse("UnknownHostException should not waste backoff retries", com.example.domain.ai.GeminiErrorDiagnostics.isTransient(dnsMiss))

        val socketTimeout = java.net.SocketTimeoutException("Read timed out")
        assertTrue("SocketTimeoutException must be transient", com.example.domain.ai.GeminiErrorDiagnostics.isTransient(socketTimeout))
    }

    @Test
    fun learnIntentDistinguishesUrlFromPlainTextTopic() {
        val plain = IntentRouter.route("aprende sobre arquitectura MVVM en Android")
        assertEquals(IntentType.LEARN_KNOWLEDGE, plain.type)
        assertFalse("Plain text topic must have isUrl = false", plain.isUrl)
        assertEquals(null, plain.sourceUrl)

        val withUrl = IntentRouter.route("aprende y guarda https://developer.android.com/guide")
        assertEquals(IntentType.LEARN_KNOWLEDGE, withUrl.type)
        assertTrue("URL request must have isUrl = true", withUrl.isUrl)
        assertEquals("https://developer.android.com/guide", withUrl.sourceUrl)
    }

    @Test
    fun knowledgeEvolutionEngineSanitizesQueriesWithoutThrowing() {
        val tricky = "¿qué es \"ping\" -c 4 * AND OR NOT NEAR (linux/red)?"
        val sanitized = com.example.domain.knowledge.KnowledgeEvolutionEngine.sanitizeSearchQuery(tricky)
        assertFalse("Quotes must be stripped: '$sanitized'", sanitized.contains("\""))
        assertFalse("Hyphens/wildcards must be stripped: '$sanitized'", sanitized.contains("-") || sanitized.contains("*"))
        assertFalse("Question marks must be stripped: '$sanitized'", sanitized.contains("?"))
        val tokens = sanitized.split(" ").filter { it.isNotBlank() }
        assertTrue("Expected 'ping' token in '$sanitized'", "ping" in tokens)
        assertTrue("Expected 'linux' token in '$sanitized'", "linux" in tokens)
        assertFalse("FTS reserved word 'and' must be removed", "and" in tokens)
        assertFalse("FTS reserved word 'or' must be removed", "or" in tokens)
        assertFalse("FTS reserved word 'not' must be removed", "not" in tokens)
        assertFalse("FTS reserved word 'near' must be removed", "near" in tokens)
    }

    @Test
    fun resourceConfigPresetsAndCoreClampingAreConsistent() {
        val eco = com.example.data.model.ResourceConfig.presetFor(
            com.example.data.model.ResourceProfile.ECO,
            availableCores = 8
        )
        assertEquals(1, eco.maxWorkerThreads)
        assertEquals(6, eco.maxHistoryMessages)
        assertEquals(2, eco.maxRagChunks)
        assertEquals(com.example.data.model.OrbQuality.STATIC, eco.orbQuality)
        assertEquals(com.example.data.model.GeminiOutputBudget.SHORT, eco.outputBudget)
        assertFalse(eco.allowBackgroundTasksInPip)

        val balanced = com.example.data.model.ResourceConfig.presetFor(
            com.example.data.model.ResourceProfile.BALANCED,
            availableCores = 4
        )
        assertEquals(2, balanced.maxWorkerThreads)
        assertEquals(15, balanced.maxHistoryMessages)
        assertEquals(5, balanced.maxRagChunks)
        assertEquals(com.example.data.model.OrbQuality.MEDIUM, balanced.orbQuality)
        assertEquals(com.example.data.model.GeminiOutputBudget.MEDIUM, balanced.outputBudget)
        assertTrue(balanced.allowBackgroundTasksInPip)

        val turboClamped = com.example.data.model.ResourceConfig.presetFor(
            com.example.data.model.ResourceProfile.TURBO,
            availableCores = 2
        )
        assertEquals(2, turboClamped.maxWorkerThreads)
        assertEquals(30, turboClamped.maxHistoryMessages)
        assertEquals(10, turboClamped.maxRagChunks)
        assertEquals(com.example.data.model.OrbQuality.HIGH, turboClamped.orbQuality)
        assertEquals(com.example.data.model.GeminiOutputBudget.LONG, turboClamped.outputBudget)

        val turboQuad = com.example.data.model.ResourceConfig.presetFor(
            com.example.data.model.ResourceProfile.TURBO,
            availableCores = 8
        )
        assertEquals(4, turboQuad.maxWorkerThreads)
    }

    @Test
    fun queryEngineModeAndPublicUrlSafetyChecks() {
        assertEquals(com.example.data.model.QueryEngineMode.AUTO, com.example.data.model.QueryEngineMode.fromString("unknown"))
        assertEquals(com.example.data.model.QueryEngineMode.WIKIPEDIA, com.example.data.model.QueryEngineMode.fromString("wikipedia"))
        assertEquals(com.example.data.model.QueryEngineMode.ARXIV, com.example.data.model.QueryEngineMode.fromString("arXiv"))
        assertFalse(com.example.data.model.QueryEngineMode.OFFLINE.allowsOutboundNetwork())
        assertTrue(com.example.data.model.QueryEngineMode.WIKIPEDIA.allowsOutboundNetwork())
        assertTrue(com.example.data.model.QueryEngineMode.WIKIPEDIA.isPublicWeb)
        assertFalse(com.example.data.model.QueryEngineMode.AUTO.isPublicWeb)

        // Encoding
        assertEquals(
            "Inteligencia_artificial",
            com.example.domain.web.PublicKnowledgeClient.encodeWikiSlug("inteligencia artificial")
        )
        assertTrue(
            com.example.domain.web.PublicKnowledgeClient.encodeQueryParam("fotosíntesis rápida").contains("%")
        )

        // Public URL safety guard (blocks loopback, private IPs, and non-http schemes)
        assertTrue(com.example.domain.web.PublicKnowledgeClient.isSafePublicHttpUrl("https://es.wikipedia.org/wiki/Kotlin"))
        assertTrue(com.example.domain.web.PublicKnowledgeClient.isSafePublicHttpUrl("https://arxiv.org/abs/1706.03762"))
        assertFalse(com.example.domain.web.PublicKnowledgeClient.isSafePublicHttpUrl("http://localhost:8080/secret"))
        assertFalse(com.example.domain.web.PublicKnowledgeClient.isSafePublicHttpUrl("http://127.0.0.1/admin"))
        assertFalse(com.example.domain.web.PublicKnowledgeClient.isSafePublicHttpUrl("http://169.254.169.254/latest/meta-data"))
        assertFalse(com.example.domain.web.PublicKnowledgeClient.isSafePublicHttpUrl("http://192.168.1.1/status"))
        assertFalse(com.example.domain.web.PublicKnowledgeClient.isSafePublicHttpUrl("http://10.0.0.1/internal"))
        assertFalse(com.example.domain.web.PublicKnowledgeClient.isSafePublicHttpUrl("file:///etc/passwd"))
        assertFalse(com.example.domain.web.PublicKnowledgeClient.isSafePublicHttpUrl("javascript:alert(1)"))

        // HTML cleaner
        val html = "<html><head><title>Hola &amp; Mundo</title><script>evil()</script></head><body><p>Texto <b>limpio</b>.</p></body></html>"
        assertEquals("Hola & Mundo", com.example.domain.web.PublicKnowledgeClient.extractHtmlTitle(html))
        val stripped = com.example.domain.web.PublicKnowledgeClient.stripHtmlToText(html)
        assertFalse(stripped.contains("evil"))
        assertTrue(stripped.contains("Texto limpio"))
    }

    @Test
    fun evolutionConstitutionAndSynapsesWorkCorrectly() {
        // Evolution stages & XP progression
        assertEquals(com.example.data.model.EvolutionStage.NUCLEO, com.example.data.model.EvolutionStage.forXp(0))
        assertEquals(com.example.data.model.EvolutionStage.COGNITIVO, com.example.data.model.EvolutionStage.forXp(100))
        assertEquals(com.example.data.model.EvolutionStage.ANALISTA, com.example.data.model.EvolutionStage.forXp(250))
        assertEquals(com.example.data.model.EvolutionStage.TACTICO, com.example.data.model.EvolutionStage.forXp(500))
        assertEquals(com.example.data.model.EvolutionStage.SOBERANO, com.example.data.model.EvolutionStage.forXp(950))

        // Immutable Constitution preamble starts at top with all 4 core rules
        val header = com.example.domain.evolution.AegisConstitution.DEFAULT_HEADER
        assertTrue(header.startsWith("CONSTITUCIÓN AEGIS"))
        assertTrue(header.contains("Priorizar veracidad"))
        assertTrue(header.contains("Proteger privacidad en modo Air-Gap"))
        assertTrue(header.contains("Admitir falta de datos"))

        // Synapse computation links articles sharing domain tokens/category
        val artA = com.example.data.local.KnowledgeArticleEntity(
            id = 1L,
            title = "Arquitectura RAG Local en Android",
            category = "TECNOLOGIA",
            summary = "Búsqueda híbrida RAG con Room y FTS5",
            compressedPayloadBase64 = "",
            searchTokens = "rag room fts5 android",
            tagsCsv = "rag,room,android",
            sourceLabel = "Seed",
            sourceUrl = "local://1",
            originalBytes = 100,
            compressedBytes = 50,
            compressionRatioPercent = 50,
            createdAtMs = 1L,
            isSeed = true
        )
        val artB = artA.copy(
            id = 2L,
            title = "Optimización FTS5 y RAG en Room",
            tagsCsv = "rag,fts5,room",
            sourceUrl = "local://2"
        )
        val artC = artA.copy(
            id = 3L,
            title = "Historia del Imperio Romano",
            category = "HISTORIA",
            searchTokens = "roma imperio historia",
            tagsCsv = "historia,roma",
            sourceUrl = "local://3"
        )
        val synapses = com.example.domain.evolution.SelfReflectionEngine.computeSynapses(listOf(artA, artB, artC))
        assertEquals(1, synapses.size)
        assertEquals("1_2", synapses.first().id)
        assertTrue(synapses.first().strength >= 0.35f)
    }

    @Test
    fun autonomousEvolutionIntentPlannerAndGithubParserWork() {
        // Bare commands route to AUTONOMOUS_EVOLVE
        assertEquals(IntentType.AUTONOMOUS_EVOLVE, IntentRouter.route("aprende").type)
        assertEquals(IntentType.AUTONOMOUS_EVOLVE, IntentRouter.route("evoluciona").type)
        assertEquals(IntentType.AUTONOMOUS_EVOLVE, IntentRouter.route("mejórate").type)
        assertEquals(IntentType.AUTONOMOUS_EVOLVE, IntentRouter.route("evolusiona").type)
        assertEquals(IntentType.AUTONOMOUS_EVOLVE, IntentRouter.route("busca lo que necesites para aprender").type)

        // Specific learn requests MUST stay LEARN_KNOWLEDGE
        assertEquals(IntentType.LEARN_KNOWLEDGE, IntentRouter.route("aprende sobre física cuántica").type)

        // GitHub parser accepts owner/repo and full URLs, rejects junk/non-GitHub
        val shortSpec = com.example.domain.web.PublicKnowledgeClient.parseGithubRepoSpec("EduardoHelios96/Aegis-Core-IA")
        assertNotNull(shortSpec)
        assertEquals("EduardoHelios96", shortSpec!!.owner)
        assertEquals("Aegis-Core-IA", shortSpec.repo)

        val urlSpec = com.example.domain.web.PublicKnowledgeClient.parseGithubRepoSpec("https://github.com/square/okhttp.git")
        assertNotNull(urlSpec)
        assertEquals("square", urlSpec!!.owner)
        assertEquals("okhttp", urlSpec.repo)

        assertEquals(null, com.example.domain.web.PublicKnowledgeClient.parseGithubRepoSpec("solo texto sin barra"))
        assertEquals(null, com.example.domain.web.PublicKnowledgeClient.parseGithubRepoSpec("https://example.com/foo/bar"))

        // LearningAgendaPlanner respects priority order and caps at 3 goals max
        val lowConfArticle = com.example.data.local.KnowledgeArticleEntity(
            id = 10L,
            title = "Compresión zlib en Kotlin",
            category = "TECNOLOGIA",
            summary = "Resumen breve",
            compressedPayloadBase64 = "",
            searchTokens = "zlib kotlin",
            tagsCsv = "zlib,kotlin",
            sourceLabel = "Web",
            sourceUrl = "https://example.com",
            originalBytes = 80,
            compressedBytes = 40,
            compressionRatioPercent = 50,
            createdAtMs = 1L,
            isSeed = false,
            confidenceScore = 0.52f
        )
        val recentMsgs = listOf(
            com.example.data.local.ChatMessageEntity(
                id = 1L,
                sender = com.example.data.model.MessageSender.USER.name,
                content = "Protocolo QUIC HTTP3",
                engineBadge = "",
                timestampMs = 100L,
                planStepsJson = "",
                sourcesCitedCsv = "",
                pendingActionJson = "",
                safetyFlagsCsv = "",
                uiMetaJson = ""
            ),
            com.example.data.local.ChatMessageEntity(
                id = 2L,
                sender = com.example.data.model.MessageSender.AGENT.name,
                content = "No encontré una coincidencia en tu memoria local.",
                engineBadge = "OFFLINE",
                timestampMs = 101L,
                planStepsJson = "",
                sourcesCitedCsv = "",
                pendingActionJson = "",
                safetyFlagsCsv = "",
                uiMetaJson = ""
            )
        )
        val twin = com.example.data.model.UserTwinProfileUi(
            interests = listOf("Robótica Edge"),
            activeProjects = listOf("Aegis Core Android")
        )
        val goals = com.example.domain.evolution.LearningAgendaPlanner.planGoals(
            articles = listOf(lowConfArticle),
            recentMessagesNewestFirst = recentMsgs.reversed(),
            userTwin = twin,
            focusTopics = listOf("https://github.com/square/okhttp"),
            maxGoals = 3
        )
        assertEquals(3, goals.size)
        assertEquals(com.example.domain.evolution.LearningSourceHint.GITHUB, goals[0].sourceHint)
        assertEquals("Protocolo QUIC HTTP3", goals[1].topic)
        assertEquals("Compresión zlib en Kotlin", goals[2].topic)
    }
}


