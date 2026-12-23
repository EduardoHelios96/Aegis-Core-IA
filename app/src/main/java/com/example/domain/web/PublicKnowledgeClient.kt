package com.example.domain.web

import com.example.data.model.KnowledgeCategory
import com.example.domain.perf.ResourceGovernor
import com.example.domain.security.SafetyEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.StringReader
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Normalized knowledge result returned by keyless public web sources
 * (Wikipedia REST API, DuckDuckGo Instant Answer API, arXiv Atom API, or direct URL reader).
 */
data class WebKnowledgeResult(
    val title: String,
    val summary: String,
    val body: String,
    val sourceUrl: String,
    val sourceLabel: String,
    val badgeLabel: String,
    val suggestedCategory: KnowledgeCategory = KnowledgeCategory.TECNOLOGIA,
    val tags: List<String> = emptyList()
)

/**
 * Lightweight zero-dependency HTTP client using HttpURLConnection on ResourceGovernor's bounded IO dispatcher.
 * - No API keys required
 * - Strict connectTimeout = 8000ms, readTimeout = 10000ms, User-Agent: AegisCore/1.0
 * - Enforces Air-Gap / OFFLINE gate before opening any socket
 * - Validates public http/https URLs and blocks loopback/private network targets
 * - Scans fetched payloads through SafetyEngine against prompt injections and PII leaks
 */
class PublicKnowledgeClient(
    private val resourceGovernor: ResourceGovernor,
    private val safetyEngine: SafetyEngine,
    private val isOutboundBlocked: () -> Boolean
) {

    /**
     * Queries Wikipedia REST v1 summary endpoint in Spanish first, falling back to English on 404/empty.
     */
    suspend fun fetchWikipediaSummary(query: String): WebKnowledgeResult? =
        withContext(resourceGovernor.ioDispatcher()) {
            if (isOutboundBlocked()) return@withContext null
            val cleanQuery = query.trim()
            if (cleanQuery.isBlank()) return@withContext null

            val slug = encodeWikiSlug(cleanQuery)
            val esResult = runCatching {
                val url = "https://es.wikipedia.org/api/rest_v1/page/summary/$slug"
                val response = httpGet(url, accept = "application/json")
                if (response.code == 200 && response.body.isNotBlank()) {
                    parseWikipediaJson(response.body, lang = "ES")
                } else {
                    null
                }
            }.getOrNull()

            if (esResult != null) return@withContext sanitizeResult(esResult)

            val enResult = runCatching {
                val url = "https://en.wikipedia.org/api/rest_v1/page/summary/$slug"
                val response = httpGet(url, accept = "application/json")
                if (response.code == 200 && response.body.isNotBlank()) {
                    parseWikipediaJson(response.body, lang = "EN")
                } else {
                    null
                }
            }.getOrNull()

            enResult?.let { sanitizeResult(it) }
        }

    /**
     * Queries DuckDuckGo Instant Answer JSON API.
     * Reads AbstractText/Heading/AbstractURL first, falling back to RelatedTopics when AbstractText is empty.
     */
    suspend fun fetchDuckDuckGoAnswer(query: String): WebKnowledgeResult? =
        withContext(resourceGovernor.ioDispatcher()) {
            if (isOutboundBlocked()) return@withContext null
            val cleanQuery = query.trim()
            if (cleanQuery.isBlank()) return@withContext null

            val encoded = encodeQueryParam(cleanQuery)
            val url = "https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1"
            val parsed = runCatching {
                val response = httpGet(url, accept = "application/json")
                if (response.code == 200 && response.body.isNotBlank()) {
                    parseDuckDuckGoJson(response.body, queryFallback = cleanQuery)
                } else {
                    null
                }
            }.getOrNull()

            parsed?.let { sanitizeResult(it) }
        }

    /**
     * Queries arXiv Atom XML API for scientific/AI papers.
     * Uses Android's built-in XmlPullParser with external entities disabled.
     */
    suspend fun fetchArxivSummaries(query: String, maxResults: Int = 3): List<WebKnowledgeResult> =
        withContext(resourceGovernor.ioDispatcher()) {
            if (isOutboundBlocked()) return@withContext emptyList()
            val cleanQuery = query.trim()
            if (cleanQuery.isBlank()) return@withContext emptyList()

            val encoded = encodeQueryParam(cleanQuery)
            val safeMax = maxResults.coerceIn(1, 5)
            val url = "https://export.arxiv.org/api/query?search_query=all:$encoded&max_results=$safeMax"
            val entries = runCatching {
                val response = httpGet(url, accept = "application/atom+xml,application/xml;q=0.9,*/*;q=0.5")
                if (response.code == 200 && response.body.isNotBlank()) {
                    parseArxivXml(response.body, safeMax)
                } else {
                    emptyList()
                }
            }.getOrDefault(emptyList())

            entries.mapNotNull { sanitizeResult(it) }
        }

    /**
     * Downloads a user-provided public http/https URL, strips HTML markup to clean plain text,
     * and passes it through SafetyEngine. Blocks loopback/private/non-http URLs.
     */
    suspend fun fetchCleanUrlText(url: String): WebKnowledgeResult? =
        withContext(resourceGovernor.ioDispatcher()) {
            if (isOutboundBlocked()) return@withContext null
            val trimmed = url.trim()
            if (!isSafePublicHttpUrl(trimmed)) return@withContext null
            if (isResolvesToPrivateAddress(trimmed)) return@withContext null

            val raw = runCatching {
                val response = httpGet(trimmed, accept = "text/html,text/plain;q=0.9,*/*;q=0.5")
                if (response.code in 200..299 && response.body.isNotBlank()) {
                    val pageTitle = extractHtmlTitle(response.body)
                        ?: runCatching { URI(trimmed).host?.removePrefix("www.") }.getOrNull()
                        ?: "Recurso Web"
                    val cleanText = stripHtmlToText(response.body).take(4000)
                    if (cleanText.isBlank()) return@runCatching null
                    val host = runCatching { URI(trimmed).host?.removePrefix("www.") ?: "web" }.getOrDefault("web")
                    WebKnowledgeResult(
                        title = pageTitle.take(120),
                        summary = cleanText.take(220).trim(),
                        body = cleanText,
                        sourceUrl = trimmed,
                        sourceLabel = "Web · $host",
                        badgeLabel = "WEB · URL",
                        suggestedCategory = inferCategory("$pageTitle $cleanText"),
                        tags = listOf("web", "url", host.lowercase().take(24)).distinct()
                    )
                } else {
                    null
                }
            }.getOrNull()

            raw?.let { sanitizeResult(it) }
        }

    /**
     * Fetches public GitHub repository metadata + README text with zero API keys.
     * Accepts `owner/repo` or `https://github.com/owner/repo`.
     * Sanitizes everything through SafetyEngine before returning.
     */
    suspend fun fetchGithubReadmeSummary(repoOrUrl: String): WebKnowledgeResult? =
        withContext(resourceGovernor.ioDispatcher()) {
            if (isOutboundBlocked()) return@withContext null
            val spec = parseGithubRepoSpec(repoOrUrl) ?: return@withContext null
            val repoUrl = "https://github.com/${spec.owner}/${spec.repo}"
            if (!isSafePublicHttpUrl(repoUrl)) return@withContext null

            val apiJson = runCatching {
                val res = httpGet(
                    urlString = "https://api.github.com/repos/${spec.owner}/${spec.repo}",
                    accept = "application/vnd.github+json"
                )
                if (res.code == 200 && res.body.isNotBlank()) JSONObject(res.body) else null
            }.getOrNull()

            val defaultBranch = apiJson?.optString("default_branch")?.takeIf { it.isNotBlank() } ?: "main"
            val description = apiJson?.optString("description")?.trim().orEmpty()
            val language = apiJson?.optString("language")?.trim().orEmpty()
            val stars = apiJson?.optInt("stargazers_count", 0) ?: 0

            val readmeCandidates = listOf(
                "https://raw.githubusercontent.com/${spec.owner}/${spec.repo}/$defaultBranch/README.md",
                "https://raw.githubusercontent.com/${spec.owner}/${spec.repo}/master/README.md"
            ).distinct()

            var readmeText = ""
            for (rawUrl in readmeCandidates) {
                val fetched = runCatching {
                    val res = httpGet(rawUrl, accept = "text/plain;q=0.9,*/*;q=0.5")
                    if (res.code == 200 && res.body.isNotBlank()) res.body else ""
                }.getOrDefault("")
                if (fetched.isNotBlank()) {
                    readmeText = cleanMarkdownToText(fetched).take(2600)
                    break
                }
            }

            if (description.isBlank() && readmeText.isBlank()) return@withContext null

            val body = buildString {
                if (description.isNotBlank()) appendLine(description)
                if (language.isNotBlank() || stars > 0) {
                    append("Lenguaje: ${language.ifBlank { "N/D" }}")
                    if (stars > 0) append(" · ⭐ $stars")
                    appendLine()
                }
                if (readmeText.isNotBlank()) {
                    appendLine()
                    append(readmeText)
                }
            }.trim()

            val result = WebKnowledgeResult(
                title = "GitHub: ${spec.owner}/${spec.repo}".take(120),
                summary = (description.ifBlank { readmeText }).replace(Regex("\\s+"), " ").take(220).trim(),
                body = body.take(3600),
                sourceUrl = repoUrl,
                sourceLabel = "GitHub (${spec.owner}/${spec.repo})",
                badgeLabel = "WEB · GITHUB",
                suggestedCategory = KnowledgeCategory.TECNOLOGIA,
                tags = listOf("github", "repo", spec.repo.lowercase().take(24), language.lowercase().take(16))
                    .filter { it.isNotBlank() }
                    .distinct()
            )
            sanitizeResult(result)
        }

    private data class HttpResponse(val code: Int, val body: String)

    private suspend fun httpGet(urlString: String, accept: String): HttpResponse {
        var backoffMs = INITIAL_RETRY_BACKOFF_MS
        var lastError: Throwable? = null
        for (attempt in 0..MAX_TRANSIENT_RETRIES) {
            try {
                val res = httpGetOnce(urlString, accept)
                if (res.code in TRANSIENT_HTTP_CODES && attempt < MAX_TRANSIENT_RETRIES) {
                    delay(backoffMs.coerceAtMost(MAX_RETRY_BACKOFF_MS))
                    backoffMs = (backoffMs * 2L).coerceAtMost(MAX_RETRY_BACKOFF_MS)
                    continue
                }
                return res
            } catch (e: Throwable) {
                lastError = e
                val isTransient = e is SocketTimeoutException ||
                    (e is IOException && (e.message.orEmpty().contains("timeout", true) ||
                        e.message.orEmpty().contains("reset", true) ||
                        e.message.orEmpty().contains("eof", true)))
                if (!isTransient || attempt >= MAX_TRANSIENT_RETRIES) throw e
                delay(backoffMs.coerceAtMost(MAX_RETRY_BACKOFF_MS))
                backoffMs = (backoffMs * 2L).coerceAtMost(MAX_RETRY_BACKOFF_MS)
            }
        }
        throw lastError ?: IOException("Error transitorio de red tras reintentos.")
    }

    private fun httpGetOnce(urlString: String, accept: String): HttpResponse {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(urlString)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", accept)
                setRequestProperty("Accept-Charset", "UTF-8")
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.use { String(readBytesCapped(it, MAX_RESPONSE_BYTES), StandardCharsets.UTF_8) }.orEmpty()
            HttpResponse(code, body)
        } finally {
            connection?.disconnect()
        }
    }

    private fun sanitizeResult(result: WebKnowledgeResult): WebKnowledgeResult? {
        val eval = safetyEngine.evaluateInput(
            rawText = "${result.title}\n${result.body}",
            strictShield = true,
            redactPii = true
        )
        if (!eval.isAllowed) return null
        val safeBody = safetyEngine.evaluateInput(
            rawText = result.body,
            strictShield = true,
            redactPii = true
        ).sanitizedText.ifBlank { result.body }
        return result.copy(
            summary = safeBody.replace(Regex("\\s+"), " ").take(240).trim(),
            body = safeBody.take(4000).trim()
        )
    }

    private fun isResolvesToPrivateAddress(rawUrl: String): Boolean {
        return try {
            val host = URI(rawUrl).host ?: return true
            val addresses = InetAddress.getAllByName(host)
            addresses.any { addr ->
                addr.isLoopbackAddress ||
                    addr.isSiteLocalAddress ||
                    addr.isLinkLocalAddress ||
                    addr.isAnyLocalAddress ||
                    addr.isMulticastAddress
            }
        } catch (_: Exception) {
            // If DNS fails or host is malformed, fail closed
            true
        }
    }

    companion object {
        const val CONNECT_TIMEOUT_MS = 8_000
        const val READ_TIMEOUT_MS = 10_000
        const val USER_AGENT = "AegisCore/1.0"
        private const val MAX_RESPONSE_BYTES = 512 * 1024 // 512 KB cap to protect mobile RAM
        private const val MAX_TRANSIENT_RETRIES = 2
        private const val INITIAL_RETRY_BACKOFF_MS = 1_000L
        private const val MAX_RETRY_BACKOFF_MS = 4_000L
        private val TRANSIENT_HTTP_CODES = setOf(429, 502, 503, 504)

        data class GithubRepoSpec(val owner: String, val repo: String)

        private val githubUrlRegex = Regex(
            "(?:https?://)?(?:www\\.)?github\\.com/([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)(?:[/?#].*)?$",
            RegexOption.IGNORE_CASE
        )
        private val githubShortRegex = Regex("^([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)$")

        fun parseGithubRepoSpec(raw: String): GithubRepoSpec? {
            val trimmed = raw.trim().removeSuffix("/")
            if (trimmed.isBlank()) return null
            githubUrlRegex.find(trimmed)?.let { m ->
                val owner = m.groupValues[1].trim()
                val repo = m.groupValues[2].trim().removeSuffix(".git")
                if (owner.isNotBlank() && repo.isNotBlank()) return GithubRepoSpec(owner, repo)
            }
            githubShortRegex.find(trimmed)?.let { m ->
                val owner = m.groupValues[1].trim()
                val repo = m.groupValues[2].trim().removeSuffix(".git")
                if (owner.isNotBlank() && repo.isNotBlank() && !owner.contains("http", true)) {
                    return GithubRepoSpec(owner, repo)
                }
            }
            return null
        }

        fun cleanMarkdownToText(markdown: String): String {
            return markdown
                .replace(Regex("!\\[[^\\]]*\\]\\([^)]*\\)"), " ")
                .replace(Regex("\\[([^\\]]+)\\]\\([^)]*\\)"), "$1")
                .replace(Regex("(?m)^#{1,6}\\s+"), "")
                .replace(Regex("(?s)<[^>]+>"), " ")
                .replace(Regex("[`*_>]{1,3}"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        fun encodeQueryParam(value: String): String {
            return URLEncoder.encode(value.trim(), StandardCharsets.UTF_8.name())
        }

        fun encodeWikiSlug(query: String): String {
            val normalized = query.trim()
                .replace(Regex("\\s+"), " ")
                .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
            return URLEncoder.encode(normalized.replace(' ', '_'), StandardCharsets.UTF_8.name())
        }

        fun isSafePublicHttpUrl(rawUrl: String): Boolean {
            return try {
                val uri = URI(rawUrl.trim())
                val scheme = uri.scheme?.lowercase() ?: return false
                if (scheme != "http" && scheme != "https") return false
                val host = uri.host?.lowercase() ?: return false
                if (host.isBlank()) return false
                if (host == "localhost" || host == "0.0.0.0" || host == "::1" || host.endsWith(".local")) {
                    return false
                }
                val privateIpRegex = Regex(
                    "^(127\\.|10\\.|192\\.168\\.|169\\.254\\.|172\\.(1[6-9]|2[0-9]|3[0-1])\\.)"
                )
                !privateIpRegex.containsMatchIn(host)
            } catch (_: Exception) {
                false
            }
        }

        fun parseWikipediaJson(rawJson: String, lang: String = "ES"): WebKnowledgeResult? {
            return runCatching {
                val json = JSONObject(rawJson)
                val type = json.optString("type", "")
                if (type.equals("disambiguation", ignoreCase = true)) {
                    // Still allow short disambiguation text only if extract is useful
                    val dExtract = json.optString("extract").trim()
                    if (dExtract.length < 40) return@runCatching null
                }
                val extract = json.optString("extract").trim()
                if (extract.isBlank()) return@runCatching null
                val title = json.optString("title").trim().ifBlank { "Wikipedia" }
                val description = json.optString("description").trim()
                val pageUrl = json.optJSONObject("content_urls")
                    ?.optJSONObject("desktop")
                    ?.optString("page")
                    ?.takeIf { it.isNotBlank() }
                    ?: "https://${lang.lowercase()}.wikipedia.org/wiki/${encodeWikiSlug(title)}"
                val body = buildString {
                    if (description.isNotBlank()) {
                        appendLine(description.replaceFirstChar { it.uppercase() })
                        appendLine()
                    }
                    append(extract)
                }.trim()
                WebKnowledgeResult(
                    title = title,
                    summary = extract.take(220).trim(),
                    body = body,
                    sourceUrl = pageUrl,
                    sourceLabel = "Wikipedia (${lang.uppercase()})",
                    badgeLabel = "WEB · WIKIPEDIA",
                    suggestedCategory = inferCategory("$title $description $extract"),
                    tags = listOf("wikipedia", lang.lowercase(), title.lowercase().take(24)).distinct()
                )
            }.getOrNull()
        }

        fun parseDuckDuckGoJson(rawJson: String, queryFallback: String): WebKnowledgeResult? {
            return runCatching {
                val json = JSONObject(rawJson)
                val heading = json.optString("Heading").trim().ifBlank { queryFallback.trim() }
                val abstractText = json.optString("AbstractText").trim()
                val abstractUrl = json.optString("AbstractURL").trim()

                if (abstractText.isNotBlank()) {
                    return@runCatching WebKnowledgeResult(
                        title = heading,
                        summary = abstractText.take(220).trim(),
                        body = abstractText,
                        sourceUrl = abstractUrl.ifBlank { "https://duckduckgo.com/?q=${encodeQueryParam(queryFallback)}" },
                        sourceLabel = "DuckDuckGo Instant Answer",
                        badgeLabel = "WEB · DUCKDUCKGO",
                        suggestedCategory = inferCategory("$heading $abstractText"),
                        tags = listOf("duckduckgo", "web", heading.lowercase().take(24)).distinct()
                    )
                }

                // Fallback to RelatedTopics when AbstractText is empty
                val relatedArr = json.optJSONArray("RelatedTopics") ?: return@runCatching null
                val collected = mutableListOf<Pair<String, String>>()
                extractRelatedTopics(relatedArr, collected, limit = 3)
                if (collected.isEmpty()) return@runCatching null

                val combinedBody = collected.joinToString("\n• ", prefix = "• ") { (text, _) -> text }
                val firstUrl = collected.first().second
                    .ifBlank { "https://duckduckgo.com/?q=${encodeQueryParam(queryFallback)}" }

                WebKnowledgeResult(
                    title = heading.replaceFirstChar { it.uppercase() },
                    summary = collected.first().first.take(220).trim(),
                    body = combinedBody,
                    sourceUrl = firstUrl,
                    sourceLabel = "DuckDuckGo (Temas relacionados)",
                    badgeLabel = "WEB · DUCKDUCKGO",
                    suggestedCategory = inferCategory("$heading $combinedBody"),
                    tags = listOf("duckduckgo", "web", queryFallback.lowercase().take(24)).distinct()
                )
            }.getOrNull()
        }

        private fun extractRelatedTopics(
            array: JSONArray,
            out: MutableList<Pair<String, String>>,
            limit: Int
        ) {
            for (i in 0 until array.length()) {
                if (out.size >= limit) return
                val obj = array.optJSONObject(i) ?: continue
                val nested = obj.optJSONArray("Topics")
                if (nested != null) {
                    extractRelatedTopics(nested, out, limit)
                } else {
                    val text = obj.optString("Text").trim()
                    val url = obj.optString("FirstURL").trim()
                    if (text.isNotBlank()) {
                        out.add(text to url)
                    }
                }
            }
        }

        fun parseArxivXml(rawXml: String, maxResults: Int = 3): List<WebKnowledgeResult> {
            val results = mutableListOf<WebKnowledgeResult>()
            runCatching {
                val factory = XmlPullParserFactory.newInstance().apply {
                    isNamespaceAware = false
                    runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                    runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
                }
                val parser = factory.newPullParser()
                parser.setInput(StringReader(rawXml))

                var insideEntry = false
                var currentTag = ""
                var title = StringBuilder()
                var summary = StringBuilder()
                var entryId = StringBuilder()

                var eventType = parser.eventType
                while (eventType != XmlPullParser.END_DOCUMENT && results.size < maxResults) {
                    when (eventType) {
                        XmlPullParser.START_TAG -> {
                            val name = parser.name?.lowercase().orEmpty()
                            currentTag = name
                            if (name == "entry") {
                                insideEntry = true
                                title = StringBuilder()
                                summary = StringBuilder()
                                entryId = StringBuilder()
                            }
                        }
                        XmlPullParser.TEXT -> {
                            if (insideEntry) {
                                val txt = parser.text.orEmpty()
                                when (currentTag) {
                                    "title" -> title.append(txt)
                                    "summary" -> summary.append(txt)
                                    "id" -> entryId.append(txt)
                                }
                            }
                        }
                        XmlPullParser.END_TAG -> {
                            val name = parser.name?.lowercase().orEmpty()
                            if (name == "entry" && insideEntry) {
                                val cleanTitle = title.toString().replace(Regex("\\s+"), " ").trim()
                                val cleanSummary = summary.toString().replace(Regex("\\s+"), " ").trim()
                                val cleanUrl = entryId.toString().trim()
                                if (cleanTitle.isNotBlank() && cleanSummary.isNotBlank()) {
                                    results.add(
                                        WebKnowledgeResult(
                                            title = cleanTitle.take(140),
                                            summary = cleanSummary.take(220),
                                            body = cleanSummary.take(1400),
                                            sourceUrl = cleanUrl.ifBlank { "https://arxiv.org" },
                                            sourceLabel = "arXiv",
                                            badgeLabel = "WEB · ARXIV",
                                            suggestedCategory = KnowledgeCategory.CIENCIA,
                                            tags = listOf("arxiv", "paper", "ciencia")
                                        )
                                    )
                                }
                                insideEntry = false
                            }
                            currentTag = ""
                        }
                    }
                    eventType = parser.next()
                }
            }
            return results
        }

        fun stripHtmlToText(html: String): String {
            return html
                .replace(Regex("(?is)<!--.*?-->"), " ")
                .replace(Regex("(?is)<script.*?</script>"), " ")
                .replace(Regex("(?is)<style.*?</style>"), " ")
                .replace(Regex("(?is)<noscript.*?</noscript>"), " ")
                .replace(Regex("(?is)<nav.*?</nav>"), " ")
                .replace(Regex("(?is)<footer.*?</footer>"), " ")
                .replace(Regex("<[^>]+>"), " ")
                .replace("&nbsp;", " ")
                .replace("&amp;", "&")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace(Regex("\\s+"), " ")
                .trim()
        }

        fun extractHtmlTitle(html: String): String? {
            val match = Regex("(?is)<title[^>]*>(.*?)</title>").find(html) ?: return null
            val raw = stripHtmlToText(match.groupValues[1])
            return raw.takeIf { it.isNotBlank() }?.take(120)
        }

        private fun readBytesCapped(stream: InputStream, maxBytes: Int): ByteArray {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (total < maxBytes) {
                val read = stream.read(buffer, 0, minOf(buffer.size, maxBytes - total))
                if (read <= 0) break
                out.write(buffer, 0, read)
                total += read
            }
            return out.toByteArray()
        }

        private fun inferCategory(text: String): KnowledgeCategory {
            val lower = text.lowercase()
            return when {
                Regex("\\b(salud|medicin|biolog|anatom|nutrici|vitamina|vacuna|sintoma)\\b").containsMatchIn(lower) -> KnowledgeCategory.SALUD
                Regex("\\b(derecho|ley|jurid|constituc|contrato|rgpd|tribunal)\\b").containsMatchIn(lower) -> KnowledgeCategory.DERECHO
                Regex("\\b(historia|siglo|imperio|guerra|revoluci|civilizaci|roma|grecia)\\b").containsMatchIn(lower) -> KnowledgeCategory.HISTORIA
                Regex("\\b(idioma|lengua|gramat|lingü|traduci|vocabulario)\\b").containsMatchIn(lower) -> KnowledgeCategory.IDIOMAS
                Regex("\\b(fisica|quimi|cuantic|astronom|planeta|galeria|teorema|arxiv|neurona|ciencia|matemat)\\b").containsMatchIn(lower) -> KnowledgeCategory.CIENCIA
                else -> KnowledgeCategory.TECNOLOGIA
            }
        }
    }
}
