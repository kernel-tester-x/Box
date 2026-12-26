package com.box.gallery.core

import android.util.Log
import com.google.ai.edge.gallery.common.AudioClip
import com.box.gallery.core.buildHfDownloadUrl as nativeBuildHfDownloadUrl
import com.box.gallery.core.calculatePeakAmplitude as nativeCalculatePeakAmplitude
import com.box.gallery.core.cleanMediapipeError as nativeCleanMediapipeError
import com.box.gallery.core.cleanModelOutput as nativeCleanModelOutput
import com.box.gallery.core.computeValueSeries as nativeComputeValueSeries
import com.box.gallery.core.convertWavToMonoPcm as nativeConvertWavToMonoPcm
import com.box.gallery.core.engineVersion as nativeEngineVersion
import com.box.gallery.core.estimateAudioTokens as nativeEstimateAudioTokens
import com.box.gallery.core.estimateMessageTokens as nativeEstimateMessageTokens
import com.box.gallery.core.estimateTextTokens as nativeEstimateTextTokens
import com.box.gallery.core.expandPromptTemplate as nativeExpandPromptTemplate
import com.box.gallery.core.findEarliestStopSequence as nativeFindEarliestStopSequence
import com.box.gallery.core.formatAuditEntry as nativeFormatAuditEntry
import com.box.gallery.core.formatBytesHuman as nativeFormatBytesHuman
import com.box.gallery.core.formatDurationHuman as nativeFormatDurationHuman
import com.box.gallery.core.formatHms as nativeFormatHms
import com.box.gallery.core.initLogging as nativeInitLogging
import com.box.gallery.core.isOldMaliGpu as nativeIsOldMaliGpu
import com.box.gallery.core.isPathSandboxed as nativeIsPathSandboxed
import com.box.gallery.core.isSafeDownloadUrl as nativeIsSafeDownloadUrl
import com.box.gallery.core.isTensorG3OrHigher as nativeIsTensorG3OrHigher
import com.box.gallery.core.normalizeModelName as nativeNormalizeModelName
import com.box.gallery.core.openSourceStack as nativeOpenSourceStack
import com.box.gallery.core.parseSseLine as nativeParseSseLine
import com.box.gallery.core.parseToolCall as nativeParseToolCall
import com.box.gallery.core.planContextTruncation as nativePlanContextTruncation
import com.box.gallery.core.processLlmResponse as nativeProcessLlmResponse
import com.box.gallery.core.readFileTailUtf8 as nativeReadFileTailUtf8
import com.box.gallery.core.redactForLog as nativeRedactForLog
import com.box.gallery.core.remapAcceleratorsForDevice as nativeRemapAcceleratorsForDevice
import com.box.gallery.core.remapDescriptionForDevice as nativeRemapDescriptionForDevice
import com.box.gallery.core.safeVisibleEnd as nativeSafeVisibleEnd
import com.box.gallery.core.sanitizeFilename as nativeSanitizeFilename
import com.box.gallery.core.sanitizePrompt as nativeSanitizePrompt
import com.box.gallery.core.secureWipeFile as nativeSecureWipeFile
import com.box.gallery.core.sha256FileHex as nativeSha256FileHex
import com.box.gallery.core.sha256Hex as nativeSha256Hex
import com.box.gallery.core.tokensToMaxChars as nativeTokensToMaxChars
import com.box.gallery.core.tokensToMaxWords as nativeTokensToMaxWords
import com.box.gallery.core.validateSandboxPath as nativeValidateSandboxPath
import org.json.JSONObject
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow

data class BoxSseDelta(
  val done: Boolean,
  val content: String,
  val reasoning: String,
)

data class BoxToolCall(
  val name: String,
  val argsJson: String,
)

data class BoxStackItem(
  val category: String,
  val name: String,
  val role: String,
  val license: String,
  val url: String,
)

data class BoxCompactionPlan(
  val needed: Boolean,
  val startIndex: Int,
  val keptCount: Int,
  val targetBudget: Int,
  val estimatedTokens: Int,
)

data class BoxValueSeriesStats(
  val count: Int,
  val min: Double,
  val max: Double,
  val avg: Double,
  val median: Double,
  val pct25: Double,
  val pct75: Double,
  val pct95: Double,
)

/**
 * Safe facade over the UniFFI-generated Rust library (`libbox_engine.so`).
 *
 * Delegates security hardening, LLM inference cleanup, RIFF/WAVE audio normalization,
 * token estimation & context compaction (from `kernel-tester-x/gallery`), bounded log reads
 * & SHA-256 verification (from `kernel-tester-x/Mobile-Harness`), model/SoC helpers,
 * human formatting, and benchmark statistics to Rust, while retaining pure-Kotlin fallbacks
 * so unit tests or failed native loads never crash Box.
 */
object BoxEngineBridge {
  private const val TAG = "BoxEngineBridge"

  private val STOP_SEQUENCES = arrayOf("<|im_end|>", "<|eot_id|>", "<|endoftext|>", "<|im_start|>")
  private val HIDDEN_TAGS = arrayOf("<tool>", "<think>")
  private val CTRL_REGEX = Regex("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]")
  private val NORMALIZE_NAME_REGEX = Regex("[^a-zA-Z0-9]")

  val isNativeLoaded: Boolean by lazy {
    try {
      System.loadLibrary("box_engine")
      nativeInitLogging()
      Log.i(TAG, "Loaded native libbox_engine.so v${nativeEngineVersion()}")
      true
    } catch (t: Throwable) {
      Log.w(TAG, "Native libbox_engine.so unavailable, using Kotlin fallback", t)
      false
    }
  }

  fun engineVersion(): String {
    if (isNativeLoaded) {
      runCatching { return nativeEngineVersion() }
    }
    return "0.1.0-kotlin-fallback"
  }

  fun sanitizePrompt(input: String, maxLength: Int = 4096): String {
    if (isNativeLoaded) {
      runCatching { return nativeSanitizePrompt(input, maxLength.coerceAtLeast(0).toUInt()) }
        .onFailure { Log.w(TAG, "Rust sanitizePrompt failed, using fallback", it) }
    }
    return input
      .take(maxLength)
      .replace("\u0000", "")
      .replace(CTRL_REGEX, "")
      .trim()
  }

  fun redactForLog(content: String): String {
    if (isNativeLoaded) {
      runCatching { return nativeRedactForLog(content) }
        .onFailure { Log.w(TAG, "Rust redactForLog failed, using fallback", it) }
    }
    if (content.length <= 6) return "[REDACTED]"
    return "${content.take(3)}***${content.takeLast(3)}"
  }

  fun isPathSandboxed(candidate: String, sandboxDir: String): Boolean {
    if (isNativeLoaded) {
      runCatching { return nativeIsPathSandboxed(candidate, sandboxDir) }
        .onFailure { Log.w(TAG, "Rust isPathSandboxed failed, using fallback", it) }
    }
    return runCatching {
      val base = File(sandboxDir.trim()).canonicalFile.toPath()
      val cand = File(candidate.trim()).canonicalFile.toPath()
      cand.startsWith(base)
    }.getOrDefault(false)
  }

  fun validateSandboxPath(root: String, relative: String): String {
    if (isNativeLoaded) {
      try {
        return nativeValidateSandboxPath(root, relative)
      } catch (e: EngineException.InvalidPath) {
        throw IllegalArgumentException(e.reason, e)
      } catch (t: Throwable) {
        Log.w(TAG, "Rust validateSandboxPath failed, using fallback", t)
      }
    }
    val trimmed = relative.trim()
    require(!trimmed.startsWith("/")) { "Absolute paths are not allowed" }
    val parts = trimmed.split('/').filter { it.isNotEmpty() && it != "." }
    require(parts.none { it == ".." }) { "Path escapes sandbox root" }
    return buildString {
      append(root.trimEnd('/'))
      for (p in parts) {
        append('/')
        append(p)
      }
    }
  }

  fun secureWipeFile(file: File): Boolean {
    if (isNativeLoaded) {
      runCatching {
        nativeSecureWipeFile(file.absolutePath)
        return true
      }.onFailure { Log.w(TAG, "Rust secureWipeFile failed, using fallback", it) }
    }
    return try {
      if (!file.exists()) return true
      val random = SecureRandom()
      val buf = ByteArray(8192)
      val zeros = ByteArray(8192)
      val len = file.length()
      for (pass in 0..2) {
        file.outputStream().use { out ->
          var written = 0L
          while (written < len) {
            val data = if (pass == 1) zeros else { random.nextBytes(buf); buf }
            val n = minOf(data.size.toLong(), len - written).toInt()
            out.write(data, 0, n)
            written += n
          }
          out.flush()
        }
      }
      file.delete()
    } catch (_: Exception) {
      file.delete()
    }
  }

  fun formatAuditEntry(timestampIso: String, event: String): String {
    if (isNativeLoaded) {
      runCatching { return nativeFormatAuditEntry(timestampIso, event) }
    }
    val cleanTs = timestampIso.filter { !it.isISOControl() }.trim()
    val cleanEv = event.filter { !it.isISOControl() }.trim()
    return "$cleanTs | $cleanEv\n"
  }

  fun isSafeDownloadUrl(url: String): Boolean {
    if (isNativeLoaded) {
      runCatching { return nativeIsSafeDownloadUrl(url) }
    }
    val trimmed = url.trim()
    if (!trimmed.startsWith("https://") || trimmed.any { it.isISOControl() || it.isWhitespace() }) {
      return false
    }
    val authority = trimmed.removePrefix("https://").substringBefore('/').substringBefore('?').substringBefore('#')
    return authority.isNotEmpty() && !authority.contains('@') && !authority.contains("..")
  }

  fun sanitizeFilename(name: String): String {
    if (isNativeLoaded) {
      runCatching { return nativeSanitizeFilename(name) }
    }
    val base = name.substringAfterLast('/').substringAfterLast('\\').trim()
    if (base.isEmpty() || base == "." || base == "..") return "file"
    val clean = base.replace(Regex("[\\x00-\\x1F/:*?\"<>|\\\\]"), "_").replace("..", "_").trim('.', ' ')
    return clean.ifEmpty { "file" }
  }

  fun readFileTailUtf8(file: File, maxBytes: Int): String {
    if (!file.isFile || maxBytes <= 0) return ""
    if (isNativeLoaded) {
      runCatching { return nativeReadFileTailUtf8(file.absolutePath, maxBytes.toUInt()) }
        .onFailure { Log.w(TAG, "Rust readFileTailUtf8 failed, using fallback", it) }
    }
    return RandomAccessFile(file, "r").use { raf ->
      val toRead = minOf(raf.length(), maxBytes.toLong()).toInt()
      raf.seek(raf.length() - toRead)
      val buf = ByteArray(toRead)
      raf.readFully(buf)
      buf.toString(Charsets.UTF_8)
    }
  }

  fun sha256Hex(data: ByteArray): String {
    if (isNativeLoaded) {
      runCatching { return nativeSha256Hex(data) }
    }
    return MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }
  }

  fun sha256FileHex(file: File): String? {
    if (!file.isFile) return null
    if (isNativeLoaded) {
      runCatching { return nativeSha256FileHex(file.absolutePath) }
        .onFailure { Log.w(TAG, "Rust sha256FileHex failed, using fallback", it) }
    }
    return runCatching {
      val digest = MessageDigest.getInstance("SHA-256")
      val buf = ByteArray(65536)
      file.inputStream().use { input ->
        while (true) {
          val n = input.read(buf)
          if (n <= 0) break
          digest.update(buf, 0, n)
        }
      }
      digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull()
  }

  fun findEarliestStopSequence(text: String): Int {
    if (isNativeLoaded) {
      runCatching { return nativeFindEarliestStopSequence(text) }
        .onFailure { Log.w(TAG, "Rust findEarliestStopSequence failed, using fallback", it) }
    }
    var best = -1
    for (seq in STOP_SEQUENCES) {
      val idx = text.indexOf(seq)
      if (idx >= 0 && (best < 0 || idx < best)) best = idx
    }
    return best
  }

  fun cleanModelOutput(raw: String, isFinal: Boolean): String {
    if (isNativeLoaded) {
      runCatching { return nativeCleanModelOutput(raw, isFinal) }
        .onFailure { Log.w(TAG, "Rust cleanModelOutput failed, using fallback", it) }
    }
    var cleaned = raw
      .replace(Regex("<\\|im_start\\|>(system|user|assistant)\\n?", RegexOption.IGNORE_CASE), "")
      .replace("<|im_end|>", "")
      .replace("<|endoftext|>", "")
      .replace("<|eot_id|>", "")
      .replace(Regex("<think>.*?</think>", RegexOption.DOT_MATCHES_ALL), "")
      .replace(Regex("<think>.*", RegexOption.DOT_MATCHES_ALL), "")
      .replace(Regex("<start_of_turn>.*?\\n", RegexOption.IGNORE_CASE), "")
      .replace(Regex("<end_of_turn>", RegexOption.IGNORE_CASE), "")
      .replace(Regex("<turn\\|.*?\\|>", RegexOption.IGNORE_CASE), "")
      .replace(Regex("<\\|turn_end\\|>", RegexOption.IGNORE_CASE), "")
      .replace("System instruction:", "")
    if (isFinal) {
      cleaned = cleaned.replace(Regex("<.*$", RegexOption.IGNORE_CASE), "")
    }
    return cleaned.trim()
  }

  fun safeVisibleEnd(text: String): Int {
    if (isNativeLoaded) {
      runCatching { return nativeSafeVisibleEnd(text).toInt().coerceIn(0, text.length) }
    }
    var limit = text.length
    for (tag in HIDDEN_TAGS) {
      val idx = text.indexOf(tag)
      if (idx in 0 until limit) limit = idx
    }
    for (tag in HIDDEN_TAGS) {
      val maxK = minOf(tag.length - 1, limit)
      for (k in maxK downTo 1) {
        if (text.regionMatches(limit - k, tag, 0, k)) {
          val candidate = limit - k
          if (candidate < limit) limit = candidate
          break
        }
      }
    }
    return limit
  }

  fun parseSseLine(rawLine: String): BoxSseDelta {
    if (isNativeLoaded) {
      runCatching {
        val d = nativeParseSseLine(rawLine)
        return BoxSseDelta(done = d.done, content = d.content, reasoning = d.reasoning)
      }
    }
    val trimmed = rawLine.trim()
    if (!trimmed.startsWith("data:")) return BoxSseDelta(false, "", "")
    val payload = trimmed.removePrefix("data:").trim()
    if (payload.isEmpty()) return BoxSseDelta(false, "", "")
    if (payload == "[DONE]") return BoxSseDelta(true, "", "")
    val delta = runCatching {
      JSONObject(payload).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta")
    }.getOrNull() ?: return BoxSseDelta(false, "", "")
    val content = if (!delta.isNull("content")) delta.optString("content", "") else ""
    val reasoning = when {
      !delta.isNull("reasoning_content") -> delta.optString("reasoning_content", "")
      !delta.isNull("thinking") -> delta.optString("thinking", "")
      else -> ""
    }
    return BoxSseDelta(false, content, reasoning)
  }

  fun parseToolCall(text: String): BoxToolCall? {
    if (isNativeLoaded) {
      runCatching {
        val tc = nativeParseToolCall(text) ?: return null
        return BoxToolCall(name = tc.name, argsJson = tc.argsJson)
      }
    }
    val startIdx = text.indexOf("<tool>")
    if (startIdx < 0) return null
    val contentStart = startIdx + "<tool>".length
    val endIdx = text.indexOf("</tool>", startIndex = contentStart)
    if (endIdx < 0) return null
    val obj = runCatching { JSONObject(text.substring(contentStart, endIdx).trim()) }.getOrNull() ?: return null
    val name = obj.optString("name", "").trim()
    if (name.isEmpty()) return null
    val args = when {
      obj.has("arguments") && !obj.isNull("arguments") -> obj.get("arguments").toString()
      obj.has("args") && !obj.isNull("args") -> obj.get("args").toString()
      else -> "{}"
    }
    return BoxToolCall(name = name, argsJson = args)
  }

  fun cleanMediapipeError(message: String): String {
    if (isNativeLoaded) {
      runCatching { return nativeCleanMediapipeError(message) }
    }
    val index = message.indexOf("=== Source Location Trace")
    return if (index >= 0) message.substring(0, index) else message
  }

  fun processLlmResponse(response: String): String {
    if (isNativeLoaded) {
      runCatching { return nativeProcessLlmResponse(response) }
    }
    return response.replace("\\n", "\n")
  }

  fun convertWavToMonoPcm(wavBytes: ByteArray, targetSampleRate: Int, maxSeconds: Int): AudioClip? {
    if (isNativeLoaded) {
      runCatching {
        val data = nativeConvertWavToMonoPcm(
          wavBytes = wavBytes,
          targetSampleRate = targetSampleRate.coerceAtLeast(0).toUInt(),
          maxSeconds = maxSeconds.coerceAtLeast(0).toUInt(),
        )
        return AudioClip(audioData = data.pcm16Le, sampleRate = data.sampleRate.toInt())
      }.onFailure { Log.w(TAG, "Rust convertWavToMonoPcm failed, using Kotlin fallback", it) }
    }
    return null
  }

  fun calculatePeakAmplitude(buffer: ByteArray, bytesRead: Int): Int {
    val safeLen = bytesRead.coerceIn(0, buffer.size)
    if (isNativeLoaded) {
      runCatching {
        val slice = if (safeLen == buffer.size) buffer else buffer.copyOf(safeLen)
        return nativeCalculatePeakAmplitude(slice)
      }
    }
    val shortBuffer = ByteBuffer.wrap(buffer, 0, safeLen).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
    var maxAmplitude = 0
    while (shortBuffer.hasRemaining()) {
      val currentSample = abs(shortBuffer.get().toInt())
      if (currentSample > maxAmplitude) maxAmplitude = currentSample
    }
    return maxAmplitude
  }

  fun estimateTextTokens(text: String): Int {
    if (isNativeLoaded) {
      runCatching { return nativeEstimateTextTokens(text).toInt() }
    }
    return ceil(text.length / 3.5).toInt()
  }

  fun estimateMessageTokens(text: String): Int {
    if (isNativeLoaded) {
      runCatching { return nativeEstimateMessageTokens(text).toInt() }
    }
    return estimateTextTokens(text) + 8
  }

  fun estimateAudioTokens(durationSec: Float): Int {
    if (isNativeLoaded) {
      runCatching { return nativeEstimateAudioTokens(durationSec).toInt() }
    }
    if (!durationSec.isFinite() || durationSec <= 0f) return 0
    return ceil(durationSec * 6.25).toInt()
  }

  fun tokensToMaxWords(tokenCount: Int): Int {
    if (isNativeLoaded) {
      runCatching { return nativeTokensToMaxWords(tokenCount.coerceAtLeast(0).toUInt()).toInt() }
    }
    return floor(tokenCount.coerceAtLeast(0) * 0.75).toInt()
  }

  fun tokensToMaxChars(tokenCount: Int): Int {
    if (isNativeLoaded) {
      runCatching { return nativeTokensToMaxChars(tokenCount.coerceAtLeast(0).toUInt()).toInt() }
    }
    return floor(tokenCount.coerceAtLeast(0) * 3.5).toInt()
  }

  fun expandPromptTemplate(template: String, substitutions: Map<String, String>): String {
    if (isNativeLoaded) {
      runCatching {
        val list = substitutions.entries.map { PromptReplacement(key = it.key, value = it.value) }
        return nativeExpandPromptTemplate(template, list)
      }
    }
    var result = template
    for ((k, v) in substitutions) {
      if (k.isNotEmpty()) result = result.replace(k, v)
    }
    return result
  }

  fun planContextTruncation(
    messageTokens: List<Int>,
    messageIsUser: List<Boolean>,
    systemTokens: Int,
    toolCount: Int,
    maxTokens: Int,
    force: Boolean,
  ): BoxCompactionPlan {
    if (isNativeLoaded) {
      runCatching {
        val plan = nativePlanContextTruncation(
          messageTokens = messageTokens.map { it.coerceAtLeast(0).toUInt() },
          messageIsUser = messageIsUser,
          systemTokens = systemTokens.coerceAtLeast(0).toUInt(),
          toolCount = toolCount.coerceAtLeast(0).toUInt(),
          maxTokens = maxTokens.coerceAtLeast(0).toUInt(),
          force = force,
        )
        return BoxCompactionPlan(
          needed = plan.needed,
          startIndex = plan.startIndex.toInt(),
          keptCount = plan.keptCount.toInt(),
          targetBudget = plan.targetBudget.toInt(),
          estimatedTokens = plan.estimatedTokens.toInt(),
        )
      }
    }
    val count = minOf(messageTokens.size, messageIsUser.size)
    if (maxTokens <= 0 || count == 0) {
      return BoxCompactionPlan(false, 0, count, 0, 0)
    }
    val overhead = systemTokens.coerceAtLeast(0) + toolCount.coerceAtLeast(0) * 64
    val total = overhead + messageTokens.take(count).sum()
    if (!force && total <= (maxTokens * 0.9).toInt()) {
      return BoxCompactionPlan(false, 0, count, 0, total)
    }
    var candidateEnd = count
    while (candidateEnd > 0 && messageIsUser[candidateEnd - 1]) candidateEnd--
    val rawTarget = (maxTokens * 0.5).toInt()
    val targetBudget = if (overhead < rawTarget) rawTarget - overhead else ((maxTokens - overhead) * 0.5).toInt().coerceAtLeast(0)
    var acc = 0
    var start = candidateEnd
    while (start > 0 && acc + messageTokens[start - 1] <= targetBudget) {
      acc += messageTokens[start - 1]
      start--
    }
    if (start == 0 && candidateEnd > 0) start = 1
    while (start < candidateEnd && !messageIsUser[start]) start++
    return BoxCompactionPlan(true, start, (candidateEnd - start).coerceAtLeast(0), targetBudget, total)
  }

  fun normalizeModelName(name: String): String {
    if (isNativeLoaded) {
      runCatching { return nativeNormalizeModelName(name) }
    }
    return NORMALIZE_NAME_REGEX.replace(name, "_")
  }

  fun buildHfDownloadUrl(modelId: String, commitHash: String, modelFile: String): String? {
    if (isNativeLoaded) {
      runCatching { return nativeBuildHfDownloadUrl(modelId, commitHash, modelFile) }
    }
    val mid = modelId.trim().trim('/')
    val hash = commitHash.trim().trim('/')
    val file = modelFile.trim().trimStart('/')
    if (mid.isEmpty() || hash.isEmpty() || file.isEmpty()) return null
    if (mid.contains("..") || hash.contains("..") || file.contains("..") || hash.contains('/')) return null
    return "https://huggingface.co/$mid/resolve/$hash/$file?download=true"
  }

  fun remapDescriptionForDevice(description: String, isPixel10: Boolean): String {
    if (isNativeLoaded) {
      runCatching { return nativeRemapDescriptionForDevice(description, isPixel10) }
    }
    return if (isPixel10) description.replace(Regex("\\bNPU\\b"), "TPU") else description
  }

  fun remapAcceleratorsForDevice(acceleratorsCsv: String, isPixel10: Boolean): List<String> {
    if (isNativeLoaded) {
      runCatching { return nativeRemapAcceleratorsForDevice(acceleratorsCsv, isPixel10) }
    }
    val out = mutableListOf<String>()
    for (raw in acceleratorsCsv.split(',')) {
      var item = raw.trim().lowercase()
      if (isPixel10 && item == "npu") item = "tpu"
      if (isPixel10 && item == "gpu") continue
      if (item in setOf("cpu", "gpu", "npu", "tpu") && item !in out) out.add(item)
    }
    return out
  }

  fun isOldMaliGpu(hardware: String, board: String, socModel: String, model: String): Boolean {
    if (isNativeLoaded) {
      runCatching { return nativeIsOldMaliGpu(hardware, board, socModel, model) }
    }
    val lowerModel = model.lowercase()
    val lowerSoc = socModel.lowercase()
    val pixelGen = Regex("pixel\\s+(\\d+)").find(lowerModel)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    val tensorGen = Regex("tensor\\s+g?(\\d+)").find(lowerSoc)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    if (pixelGen >= 9 || tensorGen >= 4) return false
    val combined = "${hardware.lowercase()} ${board.lowercase()} $lowerSoc"
    return "exynos" in combined || "mali" in combined
  }

  fun isTensorG3OrHigher(socModel: String, model: String): Boolean {
    if (isNativeLoaded) {
      runCatching { return nativeIsTensorG3OrHigher(socModel, model) }
    }
    val pixelGen = Regex("pixel\\s+(\\d+)").find(model.lowercase())?.groupValues?.get(1)?.toIntOrNull() ?: 0
    val tensorGen = Regex("tensor\\s+g?(\\d+)").find(socModel.lowercase())?.groupValues?.get(1)?.toIntOrNull() ?: 0
    return pixelGen >= 8 || tensorGen >= 3
  }

  fun formatBytesHuman(bytes: Long, si: Boolean = true, extraDecimalForGbAndAbove: Boolean = false): String {
    if (isNativeLoaded && bytes >= 0L) {
      runCatching { return nativeFormatBytesHuman(bytes.toULong(), si, extraDecimalForGbAndAbove) }
    }
    val unit = if (si) 1000 else 1024
    if (bytes < unit) return "$bytes B"
    val exp = (ln(bytes.toDouble()) / ln(unit.toDouble())).toInt()
    val pre = (if (si) "kMGTPE" else "KMGTPE")[exp - 1] + if (si) "" else "i"
    val formatString = if (extraDecimalForGbAndAbove && pre.lowercase() != "k" && pre != "M") "%.2f %sB" else "%.1f %sB"
    return formatString.format(bytes / unit.toDouble().pow(exp.toDouble()), pre)
  }

  fun formatDurationHuman(ms: Float): String {
    if (isNativeLoaded) {
      runCatching { return nativeFormatDurationHuman(ms) }
    }
    if (ms < 1000f) return "$ms ms"
    val seconds = ms / 1000f
    if (seconds < 60f) return "%.1f s".format(seconds)
    val minutes = seconds / 60f
    if (minutes < 60f) return "%.1f min".format(minutes)
    return "%.1f h".format(minutes / 60f)
  }

  fun formatHms(ms: Long): String {
    if (isNativeLoaded) {
      runCatching { return nativeFormatHms(ms) }
    }
    if (ms < 0) return "-"
    val seconds = ms / 1000
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val remainingSeconds = seconds % 60
    val parts = mutableListOf<String>()
    if (hours > 0) parts.add("$hours h")
    if (minutes > 0) parts.add("$minutes min")
    if (remainingSeconds > 0 || parts.isEmpty()) parts.add("$remainingSeconds sec")
    return parts.joinToString(" ")
  }

  fun computeValueSeries(values: List<Double>): BoxValueSeriesStats {
    if (isNativeLoaded) {
      runCatching {
        val s = nativeComputeValueSeries(values)
        return BoxValueSeriesStats(
          count = s.count.toInt(),
          min = s.min,
          max = s.max,
          avg = s.avg,
          median = s.median,
          pct25 = s.pct25,
          pct75 = s.pct75,
          pct95 = s.pct95,
        )
      }
    }
    val finite = values.filter { it.isFinite() }
    if (finite.isEmpty()) return BoxValueSeriesStats(0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
    val sorted = finite.sorted()
    fun pct(p: Double): Double {
      if (sorted.size == 1) return sorted[0]
      val idx = p * (sorted.size - 1)
      val lo = floor(idx).toInt()
      val hi = ceil(idx).toInt()
      return if (lo == hi) sorted[lo] else sorted[lo] * (1.0 - (idx - lo)) + sorted[hi] * (idx - lo)
    }
    return BoxValueSeriesStats(
      count = sorted.size,
      min = sorted.first(),
      max = sorted.last(),
      avg = finite.average(),
      median = pct(0.5),
      pct25 = pct(0.25),
      pct75 = pct(0.75),
      pct95 = pct(0.95),
    )
  }

  fun openSourceStack(): List<BoxStackItem> {
    if (isNativeLoaded) {
      runCatching {
        return nativeOpenSourceStack().map {
          BoxStackItem(it.category, it.name, it.role, it.license, it.url)
        }
      }
    }
    return emptyList()
  }
}
