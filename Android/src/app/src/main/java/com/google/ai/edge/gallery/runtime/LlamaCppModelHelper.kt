package com.google.ai.edge.gallery.runtime

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.box.gallery.ui.atomic.AtomicEnginePrefs
import com.google.ai.edge.gallery.data.Accelerator
import com.google.ai.edge.gallery.data.ConfigKeys
import com.google.ai.edge.gallery.data.DEFAULT_TEMPERATURE
import com.google.ai.edge.gallery.data.DEFAULT_TOPK
import com.google.ai.edge.gallery.data.DEFAULT_TOPP
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.engine.LlamaCppEngine
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ToolProvider
import com.jegly.offlineLLM.smollm.SmolLM
import kotlinx.coroutines.CoroutineScope
import java.io.File

private const val TAG = "BoxLlamaCppModelHelper"

/**
 * Box: LlmModelHelper implementation backed by Atomic TurboQuant llama.cpp for GGUF models.
 */
object LlamaCppModelHelper : LlmModelHelper {

    private val engines: MutableMap<String, LlamaCppEngine> = mutableMapOf()

    /**
     * Detect Performance (big/prime) CPU cores via sysfs max frequency (>= 92% of highest core freq).
     * On big.LITTLE mobile SoCs (e.g., 2× Cortex-A78 @ 2.30 GHz + 6× Cortex-A55 @ 2.02 GHz),
     * using too many LITTLE cores during memory-bound token decode creates barrier stalls; keeping
     * decode threads tight to performance cores balances bandwidth saturation while prompt prefill
     * scales up to 6 cores.
     */
    private fun detectOptimalDecodeThreads(): Int {
        val totalCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        return runCatching {
            val freqs = (0 until totalCores).mapNotNull { idx ->
                val f = File("/sys/devices/system/cpu/cpu$idx/cpufreq/cpuinfo_max_freq")
                if (f.canRead()) f.readText().trim().toLongOrNull() else null
            }
            if (freqs.size < 2) {
                return@runCatching if (totalCores >= 6) 4 else totalCores
            }
            val maxFreq = freqs.max()
            val pCoreCount = freqs.count { it >= (maxFreq * 92L) / 100L }
            when {
                pCoreCount >= 4 -> pCoreCount.coerceAtMost(6)
                pCoreCount >= 2 -> 4
                else -> totalCores.coerceIn(2, 4)
            }
        }.getOrElse {
            if (totalCores >= 6) 4 else totalCores
        }
    }

    override fun initialize(
        context: Context,
        model: Model,
        supportImage: Boolean,
        supportAudio: Boolean,
        onDone: (String) -> Unit,
        systemInstruction: Contents?,
        tools: List<ToolProvider>,
        enableConversationConstrainedDecoding: Boolean,
        coroutineScope: CoroutineScope?,
    ) {
        val topK = model.getIntConfigValue(key = ConfigKeys.TOPK, defaultValue = DEFAULT_TOPK)
        val topP = model.getFloatConfigValue(key = ConfigKeys.TOPP, defaultValue = DEFAULT_TOPP)
        val temperature = model.getFloatConfigValue(
            key = ConfigKeys.TEMPERATURE, defaultValue = DEFAULT_TEMPERATURE
        )
        val accelerator = model.getStringConfigValue(
            key = ConfigKeys.ACCELERATOR,
            defaultValue = Accelerator.GPU.label,
        )
        val useGpu = accelerator == Accelerator.GPU.label
        val kvCacheType = AtomicEnginePrefs.getKvCacheCompression(context).id

        val modelPath = model.getPath(context = context)
        val optimalThreads = detectOptimalDecodeThreads()
        Log.d(TAG, "Initializing TurboQuant llama.cpp engine: $modelPath (useGpu=$useGpu, kv=$kvCacheType, threads=$optimalThreads)")

        val engine = LlamaCppEngine()
        engines[model.name] = engine

        // RAM-aware context ceiling so FP16 KV cache never starves Android SystemUI / triggers lmkd
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        val memInfo = android.app.ActivityManager.MemoryInfo()
        am?.getMemoryInfo(memInfo)
        val totalRamGb = memInfo.totalMem / (1024L * 1024L * 1024L)
        val ramSafeMaxCtx = when {
            kvCacheType.equals("f16", ignoreCase = true) && totalRamGb in 1..6 -> 2048
            kvCacheType.equals("f16", ignoreCase = true) -> 4096
            totalRamGb in 1..6 -> 4096
            else -> 8192
        }
        val maxContext = model.getIntConfigValue(
            key = ConfigKeys.MAX_TOKENS,
            defaultValue = 4096,
        ).coerceIn(2048, ramSafeMaxCtx).toLong()

        val params = SmolLM.InferenceParams(
            temperature = temperature,
            topP = topP,
            topK = topK,
            contextSize = maxContext,
            numThreads = optimalThreads,
            useMmap = true,
            useMlock = false,
            useGpu = useGpu,
            kvCacheType = kvCacheType,
        )

        engine.loadModel(
            modelPath = modelPath,
            params = params,
            onSuccess = {
                model.instance = engine
                onDone("")
            },
            onError = { e ->
                Log.e(TAG, "Failed to load GGUF model", e)
                val curMem = android.app.ActivityManager.MemoryInfo()
                am?.getMemoryInfo(curMem)
                val availMb = curMem.availMem / (1024L * 1024L)
                val totalMb = curMem.totalMem / (1024L * 1024L)
                val diag = "${e.message ?: "Failed to load GGUF model"}\n[RAM: ${availMb}MB free / ${totalMb}MB total | kv=$kvCacheType | ctx=$maxContext | gpu=$useGpu]"
                onDone(diag)
            }
        )
    }

    override fun resetConversation(
        model: Model,
        supportImage: Boolean,
        supportAudio: Boolean,
        systemInstruction: Contents?,
        tools: List<ToolProvider>,
        enableConversationConstrainedDecoding: Boolean,
    ) {
        val engine = engines[model.name] ?: return
        val modelPath = engine.lastModelPath ?: return

        Log.d(TAG, "Resetting conversation for ${model.name} (keeping model loaded)")

        engine.resetConversation(
            modelPath = modelPath,
            params = engine.lastLoadParams ?: SmolLM.InferenceParams(),
            systemPrompt = engine.lastSystemPrompt,
            onSuccess = {
                model.instance = engine
                Log.d(TAG, "Conversation reset complete for ${model.name}")
            },
            onError = { e ->
                Log.e(TAG, "Failed to reset conversation for ${model.name}", e)
            },
        )
    }

    override fun cleanUp(model: Model, onDone: () -> Unit) {
        val engine = engines.remove(model.name)
        engine?.unloadModel()
        model.instance = null
        onDone()
        Log.d(TAG, "Clean up done for ${model.name}")
    }

    override fun stopResponse(model: Model) {
        val engine = engines[model.name]
        engine?.stopGeneration()
    }

    /** Unload idle GGUF engines when Android signals critical memory pressure so the OS never lags. */
    fun unloadIdleEngines() {
        val idleKeys = engines.filterValues { !it.isGenerating }.keys.toList()
        for (key in idleKeys) {
            engines.remove(key)?.unloadModel()
            Log.i(TAG, "onTrimMemory: unloaded idle GGUF model '$key' to keep Android OS responsive")
        }
    }

    override fun runInference(
        model: Model,
        input: String,
        resultListener: ResultListener,
        cleanUpListener: CleanUpListener,
        onError: (message: String) -> Unit,
        images: List<Bitmap>,
        audioClips: List<ByteArray>,
        coroutineScope: CoroutineScope?,
        extraContext: Map<String, String>?,
    ) {
        val engine = engines[model.name]
        if (engine == null || !engine.isModelLoaded.get()) {
            onError("llama.cpp engine not initialized for ${model.name}")
            return
        }

        if (images.isNotEmpty()) {
            Log.w(TAG, "Image input not supported with llama.cpp engine, ignoring ${images.size} images")
        }

        engine.generateResponse(
            query = input,
            onToken = { partialResponse ->
                resultListener(partialResponse, false, null)
            },
            onThinkingToken = { thinkingDelta ->
                resultListener("", false, thinkingDelta)
            },
            onComplete = { _ ->
                resultListener("", true, null)
            },
            onCancelled = {
                resultListener("", true, null)
            },
            onError = { e ->
                Log.e(TAG, "Inference error", e)
                onError(e.message ?: "Inference error")
            }
        )
    }
}
