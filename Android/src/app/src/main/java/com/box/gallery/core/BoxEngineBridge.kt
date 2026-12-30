package com.box.gallery.core

import android.util.Log
import com.box.gallery.core.audioSynthesizeWav as nativeAudioSynthesizeWav
import com.box.gallery.core.cleanModelOutput as nativeCleanModelOutput
import com.box.gallery.core.engineVersion as nativeEngineVersion
import com.box.gallery.core.findEarliestStopSequence as nativeFindEarliestStopSequence
import com.box.gallery.core.formatAuditEntry as nativeFormatAuditEntry
import com.box.gallery.core.imageEraseRgba as nativeImageEraseRgba
import com.box.gallery.core.imageFlattenDocRgba as nativeImageFlattenDocRgba
import com.box.gallery.core.imageRemoveBgRgba as nativeImageRemoveBgRgba
import com.box.gallery.core.imageRestoreRgba as nativeImageRestoreRgba
import com.box.gallery.core.imageSketchRgba as nativeImageSketchRgba
import com.box.gallery.core.imageUpscaleRgba as nativeImageUpscaleRgba
import com.box.gallery.core.initLogging as nativeInitLogging
import com.box.gallery.core.isPathSandboxed as nativeIsPathSandboxed
import com.box.gallery.core.openSourceStack as nativeOpenSourceStack
import com.box.gallery.core.parseSseLine as nativeParseSseLine
import com.box.gallery.core.parseToolCall as nativeParseToolCall
import com.box.gallery.core.ragBuildQaPrompt as nativeRagBuildQaPrompt
import com.box.gallery.core.ragChunkDocument as nativeRagChunkDocument
import com.box.gallery.core.ragRetrieveChunks as nativeRagRetrieveChunks
import com.box.gallery.core.redactForLog as nativeRedactForLog
import com.box.gallery.core.safeVisibleEnd as nativeSafeVisibleEnd
import com.box.gallery.core.sanitizePrompt as nativeSanitizePrompt
import com.box.gallery.core.secureWipeFile as nativeSecureWipeFile
import com.box.gallery.core.ttsNormalizeChunks as nativeTtsNormalizeChunks
import com.box.gallery.core.validateSandboxPath as nativeValidateSandboxPath
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom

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

/**
 * Safe facade over the UniFFI-generated Rust library (`libbox_engine.so`).
 *
 * Delegates security hardening, LLM inference cleanup, pure-Rust image processing
 * (background removal, harmonic inpainting erase, document flatten, bilateral restore,
 * color-dodge sketch, Lanczos-3 upscale), BM25 document RAG, and procedural PCM WAV
 * sound synthesis to Rust, with Kotlin fallbacks so tests never crash Box.
 */
object BoxEngineBridge {
  private const val TAG = "BoxEngineBridge"

  private val STOP_SEQUENCES = arrayOf("<|im_end|>", "<|eot_id|>", "<|endoftext|>", "<|im_start|>")
  private val HIDDEN_TAGS = arrayOf("<tool>", "<think>")
  private val CTRL_REGEX = Regex("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]")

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
      cleaned = cleaned.replace(Regex("<(?:\\||think|/think|thought|/thought|turn\\||end_of_turn|start_of_turn)[^>]*$", RegexOption.IGNORE_CASE), "")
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

  // ── Native Rust Image Studio Bridges ────────────────────────────────────────

  fun imageSketchRgba(rgba: ByteArray, width: Int, height: Int, intensity: Float): ByteArray {
    if (isNativeLoaded) {
      runCatching {
        return nativeImageSketchRgba(rgba, width.toUInt(), height.toUInt(), intensity)
      }.onFailure { Log.w(TAG, "Rust imageSketchRgba failed", it) }
    }
    return rgba
  }

  fun imageRestoreRgba(rgba: ByteArray, width: Int, height: Int, strength: Float): ByteArray {
    if (isNativeLoaded) {
      runCatching {
        return nativeImageRestoreRgba(rgba, width.toUInt(), height.toUInt(), strength)
      }.onFailure { Log.w(TAG, "Rust imageRestoreRgba failed", it) }
    }
    return rgba
  }

  fun imageUpscaleRgba(rgba: ByteArray, width: Int, height: Int, scale: Int): ByteArray {
    if (isNativeLoaded) {
      runCatching {
        return nativeImageUpscaleRgba(rgba, width.toUInt(), height.toUInt(), scale.coerceIn(2, 3).toUInt())
      }.onFailure { Log.w(TAG, "Rust imageUpscaleRgba failed", it) }
    }
    return rgba
  }

  fun imageFlattenDocRgba(rgba: ByteArray, width: Int, height: Int, contrast: Float): ByteArray {
    if (isNativeLoaded) {
      runCatching {
        return nativeImageFlattenDocRgba(rgba, width.toUInt(), height.toUInt(), contrast)
      }.onFailure { Log.w(TAG, "Rust imageFlattenDocRgba failed", it) }
    }
    return rgba
  }

  fun imageRemoveBgRgba(rgba: ByteArray, width: Int, height: Int, tolerance: Float): ByteArray {
    if (isNativeLoaded) {
      runCatching {
        return nativeImageRemoveBgRgba(rgba, width.toUInt(), height.toUInt(), tolerance)
      }.onFailure { Log.w(TAG, "Rust imageRemoveBgRgba failed", it) }
    }
    return rgba
  }

  fun imageEraseRgba(
    rgba: ByteArray,
    mask: ByteArray,
    width: Int,
    height: Int,
    iterations: Int = 36,
  ): ByteArray {
    if (isNativeLoaded) {
      runCatching {
        return nativeImageEraseRgba(
          rgba,
          mask,
          width.toUInt(),
          height.toUInt(),
          iterations.coerceIn(8, 120).toUInt(),
        )
      }.onFailure { Log.w(TAG, "Rust imageEraseRgba failed", it) }
    }
    return rgba
  }

  // ── Native Rust Document Q&A (BM25 RAG) Bridges ─────────────────────────────

  fun ragChunkDocument(text: String, chunkSize: Int = 600, overlap: Int = 90): List<String> {
    if (isNativeLoaded) {
      runCatching {
        return nativeRagChunkDocument(text, chunkSize.toUInt(), overlap.toUInt())
      }.onFailure { Log.w(TAG, "Rust ragChunkDocument failed", it) }
    }
    if (text.isBlank()) return emptyList()
    return text.chunked(chunkSize.coerceAtLeast(120))
  }

  fun ragRetrieveChunks(chunks: List<String>, query: String, topK: Int = 4): List<String> {
    if (isNativeLoaded) {
      runCatching {
        return nativeRagRetrieveChunks(chunks, query, topK.coerceAtLeast(1).toUInt())
      }.onFailure { Log.w(TAG, "Rust ragRetrieveChunks failed", it) }
    }
    val terms = query.lowercase().split(Regex("\\W+")).filter { it.length >= 2 }
    if (terms.isEmpty()) return chunks.take(topK)
    return chunks
      .sortedByDescending { chunk ->
        val lower = chunk.lowercase()
        terms.sumOf { t -> if (lower.contains(t)) 1 else 0 }
      }
      .take(topK)
  }

  fun ragBuildQaPrompt(docTitle: String, excerpts: List<String>, question: String): String {
    if (isNativeLoaded) {
      runCatching {
        return nativeRagBuildQaPrompt(docTitle, excerpts, question)
      }.onFailure { Log.w(TAG, "Rust ragBuildQaPrompt failed", it) }
    }
    return buildString {
      append("Document: ").append(docTitle).append("\n\n")
      excerpts.forEachIndexed { idx, ex ->
        append("[Excerpt ").append(idx + 1).append("]\n").append(ex).append("\n\n")
      }
      append("Question: ").append(question)
    }
  }

  // ── Native Rust Sound & Speech Bridges ──────────────────────────────────────

  fun audioSynthesizeWav(
    preset: String,
    durationSecs: Float,
    sampleRate: Int = 22050,
  ): ByteArray {
    if (isNativeLoaded) {
      runCatching {
        return nativeAudioSynthesizeWav(preset, durationSecs, sampleRate.toUInt())
      }.onFailure { Log.w(TAG, "Rust audioSynthesizeWav failed", it) }
    }
    return ByteArray(0)
  }

  fun ttsNormalizeChunks(text: String, maxChars: Int = 260): List<String> {
    if (isNativeLoaded) {
      runCatching {
        return nativeTtsNormalizeChunks(text, maxChars.toUInt())
      }.onFailure { Log.w(TAG, "Rust ttsNormalizeChunks failed", it) }
    }
    return text
      .split(Regex("(?<=[.!?\\n])\\s+"))
      .map { it.trim() }
      .filter { it.isNotEmpty() }
  }
}
