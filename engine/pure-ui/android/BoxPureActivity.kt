package com.box.pureui

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.jegly.offlineLLM.smollm.SmolLM
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * Standalone side-by-side preview Activity for `Box Pure` (`com.box.pureui`).
 *
 * Uses zero Jetpack Compose dependencies: locks onto the display's highest
 * refresh rate (120 Hz on supported Android 15+ devices), hands full rendering
 * and touch physics directly to `libbox_pure_ui.so`, and bridges Android IME
 * text input, `.gguf` file picking, and real offline `llama.cpp` (`SmolLM`)
 * token streaming.
 */
class BoxPureActivity : Activity() {

  private lateinit var surfaceHost: BoxPureSurfaceHost
  private lateinit var imeOverlayBar: LinearLayout
  private lateinit var promptInput: EditText

  private val inferenceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var smolLm: SmolLM? = null
  private var loadedModelPath: String? = null
  private var inferenceJob: Job? = null

  private fun getOrCreateSmolLm(): SmolLM {
    val existing = smolLm
    if (existing != null) return existing
    return SmolLM().also { smolLm = it }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      window.isNavigationBarContrastEnforced = false
    }
    requestHighestRefreshRate()

    val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#11100F")) }
    surfaceHost =
      BoxPureSurfaceHost(
        context = this,
        onHostActionJson = { json -> handleHostAction(json) },
        onSurfaceReady = { scanSavedGgufModels() },
      )
    root.addView(
      surfaceHost,
      FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.MATCH_PARENT,
      ),
    )

    imeOverlayBar = buildClaudeImeOverlay()
    imeOverlayBar.visibility = View.GONE
    root.addView(
      imeOverlayBar,
      FrameLayout.LayoutParams(
        FrameLayout.LayoutParams.MATCH_PARENT,
        FrameLayout.LayoutParams.WRAP_CONTENT,
        Gravity.BOTTOM,
      ).apply {
        val m = dp(12)
        setMargins(m, 0, m, m)
      },
    )

    setContentView(root)
  }

  private fun scanSavedGgufModels() {
    inferenceScope.launch {
      val modelsDir = File(filesDir, "gguf_models")
      val ggufs =
        modelsDir.listFiles { file ->
          file.isFile && file.name.endsWith(".gguf", ignoreCase = true)
        } ?: return@launch
      ggufs.sortedBy { it.name.lowercase() }.forEach { file ->
        val sizeMb = ((file.length() / (1024L * 1024L)).coerceAtLeast(1L)).toInt()
        surfaceHost.registerLocalModel(file.name, file.absolutePath, sizeMb)
      }
    }
  }

  private fun buildClaudeImeOverlay(): LinearLayout {
    val bar = LinearLayout(this).apply {
      orientation = LinearLayout.HORIZONTAL
      gravity = Gravity.CENTER_VERTICAL
      setPadding(dp(14), dp(8), dp(8), dp(8))
      background = GradientDrawable().apply {
        setColor(Color.parseColor("#E61C1917"))
        cornerRadius = dp(28).toFloat()
        setStroke(dp(1), Color.parseColor("#38FFFFFF"))
      }
    }

    promptInput = EditText(this).apply {
      hint = "Ask Box..."
      setHintTextColor(Color.parseColor("#A8A29E"))
      setTextColor(Color.parseColor("#F5F5F4"))
      background = null
      textSize = 15f
      imeOptions = EditorInfo.IME_ACTION_SEND
      setSingleLine(false)
      maxLines = 4
      addTextChangedListener(
        object : TextWatcher {
          override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
          override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
          override fun afterTextChanged(s: Editable?) {
            surfaceHost.setDraft(s?.toString().orEmpty())
          }
        },
      )
      setOnEditorActionListener { _, actionId, _ ->
        if (actionId == EditorInfo.IME_ACTION_SEND) {
          submitOverlayPrompt()
          true
        } else {
          false
        }
      }
    }
    bar.addView(
      promptInput,
      LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
    )

    val sendBtn = Button(this).apply {
      text = "Send"
      isAllCaps = false
      setTextColor(Color.parseColor("#F5F5F4"))
      background = GradientDrawable().apply {
        setColor(Color.parseColor("#C48A6A"))
        cornerRadius = dp(20).toFloat()
      }
      setPadding(dp(14), dp(6), dp(14), dp(6))
      setOnClickListener { submitOverlayPrompt() }
    }
    bar.addView(
      sendBtn,
      LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.WRAP_CONTENT,
        dp(40),
      ),
    )

    return bar
  }

  private fun submitOverlayPrompt() {
    val text = promptInput.text?.toString()?.trim().orEmpty()
    hideImeOverlay()
    if (text.isNotEmpty()) {
      promptInput.setText("")
      surfaceHost.submitPrompt(text)
    }
  }

  private fun showImeOverlay(currentDraft: String) {
    imeOverlayBar.visibility = View.VISIBLE
    if (promptInput.text.toString() != currentDraft) {
      promptInput.setText(currentDraft)
      promptInput.setSelection(currentDraft.length)
    }
    promptInput.requestFocus()
    val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
    imm?.showSoftInput(promptInput, InputMethodManager.SHOW_IMPLICIT)
  }

  private fun hideImeOverlay() {
    imeOverlayBar.visibility = View.GONE
    val imm = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
    imm?.hideSoftInputFromWindow(promptInput.windowToken, 0)
  }

  private fun handleHostAction(json: String) {
    runCatching {
      val obj = JSONObject(json)
      when (obj.optString("type")) {
        "OpenKeyboard" -> showImeOverlay(obj.optString("current_draft", ""))
        "PickLocalGgufModel" -> launchGgufPicker()
        "StartInference" -> {
          val modelName = obj.optString("model_name", "Gemma3-1B-IT")
          val modelPath = obj.optString("model_path", "").takeIf { it.isNotBlank() && it != "null" }
          val prompt = obj.optString("prompt", "")
          val threads = obj.optInt("threads", 4)
          val ctx = obj.optInt("context_length", 4096)
          runInferenceOffThread(modelName, modelPath, prompt, threads, ctx)
        }
        "StopInference" -> inferenceJob?.cancel()
      }
    }
  }

  private fun launchGgufPicker() {
    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
      addCategory(Intent.CATEGORY_OPENABLE)
      type = "*/*"
    }
    @Suppress("DEPRECATION")
    startActivityForResult(intent, REQ_PICK_GGUF)
  }

  @Deprecated("Uses Activity result hook to stay zero-AndroidX / zero-Compose")
  override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
    super.onActivityResult(requestCode, resultCode, data)
    if (requestCode == REQ_PICK_GGUF && resultCode == RESULT_OK) {
      val uri = data?.data ?: return
      importLocalGgufUri(uri)
    }
  }

  private fun importLocalGgufUri(uri: Uri) {
    inferenceScope.launch {
      runCatching {
        var displayName = "local-model.gguf"
        var sizeBytes = 0L
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
          val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
          if (cursor.moveToFirst()) {
            if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
            if (sizeIdx >= 0) sizeBytes = cursor.getLong(sizeIdx)
          }
        }
        val modelsDir = File(filesDir, "gguf_models").apply { mkdirs() }
        val target = File(modelsDir, displayName)
        if (!target.exists() || target.length() != sizeBytes) {
          contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(target).use { output -> input.copyTo(output, bufferSize = 64 * 1024) }
          }
        }
        val sizeMb = ((target.length() / (1024L * 1024L)).coerceAtLeast(1L)).toInt()
        surfaceHost.registerLocalModel(displayName, target.absolutePath, sizeMb)
      }
    }
  }

  private fun runInferenceOffThread(
    modelName: String,
    modelPath: String?,
    prompt: String,
    threads: Int,
    contextLength: Int,
  ) {
    inferenceJob?.cancel()
    inferenceJob =
      inferenceScope.launch {
        try {
          if (modelPath != null && File(modelPath).exists()) {
            val engine = getOrCreateSmolLm()
            if (loadedModelPath != modelPath || !engine.isLoaded()) {
              if (engine.isLoaded()) {
                engine.close()
              }
              engine.load(
                modelPath = modelPath,
                params =
                  SmolLM.InferenceParams(
                    numThreads = threads.coerceIn(1, 8),
                    contextSize = contextLength.toLong().coerceIn(512L, 8192L),
                    useMmap = true,
                    useMlock = false,
                  ),
              )
              loadedModelPath = modelPath
            }
            engine.getResponseAsFlow(prompt).collect { token ->
              ensureActive()
              surfaceHost.appendToken(token)
            }
          } else {
            surfaceHost.appendToken(
              "[$modelName] No local .gguf file loaded yet. Tap '+' in the Ask Box bar or open Models -> '+ Import' to select a .gguf model from your device for offline llama.cpp inference.",
            )
          }
        } catch (e: CancellationException) {
          throw e
        } catch (t: Throwable) {
          surfaceHost.appendToken("\n[Inference error: ${t.message ?: t.javaClass.simpleName}]")
        } finally {
          surfaceHost.finishReply()
        }
      }
  }

  @Deprecated("Uses Activity back hook to stay zero-AndroidX / zero-Compose")
  override fun onBackPressed() {
    if (imeOverlayBar.visibility == View.VISIBLE) {
      hideImeOverlay()
      return
    }
    if (!surfaceHost.handleBackPress()) {
      @Suppress("DEPRECATION")
      super.onBackPressed()
    }
  }

  override fun onDestroy() {
    inferenceJob?.cancel()
    inferenceScope.cancel()
    runCatching { smolLm?.close() }
    super.onDestroy()
  }

  private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

  private fun requestHighestRefreshRate() {
    runCatching {
      val currentDisplay = display ?: return
      val currentMode = currentDisplay.mode
      val bestMode =
        currentDisplay.supportedModes
          .filter {
            it.physicalWidth == currentMode.physicalWidth &&
              it.physicalHeight == currentMode.physicalHeight
          }
          .maxByOrNull { it.refreshRate } ?: return
      if (bestMode.modeId != currentMode.modeId) {
        val attrs = window.attributes
        attrs.preferredDisplayModeId = bestMode.modeId
        window.attributes = attrs
      }
    }
  }

  companion object {
    private const val REQ_PICK_GGUF = 4201
  }
}
