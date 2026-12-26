package com.box.gallery.core

import android.util.Log
import com.box.gallery.core.cleanModelOutput as nativeCleanModelOutput
import com.box.gallery.core.engineVersion as nativeEngineVersion
import com.box.gallery.core.findEarliestStopSequence as nativeFindEarliestStopSequence
import com.box.gallery.core.formatAuditEntry as nativeFormatAuditEntry
import com.box.gallery.core.initLogging as nativeInitLogging
import com.box.gallery.core.isPathSandboxed as nativeIsPathSandboxed
import com.box.gallery.core.openSourceStack as nativeOpenSourceStack
import com.box.gallery.core.parseSseLine as nativeParseSseLine
import com.box.gallery.core.parseToolCall as nativeParseToolCall
import com.box.gallery.core.redactForLog as nativeRedactForLog
import com.box.gallery.core.safeVisibleEnd as nativeSafeVisibleEnd
import com.box.gallery.core.sanitizePrompt as nativeSanitizePrompt
import com.box.gallery.core.secureWipeFile as nativeSecureWipeFile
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
 * Delegates security hardening (prompt sanitization, log redaction, component-safe
 * sandbox checks, 3-pass secure wipe, audit formatting) and LLM inference cleanup
 * (stop sequences, token stripping, SSE/tool parsing) to Rust, while retaining
 * pure-Kotlin fallbacks so tests or failed loads never crash Box.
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
