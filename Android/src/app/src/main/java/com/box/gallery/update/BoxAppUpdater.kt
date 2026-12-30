package com.box.gallery.update

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class BoxReleaseUpdate(
  val latestTag: String,
  val releaseNotes: String = "",
  val patchUrl: String?,
  val patchSizeBytes: Long,
  val fullApkUrl: String,
  val fullApkSizeBytes: Long,
) {
  val hasSmartPatch: Boolean
    get() = !patchUrl.isNullOrBlank() && patchSizeBytes > 0L
}

sealed interface UpdateCheckResult {
  data class UpToDate(val currentTag: String) : UpdateCheckResult
  data class Available(val update: BoxReleaseUpdate) : UpdateCheckResult
  data class Error(val message: String) : UpdateCheckResult
}

enum class InstallLaunchResult {
  LAUNCHED,
  NEEDS_UNKNOWN_SOURCES_PERMISSION,
}

private class SourceHashMismatchException : Exception("Installed APK hash does not match patch base")

object BoxAppUpdater {
  private const val LATEST_RELEASE_API =
    "https://api.github.com/repos/kernel-tester-x/Box/releases/latest"
  private const val LATEST_RELEASE_WEB =
    "https://github.com/kernel-tester-x/Box/releases/latest"
  private const val RELEASE_DOWNLOAD_BASE =
    "https://github.com/kernel-tester-x/Box/releases/download"
  private const val CHANGELOG_RAW_URL =
    "https://raw.githubusercontent.com/kernel-tester-x/Box/test/atomic-chat-ui/CHANGELOG.md"
  private const val USER_AGENT = "Box-Android-Updater"

  const val CURRENT_VERSION_NOTES: String =
    "• Fixed Qwen3.5 / FP16 model loading failure: switched FP16 Flash Attention to AUTO with a guaranteed 3-step fallback (ending in F16 + Flash Attention OFF) and descriptive error reporting\n" +
      "• Fixed 'Box isn't responding' ANR on Gemma 4 / LiteRT-LM: moved blocking model cleanup off the UI thread and lowered native init thread priority so loading never freezes the app\n" +
      "• Fixed update changelog showing 'null' before updating: updater now safely ignores JSON null release bodies and automatically loads full bullets from CHANGELOG.md\n" +
      "• Silent KV Pre-Warming + Instant <1ms Reset: pre-evaluates system prompt in background after load (~30-50% faster first reply) and resets chats in place without reloading from disk\n" +
      "• Zero-lag Android OS: clean mmap (GGML_CPU_REPACK=OFF), halved scratch RAM (512/128), onTrimMemory idle auto-unload, and serialized background native thread"
  private const val MAGIC = "BOXP1"
  private const val OP_EOF = 0
  private const val OP_COPY = 1
  private const val OP_LITERAL = 2

  fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return if (mb >= 10.0) {
      String.format(Locale.US, "%.1f MB", mb)
    } else {
      String.format(Locale.US, "%.2f MB", mb)
    }
  }

  suspend fun checkForUpdate(currentVersion: String): UpdateCheckResult =
    withContext(Dispatchers.IO) {
      val currentTag = if (currentVersion.startsWith("v")) currentVersion else "v$currentVersion"
      repeat(2) { attempt ->
        val apiResult = checkViaGitHubApi(currentTag)
        if (apiResult !is UpdateCheckResult.Error) {
          return@withContext apiResult
        }
        val webResult = checkViaWebRedirect(currentTag)
        if (webResult !is UpdateCheckResult.Error) {
          return@withContext webResult
        }
        if (attempt == 0) Thread.sleep(800L)
      }
      UpdateCheckResult.Error("GitHub timed out on mobile data — tap Check again or switch to Wi-Fi.")
    }

  private fun checkViaGitHubApi(currentTag: String): UpdateCheckResult {
    return try {
      val conn =
        (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
          requestMethod = "GET"
          connectTimeout = 8_000
          readTimeout = 8_000
          setRequestProperty("Accept", "application/vnd.github+json")
          useCaches = false
          setRequestProperty("User-Agent", USER_AGENT)
          setRequestProperty("Connection", "close")
        }
      val code = conn.responseCode
      if (code !in 200..299) {
        conn.disconnect()
        return UpdateCheckResult.Error("GitHub returned HTTP $code")
      }
      val body = conn.inputStream.bufferedReader().use { it.readText() }
      conn.disconnect()

      val json = JSONObject(body)
      val latestTag = json.optString("tag_name", "").trim()
      if (latestTag.isEmpty()) {
        return UpdateCheckResult.Error("No release tag found")
      }
      if (latestTag.equals(currentTag, ignoreCase = true)) {
        return UpdateCheckResult.UpToDate(currentTag)
      }

      val expectedPatchName = "Box-patch-${currentTag}-to-${latestTag}.boxpatch"
      val expectedApkName = "Box-${latestTag}-arm64-v8a.apk"
      var patchUrl: String? = null
      var patchSize = 0L
      var apkUrl: String? = null
      var apkSize = 0L

      val assets = json.optJSONArray("assets")
      if (assets != null) {
        for (i in 0 until assets.length()) {
          val asset = assets.optJSONObject(i) ?: continue
          val name = asset.optString("name", "")
          val url = asset.optString("browser_download_url", "")
          val size = asset.optLong("size", 0L)
          if (name == expectedPatchName && url.isNotBlank()) {
            patchUrl = url
            patchSize = size
          } else if (name == expectedApkName && url.isNotBlank()) {
            apkUrl = url
            apkSize = size
          } else if (apkUrl == null && name.endsWith(".apk") && url.isNotBlank()) {
            apkUrl = url
            apkSize = size
          }
        }
      }

      val finalApkUrl = apkUrl
        ?: return UpdateCheckResult.Error("No APK asset found in $latestTag")

      val rawNotes = if (json.isNull("body")) "" else json.optString("body", "").trim()
      val validNotes = if (rawNotes.equals("null", ignoreCase = true)) "" else rawNotes
      val releaseNotes = formatReleaseNotes(validNotes.ifBlank { fetchChangelogSection(latestTag) })

      UpdateCheckResult.Available(
        BoxReleaseUpdate(
          latestTag = latestTag,
          releaseNotes = releaseNotes,
          patchUrl = patchUrl,
          patchSizeBytes = patchSize,
          fullApkUrl = finalApkUrl,
          fullApkSizeBytes = apkSize,
        )
      )
    } catch (e: Exception) {
      UpdateCheckResult.Error(e.message ?: "Network error checking updates")
    }
  }

  private fun checkViaWebRedirect(currentTag: String): UpdateCheckResult {
    return try {
      val conn =
        (URL(LATEST_RELEASE_WEB).openConnection() as HttpURLConnection).apply {
          requestMethod = "HEAD"
          instanceFollowRedirects = false
          connectTimeout = 8_000
          readTimeout = 8_000
          useCaches = false
          setRequestProperty("User-Agent", USER_AGENT)
          setRequestProperty("Connection", "close")
        }
      val status = conn.responseCode
      val location = conn.getHeaderField("Location").orEmpty()
      conn.disconnect()
      if (status !in 300..399 || !location.contains("/releases/tag/")) {
        return UpdateCheckResult.Error("Could not resolve latest release tag")
      }
      val latestTag = location.substringAfter("/releases/tag/").substringBefore("?").trim()
      if (latestTag.isEmpty()) {
        return UpdateCheckResult.Error("Empty release tag")
      }
      if (latestTag.equals(currentTag, ignoreCase = true)) {
        return UpdateCheckResult.UpToDate(currentTag)
      }

      val patchCandidate = "$RELEASE_DOWNLOAD_BASE/$latestTag/Box-patch-${currentTag}-to-${latestTag}.boxpatch"
      val apkCandidate = "$RELEASE_DOWNLOAD_BASE/$latestTag/Box-${latestTag}-arm64-v8a.apk"
      val patchSize = probeAssetSize(patchCandidate)
      val apkSize = probeAssetSize(apkCandidate)
      if (apkSize <= 0L && patchSize <= 0L) {
        return UpdateCheckResult.Error("Release assets not ready yet")
      }

      val releaseNotes = formatReleaseNotes(fetchChangelogSection(latestTag))
      UpdateCheckResult.Available(
        BoxReleaseUpdate(
          latestTag = latestTag,
          releaseNotes = releaseNotes,
          patchUrl = if (patchSize > 0L) patchCandidate else null,
          patchSizeBytes = patchSize.coerceAtLeast(0L),
          fullApkUrl = apkCandidate,
          fullApkSizeBytes = apkSize.coerceAtLeast(0L),
        )
      )
    } catch (e: Exception) {
      UpdateCheckResult.Error(e.message ?: "Fallback update check failed")
    }
  }

  private fun fetchChangelogSection(tag: String): String {
    return try {
      val conn =
        (URL(CHANGELOG_RAW_URL).openConnection() as HttpURLConnection).apply {
          requestMethod = "GET"
          connectTimeout = 5_000
          readTimeout = 5_000
          useCaches = false
          setRequestProperty("User-Agent", USER_AGENT)
          setRequestProperty("Connection", "close")
        }
      if (conn.responseCode !in 200..299) {
        conn.disconnect()
        return ""
      }
      val text = conn.inputStream.bufferedReader().use { it.readText() }
      conn.disconnect()
      val header = "## $tag"
      val start = text.indexOf(header, ignoreCase = true)
      if (start < 0) return ""
      val afterHeader = text.indexOf('\n', start).let { if (it < 0) return "" else it + 1 }
      val nextSection = text.indexOf("\n## ", afterHeader)
      val section = if (nextSection >= 0) text.substring(afterHeader, nextSection) else text.substring(afterHeader)
      section.trim()
    } catch (_: Exception) {
      ""
    }
  }

  private fun formatReleaseNotes(raw: String): String {
    if (raw.isBlank()) return ""
    return raw
      .lines()
      .map { it.trim() }
      .filter { it.isNotEmpty() && !it.startsWith("#") && !it.equals("null", ignoreCase = true) }
      .take(8)
      .joinToString("\n") { line ->
        val cleaned = line.removePrefix("- ").removePrefix("* ").replace("**", "").replace("`", "")
        "• $cleaned"
      }
  }

  private fun probeAssetSize(urlString: String): Long {
    return try {
      var currentUrl = urlString
      for (hop in 0 until 5) {
        val c =
          (URL(currentUrl).openConnection() as HttpURLConnection).apply {
            requestMethod = "HEAD"
            instanceFollowRedirects = false
            connectTimeout = 8_000
            readTimeout = 8_000
            useCaches = false
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Connection", "close")
          }
        val status = c.responseCode
        if (status in 300..399) {
          val loc = c.getHeaderField("Location")
          c.disconnect()
          if (loc.isNullOrBlank()) return -1L
          currentUrl = URL(URL(currentUrl), loc).toString()
          continue
        }
        val len = c.contentLengthLong
        c.disconnect()
        return if (status in 200..299 && len > 0L) len else -1L
      }
      -1L
    } catch (_: Exception) {
      -1L
    }
  }

  suspend fun downloadAndPrepareApk(
    context: Context,
    update: BoxReleaseUpdate,
    onProgress: (stage: String, fraction: Float) -> Unit,
  ): File =
    withContext(Dispatchers.IO) {
      val mainHandler = Handler(Looper.getMainLooper())
      val emitProgress: (String, Float) -> Unit = { stage, frac ->
        mainHandler.post { onProgress(stage, frac) }
      }
      val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
      updatesDir.listFiles()?.forEach { it.delete() }

      val targetApk = File(updatesDir, "Box-${update.latestTag}.apk")
      val sourceApk = File(context.applicationInfo.sourceDir)

      if (update.hasSmartPatch && sourceApk.exists() && sourceApk.canRead()) {
        val patchFile = File(updatesDir, "delta.boxpatch")
        try {
          emitProgress("Downloading smart patch (${formatBytes(update.patchSizeBytes)})…", 0f)
          downloadFile(
            urlString = update.patchUrl!!,
            dest = patchFile,
            expectedTotal = update.patchSizeBytes,
          ) { downloaded, total ->
            val frac = if (total > 0L) downloaded.toFloat() / total.toFloat() else 0f
            emitProgress(
              "Downloading patch ${formatBytes(downloaded)} / ${formatBytes(total)}",
              (frac * 0.70f).coerceIn(0f, 0.70f),
            )
          }

          emitProgress("Applying patch on device…", 0.72f)
          applyBoxPatch(
            sourceApk = sourceApk,
            patchFile = patchFile,
            outApk = targetApk,
          ) { patchFrac ->
            emitProgress(
              "Applying patch on device (${(patchFrac * 100).toInt()}%)…",
              (0.72f + patchFrac * 0.28f).coerceIn(0.72f, 1f),
            )
          }
          patchFile.delete()
          emitProgress("Verified! Ready to install.", 1f)
          return@withContext targetApk
        } catch (_: SourceHashMismatchException) {
          patchFile.delete()
          targetApk.delete()
          // Fall back cleanly to full compressed APK if installed base differs
        } catch (e: Exception) {
          patchFile.delete()
          targetApk.delete()
          throw e
        }
      }

      // Full compressed APK fallback
      emitProgress("Downloading ${update.latestTag} (${formatBytes(update.fullApkSizeBytes)})…", 0f)
      downloadFile(
        urlString = update.fullApkUrl,
        dest = targetApk,
        expectedTotal = update.fullApkSizeBytes,
      ) { downloaded, total ->
        val frac = if (total > 0L) downloaded.toFloat() / total.toFloat() else 0f
        emitProgress(
          "Downloading ${formatBytes(downloaded)} / ${formatBytes(total)}",
          frac.coerceIn(0f, 1f),
        )
      }
      emitProgress("Ready to install.", 1f)
      targetApk
    }

  fun launchInstaller(context: Context, apkFile: File): InstallLaunchResult {
    if (!context.packageManager.canRequestPackageInstalls()) {
      val settingsIntent =
        Intent(
          Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
          Uri.parse("package:${context.packageName}"),
        ).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
      context.startActivity(settingsIntent)
      return InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION
    }

    val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", apkFile)
    val installIntent =
      Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    context.startActivity(installIntent)
    return InstallLaunchResult.LAUNCHED
  }

  private fun downloadFile(
    urlString: String,
    dest: File,
    expectedTotal: Long,
    onBytes: (downloaded: Long, total: Long) -> Unit,
  ) {
    var lastError: Exception? = null
    for (attempt in 1..3) {
      try {
        downloadFileOnce(urlString, dest, expectedTotal, onBytes)
        return
      } catch (e: Exception) {
        lastError = e
        if (attempt < 3) {
          Thread.sleep(1_200L * attempt)
        }
      }
    }
    throw IllegalStateException(
      "GitHub connection timed out after 3 tries. Tap Patch again or try Wi-Fi.",
      lastError,
    )
  }

  private fun downloadFileOnce(
    urlString: String,
    dest: File,
    expectedTotal: Long,
    onBytes: (downloaded: Long, total: Long) -> Unit,
  ) {
    val existingBytes = if (dest.exists()) dest.length() else 0L
    var currentUrl = urlString
    var conn: HttpURLConnection? = null
    // Follow GitHub -> S3/CDN redirects cleanly with fresh non-pooled sockets (464XLAT safe)
    for (hop in 0 until 6) {
      val c =
        (URL(currentUrl).openConnection() as HttpURLConnection).apply {
          instanceFollowRedirects = false
          useCaches = false
          connectTimeout = 15_000
          readTimeout = 30_000
          setRequestProperty("User-Agent", USER_AGENT)
          setRequestProperty("Connection", "close")
          if (existingBytes > 0L) {
            setRequestProperty("Range", "bytes=$existingBytes-")
          }
        }
      val status = c.responseCode
      if (status in 300..399) {
        val loc = c.getHeaderField("Location")
        c.disconnect()
        if (loc.isNullOrBlank()) throw IllegalStateException("Redirect missing Location")
        currentUrl = URL(URL(currentUrl), loc).toString()
        continue
      }
      if (status !in 200..299 && status != 206) {
        c.disconnect()
        throw IllegalStateException("Download failed (HTTP $status)")
      }
      conn = c
      break
    }
    val activeConn = conn ?: throw IllegalStateException("Too many redirects")
    try {
      val isPartial = activeConn.responseCode == 206 && existingBytes > 0L
      val append = isPartial
      var downloaded = if (isPartial) existingBytes else 0L
      val contentLen = activeConn.contentLengthLong
      val total =
        when {
          isPartial && contentLen > 0L -> existingBytes + contentLen
          contentLen > 0L -> contentLen
          else -> expectedTotal
        }
      val buf = ByteArray(64 * 1024)
      var lastEmit = 0L
      BufferedInputStream(activeConn.inputStream, 64 * 1024).use { input ->
        BufferedOutputStream(FileOutputStream(dest, append), 64 * 1024).use { output ->
          while (true) {
            val n = input.read(buf)
            if (n < 0) break
            output.write(buf, 0, n)
            downloaded += n
            val now = System.currentTimeMillis()
            if (now - lastEmit >= 120L || downloaded == total) {
              lastEmit = now
              onBytes(downloaded, total)
            }
          }
          output.flush()
        }
      }
    } finally {
      activeConn.disconnect()
    }
  }

  private fun sha256File(file: File): ByteArray {
    val md = MessageDigest.getInstance("SHA-256")
    val buf = ByteArray(256 * 1024)
    FileInputStream(file).use { fis ->
      while (true) {
        val n = fis.read(buf)
        if (n < 0) break
        md.update(buf, 0, n)
      }
    }
    return md.digest()
  }

  private fun applyBoxPatch(
    sourceApk: File,
    patchFile: File,
    outApk: File,
    onProgress: (Float) -> Unit,
  ) {
    val actualSrcSha = sha256File(sourceApk)
    val outMd = MessageDigest.getInstance("SHA-256")
    val buf = ByteArray(64 * 1024)

    RandomAccessFile(sourceApk, "r").use { srcRaf ->
      DataInputStream(BufferedInputStream(GZIPInputStream(FileInputStream(patchFile)), 64 * 1024))
        .use { patchIn ->
          val magicBytes = ByteArray(5)
          patchIn.readFully(magicBytes)
          if (String(magicBytes, Charsets.US_ASCII) != MAGIC) {
            throw IllegalStateException("Invalid patch format")
          }
          val expectedSrcSha = ByteArray(32)
          val expectedDstSha = ByteArray(32)
          patchIn.readFully(expectedSrcSha)
          patchIn.readFully(expectedDstSha)
          if (!actualSrcSha.contentEquals(expectedSrcSha)) {
            throw SourceHashMismatchException()
          }
          val expectedDstSize = patchIn.readLong()
          var written = 0L
          var lastEmit = 0L

          BufferedOutputStream(FileOutputStream(outApk), 64 * 1024).use { out ->
            while (true) {
              val op = patchIn.readUnsignedByte()
              when (op) {
                OP_EOF -> break
                OP_COPY -> {
                  val srcOffset = patchIn.readLong()
                  var remaining = patchIn.readInt()
                  srcRaf.seek(srcOffset)
                  while (remaining > 0) {
                    val toRead = minOf(remaining, buf.size)
                    srcRaf.readFully(buf, 0, toRead)
                    out.write(buf, 0, toRead)
                    outMd.update(buf, 0, toRead)
                    remaining -= toRead
                    written += toRead
                  }
                }
                OP_LITERAL -> {
                  var remaining = patchIn.readInt()
                  while (remaining > 0) {
                    val toRead = minOf(remaining, buf.size)
                    patchIn.readFully(buf, 0, toRead)
                    out.write(buf, 0, toRead)
                    outMd.update(buf, 0, toRead)
                    remaining -= toRead
                    written += toRead
                  }
                }
                else -> throw IllegalStateException("Unknown patch op: $op")
              }
              val now = System.currentTimeMillis()
              if (expectedDstSize > 0L && (now - lastEmit >= 120L || written == expectedDstSize)) {
                lastEmit = now
                onProgress((written.toFloat() / expectedDstSize.toFloat()).coerceIn(0f, 1f))
              }
            }
            out.flush()
          }

          if (written != expectedDstSize) {
            throw IllegalStateException("Patched APK size mismatch ($written != $expectedDstSize)")
          }
          if (!outMd.digest().contentEquals(expectedDstSha)) {
            throw IllegalStateException("Patched APK SHA-256 verification failed")
          }
        }
    }
  }
}
