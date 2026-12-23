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
        assertTrue("Expected Briefing Matutino in $names", names.any { it.contains("Briefing Matutino", ignoreCase = true) })
        assertTrue("Expected Modo Enfoque Offline in $names", names.any { it.contains("Modo Enfoque Offline", ignoreCase = true) })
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
        // Evolution 7 ranks & continuous exponential formula: 100 * level^2
        assertEquals(1, com.example.data.model.EvolutionStage.levelForXp(0))
        assertEquals(com.example.data.model.EvolutionStage.INICIADO, com.example.data.model.EvolutionStage.forXp(0))
        assertEquals(com.example.data.model.EvolutionStage.ANALISTA, com.example.data.model.EvolutionStage.forLevel(3))
        assertEquals(com.example.data.model.EvolutionStage.TACTICO, com.example.data.model.EvolutionStage.forLevel(5))
        assertEquals(com.example.data.model.EvolutionStage.ESTRATEGA, com.example.data.model.EvolutionStage.forLevel(8))
        assertEquals(com.example.data.model.EvolutionStage.ARQUITECTO, com.example.data.model.EvolutionStage.forLevel(13))
        assertEquals(com.example.data.model.EvolutionStage.SOBERANO, com.example.data.model.EvolutionStage.forLevel(21))
        assertEquals(com.example.data.model.EvolutionStage.SINGULARIDAD, com.example.data.model.EvolutionStage.forLevel(36))
        assertEquals(100L, com.example.data.model.EvolutionStage.xpRequiredForNextLevel(1))
        assertEquals(400L, com.example.data.model.EvolutionStage.xpRequiredForNextLevel(2))
        assertEquals(2500L, com.example.data.model.EvolutionStage.xpRequiredForNextLevel(5))
        assertEquals(1, com.example.data.model.EvolutionStage.prestigeForLevel(101))
        assertEquals(1, com.example.data.model.EvolutionStage.sublevelInPrestige(101))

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
        assertEquals(IntentType.AUTONOMOUS_EVOLVE, IntentRouter.route("aprende todo lo que creas que necesites").type)
        assertEquals(IntentType.AUTONOMOUS_EVOLVE, IntentRouter.route("revísate y mejora").type)
        assertEquals(IntentType.AUTONOMOUS_EVOLVE, IntentRouter.route("revisate y mejorate").type)
        assertEquals(IntentType.AUTONOMOUS_EVOLVE, IntentRouter.route("busca tus carencias y errores").type)
        // Negación y pregunta no disparan el comando
        assertTrue(IntentRouter.route("no evoluciones").type != IntentType.AUTONOMOUS_EVOLVE)
        assertTrue(IntentRouter.route("no quiero que evoluciones").type != IntentType.AUTONOMOUS_EVOLVE)
        assertTrue(IntentRouter.route("¿puedes evolucionar?").type != IntentType.AUTONOMOUS_EVOLVE)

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

    @Test
    fun phoneActionsRouteAndRequireConfirmationForCommunication() {
        // Torch on/off
        val torchOn = IntentRouter.route("enciende la linterna")
        assertEquals(IntentType.DEVICE_CONTROL, torchOn.type)
        assertEquals(com.example.data.model.PhoneActionKind.TOGGLE_TORCH, torchOn.deviceAction?.phoneAction?.kind)
        assertEquals(true, torchOn.deviceAction?.phoneAction?.enableFlag)

        val torchOff = IntentRouter.route("apaga la linterna")
        assertEquals(com.example.data.model.PhoneActionKind.TOGGLE_TORCH, torchOff.deviceAction?.phoneAction?.kind)
        assertEquals(false, torchOff.deviceAction?.phoneAction?.enableFlag)

        // Open installed app by name (Spotify)
        val spotify = IntentRouter.route("abre Spotify")
        assertEquals(IntentType.DEVICE_CONTROL, spotify.type)
        assertEquals(com.example.data.model.PhoneActionKind.OPEN_APP, spotify.deviceAction?.phoneAction?.kind)
        assertEquals("Spotify", spotify.deviceAction?.phoneAction?.target)

        // Alarm & timer
        val alarm = IntentRouter.route("pon una alarma a las 7:30")
        assertEquals(com.example.data.model.PhoneActionKind.SET_ALARM, alarm.deviceAction?.phoneAction?.kind)
        assertEquals(7, alarm.deviceAction?.phoneAction?.hour)
        assertEquals(30, alarm.deviceAction?.phoneAction?.minute)

        val timer = IntentRouter.route("pon un temporizador de 5 minutos")
        assertEquals(com.example.data.model.PhoneActionKind.SET_TIMER, timer.deviceAction?.phoneAction?.kind)
        assertEquals(300, timer.deviceAction?.phoneAction?.durationSeconds)

        // Settings
        val wifiSettings = IntentRouter.route("abre ajustes de wifi")
        assertEquals(com.example.data.model.PhoneActionKind.OPEN_SETTINGS, wifiSettings.deviceAction?.phoneAction?.kind)
        assertEquals("wifi", wifiSettings.deviceAction?.phoneAction?.target)

        // Dial & SMS MUST prepare safe confirmation intents (ACTION_DIAL / ACTION_SENDTO)
        val dial = IntentRouter.route("llama a mamá")
        assertEquals(com.example.data.model.PhoneActionKind.PREPARE_DIAL, dial.deviceAction?.phoneAction?.kind)
        assertEquals("mama", dial.deviceAction?.phoneAction?.target)

        val sms = IntentRouter.route("envía un SMS a Juan diciendo ya voy")
        assertEquals(com.example.data.model.PhoneActionKind.PREPARE_SMS, sms.deviceAction?.phoneAction?.kind)
        assertEquals("Juan", sms.deviceAction?.phoneAction?.target)
        assertEquals("ya voy", sms.deviceAction?.phoneAction?.body)

        val email = IntentRouter.route("envía un correo a ana@mail.com asunto Saludo diciendo Hola Ana")
        assertEquals(com.example.data.model.PhoneActionKind.PREPARE_EMAIL, email.deviceAction?.phoneAction?.kind)
        assertEquals("ana@mail.com", email.deviceAction?.phoneAction?.target)
        assertEquals("Saludo", email.deviceAction?.phoneAction?.subject)
        assertEquals("Hola Ana", email.deviceAction?.phoneAction?.body)

        // Ensure WhatsApp connector write is NOT hijacked
        val wsp = IntentRouter.route("Envía un mensaje por WhatsApp diciendo hola")
        assertEquals(IntentType.CONNECTOR_ACTION, wsp.type)
        assertEquals(ConnectorType.WHATSAPP, wsp.connectorType)
    }

    @Test
    fun jsonSanitizerAndMergeIdempotencyWorkCorrectly() {
        val fenced = "Aquí tienes el JSON:\n```json\n{\"title\":\"Room FTS5\",\"summary\":\"Índice local\"}\n```\nFin."
        val cleaned = com.example.domain.ai.GeminiJsonSanitizer.cleanJsonPayload(fenced)
        assertTrue(cleaned.startsWith("{"))
        assertTrue(cleaned.endsWith("}"))
        assertTrue(cleaned.contains("\"Room FTS5\""))

        val degraded = com.example.domain.ai.GeminiJsonSanitizer.buildDegradedKnowledge(
            rawText = "```json\nResumen plano sobre RAG local en Android sin cierre",
            sourceOrTopic = "RAG local",
            preferredCategory = null,
            engineLabel = "Gemini"
        )
        assertTrue(degraded.title.contains("RAG local"))
        assertTrue(degraded.engineUsed.contains("Texto"))

        val mergedBody = com.example.domain.evolution.SelfReflectionEngine.mergeUniqueParagraphs(
            primaryBody = "Línea base.\nDetalle compartido.",
            secondaryBody = "Detalle compartido.\nPárrafo único nuevo.",
            secondaryTitle = "Nota Secundaria"
        )
        assertTrue(mergedBody.contains("Línea base."))
        assertTrue(mergedBody.contains("Párrafo único nuevo."))
        assertEquals(1, mergedBody.split("Detalle compartido.").size - 1)

        val prop = com.example.data.local.EvolutionProposalEntity(
            id = "p1",
            title = "Fusionar",
            rationale = "Test",
            kind = com.example.data.model.ProposalKind.MERGE_KNOWLEDGE.name,
            payloadJson = "{\"articleA\":1,\"articleB\":2}",
            status = com.example.data.model.ProposalStatus.APPROVED.name
        )
        val syn = com.example.data.local.KnowledgeSynapseEntity(
            id = "3_4",
            sourceArticleId = 3L,
            targetArticleId = 4L,
            strength = 0.90f,
            reasonLabel = "Relación fuerte"
        )
        val excluded = com.example.domain.evolution.SelfReflectionEngine.extractExcludedMergePairs(
            proposals = listOf(prop),
            synapses = listOf(syn)
        )
        assertTrue(excluded.contains("1_2"))
        assertTrue(excluded.contains("3_4"))
    }

    @Test
    fun identityFollowUpStopwordsAndWhatsAppHelpersWorkCorrectly() {
        // Identity questions NEVER route to FTS5
        val askName = IntentRouter.route("¿Cuál es tu nombre?")
        assertEquals(IntentType.GREETING_SOCIAL, askName.type)
        assertTrue(askName.socialReply.orEmpty().contains("Aegis Core"))

        val askWho = IntentRouter.route("cómo te llamas")
        assertEquals(IntentType.GREETING_SOCIAL, askWho.type)

        // Short referential follow-ups set needsConversationMemory = true
        val summary = IntentRouter.route("dame el resumen")
        assertEquals(IntentType.ENCYCLOPEDIA_QUERY, summary.type)
        assertTrue(summary.needsConversationMemory)

        val explain = IntentRouter.route("explícalo mejor")
        assertTrue(explain.needsConversationMemory)

        // Expanded Spanish stopwords prevent noisy queries
        val noisyTokens = CompressionUtil.tokenize("¿y cuál es tu nombre dame el resumen?")
        assertTrue(noisyTokens.isEmpty())

        // Minimum local match rejects weak 1-word body-only collisions on multi-token queries
        assertFalse(
            CompressionUtil.hasMinimumLocalMatch(
                query = "arquitectura cuántica desconocida",
                title = "Historia de Roma",
                tagsCsv = "historia,roma",
                indexTokens = "arquitectura imperio romano",
                summary = "Resumen del imperio",
                score = 3.0
            )
        )
        assertTrue(
            CompressionUtil.hasMinimumLocalMatch(
                query = "Room FTS5 Android",
                title = "Arquitectura Room FTS5",
                tagsCsv = "room,fts5,android",
                indexTokens = "room fts5 android rag",
                summary = "Motor local",
                score = 6.5
            )
        )

        // WhatsApp notification listener filters summary headers and deduplicates reliably
        assertFalse(com.example.service.WhatsAppNotificationListener.isUsefulBody("3 mensajes nuevos"))
        assertFalse(com.example.service.WhatsAppNotificationListener.isUsefulBody("Buscando nuevos mensajes…"))
        assertTrue(com.example.service.WhatsAppNotificationListener.isUsefulBody("Nos vemos a las 5pm"))
        val k1 = com.example.service.WhatsAppNotificationListener.buildDedupKey("com.whatsapp", "Juan", "Juan", "Hola", 150_000L)
        val k2 = com.example.service.WhatsAppNotificationListener.buildDedupKey("com.whatsapp", "Juan", "Juan", "Hola", 155_000L)
        assertEquals(k1, k2)
    }

    @Test
    fun hybridVectorEngineCosineAndRrfWorkCorrectly() {
        val vA = com.example.domain.vector.HybridVectorEngine.computeHashedEmbedding("Arquitectura RAG local con Room FTS5")
        val vB = com.example.domain.vector.HybridVectorEngine.computeHashedEmbedding("Búsqueda RAG en Room con índice FTS5")
        val vC = com.example.domain.vector.HybridVectorEngine.computeHashedEmbedding("Receta tradicional de paella valenciana")

        val simRelated = com.example.domain.vector.HybridVectorEngine.cosineSimilarity(vA, vB)
        val simUnrelated = com.example.domain.vector.HybridVectorEngine.cosineSimilarity(vA, vC)
        assertTrue(simRelated > simUnrelated)
        assertTrue(simRelated > 0.35f)

        val fused = com.example.domain.vector.HybridVectorEngine.fuseReciprocalRank(
            bm25Scores = mapOf(1L to 7.2, 2L to 2.0, 3L to 0.0),
            cosineSimilarities = mapOf(1L to 0.65f, 2L to 0.30f, 3L to 0.02f)
        )
        assertEquals(1L, fused.first().articleId)
        assertTrue(fused.first().rrfScore > fused.last().rrfScore)
    }

    @Test
    fun cryptoAuditChainVerifiesIntegrityAndDetectsTampering() {
        val hash1 = com.example.domain.security.CryptoAuditChain.computeEntryHash(
            sequenceIndex = 1L,
            timestampMs = 1_000L,
            service = "SafetyEngine",
            operation = "SECURITY",
            decision = "ALLOWED",
            reason = "Init",
            detail = "Genesis check",
            ruleDigest = com.example.domain.security.CryptoAuditChain.DEFAULT_GOVERNANCE_DIGEST,
            prevHash = com.example.domain.security.CryptoAuditChain.GENESIS_HASH
        )
        val b1 = com.example.data.local.CryptoAuditEntryEntity(
            id = 1L,
            sequenceIndex = 1L,
            timestampMs = 1_000L,
            service = "SafetyEngine",
            operation = "SECURITY",
            decision = "ALLOWED",
            reason = "Init",
            detail = "Genesis check",
            ruleDigest = com.example.domain.security.CryptoAuditChain.DEFAULT_GOVERNANCE_DIGEST,
            prevHash = com.example.domain.security.CryptoAuditChain.GENESIS_HASH,
            entryHash = hash1
        )
        val hash2 = com.example.domain.security.CryptoAuditChain.computeEntryHash(
            sequenceIndex = 2L,
            timestampMs = 2_000L,
            service = "Connectors",
            operation = "WRITE",
            decision = "BLOCKED",
            reason = "READ_ONLY",
            detail = "Blocked write",
            ruleDigest = com.example.domain.security.CryptoAuditChain.DEFAULT_GOVERNANCE_DIGEST,
            prevHash = hash1
        )
        val b2 = b1.copy(
            id = 2L,
            sequenceIndex = 2L,
            timestampMs = 2_000L,
            service = "Connectors",
            operation = "WRITE",
            decision = "BLOCKED",
            reason = "READ_ONLY",
            detail = "Blocked write",
            prevHash = hash1,
            entryHash = hash2
        )

        val valid = com.example.domain.security.CryptoAuditChain.verifyChain(listOf(b1, b2))
        assertTrue(valid.isValid)
        assertEquals(2, valid.totalEntries)

        val tampered = com.example.domain.security.CryptoAuditChain.verifyChain(
            listOf(b1.copy(detail = "Modified!"), b2)
        )
        assertFalse(tampered.isValid)
        assertEquals(1L, tampered.brokenAtSequence)
    }

    @Test
    fun episodicMemoryGraphPrioritizesTwinAndPrunesStaleContext() {
        val now = 1_750_000_000_000L
        val oldMs = now - (120L * 24L * 60L * 60L * 1000L)
        val memories = listOf(
            com.example.data.model.EpisodicMemoryUi(
                id = 1L,
                keyLabel = "Proyecto",
                factText = "Estoy construyendo una app Kotlin con Room FTS5 y RAG",
                category = com.example.data.model.EpisodicCategory.PROYECTO,
                updatedAtMs = now - 3600_000L
            ),
            com.example.data.model.EpisodicMemoryUi(
                id = 2L,
                keyLabel = "Contexto viejo",
                factText = "Ayer compré café frío en la esquina",
                category = com.example.data.model.EpisodicCategory.CONTEXTO,
                updatedAtMs = oldMs
            ),
            com.example.data.model.EpisodicMemoryUi(
                id = 3L,
                keyLabel = "Estilo",
                factText = "Prefiero respuestas concisas con ejemplos en Kotlin",
                category = com.example.data.model.EpisodicCategory.PREFERENCIA,
                updatedAtMs = now - 86_400_000L
            )
        )
        val ctx = com.example.domain.memory.EpisodicMemoryGraph.buildAdaptiveContext(
            memories = memories,
            prompt = "¿Cómo optimizo Room?",
            userTwinTags = setOf("Kotlin", "Room", "RAG"),
            nowMs = now,
            maxItems = 3,
            maxChars = 400
        )
        assertTrue(ctx.promptText.contains("Room FTS5"))
        assertTrue(ctx.promptText.contains("Kotlin"))
        assertFalse(ctx.promptText.contains("café frío"))
        assertTrue(ctx.prunedStaleCount >= 1)
        assertTrue(ctx.activeEdges >= 1)
    }

    @Test
    fun contextPrunerSummarizerAndSemanticCacheWorkCorrectly() = kotlinx.coroutines.test.runTest {
        // 1) LRU sliding window pins core intent & persona parameters while evicting stale noise
        val pruner = com.example.domain.memory.ConversationContextPruner(defaultMaxTokenBudget = 160)
        val turns = listOf(
            com.example.domain.memory.ConversationTurn(
                id = 1L,
                role = "Usuario",
                content = "Prefiero arquitectura Kotlin Offline-First para mi proyecto Aegis Core.",
                timestampMs = 1_000L
            ),
            com.example.domain.memory.ConversationTurn(
                id = 2L,
                role = "Aegis Core",
                content = "Entendido, mantendré respuestas técnicas sobre arquitectura Kotlin Offline-First.",
                timestampMs = 2_000L
            ),
            com.example.domain.memory.ConversationTurn(
                id = 3L,
                role = "Usuario",
                content = "Estuvimos hablando de un menú de restaurante italiano con pasta y pizza artesanal para cenar el sábado.",
                timestampMs = 3_000L
            ),
            com.example.domain.memory.ConversationTurn(
                id = 4L,
                role = "Aegis Core",
                content = "El restaurante italiano ofrece lasagna, ravioles caseros y focaccia recién horneada con aceite de oliva.",
                timestampMs = 4_000L
            ),
            com.example.domain.memory.ConversationTurn(
                id = 5L,
                role = "Usuario",
                content = "¿Cómo integro Room FTS5 con búsqueda híbrida?",
                timestampMs = 5_000L
            )
        )
        val pruned = pruner.prune(
            chronologicalTurns = turns,
            activeQuery = "Room FTS5 arquitectura Kotlin",
            personaHint = "Perfil técnico Android",
            maxTokenBudget = 85
        )
        assertTrue(pruned.retainedTurns.any { it.id == 1L && it.isPinnedCore })
        assertTrue(pruned.retainedTurns.any { it.id == 5L })
        assertTrue(pruned.evictedTurns.isNotEmpty())
        assertTrue(pruned.formattedHistory.contains("Persona activa"))

        // 2) Summarizer compresses evicted turns into a structured knowledge chip
        val chip = com.example.domain.memory.ConversationSummarizer.summarizeEvictedTurns(
            listOf(turns[2], turns[3])
        )
        assertNotNull(chip)
        assertTrue(chip!!.title.startsWith("Chip Conversación:"))
        assertTrue(chip.sourceUrl.startsWith("local://chat_chip/"))
        assertTrue(chip.tags.contains("chat-chip"))

        // 3) Semantic cache returns hit on cosine >= 0.88 and skips unrelated queries
        val cache = com.example.domain.vector.SemanticResponseCache(
            cacheDao = null,
            vectorEngine = null,
            similarityThreshold = 0.88f
        )
        val stored = cache.store(
            rawQuery = "¿Cómo optimizar consultas en Room FTS5 en Android?",
            responseText = "Usa índices virtuales FTS5, proyecciones mínimas y consultas en Dispatchers.IO.",
            engineBadge = "Gemini Online"
        )
        assertTrue(stored)

        val hit = cache.lookup("como optimizar consultas en room fts5 en android")
        assertNotNull(hit)
        assertTrue(hit!!.similarity >= 0.88f)
        assertEquals(1, hit.hitCount)

        val miss = cache.lookup("cuál es la distancia promedio entre la Tierra y Marte")
        org.junit.Assert.assertNull(miss)
    }

    @Test
    fun engineCircuitBreaker_opensAfterThreeFailuresAndRecoversAfterCooldown() {
        val breaker = com.example.domain.ai.EngineCircuitBreaker(
            failureThreshold = 3,
            openDurationMs = 60_000L
        )
        assertTrue(breaker.allowRequest(nowMs = 1_000L))
        assertEquals(com.example.domain.ai.CircuitState.CLOSED, breaker.currentState(1_000L))

        breaker.recordFailure("HTTP 429 quota", nowMs = 1_000L)
        breaker.recordFailure("timeout", nowMs = 2_000L)
        assertTrue(breaker.allowRequest(nowMs = 2_500L))

        val opened = breaker.recordFailure("network error", nowMs = 3_000L)
        assertEquals(com.example.domain.ai.CircuitState.OPEN, opened)
        assertFalse(breaker.allowRequest(nowMs = 10_000L))
        assertTrue(breaker.remainingOpenSeconds(nowMs = 10_000L) in 52L..54L)

        // After 60 seconds cooldown, transitions to HALF_OPEN and permits probe
        assertTrue(breaker.allowRequest(nowMs = 63_000L))
        assertEquals(com.example.domain.ai.CircuitState.HALF_OPEN, breaker.currentState(63_000L))

        // Successful probe closes circuit cleanly
        breaker.recordSuccess()
        assertEquals(com.example.domain.ai.CircuitState.CLOSED, breaker.currentState(63_100L))
        assertTrue(breaker.allowRequest(nowMs = 63_200L))
    }

    @Test
    fun voiceSilenceMonitor_autoSubmitsAfterSilenceFollowingSpeechPeak() {
        val vad = com.example.domain.voice.VoiceSilenceMonitor(
            speechThreshold = 0.28f,
            silenceThreshold = 0.16f,
            silenceDurationMs = 1_500L
        )
        // Silence before any speech must NOT trigger auto-submit
        vad.onNormalizedLevel(0.05f, nowMs = 0L)
        assertFalse(vad.shouldAutoSubmit(nowMs = 2_000L))

        // Speech detected resets silence timer
        val mic = vad.onRmsDb(6.0f, nowMs = 2_100L)
        assertTrue(mic >= 0.5f)
        assertTrue(vad.isSpeechActive())

        // Drops into silence at t = 2_500
        vad.onNormalizedLevel(0.08f, nowMs = 2_500L)
        assertFalse(vad.shouldAutoSubmit(nowMs = 3_500L))
        assertTrue(vad.shouldAutoSubmit(nowMs = 4_000L))
        // Triggers once per utterance
        assertFalse(vad.shouldAutoSubmit(nowMs = 4_500L))
    }

    @Test
    fun hudTelemetryTracker_computesHitRatioAndRamUsage() {
        com.example.domain.vector.HudTelemetryTracker.resetForTest()
        com.example.domain.vector.HudTelemetryTracker.recordCacheLookup(isHit = true, nowMs = 100L)
        com.example.domain.vector.HudTelemetryTracker.recordCacheLookup(isHit = false, nowMs = 200L)
        com.example.domain.vector.HudTelemetryTracker.recordCacheLookup(isHit = true, nowMs = 300L)
        com.example.domain.vector.HudTelemetryTracker.recordCacheLookup(isHit = false, nowMs = 400L)
        com.example.domain.vector.HudTelemetryTracker.recordEngineExecution(55L, "Local FTS5")

        val snap = com.example.domain.vector.HudTelemetryTracker.state.value
        assertEquals(4, snap.cacheLookups)
        assertEquals(2, snap.cacheHits)
        assertEquals(50, snap.cacheHitPercent)
        assertEquals(55L, snap.lastLatencyMs)
        assertTrue(com.example.domain.vector.HudTelemetryTracker.approxUsedRamMb() >= 0)
    }

    @Test
    fun aegisVaultManager_encryptsAndDecryptsWithPasswordAndRejectsWrongPassword() {
        val original = """{"format":"aegis_vault_v1","articles":[{"title":"Room FTS5"}]}""".toByteArray(Charsets.UTF_8)
        val encrypted = com.example.domain.security.AegisVaultManager.encryptWithPassword(original, "clave-segura-2026")
        assertTrue(encrypted.size > original.size)

        val decrypted = com.example.domain.security.AegisVaultManager.decryptWithPassword(encrypted, "clave-segura-2026")
        assertEquals(String(original, Charsets.UTF_8), String(decrypted, Charsets.UTF_8))

        var failed = false
        try {
            com.example.domain.security.AegisVaultManager.decryptWithPassword(encrypted, "clave-incorrecta")
        } catch (_: Exception) {
            failed = true
        }
        assertTrue("Wrong password must fail authenticated AES-256-GCM decryption", failed)
    }

    @Test
    fun thermalGuard_throttlesOnLowBatteryUnpluggedOrModerateThermalStatus() {
        val lowBatUnplugged = com.example.domain.perf.ThermalGuard.evaluateValues(
            batteryPercent = 18,
            isCharging = false,
            thermalStatusCode = android.os.PowerManager.THERMAL_STATUS_NONE
        )
        assertTrue(lowBatUnplugged.shouldThrottleBackground)
        assertTrue(lowBatUnplugged.shouldReduceAnimations)

        val lowBatCharging = com.example.domain.perf.ThermalGuard.evaluateValues(
            batteryPercent = 18,
            isCharging = true,
            thermalStatusCode = android.os.PowerManager.THERMAL_STATUS_NONE
        )
        assertFalse(lowBatCharging.shouldThrottleBackground)

        val moderateHeat = com.example.domain.perf.ThermalGuard.evaluateValues(
            batteryPercent = 85,
            isCharging = false,
            thermalStatusCode = android.os.PowerManager.THERMAL_STATUS_MODERATE
        )
        assertTrue(moderateHeat.shouldThrottleBackground)
        assertEquals("Moderado", moderateHeat.thermalLabel)

        val optimal = com.example.domain.perf.ThermalGuard.evaluateValues(
            batteryPercent = 85,
            isCharging = false,
            thermalStatusCode = android.os.PowerManager.THERMAL_STATUS_NONE
        )
        assertFalse(optimal.shouldThrottleBackground)
        assertEquals("Óptimo", optimal.thermalLabel)
    }

    @Test
    fun macrosEngine_includesThreeEditablePresetsAndTtsSanitizesMarkdown() {
        val defaults = com.example.domain.macros.MacrosEngine.defaultMacros()
        val names = defaults.map { it.name }
        assertTrue(names.contains("Briefing Matutino"))
        assertTrue(names.contains("Modo Enfoque Offline"))
        assertTrue(names.contains("Auditoría Rápida"))

        val speech = com.example.domain.voice.AegisVoiceSynthesizer.sanitizeForSpeech(
            "**Hola** mundo, revisa `Room` en https://example.com/docs"
        )
        assertFalse(speech.contains("**"))
        assertFalse(speech.contains("`"))
        assertFalse(speech.contains("https://"))
        assertTrue(speech.contains("enlace web"))
    }
}
