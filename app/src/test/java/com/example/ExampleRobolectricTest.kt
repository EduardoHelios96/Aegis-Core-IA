package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertTrue("Expected non-blank app_name", appName.isNotBlank())
  }

  @Test
  fun `toolForge json round-trip preserves definition`() {
    val original = com.example.data.model.CustomToolDefinition(
      id = "tool_ci_rt",
      name = "Interés Compuesto",
      description = "Calcula el monto final con capitalización anual.",
      kind = com.example.data.model.CustomToolKind.CALCULATOR,
      triggerKeywords = listOf("interes compuesto", "capitalizacion"),
      inputs = listOf(
        com.example.data.model.CustomToolInputField("capital", "Capital", "NUMBER", "1000", "EUR"),
        com.example.data.model.CustomToolInputField("tasa_anual", "Tasa anual", "NUMBER", "5", "%"),
        com.example.data.model.CustomToolInputField("anios", "Años", "NUMBER", "3", "años")
      ),
      formulaOrRules = "round(capital * pow(1 + tasa_anual / 100, anios), 2)",
      outputTemplate = "Monto final: {{result}}",
      checklistItems = emptyList(),
      engineUsed = "ToolForge",
      usageCount = 2,
      createdAtMs = 1700000000000L
    )
    val json = com.example.domain.tools.ToolForgeEngine.toJson(original)
    val restored = com.example.domain.tools.ToolForgeEngine.fromJson(json)
    org.junit.Assert.assertEquals(original, restored)
  }

  @Test
  fun `knowledge evolution engine fuses duplicates and protects user notes`() {
    val initialBundle = com.example.domain.knowledge.CompressionUtil.compress(
      "Base inicial de Termux y permisos de almacenamiento."
    )
    val seedArticle = com.example.data.local.KnowledgeArticleEntity(
      id = 10L,
      title = "Termux y Permisos Android",
      category = com.example.data.model.KnowledgeCategory.TECNOLOGIA.name,
      summary = "Configuración inicial de Termux en Android.",
      compressedPayloadBase64 = initialBundle.base64Data,
      searchTokens = com.example.domain.knowledge.CompressionUtil.buildIndexString(
        "Termux y Permisos Android",
        "Configuración inicial de Termux en Android.",
        "Base inicial de Termux y permisos de almacenamiento.",
        listOf("termux", "android")
      ),
      tagsCsv = "termux,android",
      sourceLabel = "Seed v2",
      sourceUrl = "asset://seed/termux",
      originalBytes = initialBundle.originalBytes,
      compressedBytes = initialBundle.compressedBytes,
      compressionRatioPercent = initialBundle.ratioPercent,
      createdAtMs = 1_000L,
      isSeed = true,
      sourceType = com.example.data.model.KnowledgeSourceType.SEED.name,
      confidenceScore = 0.90f,
      accessCount = 0,
      version = 1,
      updatedAtMs = 1_000L
    )
    val userNote = seedArticle.copy(
      id = 11L,
      title = "Notas personales Termux",
      sourceLabel = "Archivo Local · txt",
      sourceType = com.example.data.model.KnowledgeSourceType.USER_NOTE.name,
      isSeed = false
    )

    val outcome = com.example.domain.knowledge.KnowledgeEvolutionEngine.evolve(
      incoming = com.example.domain.knowledge.KnowledgeEvolutionEngine.EvolutionCandidateInput(
        title = "Termux y Permisos en Android",
        category = com.example.data.model.KnowledgeCategory.TECNOLOGIA,
        summary = "Guía actualizada para configurar Termux, termux-setup-storage y SSH en Android.",
        body = "Usa pkg update && pkg upgrade seguido de termux-setup-storage para compartir carpetas.",
        keywords = listOf("termux", "ssh", "storage"),
        sourceType = com.example.data.model.KnowledgeSourceType.GEMINI_ONLINE,
        sourceLabel = "Gemini Online",
        sourceUrl = "topic://termux",
        confidenceScore = 0.92f
      ),
      existingArticles = listOf(seedArticle, userNote),
      nowMs = 5_000L
    )

    assertTrue("Similar article must merge instead of duplicating", outcome.merged)
    org.junit.Assert.assertEquals(10L, outcome.entity.id)
    org.junit.Assert.assertEquals(2, outcome.entity.version)
    org.junit.Assert.assertEquals(5_000L, outcome.entity.updatedAtMs)
    assertTrue("Keywords must combine ssh", outcome.entity.tagsCsv.contains("ssh"))
    assertTrue("Confidence must increase slightly", outcome.entity.confidenceScore > 0.92f)
    org.junit.Assert.assertEquals(com.example.data.model.KnowledgeSourceType.GEMINI_ONLINE.name, outcome.entity.sourceType)

    val decompressed = com.example.domain.knowledge.CompressionUtil.decompress(outcome.entity.compressedPayloadBase64)
    assertTrue("Merged body must retain original text", decompressed.contains("Base inicial de Termux"))
    assertTrue("Merged body must append updated text", decompressed.contains("termux-setup-storage"))

    val userNoteCheck = com.example.domain.knowledge.KnowledgeEvolutionEngine.findBestDuplicateCandidate(
      title = "Notas personales Termux",
      keywords = listOf("termux"),
      existing = listOf(userNote)
    )
    org.junit.Assert.assertNull("USER_NOTE must never be overwritten by evolution", userNoteCheck)

    val accessed = com.example.domain.knowledge.KnowledgeEvolutionEngine.recordAccess(outcome.entity)
    org.junit.Assert.assertEquals(1, accessed.accessCount)
  }

  @Test
  fun `seed knowledge asset json is valid and contains 30 entries`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val raw = context.assets.open("aegis_seed_knowledge.json").bufferedReader(Charsets.UTF_8).use { it.readText() }
    val root = org.json.JSONObject(raw)
    org.junit.Assert.assertEquals(2, root.getInt("seedVersion"))
    val articles = root.getJSONArray("articles")
    org.junit.Assert.assertEquals(30, articles.length())
    val seenTitles = mutableSetOf<String>()
    for (i in 0 until articles.length()) {
      val obj = articles.getJSONObject(i)
      val title = obj.getString("title").trim()
      val body = obj.getString("body").trim()
      assertTrue("Title at $i must be non-blank", title.isNotBlank())
      assertTrue("Body at $i must be non-blank", body.isNotBlank())
      assertTrue("Duplicate title found in seed asset: $title", seenTitles.add(title.lowercase()))
    }
  }

  @Test
  fun `resourceGovernor auto-downgrades to ECO on low battery when not charging`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val governor = com.example.domain.perf.ResourceGovernor(context)
    val turbo = com.example.data.model.ResourceConfig.presetFor(
      com.example.data.model.ResourceProfile.TURBO,
      availableCores = 4
    )

    val lowBatDischarging = governor.computeEffectiveConfig(turbo, battery = 15 to false)
    org.junit.Assert.assertEquals(com.example.data.model.ResourceProfile.ECO, lowBatDischarging.profile)
    org.junit.Assert.assertEquals(com.example.data.model.OrbQuality.STATIC, lowBatDischarging.orbQuality)
    org.junit.Assert.assertEquals(1, lowBatDischarging.maxWorkerThreads)

    val lowBatCharging = governor.computeEffectiveConfig(turbo, battery = 15 to true)
    org.junit.Assert.assertEquals(com.example.data.model.ResourceProfile.TURBO, lowBatCharging.profile)
    org.junit.Assert.assertEquals(com.example.data.model.OrbQuality.HIGH, lowBatCharging.orbQuality)

    val optOut = turbo.copy(lowBatteryAutoEco = false)
    val noDowngrade = governor.computeEffectiveConfig(optOut, battery = 10 to false)
    org.junit.Assert.assertEquals(com.example.data.model.ResourceProfile.TURBO, noDowngrade.profile)
  }

  @Test
  fun `publicKnowledgeClient parses Wikipedia DuckDuckGo and arXiv payloads accurately`() {
    val wikiJson = """
      {
        "type": "standard",
        "title": "Fotosíntesis",
        "description": "proceso bioquímico",
        "extract": "La fotosíntesis es el proceso por el cual las plantas convierten energía lumínica en energía química.",
        "content_urls": { "desktop": { "page": "https://es.wikipedia.org/wiki/Fotos%C3%ADntesis" } }
      }
    """.trimIndent()
    val wiki = com.example.domain.web.PublicKnowledgeClient.parseWikipediaJson(wikiJson, "ES")
    org.junit.Assert.assertNotNull(wiki)
    org.junit.Assert.assertEquals("Fotosíntesis", wiki!!.title)
    org.junit.Assert.assertEquals("WEB · WIKIPEDIA", wiki.badgeLabel)
    assertTrue(wiki.body.contains("energía lumínica"))

    val ddgRelatedJson = """
      {
        "Heading": "Kotlin",
        "AbstractText": "",
        "RelatedTopics": [
          { "Text": "Kotlin es un lenguaje moderno para JVM y Android.", "FirstURL": "https://duckduckgo.com/Kotlin" },
          { "Topics": [ { "Text": "Jetpack Compose usa Kotlin declarativo.", "FirstURL": "https://duckduckgo.com/Compose" } ] }
        ]
      }
    """.trimIndent()
    val ddg = com.example.domain.web.PublicKnowledgeClient.parseDuckDuckGoJson(ddgRelatedJson, "Kotlin")
    org.junit.Assert.assertNotNull(ddg)
    org.junit.Assert.assertEquals("WEB · DUCKDUCKGO", ddg!!.badgeLabel)
    assertTrue(ddg.body.contains("lenguaje moderno"))
    assertTrue(ddg.body.contains("Jetpack Compose"))

    val arxivXml = """
      <?xml version="1.0" encoding="UTF-8"?>
      <feed xmlns="http://www.w3.org/2005/Atom">
        <entry>
          <id>http://arxiv.org/abs/1706.03762v7</id>
          <title>Attention Is All You Need</title>
          <summary>We propose the Transformer, a network architecture based solely on attention mechanisms.</summary>
        </entry>
      </feed>
    """.trimIndent()
    val papers = com.example.domain.web.PublicKnowledgeClient.parseArxivXml(arxivXml, maxResults = 3)
    org.junit.Assert.assertEquals(1, papers.size)
    org.junit.Assert.assertEquals("Attention Is All You Need", papers.first().title)
    org.junit.Assert.assertEquals("WEB · ARXIV", papers.first().badgeLabel)
    assertTrue(papers.first().summary.contains("Transformer"))
  }
}
