package com.box.gallery.ui.atomic

import android.content.Context
import android.util.Log
import com.google.ai.edge.gallery.security.OfflineMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder
import java.net.URLEncoder

private const val TAG = "AtomicWebSearch"
private const val PREFS_NAME = "box_settings"
private const val KEY_SEARCH_API_KEY = "atomic_web_search_api_key"
private const val KEY_SEARCH_PROVIDER = "atomic_web_search_provider" // "ddg", "tavily", "brave"

data class WebSearchResult(
  val title: String,
  val url: String,
  val snippet: String,
)

/**
 * Offline-first-respecting web search engine for Box Chat.
 * Defaults to a resilient no-key fallback chain (DuckDuckGo HTML -> DuckDuckGo Lite -> Google News RSS -> Wikipedia API),
 * with optional Tavily or Brave API key in Settings.
 * Strictly blocked whenever Box's OfflineMode is enabled.
 */
object AtomicWebSearchEngine {

  fun getSavedApiKey(context: Context): String =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_SEARCH_API_KEY, "") ?: ""

  fun getSavedProvider(context: Context): String =
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_SEARCH_PROVIDER, "ddg") ?: "ddg"

  fun saveSettings(context: Context, provider: String, apiKey: String) {
    context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      .edit()
      .putString(KEY_SEARCH_PROVIDER, provider)
      .putString(KEY_SEARCH_API_KEY, apiKey.trim())
      .apply()
  }

  suspend fun search(context: Context, query: String, maxResults: Int = 5): Result<List<WebSearchResult>> =
    withContext(Dispatchers.IO) {
      if (OfflineMode.isEnabled.value) {
        return@withContext Result.failure(
          OfflineMode.OfflineModeException("Web search is blocked while Box Offline Mode is ON.")
        )
      }
      val cleanQuery = query.trim()
      if (cleanQuery.isEmpty()) return@withContext Result.success(emptyList())

      val provider = getSavedProvider(context)
      val apiKey = getSavedApiKey(context)

      runCatching {
        when {
          provider == "tavily" && apiKey.isNotBlank() -> searchTavily(cleanQuery, apiKey, maxResults)
          provider == "brave" && apiKey.isNotBlank() -> searchBrave(cleanQuery, apiKey, maxResults)
          else -> searchResilientNoKey(cleanQuery, maxResults)
        }
      }
    }

  /**
   * Lepton-style citation-grounded augmentation prompt.
   * Explicitly informs the on-device LLM that live web search has ALREADY been executed
   * so it never claims it lacks internet access or search tools.
   */
  fun buildAugmentedPrompt(userQuery: String, results: List<WebSearchResult>): String {
    if (results.isEmpty()) return userQuery
    val sb = StringBuilder()
    sb.appendLine("[LIVE WEB SEARCH RESULTS — ALREADY RETRIEVED BY BOX APP]")
    sb.appendLine("Important: Live web search has ALREADY been performed for you. Do NOT say you lack internet access, real-time data, or web search tools.")
    sb.appendLine("Answer the user's question directly and accurately using the sources below, and cite supporting facts inline as [1], [2], etc.")
    sb.appendLine()
    results.forEachIndexed { idx, r ->
      val domain = extractDomain(r.url)
      val header = if (domain.isNotBlank()) "[${idx + 1}] ${r.title} ($domain)" else "[${idx + 1}] ${r.title}"
      sb.appendLine(header)
      if (r.url.isNotBlank()) sb.appendLine("URL: ${r.url}")
      if (r.snippet.isNotBlank()) sb.appendLine("Excerpt: ${r.snippet}")
      sb.appendLine()
    }
    sb.appendLine("[END WEB SEARCH RESULTS]")
    sb.appendLine()
    sb.appendLine("User question: $userQuery")
    return sb.toString()
  }

  private fun searchResilientNoKey(query: String, maxResults: Int): List<WebSearchResult> {
    val ddgHtml = runCatching { searchDuckDuckGoHtml(query, maxResults) }.getOrNull().orEmpty()
    if (ddgHtml.isNotEmpty()) return ddgHtml

    val ddgLite = runCatching { searchDuckDuckGoLite(query, maxResults) }.getOrNull().orEmpty()
    if (ddgLite.isNotEmpty()) return ddgLite

    val gnews = runCatching { searchGoogleNewsRss(query, maxResults) }.getOrNull().orEmpty()
    if (gnews.isNotEmpty()) return gnews

    val wiki = runCatching { searchWikipedia(query, maxResults) }.getOrNull().orEmpty()
    if (wiki.isNotEmpty()) return wiki

    return emptyList()
  }

  private fun searchGoogleNewsRss(query: String, maxResults: Int): List<WebSearchResult> {
    val encoded = URLEncoder.encode(query, "UTF-8")
    val url = "https://news.google.com/rss/search?q=$encoded&hl=en-US&gl=US&ceid=US:en"
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
      requestMethod = "GET"
      connectTimeout = 8000
      readTimeout = 10000
      setRequestProperty("User-Agent", "BoxAndroidApp/1.8 (https://github.com/kernel-tester-x/Box)")
      setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml")
    }
    val xml = try {
      if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() }
      else throw RuntimeException("Google News RSS HTTP ${conn.responseCode}")
    } finally {
      conn.disconnect()
    }
    val itemRegex = Regex("""<item>(.*?)</item>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    val titleRegex = Regex("""<title>(?:<!\[CDATA\[)?(.*?)(?:\]\]>)?</title>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    val linkRegex = Regex("""<link>(.*?)</link>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    val descRegex = Regex("""<description>(?:<!\[CDATA\[)?(.*?)(?:\]\]>)?</description>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    val results = mutableListOf<WebSearchResult>()
    for (m in itemRegex.findAll(xml)) {
      if (results.size >= maxResults) break
      val block = m.groupValues[1]
      val title = stripHtml(titleRegex.find(block)?.groupValues?.getOrNull(1) ?: "")
      val link = stripHtml(linkRegex.find(block)?.groupValues?.getOrNull(1) ?: "")
      val desc = stripHtml(descRegex.find(block)?.groupValues?.getOrNull(1) ?: "")
      if (title.isNotBlank()) {
        results.add(WebSearchResult(title = title, url = link, snippet = desc.take(360)))
      }
    }
    Log.d(TAG, "Google News RSS returned ${results.size} results for '$query'")
    return results
  }

  private fun searchDuckDuckGoHtml(query: String, maxResults: Int): List<WebSearchResult> {
    val encoded = URLEncoder.encode(query, "UTF-8")
    val conn = (URL("https://html.duckduckgo.com/html/").openConnection() as HttpURLConnection).apply {
      requestMethod = "POST"
      doOutput = true
      connectTimeout = 8000
      readTimeout = 10000
      setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
      setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
      setRequestProperty("Accept", "text/html,application/xhtml+xml")
      setRequestProperty("Accept-Language", "en-US,en;q=0.9")
    }
    val html = try {
      OutputStreamWriter(conn.outputStream).use { it.write("q=$encoded&kl=wt-wt") }
      if (conn.responseCode in 200..299) {
        conn.inputStream.bufferedReader().use { it.readText() }
      } else {
        throw RuntimeException("DuckDuckGo HTML HTTP ${conn.responseCode}")
      }
    } finally {
      conn.disconnect()
    }

    val linkRegex = Regex(
      """<a\b(?=[^>]*class=["'][^"']*result__a[^"']*["'])(?=[^>]*href=["']([^"']+)["'])[^>]*>(.*?)</a>""",
      setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    val snippetRegex = Regex(
      """<(?:a|div|span)\b[^>]*class=["'][^"']*result__snippet[^"']*["'][^>]*>(.*?)</(?:a|div|span)>""",
      setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    val links = linkRegex.findAll(html).toList()
    val snippets = snippetRegex.findAll(html).toList()

    val results = mutableListOf<WebSearchResult>()
    for (i in links.indices) {
      if (results.size >= maxResults) break
      val rawHref = stripHtml(links[i].groupValues[1])
      val href = unwrapDdgRedirect(rawHref)
      val title = stripHtml(links[i].groupValues[2])
      val snippet = snippets.getOrNull(i)?.groupValues?.getOrNull(1)?.let { stripHtml(it) } ?: ""
      if (title.isNotBlank()) {
        results.add(WebSearchResult(title = title, url = href, snippet = snippet.take(400)))
      }
    }
    Log.d(TAG, "DuckDuckGo HTML returned ${results.size} results for '$query'")
    return results
  }

  private fun searchDuckDuckGoLite(query: String, maxResults: Int): List<WebSearchResult> {
    val encoded = URLEncoder.encode(query, "UTF-8")
    val conn = (URL("https://lite.duckduckgo.com/lite/").openConnection() as HttpURLConnection).apply {
      requestMethod = "POST"
      doOutput = true
      connectTimeout = 8000
      readTimeout = 10000
      setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
      setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
      setRequestProperty("Accept", "text/html")
    }
    val html = try {
      OutputStreamWriter(conn.outputStream).use { it.write("q=$encoded") }
      if (conn.responseCode in 200..299) {
        conn.inputStream.bufferedReader().use { it.readText() }
      } else {
        throw RuntimeException("DuckDuckGo Lite HTTP ${conn.responseCode}")
      }
    } finally {
      conn.disconnect()
    }

    val linkRegex = Regex(
      """<a\b(?=[^>]*class=["'][^"']*result-link[^"']*["'])(?=[^>]*href=["']([^"']+)["'])[^>]*>(.*?)</a>""",
      setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    val snippetRegex = Regex(
      """<td\b[^>]*class=["'][^"']*result-snippet[^"']*["'][^>]*>(.*?)</td>""",
      setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    val links = linkRegex.findAll(html).toList()
    val snippets = snippetRegex.findAll(html).toList()

    val results = mutableListOf<WebSearchResult>()
    for (i in links.indices) {
      if (results.size >= maxResults) break
      val href = unwrapDdgRedirect(stripHtml(links[i].groupValues[1]))
      val title = stripHtml(links[i].groupValues[2])
      val snippet = snippets.getOrNull(i)?.groupValues?.getOrNull(1)?.let { stripHtml(it) } ?: ""
      if (title.isNotBlank()) {
        results.add(WebSearchResult(title = title, url = href, snippet = snippet.take(400)))
      }
    }
    Log.d(TAG, "DuckDuckGo Lite returned ${results.size} results for '$query'")
    return results
  }

  private fun searchWikipedia(query: String, maxResults: Int): List<WebSearchResult> {
    val encoded = URLEncoder.encode(query, "UTF-8")
    val url = "https://en.wikipedia.org/w/api.php?action=query&list=search&format=json&utf8=1&srlimit=$maxResults&srsearch=$encoded"
    val conn = (URL(url).openConnection() as HttpURLConnection).apply {
      requestMethod = "GET"
      connectTimeout = 8000
      readTimeout = 10000
      setRequestProperty("User-Agent", "BoxAndroidApp/1.8 (https://github.com/kernel-tester-x/Box)")
      setRequestProperty("Accept", "application/json")
    }
    val raw = try {
      if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() }
      else throw RuntimeException("Wikipedia HTTP ${conn.responseCode}")
    } finally {
      conn.disconnect()
    }
    val arr = JSONObject(raw).optJSONObject("query")?.optJSONArray("search") ?: return emptyList()
    val results = List(arr.length()) { i ->
      val o = arr.getJSONObject(i)
      val title = o.optString("title")
      val snippet = stripHtml(o.optString("snippet"))
      val pageUrl = "https://en.wikipedia.org/wiki/${URLEncoder.encode(title.replace(" ", "_"), "UTF-8")}"
      WebSearchResult(title = title, url = pageUrl, snippet = snippet.take(400))
    }.filter { it.title.isNotBlank() }
    Log.d(TAG, "Wikipedia fallback returned ${results.size} results for '$query'")
    return results
  }

  private fun searchTavily(query: String, apiKey: String, maxResults: Int): List<WebSearchResult> {
    val conn = (URL("https://api.tavily.com/search").openConnection() as HttpURLConnection).apply {
      requestMethod = "POST"
      doOutput = true
      connectTimeout = 8000
      readTimeout = 12000
      setRequestProperty("Content-Type", "application/json")
    }
    val body = JSONObject().apply {
      put("api_key", apiKey)
      put("query", query)
      put("max_results", maxResults)
      put("search_depth", "basic")
    }
    OutputStreamWriter(conn.outputStream).use { it.write(body.toString()) }
    val raw = try {
      if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() }
      else throw RuntimeException("Tavily HTTP ${conn.responseCode}")
    } finally {
      conn.disconnect()
    }
    val arr = JSONObject(raw).optJSONArray("results") ?: return emptyList()
    return List(arr.length()) { i ->
      val o = arr.getJSONObject(i)
      WebSearchResult(
        title = o.optString("title"),
        url = o.optString("url"),
        snippet = o.optString("content").take(400),
      )
    }
  }

  private fun searchBrave(query: String, apiKey: String, maxResults: Int): List<WebSearchResult> {
    val encoded = URLEncoder.encode(query, "UTF-8")
    val conn = (URL("https://api.search.brave.com/res/v1/web/search?q=$encoded&count=$maxResults").openConnection() as HttpURLConnection).apply {
      requestMethod = "GET"
      connectTimeout = 8000
      readTimeout = 12000
      setRequestProperty("Accept", "application/json")
      setRequestProperty("X-Subscription-Token", apiKey)
    }
    val raw = try {
      if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() }
      else throw RuntimeException("Brave HTTP ${conn.responseCode}")
    } finally {
      conn.disconnect()
    }
    val arr = JSONObject(raw).optJSONObject("web")?.optJSONArray("results") ?: return emptyList()
    return List(arr.length()) { i ->
      val o = arr.getJSONObject(i)
      WebSearchResult(
        title = o.optString("title"),
        url = o.optString("url"),
        snippet = o.optString("description").take(400),
      )
    }
  }

  private fun unwrapDdgRedirect(href: String): String {
    val idx = href.indexOf("uddg=")
    if (idx < 0) return href
    val start = idx + 5
    val end = href.indexOf('&', start).let { if (it < 0) href.length else it }
    return runCatching { URLDecoder.decode(href.substring(start, end), "UTF-8") }.getOrDefault(href)
  }

  private fun extractDomain(url: String): String =
    runCatching { URL(url).host.removePrefix("www.") }.getOrDefault("")

  private fun stripHtml(input: String): String =
    input
      .replace(Regex("<[^>]+>"), " ")
      .replace("&amp;", "&")
      .replace("&quot;", "\"")
      .replace("&#39;", "'")
      .replace("&lt;", "<")
      .replace("&gt;", ">")
      .replace("&nbsp;", " ")
      .replace(Regex("\\s+"), " ")
      .trim()
}
