package com.example.ai

import com.example.data.model.AgentProfile
import java.net.URI
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

data class WebSearchHit(
  val title: String,
  val url: String,
  val snippet: String,
  val source: String,
)

data class WebResearchBundle(
  val query: String,
  val hits: List<WebSearchHit> = emptyList(),
  val fetchedPages: List<Pair<String, String>> = emptyList(),
) {
  fun isNotEmpty(): Boolean = hits.isNotEmpty() || fetchedPages.isNotEmpty()

  fun toPromptContext(maxChars: Int = 5200): String = buildString {
    if (hits.isNotEmpty()) {
      appendLine("[Live Web Search Results for \"$query\"]:")
      hits.forEachIndexed { idx, h ->
        appendLine("${idx + 1}. ${h.title} (${h.source})")
        if (h.url.isNotBlank()) appendLine("   URL: ${h.url}")
        if (h.snippet.isNotBlank()) appendLine("   Snippet: ${h.snippet}")
      }
    }
    if (fetchedPages.isNotEmpty()) {
      appendLine()
      appendLine("[Extracted Page Content]:")
      fetchedPages.forEach { (url, body) ->
        appendLine("--- $url ---")
        appendLine(body.take(1500))
      }
    }
  }.trim().take(maxChars)

  fun toReadableSummary(agentName: String): String = buildString {
    if (hits.isNotEmpty()) {
      hits.take(2).forEach { h ->
        if (h.snippet.isNotBlank()) appendLine(h.snippet)
      }
    } else if (fetchedPages.isNotEmpty()) {
      append(fetchedPages.first().second.take(1000))
    }
  }.trim()
}

object OnlineWebKnowledgeClient {

  private val client = OkHttpClient.Builder()
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(14, TimeUnit.SECONDS)
    .followRedirects(true)
    .build()

  fun isSafePublicHttpUrl(rawUrl: String): Boolean {
    val clean = rawUrl.trim()
    if (!clean.startsWith("http://") && !clean.startsWith("https://")) return false
    val uri = runCatching { URI(clean) }.getOrNull() ?: return false
    val host = uri.host?.lowercase(Locale.ROOT)?.trim().orEmpty()
    if (host.isBlank() || !host.contains('.')) return false
    val blockedPrefixes = listOf(
      "localhost", "127.", "0.0.0.0", "10.", "192.168.", "169.254.",
      "172.16.", "172.17.", "172.18.", "172.19.", "172.20.", "172.21.",
      "172.22.", "172.23.", "172.24.", "172.25.", "172.26.", "172.27.",
      "172.28.", "172.29.", "172.30.", "172.31.", "::1", "[::1]",
    )
    if (blockedPrefixes.any { host == it || host.startsWith(it) } || host.endsWith(".local") || host.endsWith(".internal")) {
      return false
    }
    return true
  }

  fun shouldRunWebResearch(prompt: String): Boolean {
    val lower = prompt.lowercase(Locale.ROOT).trim()
    if (lower.isBlank() || shouldPreferLocalBrain(lower)) return false
    val explicitTriggers = listOf(
      "web search", "search web", "search online", "find online", "lookup online",
      "google ", "latest ", "news", "current ", "today", "2025", "2026", "price",
      "score", "weather", "mausam", "documentation", "docs ", "release ", "version",
      "who is", "what is", "where is", "when did", "how does", "compare ",
      "tutorial", "library", "framework", "api ", "github", "stackoverflow",
      "kya hai", "kaun hai", "taaza", "khabar", "online check", "net par", "search karo",
    )
    return explicitTriggers.any { lower.contains(it) } ||
      (lower.contains("?") && lower.length > 14)
  }

  suspend fun searchWebDeep(
    query: String,
    maxHits: Int = 5,
    fetchTopPages: Boolean = false,
  ): WebResearchBundle = withContext(Dispatchers.IO) {
    val cleanQuery = extractSearchTopic(query).ifBlank { query.trim() }
    if (cleanQuery.length < 2) return@withContext WebResearchBundle(query = cleanQuery)

    val hits = mutableListOf<WebSearchHit>()
    val lower = query.lowercase(Locale.ROOT)

    // 1. Live weather check if prompt mentions weather/mausam
    if (lower.contains("weather") || lower.contains("temperature") || lower.contains("mausam") || lower.contains("barish")) {
      fetchLiveWeatherForPrompt(cleanQuery)?.let { wx ->
        hits.add(WebSearchHit(title = "Live Weather Forecast", url = "https://open-meteo.com", snippet = wx, source = "Open-Meteo"))
      }
    }

    // 2. DuckDuckGo Instant Answer JSON
    queryDuckDuckGo(cleanQuery)?.let { ddg ->
      hits.add(WebSearchHit(title = cleanQuery, url = "https://duckduckgo.com/?q=${URLEncoder.encode(cleanQuery, "UTF-8")}", snippet = ddg, source = "DuckDuckGo Instant"))
    }

    // 3. DuckDuckGo HTML Search (returns multiple real web search results & links)
    hits.addAll(queryDuckDuckGoHtml(cleanQuery, limit = maxHits))

    // 4. Coding / Developer Q&A (StackOverflow + GitHub repos) when query is technical
    if (looksTechnicalQuery(lower)) {
      hits.addAll(queryStackOverflow(cleanQuery, limit = 2))
      hits.addAll(queryGitHubRepos(cleanQuery, limit = 2))
    }

    // 5. Wikipedia Summary fallback / enrichment
    if (hits.size < 2) {
      queryWikipediaSummary(cleanQuery)?.let { wiki ->
        hits.add(
          WebSearchHit(
            title = cleanQuery,
            url = "https://en.wikipedia.org/wiki/${URLEncoder.encode(cleanQuery.replace(' ', '_'), "UTF-8")}",
            snippet = wiki,
            source = "Wikipedia",
          ),
        )
      }
    }

    val deduped = hits
      .filter { it.title.isNotBlank() || it.snippet.isNotBlank() }
      .distinctBy { it.url.ifBlank { it.title } }
      .take(maxHits)

    val pages = if (fetchTopPages) {
      deduped
        .map { it.url }
        .filter { isSafePublicHttpUrl(it) && !it.contains("duckduckgo.com/?q=") }
        .take(2)
        .mapNotNull { u -> fetchUrlReadableText(u)?.let { txt -> u to txt } }
    } else {
      emptyList()
    }

    WebResearchBundle(
      query = cleanQuery,
      hits = deduped,
      fetchedPages = pages,
    )
  }

  suspend fun fetchUrlReadableText(rawUrl: String): String? = withContext(Dispatchers.IO) {
    if (!isSafePublicHttpUrl(rawUrl)) return@withContext null
    val req = Request.Builder()
      .url(rawUrl.trim())
      .header("User-Agent", "LEGEND-Android-Agent/2.0")
      .build()
    runCatching {
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@use null
        val contentType = resp.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
        val rawBody = resp.body?.string().orEmpty().take(180_000)
        if (rawBody.isBlank()) return@use null
        if (contentType.contains("json") || rawBody.trimStart().startsWith("{") || rawBody.trimStart().startsWith("[")) {
          return@use rawBody.take(2400)
        }
        stripHtmlToReadableText(rawBody).take(2400).takeIf { it.isNotBlank() }
      }
    }.getOrNull()
  }

  suspend fun searchWebAnswer(
    query: String,
    agent: AgentProfile,
  ): String? = withContext(Dispatchers.IO) {
    val cleanQuery = extractSearchTopic(query)
    if (cleanQuery.length < 2) return@withContext null

    val lower = query.lowercase(Locale.ROOT).trim()
    if (shouldPreferLocalBrain(lower)) {
      return@withContext null
    }

    // 1. Live Open-Meteo weather query
    if (lower.contains("weather") || lower.contains("temperature") || lower.contains("mausam") || lower.contains("barish")) {
      fetchLiveWeatherForPrompt(cleanQuery)?.let { wx ->
        return@withContext wx
      }
    }

    // 2. Try DuckDuckGo Instant Answer API
    val ddgAnswer = queryDuckDuckGo(cleanQuery)
    if (!ddgAnswer.isNullOrBlank()) {
      return@withContext formatWebAnswer(agent, ddgAnswer, "DuckDuckGo Live")
    }

    // 3. Try Wikipedia OpenSearch + Summary REST API
    val wikiAnswer = queryWikipediaSummary(cleanQuery)
    if (!wikiAnswer.isNullOrBlank()) {
      return@withContext formatWebAnswer(agent, wikiAnswer, "Wikipedia Live")
    }

    // 4. Multi-result DuckDuckGo HTML fallback
    val htmlHits = queryDuckDuckGoHtml(cleanQuery, limit = 3)
    if (htmlHits.isNotEmpty()) {
      return@withContext WebResearchBundle(cleanQuery, htmlHits).toReadableSummary(agent.name)
    }

    null
  }

  fun shouldPreferLocalBrain(lower: String): Boolean {
    if (lower.length <= 2) return true
    if (Regex("^[\\d\\s+\\-*/x×^().=%?]+$").matches(lower)) return true
    val explicitWebOverride = listOf("search online", "web search", "search web", "google ", "lookup online", "latest ", "2025", "2026")
    if (explicitWebOverride.any { lower.contains(it) }) return false

    val localDirectTriggers = listOf(
      "emi", "sip", "bmi", "calculate", "square root", "sqrt", "vargmul",
      "translate", "in english", "in hindi", "hindi me", "hinglish",
      "write a ", "write an ", "write python", "write kotlin", "write code", "write sql", "write html", "write javascript",
      "poem", "shayari", "story", "essay", "speech", "blog", "email", "leave application", "letter",
      "workout", "diet plan", "study plan", "timetable", "business plan", "roadmap",
      "summarize", "make it shorter", "in short", "chota karo", "bullet", "points me", "example",
      "hello", "hi ", "hey ", "namaste", "kaise ho", "kya haal", "who are you", "what can you do",
      "good morning", "good evening", "good night", "thank", "joke", "chutkula",
      "what time", "current time", "today's date", "what is the date", "km to ", "kg to ", "gb to ", "celsius", "fahrenheit",
    )
    return lower in listOf("hi", "hello", "hey", "hii", "namaste", "salam", "shorter", "brief", "summarize") ||
      localDirectTriggers.any { lower.contains(it) }
  }

  private fun looksTechnicalQuery(lower: String): Boolean {
    val techHints = listOf(
      "kotlin", "android", "compose", "gradle", "python", "javascript", "typescript", "react",
      "html", "css", "sql", "api", "json", "error", "exception", "bug", "algorithm",
      "codex", "github", "docker", "linux", "regex", "library", "sdk", "canvas", "webgl",
    )
    return techHints.any { lower.contains(it) }
  }

  private fun queryDuckDuckGo(topic: String): String? {
    val encoded = URLEncoder.encode(topic, "UTF-8")
    val req = Request.Builder()
      .url("https://api.duckduckgo.com/?q=$encoded&format=json&no_html=1&skip_disambig=1")
      .header("User-Agent", "LEGEND-Android-AI/2.0")
      .build()
    return runCatching {
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return null
        val body = resp.body?.string().orEmpty()
        parseDuckDuckGoJson(body)
      }
    }.getOrNull()
  }

  private fun queryDuckDuckGoHtml(topic: String, limit: Int): List<WebSearchHit> {
    val encoded = URLEncoder.encode(topic, "UTF-8")
    val req = Request.Builder()
      .url("https://html.duckduckgo.com/html/?q=$encoded")
      .header("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
      .build()
    return runCatching {
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return emptyList()
        val html = resp.body?.string().orEmpty().take(160_000)
        parseDuckDuckGoHtmlResults(html, limit)
      }
    }.getOrDefault(emptyList())
  }

  fun parseDuckDuckGoHtmlResults(html: String, limit: Int = 5): List<WebSearchHit> {
    if (html.isBlank()) return emptyList()
    val linkRegex = Regex(
      """<a[^>]*class="[^"]*result__a[^"]*"[^>]*href="([^"]+)"[^>]*>(.*?)</a>""",
      setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )
    val snippetRegex = Regex(
      """<a[^>]*class="[^"]*result__snippet[^"]*"[^>]*>(.*?)</a>|<div[^>]*class="[^"]*result__snippet[^"]*"[^>]*>(.*?)</div>""",
      setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL),
    )

    val links = linkRegex.findAll(html).toList()
    val snippets = snippetRegex.findAll(html).map { m ->
      decodeHtmlEntities((m.groupValues[1].ifBlank { m.groupValues[2] }).replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim())
    }.toList()

    return links.take(limit).mapIndexedNotNull { idx, m ->
      var rawHref = decodeHtmlEntities(m.groupValues[1])
      if (rawHref.contains("uddg=")) {
        val uddg = rawHref.substringAfter("uddg=").substringBefore('&')
        rawHref = runCatching { java.net.URLDecoder.decode(uddg, "UTF-8") }.getOrDefault(rawHref)
      }
      if (rawHref.startsWith("//")) rawHref = "https:$rawHref"
      val title = decodeHtmlEntities(m.groupValues[2].replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim())
      val snip = snippets.getOrNull(idx).orEmpty()
      if (title.isBlank()) null
      else WebSearchHit(title = title, url = rawHref, snippet = snip, source = "Web Search")
    }
  }

  private fun queryStackOverflow(topic: String, limit: Int): List<WebSearchHit> {
    val encoded = URLEncoder.encode(topic, "UTF-8")
    val req = Request.Builder()
      .url("https://api.stackexchange.com/2.3/search/advanced?order=desc&sort=relevance&site=stackoverflow&pagesize=$limit&q=$encoded")
      .header("User-Agent", "LEGEND-Android-AI/2.0")
      .build()
    return runCatching {
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return emptyList()
        parseStackOverflowSearchJson(resp.body?.string().orEmpty(), limit)
      }
    }.getOrDefault(emptyList())
  }

  fun parseStackOverflowSearchJson(rawJson: String, limit: Int = 3): List<WebSearchHit> {
    if (rawJson.isBlank()) return emptyList()
    return runCatching {
      val items = JSONObject(rawJson).optJSONArray("items") ?: return emptyList()
      (0 until minOf(items.length(), limit)).mapNotNull { idx ->
        val obj = items.optJSONObject(idx) ?: return@mapNotNull null
        val title = decodeHtmlEntities(obj.optString("title").trim())
        val link = obj.optString("link").trim()
        val score = obj.optInt("score", 0)
        val answered = obj.optBoolean("is_answered", false)
        val tagsArr = obj.optJSONArray("tags")
        val tags = if (tagsArr != null) {
          (0 until minOf(tagsArr.length(), 3)).joinToString(", ") { tagsArr.optString(it) }
        } else ""
        if (title.isBlank()) null
        else WebSearchHit(
          title = title,
          url = link,
          snippet = "Score: $score • Answered: $answered${if (tags.isNotBlank()) " • Tags: $tags" else ""}",
          source = "StackOverflow",
        )
      }
    }.getOrDefault(emptyList())
  }

  private fun queryGitHubRepos(topic: String, limit: Int): List<WebSearchHit> {
    val encoded = URLEncoder.encode(topic, "UTF-8")
    val req = Request.Builder()
      .url("https://api.github.com/search/repositories?q=$encoded&sort=stars&per_page=$limit")
      .header("Accept", "application/vnd.github+json")
      .header("User-Agent", "LEGEND-Android-AI/2.0")
      .build()
    return runCatching {
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return emptyList()
        val items = JSONObject(resp.body?.string().orEmpty()).optJSONArray("items") ?: return emptyList()
        (0 until minOf(items.length(), limit)).mapNotNull { idx ->
          val repo = items.optJSONObject(idx) ?: return@mapNotNull null
          val name = repo.optString("full_name").trim()
          val url = repo.optString("html_url").trim()
          val desc = repo.optString("description").trim()
          val stars = repo.optInt("stargazers_count", 0)
          if (name.isBlank()) null
          else WebSearchHit(
            title = "$name ($stars stars)",
            url = url,
            snippet = desc.ifBlank { "GitHub repository matching \"$topic\"" },
            source = "GitHub",
          )
        }
      }
    }.getOrDefault(emptyList())
  }

  private fun queryWikipediaSummary(topic: String): String? {
    val encoded = URLEncoder.encode(topic, "UTF-8")
    val searchReq = Request.Builder()
      .url("https://en.wikipedia.org/w/api.php?action=opensearch&search=$encoded&limit=2&namespace=0&format=json")
      .header("User-Agent", "LEGEND-Android-AI/2.0")
      .build()
    val bestTitle = runCatching {
      client.newCall(searchReq).execute().use { resp ->
        if (!resp.isSuccessful) return null
        val arr = JSONArray(resp.body?.string().orEmpty())
        val titles = arr.optJSONArray(1)
        if (titles != null && titles.length() > 0) titles.optString(0) else ""
      }
    }.getOrNull().orEmpty()

    if (bestTitle.isBlank()) return null

    val slug = URLEncoder.encode(bestTitle.replace(' ', '_'), "UTF-8")
    val sumReq = Request.Builder()
      .url("https://en.wikipedia.org/api/rest_v1/page/summary/$slug")
      .header("User-Agent", "LEGEND-Android-AI/2.0")
      .build()
    return runCatching {
      client.newCall(sumReq).execute().use { resp ->
        if (!resp.isSuccessful) return null
        parseWikipediaSummaryJson(resp.body?.string().orEmpty())
      }
    }.getOrNull()
  }

  private fun fetchLiveWeatherForPrompt(cleanQuery: String): String? {
    val cityHint = cleanQuery
      .replace(Regex("(?i)\\b(weather|temperature|mausam|barish|forecast|today|aaj|ka|kaisa|hai|in|of|at|mein)\\b"), " ")
      .replace(Regex("\\s+"), " ")
      .trim()

    val (lat, lon, label) = if (cityHint.length >= 2) {
      val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=${URLEncoder.encode(cityHint, "UTF-8")}&count=1&format=json"
      val geoReq = Request.Builder().url(geoUrl).header("User-Agent", "LEGEND-Android-AI/2.0").build()
      val geoTriple = runCatching {
        client.newCall(geoReq).execute().use { resp ->
          if (!resp.isSuccessful) return@use null
          val obj = JSONObject(resp.body?.string().orEmpty())
          val first = obj.optJSONArray("results")?.optJSONObject(0) ?: return@use null
          Triple(
            first.optDouble("latitude", 28.61),
            first.optDouble("longitude", 77.21),
            listOf(first.optString("name"), first.optString("country")).filter { it.isNotBlank() }.joinToString(", "),
          )
        }
      }.getOrNull()
      geoTriple ?: Triple(28.6139, 77.2090, "Delhi / Default")
    } else {
      Triple(28.6139, 77.2090, "Live Local")
    }

    val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,relative_humidity_2m,wind_speed_10m,weather_code&timezone=auto"
    val req = Request.Builder().url(url).header("User-Agent", "LEGEND-Android-AI/2.0").build()
    return runCatching {
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@use null
        val cur = JSONObject(resp.body?.string().orEmpty()).optJSONObject("current") ?: return@use null
        val temp = cur.optDouble("temperature_2m", 0.0)
        val humidity = cur.optInt("relative_humidity_2m", 0)
        val wind = cur.optDouble("wind_speed_10m", 0.0)
        val code = cur.optInt("weather_code", 0)
        val cond = when (code) {
          0 -> "Clear Sky"
          in 1..3 -> "Partly Cloudy"
          in 45..48 -> "Foggy"
          in 51..67 -> "Rain"
          in 71..77 -> "Snow"
          in 80..99 -> "Thunderstorm / Showers"
          else -> "Variable Clouds"
        }
        "Live Weather ($label): ${temp.toInt()}°C • $cond • Humidity $humidity% • Wind ${wind.toInt()} km/h"
      }
    }.getOrNull()
  }

  fun stripHtmlToReadableText(html: String): String {
    return html
      .replace(Regex("<script[^>]*>[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
      .replace(Regex("<style[^>]*>[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
      .replace(Regex("<noscript[^>]*>[\\s\\S]*?</noscript>", RegexOption.IGNORE_CASE), " ")
      .replace(Regex("<[^>]+>"), " ")
      .let { decodeHtmlEntities(it) }
      .replace(Regex("\\s+"), " ")
      .trim()
  }

  private fun decodeHtmlEntities(input: String): String {
    return input
      .replace("&amp;", "&")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&quot;", "\"")
      .replace("&#39;", "'")
      .replace("&apos;", "'")
      .replace("&nbsp;", " ")
  }

  private fun formatWebAnswer(agent: AgentProfile, content: String, source: String): String =
    content.trim()

  fun extractSearchTopic(raw: String): String {
    return raw
      .replace(
        Regex(
          "(?i)\\b(tell me about|who is|what is|what are|define|explain|web search|search web|search online|find online|search|google|find|kya hai|kaun hai|kaun tha|ke bare me|ke baare mein|batao|bataiye|please|pls|bro|bhai)\\b",
        ),
        " ",
      )
      .replace("?", " ")
      .replace(Regex("\\s+"), " ")
      .trim()
  }

  fun parseDuckDuckGoJson(rawJson: String): String? {
    if (rawJson.isBlank()) return null
    return runCatching {
      val obj = JSONObject(rawJson)
      val answer = obj.optString("Answer").trim()
      if (answer.isNotBlank()) return answer
      val abstract = obj.optString("AbstractText").trim()
      if (abstract.isNotBlank()) {
        val heading = obj.optString("Heading").trim()
        return if (heading.isNotBlank() && !abstract.startsWith(heading, ignoreCase = true)) {
          "$heading: $abstract"
        } else abstract
      }
      val def = obj.optString("Definition").trim()
      if (def.isNotBlank()) return def
      val related = obj.optJSONArray("RelatedTopics")
      if (related != null && related.length() > 0) {
        val firstText = related.optJSONObject(0)?.optString("Text")?.trim().orEmpty()
        if (firstText.isNotBlank()) return firstText
      }
      null
    }.getOrNull()
  }

  fun parseWikipediaSummaryJson(rawJson: String): String? {
    if (rawJson.isBlank()) return null
    return runCatching {
      val obj = JSONObject(rawJson)
      val type = obj.optString("type")
      if (type == "https://mediawiki.org/wiki/HyperSwitch/errors/not_found") return null
      val title = obj.optString("title").trim()
      val extract = obj.optString("extract").trim()
      if (extract.isBlank()) return null
      if (title.isNotBlank() && !extract.startsWith(title, ignoreCase = true)) {
        "$title — $extract"
      } else {
        extract
      }
    }.getOrNull()
  }
}
