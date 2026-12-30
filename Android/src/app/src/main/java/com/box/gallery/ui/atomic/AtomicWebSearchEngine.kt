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
 * Defaults to free no-key DuckDuckGo Lite search, with optional Tavily or Brave API key in Settings.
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
          else -> searchDuckDuckGoLite(cleanQuery, maxResults)
        }
      }
    }

  fun buildAugmentedPrompt(userQuery: String, results: List<WebSearchResult>): String {
    if (results.isEmpty()) return userQuery
    val sb = StringBuilder()
    sb.appendLine("Use the following fresh web search results to answer the user accurately. Cite sources by title/domain when relevant.")
    sb.appendLine()
    results.forEachIndexed { idx, r ->
      sb.appendLine("[${idx + 1}] ${r.title}")
      if (r.url.isNotBlank()) sb.appendLine("URL: ${r.url}")
      if (r.snippet.isNotBlank()) sb.appendLine("Snippet: ${r.snippet}")
      sb.appendLine()
    }
    sb.appendLine("User question: $userQuery")
    return sb.toString()
  }

  private fun searchDuckDuckGoLite(query: String, maxResults: Int): List<WebSearchResult> {
    val encoded = URLEncoder.encode(query, "UTF-8")
    val conn = (URL("https://lite.duckduckgo.com/lite/?q=$encoded").openConnection() as HttpURLConnection).apply {
      requestMethod = "GET"
      connectTimeout = 8000
      readTimeout = 10000
      setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/128.0 Mobile Safari/537.36")
      setRequestProperty("Accept", "text/html")
    }
    val html = try {
      if (conn.responseCode in 200..299) {
        conn.inputStream.bufferedReader().use { it.readText() }
      } else {
        throw RuntimeException("DuckDuckGo HTTP ${conn.responseCode}")
      }
    } finally {
      conn.disconnect()
    }

    val linkRegex = Regex("""<a[^>]+class="result-link"[^>]+href="([^"]+)"[^>]*>(.*?)</a>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    val snippetRegex = Regex("""<td[^>]+class="result-snippet"[^>]*>(.*?)</td>""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    val links = linkRegex.findAll(html).toList()
    val snippets = snippetRegex.findAll(html).toList()

    val results = mutableListOf<WebSearchResult>()
    for (i in links.indices) {
      if (results.size >= maxResults) break
      val href = stripHtml(links[i].groupValues[1])
      val title = stripHtml(links[i].groupValues[2])
      val snippet = snippets.getOrNull(i)?.groupValues?.getOrNull(1)?.let { stripHtml(it) } ?: ""
      if (title.isNotBlank()) {
        results.add(WebSearchResult(title = title, url = href, snippet = snippet))
      }
    }
    Log.d(TAG, "DuckDuckGo Lite returned ${results.size} results for '$query'")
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
        snippet = o.optString("content").take(380),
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
        snippet = o.optString("description").take(380),
      )
    }
  }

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
