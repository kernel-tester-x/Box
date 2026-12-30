package com.box.gallery.ui.atomic

import android.app.ActivityManager
import android.content.Context
import android.util.Log
import com.google.ai.edge.gallery.data.Accelerator
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.RuntimeType
import com.google.ai.edge.gallery.data.createLlmChatConfigs
import com.google.ai.edge.gallery.security.OfflineMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

private const val TAG = "AtomicCatalogRepo"
private const val ATOMIC_MOBILE_CATALOG_URL =
  "https://raw.githubusercontent.com/AtomicBot-ai/atomic-chat-mobile-data/main/models.json"
private const val CACHE_FILE_NAME = "atomic_mobile_catalog_cache.json"

data class AtomicBadge(
  val label: String,
  val tone: String,
)

data class AtomicQuantOption(
  val quant: String,
  val fileName: String,
  val downloadUrl: String,
  val sizeBytes: Long,
)

data class AtomicCatalogModel(
  val id: String,
  val repoId: String,
  val name: String,
  val description: String,
  val sizeBytes: Long,
  val iconKey: String,
  val engine: String,
  val format: String,
  val quant: String,
  val downloadUrl: String,
  val downloadFileName: String,
  val mmprojUrl: String? = null,
  val mmprojSizeBytes: Long = 0L,
  val supportsThinking: Boolean = false,
  val supportsVision: Boolean = false,
  val badges: List<AtomicBadge> = emptyList(),
  val isHuggingFace: Boolean = false,
  val availableQuants: List<AtomicQuantOption> = emptyList(),
)

enum class RamFitLevel(val label: String) {
  LIKELY("Likely to run"),
  TIGHT("Tight fit"),
  HEAVY("Heavy for RAM"),
}

object AtomicCatalogRepository {

  fun getDeviceTotalRamBytes(context: Context): Long {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 6L * 1024 * 1024 * 1024
    val info = ActivityManager.MemoryInfo()
    am.getMemoryInfo(info)
    return info.totalMem
  }

  fun evaluateRamFit(modelSizeBytes: Long, totalRamBytes: Long): RamFitLevel {
    if (modelSizeBytes <= 0L || totalRamBytes <= 0L) return RamFitLevel.LIKELY
    // Local GGUF runtime needs ~1.35x weights for KV cache + scratch buffers on Android.
    val estimatedNeed = (modelSizeBytes * 1.35).toLong()
    val usableBudget = (totalRamBytes * 0.58).toLong()
    return when {
      estimatedNeed <= usableBudget -> RamFitLevel.LIKELY
      estimatedNeed <= (totalRamBytes * 0.78).toLong() -> RamFitLevel.TIGHT
      else -> RamFitLevel.HEAVY
    }
  }

  fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "—"
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    if (gb >= 1.0) return String.format(Locale.US, "%.2f GB", gb)
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.0f MB", mb)
  }

  fun extractQuantFromFileName(fileName: String): String {
    val regex = Regex("(?:^|[-_.])((?:IQ|Q|TQ|AD-Q)[0-9](?:_[A-Z0-9]+)*|F16|BF16)(?:[-_.]|\\.gguf|$)", RegexOption.IGNORE_CASE)
    return regex.find(fileName)?.groupValues?.getOrNull(1)?.uppercase(Locale.US) ?: "Q4_K_M"
  }

  fun extractFormatFromFileName(fileName: String): String {
    val lower = fileName.lowercase(Locale.US)
    return when {
      lower.endsWith(".gguf") -> "GGUF"
      lower.endsWith(".litertlm") -> "LiteRT"
      lower.endsWith(".task") -> "Task"
      else -> "GGUF"
    }
  }

  suspend fun fetchPopularModels(context: Context): List<AtomicCatalogModel> = withContext(Dispatchers.IO) {
    val cacheFile = File(context.cacheDir, CACHE_FILE_NAME)
    var jsonStr: String? = null

    if (!OfflineMode.isEnabled.value) {
      try {
        jsonStr = httpGet(ATOMIC_MOBILE_CATALOG_URL)
        if (!jsonStr.isNullOrBlank()) {
          cacheFile.writeText(jsonStr)
        }
      } catch (e: Exception) {
        Log.w(TAG, "Failed to fetch live Atomic mobile catalog, using cache/fallback", e)
      }
    }

    if (jsonStr.isNullOrBlank() && cacheFile.exists()) {
      jsonStr = runCatching { cacheFile.readText() }.getOrNull()
    }

    val parsed = if (!jsonStr.isNullOrBlank()) parseAtomicMobileJson(jsonStr) else emptyList()
    parsed.ifEmpty { bundledFallbackModels() }
  }

  suspend fun searchHuggingFaceGguf(query: String = ""): List<AtomicCatalogModel> = withContext(Dispatchers.IO) {
    if (OfflineMode.isEnabled.value) return@withContext emptyList()
    try {
      val q = query.trim()
      val url = if (q.isEmpty()) {
        "https://huggingface.co/api/models?filter=gguf&sort=downloads&direction=-1&limit=18"
      } else {
        val encoded = URLEncoder.encode(q, "UTF-8")
        "https://huggingface.co/api/models?filter=gguf&search=$encoded&sort=downloads&direction=-1&limit=18"
      }
      val raw = httpGet(url) ?: return@withContext emptyList()
      val arr = JSONArray(raw)
      val results = mutableListOf<AtomicCatalogModel>()
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val repoId = obj.optString("id").ifBlank { obj.optString("modelId") }
        if (repoId.isBlank()) continue
        val lowerRepo = repoId.lowercase(Locale.US)
        val tagsArr = obj.optJSONArray("tags")
        val tags = mutableListOf<String>()
        if (tagsArr != null) {
          for (t in 0 until tagsArr.length()) tags.add(tagsArr.optString(t))
        }
        val downloads = obj.optLong("downloads", 0L)
        val shortName = repoId.substringAfter('/')
          .replace("-GGUF", "", ignoreCase = true)
          .replace("_GGUF", "", ignoreCase = true)
        val supportsThinking = lowerRepo.contains("qwen3") || lowerRepo.contains("r1") ||
          lowerRepo.contains("think") || lowerRepo.contains("gemma-4") || lowerRepo.contains("gemma4")
        val supportsVision = lowerRepo.contains("-vl") || lowerRepo.contains("vision") ||
          lowerRepo.contains("gemma-4") || tags.any { it.contains("vision", ignoreCase = true) }
        val badges = buildList {
          if (supportsVision) add(AtomicBadge("vision", "blue"))
          if (supportsThinking) add(AtomicBadge("thinking", "purple"))
          if (downloads > 50_000) add(AtomicBadge("popular", "orange"))
        }
        val iconKey = inferIconKey(repoId)
        val guessFile = "$shortName-Q4_K_M.gguf"
        results.add(
          AtomicCatalogModel(
            id = repoId,
            repoId = repoId,
            name = shortName,
            description = "${repoId.substringBefore('/')} • ${formatDownloads(downloads)} downloads on Hugging Face",
            sizeBytes = 0L,
            iconKey = iconKey,
            engine = "llama",
            format = "GGUF",
            quant = "Q4_K_M",
            downloadUrl = "https://huggingface.co/$repoId/resolve/main/$guessFile",
            downloadFileName = guessFile,
            supportsThinking = supportsThinking,
            supportsVision = supportsVision,
            badges = badges,
            isHuggingFace = true,
          )
        )
      }
      results
    } catch (e: Exception) {
      Log.w(TAG, "HF search failed", e)
      emptyList()
    }
  }

  suspend fun fetchRepoGgufQuants(repoId: String): List<AtomicQuantOption> = withContext(Dispatchers.IO) {
    if (OfflineMode.isEnabled.value || repoId.isBlank()) return@withContext emptyList()
    try {
      val raw = httpGet("https://huggingface.co/api/models/$repoId/tree/main") ?: return@withContext emptyList()
      val arr = JSONArray(raw)
      val quants = mutableListOf<AtomicQuantOption>()
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val path = obj.optString("path")
        if (!path.endsWith(".gguf", ignoreCase = true)) continue
        if (path.contains("mmproj", ignoreCase = true)) continue
        val size = obj.optLong("size", 0L).let { s ->
          if (s > 0L) s else obj.optJSONObject("lfs")?.optLong("size", 0L) ?: 0L
        }
        val fileName = path.substringAfterLast('/')
        quants.add(
          AtomicQuantOption(
            quant = extractQuantFromFileName(fileName),
            fileName = fileName,
            downloadUrl = "https://huggingface.co/$repoId/resolve/main/$path",
            sizeBytes = size,
          )
        )
      }
      quants.sortedBy { it.sizeBytes }
    } catch (e: Exception) {
      Log.w(TAG, "Failed to fetch GGUF quants for $repoId", e)
      emptyList()
    }
  }

  fun toBoxModel(catalogModel: AtomicCatalogModel, selectedQuant: AtomicQuantOption? = null): Model {
    val fileName = selectedQuant?.fileName ?: catalogModel.downloadFileName
    val url = selectedQuant?.downloadUrl ?: catalogModel.downloadUrl
    val size = selectedQuant?.sizeBytes?.takeIf { it > 0L } ?: catalogModel.sizeBytes
    val safeName = fileName.replace("/", "_")
    return Model(
      name = safeName,
      displayName = catalogModel.name,
      info = catalogModel.description,
      url = url,
      sizeInBytes = size,
      downloadFileName = fileName,
      version = "atomic",
      isLlm = true,
      runtimeType = RuntimeType.UNKNOWN,
      llmSupportImage = catalogModel.supportsVision,
      llmSupportThinking = catalogModel.supportsThinking,
      configs = createLlmChatConfigs(
        defaultMaxToken = 4096,
        defaultTopK = 40,
        defaultTopP = 0.9f,
        defaultTemperature = 0.7f,
        accelerators = listOf(Accelerator.CPU),
      ),
    ).apply { preProcess() }
  }

  private fun parseAtomicMobileJson(jsonStr: String): List<AtomicCatalogModel> {
    return try {
      val arr = JSONArray(jsonStr)
      val out = mutableListOf<AtomicCatalogModel>()
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val engine = obj.optString("engine", "llama")
        // Filter out coreml-diffusion / iOS-only models on Android
        val platformsArr = obj.optJSONArray("platforms")
        var supportsAndroid = platformsArr == null
        if (platformsArr != null) {
          for (p in 0 until platformsArr.length()) {
            if (platformsArr.optString(p).equals("android", ignoreCase = true)) {
              supportsAndroid = true
              break
            }
          }
        }
        if (!supportsAndroid || engine.contains("coreml", ignoreCase = true)) continue

        val id = obj.optString("id")
        if (id.isBlank()) continue
        val parts = id.split("/")
        val repoId = if (parts.size >= 2) "${parts[0]}/${parts[1]}" else id
        val fileName = parts.lastOrNull()?.takeIf { it.endsWith(".gguf", ignoreCase = true) }
          ?: "${obj.optString("name").replace(" ", "-")}.gguf"
        val downloadUrl = if (parts.size >= 3) {
          "https://huggingface.co/${parts[0]}/${parts[1]}/resolve/main/${parts.drop(2).joinToString("/")}"
        } else {
          "https://huggingface.co/$repoId/resolve/main/$fileName"
        }

        val badgesList = mutableListOf<AtomicBadge>()
        val badgesArr = obj.optJSONArray("badges")
        if (badgesArr != null) {
          for (b in 0 until badgesArr.length()) {
            val bObj = badgesArr.optJSONObject(b) ?: continue
            badgesList.add(AtomicBadge(bObj.optString("label"), bObj.optString("tone", "blue")))
          }
        }

        val mmprojRemote = obj.optString("mmprojRemoteId").takeIf { it.isNotBlank() && it != "null" }
        val mmprojUrl = mmprojRemote?.split("/")?.takeIf { it.size >= 3 }?.let {
          "https://huggingface.co/${it[0]}/${it[1]}/resolve/main/${it.drop(2).joinToString("/")}"
        }
        val supportsVision = mmprojUrl != null || badgesList.any { it.label.equals("vision", ignoreCase = true) }
        val supportsThinking = obj.optBoolean("supportsThinking", false) ||
          badgesList.any { it.label.equals("thinking", ignoreCase = true) }

        out.add(
          AtomicCatalogModel(
            id = id,
            repoId = repoId,
            name = obj.optString("name", fileName),
            description = obj.optString("description", ""),
            sizeBytes = obj.optLong("size", 0L),
            iconKey = obj.optString("iconUrl", inferIconKey(repoId)),
            engine = engine,
            format = extractFormatFromFileName(fileName),
            quant = extractQuantFromFileName(fileName),
            downloadUrl = downloadUrl,
            downloadFileName = fileName,
            mmprojUrl = mmprojUrl,
            mmprojSizeBytes = obj.optLong("mmprojSize", 0L),
            supportsThinking = supportsThinking,
            supportsVision = supportsVision,
            badges = badgesList,
            isHuggingFace = false,
          )
        )
      }
      out
    } catch (e: Exception) {
      Log.e(TAG, "Error parsing atomic-chat-mobile-data models.json", e)
      emptyList()
    }
  }

  private fun inferIconKey(repoId: String): String {
    val lower = repoId.lowercase(Locale.US)
    return when {
      lower.contains("qwen") -> "qwen"
      lower.contains("gemma") || lower.contains("google") -> "google"
      lower.contains("lfm") || lower.contains("liquid") -> "liquid"
      lower.contains("llama") || lower.contains("meta") -> "meta"
      lower.contains("deepseek") -> "deepseek"
      lower.contains("smollm") || lower.contains("hugging") -> "huggingface"
      lower.contains("phi") || lower.contains("microsoft") -> "microsoft"
      lower.contains("mistral") -> "mistral"
      else -> "atomic"
    }
  }

  private fun formatDownloads(count: Long): String = when {
    count >= 1_000_000 -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
    count >= 1_000 -> String.format(Locale.US, "%.1fK", count / 1_000.0)
    else -> count.toString()
  }

  private fun httpGet(urlStr: String): String? {
    val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
      requestMethod = "GET"
      connectTimeout = 8000
      readTimeout = 10000
      setRequestProperty("Accept", "application/json")
      setRequestProperty("User-Agent", "Box-Android/1.8")
    }
    return try {
      if (conn.responseCode in 200..299) {
        conn.inputStream.bufferedReader().use { it.readText() }
      } else null
    } finally {
      conn.disconnect()
    }
  }

  private fun bundledFallbackModels(): List<AtomicCatalogModel> = listOf(
    AtomicCatalogModel(
      id = "unsloth/Qwen3.5-0.8B-GGUF/Qwen3.5-0.8B-Q4_K_M.gguf",
      repoId = "unsloth/Qwen3.5-0.8B-GGUF",
      name = "Qwen 3.5 (0.8B)",
      description = "Small model with vision for simple conversation and fast answers.",
      sizeBytes = 737_000_000L,
      iconKey = "qwen",
      engine = "llama",
      format = "GGUF",
      quant = "Q4_K_M",
      downloadUrl = "https://huggingface.co/unsloth/Qwen3.5-0.8B-GGUF/resolve/main/Qwen3.5-0.8B-Q4_K_M.gguf",
      downloadFileName = "Qwen3.5-0.8B-Q4_K_M.gguf",
      supportsThinking = true,
      supportsVision = true,
      badges = listOf(AtomicBadge("vision", "blue"), AtomicBadge("thinking", "purple")),
    ),
    AtomicCatalogModel(
      id = "LiquidAI/LFM2.5-2.6B-GGUF/LFM2.5-2.6B-Q4_K_M.gguf",
      repoId = "LiquidAI/LFM2.5-2.6B-GGUF",
      name = "LFM2.5-2.6B",
      description = "On-device agentic model: plans, calls tools, handles multi-step tasks on your phone.",
      sizeBytes = 1_674_454_848L,
      iconKey = "liquid",
      engine = "llama",
      format = "GGUF",
      quant = "Q4_K_M",
      downloadUrl = "https://huggingface.co/LiquidAI/LFM2.5-2.6B-GGUF/resolve/main/LFM2.5-2.6B-Q4_K_M.gguf",
      downloadFileName = "LFM2.5-2.6B-Q4_K_M.gguf",
      supportsThinking = true,
      supportsVision = false,
      badges = listOf(AtomicBadge("thinking", "purple"), AtomicBadge("agentic", "orange")),
    ),
    AtomicCatalogModel(
      id = "unsloth/gemma-3-1b-it-GGUF/gemma-3-1b-it-Q4_K_M.gguf",
      repoId = "unsloth/gemma-3-1b-it-GGUF",
      name = "Gemma 3 (1B)",
      description = "A fast model with improved memory consumption. Optimized for basic dialogue tasks.",
      sizeBytes = 806_000_000L,
      iconKey = "google",
      engine = "llama",
      format = "GGUF",
      quant = "Q4_K_M",
      downloadUrl = "https://huggingface.co/unsloth/gemma-3-1b-it-GGUF/resolve/main/gemma-3-1b-it-Q4_K_M.gguf",
      downloadFileName = "gemma-3-1b-it-Q4_K_M.gguf",
      supportsThinking = false,
      supportsVision = false,
      badges = listOf(AtomicBadge("fast", "green"), AtomicBadge("everyday", "orange")),
    ),
  )
}
