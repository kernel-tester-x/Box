package com.google.ai.edge.gallery.engine

import android.os.Process
import android.os.SystemClock
import com.jegly.offlineLLM.smollm.SmolLM
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.time.measureTime

/**
 * Box: llama.cpp inference engine wrapper.
 * Backed by Atomic TurboQuant llama.cpp via smollm JNI with 40ms UI token batching.
 * All native calls (load, generate, reset, close) are strictly serialized on a single
 * lower-priority background thread so they never race (preventing SIGSEGV) and never
 * starve Android's UI/SystemUI threads (preventing ANRs and whole-OS lag).
 */
class LlamaCppEngine {

    companion object {
        private const val UI_FLUSH_INTERVAL_MS = 40L
        private val THOUGHT_CLOSED_REGEX = Regex("<thought>.*?</thought>", RegexOption.DOT_MATCHES_ALL)
        private val THOUGHT_OPEN_REGEX = Regex("<thought>.*", RegexOption.DOT_MATCHES_ALL)
    }

    private val nativeExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread({
            runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
            runnable.run()
        }, "box-llama-native").apply { isDaemon = true }
    }
    private val nativeDispatcher = nativeExecutor.asCoroutineDispatcher()
    private val engineScope = CoroutineScope(SupervisorJob() + nativeDispatcher)

    private var instance = SmolLM()
    private val stateLock = ReentrantLock()
    private val cancelGenerationRequested = AtomicBoolean(false)

    var lastLoadParams: SmolLM.InferenceParams? = null
        private set
    var lastModelPath: String? = null
        private set
    var lastSystemPrompt: String = ""
        private set

    @Volatile
    private var generationJob: Job? = null

    @Volatile
    private var loadJob: Job? = null

    val isModelLoaded = AtomicBoolean(false)

    @Volatile
    var isGenerating = false
        private set

    data class GenerationResult(
        val response: String,
        val tokensPerSecond: Float,
        val durationSeconds: Int,
        val contextLengthUsed: Int,
    )

    fun loadModel(
        modelPath: String,
        params: SmolLM.InferenceParams = SmolLM.InferenceParams(),
        systemPrompt: String = "",
        conversationHistory: List<Pair<String, String>> = emptyList(),
        onSuccess: () -> Unit,
        onError: (Exception) -> Unit,
    ) {
        lastLoadParams = params
        lastModelPath = modelPath
        lastSystemPrompt = systemPrompt

        stateLock.withLock {
            cancelGenerationRequested.set(true)
            generationJob?.cancel()
            loadJob?.cancel()
            isModelLoaded.set(false)

            loadJob = engineScope.launch {
                try {
                    // Keep model loading at background priority so UI animations and touch never freeze
                    runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
                    runCatching { instance.close() }
                    instance = SmolLM()
                    instance.load(modelPath, params)

                    if (systemPrompt.isNotBlank()) {
                        instance.addSystemPrompt(systemPrompt)
                    }

                    for ((role, content) in conversationHistory) {
                        instance.addChatMessage(role, content)
                    }

                    isModelLoaded.set(true)
                    withContext(Dispatchers.Main) {
                        onSuccess()
                    }
                    // Silently pre-warm system prompt & chat-template KV cache while user types their first message
                    if (conversationHistory.isEmpty()) {
                        engineScope.launch {
                            if (isModelLoaded.get() && !isGenerating) {
                                runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
                                instance.prewarmPrefix()
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    isModelLoaded.set(false)
                    withContext(Dispatchers.Main) {
                        onError(e)
                    }
                }
            }
        }
    }

    fun unloadModel() {
        stateLock.withLock {
            cancelGenerationRequested.set(true)
            generationJob?.cancel()
            loadJob?.cancel()
            isModelLoaded.set(false)
            isGenerating = false
            // Serialize native close on nativeDispatcher so it NEVER runs on Main thread
            // and NEVER frees C++ memory while loadModel/completionLoop is still active.
            engineScope.launch {
                runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
                runCatching { instance.close() }
                instance = SmolLM()
            }
        }
    }

    fun resetConversation(
        modelPath: String,
        params: SmolLM.InferenceParams = lastLoadParams ?: SmolLM.InferenceParams(),
        systemPrompt: String = "",
        onSuccess: () -> Unit = {},
        onError: (Exception) -> Unit = {},
    ) {
        stateLock.withLock {
            cancelGenerationRequested.set(true)
            generationJob?.cancel()
            isGenerating = false

            engineScope.launch {
                try {
                    runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
                    if (isModelLoaded.get() && instance.isLoaded() && modelPath == lastModelPath) {
                        // Instant <1ms KV-cache clear — keeps the model hot in RAM instead of reloading 2.6GB!
                        instance.clearConversation()
                        if (systemPrompt.isNotBlank()) {
                            instance.addSystemPrompt(systemPrompt)
                        }
                        withContext(Dispatchers.Main) { onSuccess() }
                        instance.prewarmPrefix()
                    } else {
                        runCatching { instance.close() }
                        instance = SmolLM()
                        instance.load(modelPath, params)
                        if (systemPrompt.isNotBlank()) {
                            instance.addSystemPrompt(systemPrompt)
                        }
                        isModelLoaded.set(true)
                        withContext(Dispatchers.Main) { onSuccess() }
                        instance.prewarmPrefix()
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    isModelLoaded.set(false)
                    withContext(Dispatchers.Main) { onError(e) }
                }
            }
        }
    }

    fun generateResponse(
        query: String,
        onToken: (String) -> Unit,
        onThinkingToken: (String) -> Unit = {},
        onComplete: (GenerationResult) -> Unit,
        onCancelled: () -> Unit,
        onError: (Exception) -> Unit,
    ) {
        stateLock.withLock {
            if (!isModelLoaded.get()) {
                onError(IllegalStateException("Model not loaded"))
                return
            }

            cancelGenerationRequested.set(false)
            generationJob?.cancel()

            generationJob = engineScope.launch {
                try {
                    // Slightly below UI/RenderThread (nice +2) so decode is fast without lagging Android OS
                    runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_DEFAULT + 2) }
                    isGenerating = true
                    val fullResponseBuf = StringBuilder(256)
                    var lastDisplayed = ""
                    var lastThinkingDisplayed = ""
                    val pendingText = StringBuilder()
                    val pendingThinking = StringBuilder()
                    var lastFlushMs = SystemClock.uptimeMillis()

                    suspend fun flushPending(force: Boolean = false) {
                        val now = SystemClock.uptimeMillis()
                        if (!force && now - lastFlushMs < UI_FLUSH_INTERVAL_MS) return
                        val thinkChunk = if (pendingThinking.isNotEmpty()) {
                            pendingThinking.toString().also { pendingThinking.setLength(0) }
                        } else ""
                        val textChunk = if (pendingText.isNotEmpty()) {
                            pendingText.toString().also { pendingText.setLength(0) }
                        } else ""
                        if (thinkChunk.isNotEmpty() || textChunk.isNotEmpty()) {
                            lastFlushMs = now
                            withContext(Dispatchers.Main) {
                                if (thinkChunk.isNotEmpty()) onThinkingToken(thinkChunk)
                                if (textChunk.isNotEmpty()) onToken(textChunk)
                            }
                        }
                    }

                    var shouldStop = false

                    val duration = measureTime {
                        instance.getResponseAsFlow(query)
                            .takeWhile { !shouldStop && !cancelGenerationRequested.get() }
                            .collect { piece ->
                                fullResponseBuf.append(piece)
                                val currentRaw = fullResponseBuf.toString()

                                val stopIdx = com.box.gallery.core.BoxEngineBridge.findEarliestStopSequence(currentRaw)
                                if (stopIdx >= 0) {
                                    fullResponseBuf.setLength(stopIdx)
                                    shouldStop = true
                                    return@collect
                                }

                                val thinkingNow = extractThinkingContent(currentRaw)
                                if (thinkingNow.length > lastThinkingDisplayed.length) {
                                    val thinkDelta = thinkingNow.substring(lastThinkingDisplayed.length)
                                    lastThinkingDisplayed = thinkingNow
                                    if (thinkDelta.isNotEmpty()) pendingThinking.append(thinkDelta)
                                }

                                val displayResponse = cleanModelOutput(currentRaw, isFinal = false)
                                if (displayResponse.length > lastDisplayed.length) {
                                    val delta = displayResponse.substring(lastDisplayed.length)
                                    lastDisplayed = displayResponse
                                    if (delta.isNotEmpty()) pendingText.append(delta)
                                }

                                flushPending(force = false)
                            }
                    }

                    if (cancelGenerationRequested.get()) {
                        withContext(Dispatchers.Main) { onCancelled() }
                        return@launch
                    }

                    val fullResponse = fullResponseBuf.toString()
                    val finalClean = cleanModelOutput(fullResponse, isFinal = true)
                    if (finalClean.length > lastDisplayed.length) {
                        val tail = finalClean.substring(lastDisplayed.length)
                        lastDisplayed = finalClean
                        if (tail.isNotEmpty()) pendingText.append(tail)
                    } else if (lastDisplayed.isEmpty() && lastThinkingDisplayed.isEmpty() && pendingText.isEmpty() && pendingThinking.isEmpty()) {
                        val fallback = if (fullResponse.isNotBlank()) "(No visible content produced)" else "(Empty response)"
                        pendingText.append(fallback)
                    }

                    flushPending(force = true)

                    val finalResponse = finalClean.ifBlank {
                        if (fullResponse.isNotBlank()) "(No visible content produced)" else "(Empty response)"
                    }

                    withContext(Dispatchers.Main) {
                        isGenerating = false
                        onComplete(
                            GenerationResult(
                                response = finalResponse,
                                tokensPerSecond = instance.getResponseGenerationSpeed(),
                                durationSeconds = duration.inWholeSeconds.toInt(),
                                contextLengthUsed = instance.getContextLengthUsed(),
                            )
                        )
                    }
                } catch (e: CancellationException) {
                    withContext(Dispatchers.Main) { onCancelled() }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { onError(e) }
                } finally {
                    isGenerating = false
                }
            }
        }
    }

    private fun extractThinkingContent(raw: String): String {
        val pairs = listOf("<think>" to "</think>", "<thought>" to "</thought>")
        for ((openTag, closeTag) in pairs) {
            val openIdx = raw.indexOf(openTag)
            if (openIdx >= 0) {
                val afterOpen = openIdx + openTag.length
                val closeIdx = raw.indexOf(closeTag, afterOpen)
                val inner = if (closeIdx >= 0) raw.substring(afterOpen, closeIdx) else raw.substring(afterOpen)
                return inner.trimStart('\r', '\n')
            }
        }
        return ""
    }

    private fun cleanModelOutput(raw: String, isFinal: Boolean): String {
        val withoutThought = if (raw.contains("<thought>")) {
            raw.replace(THOUGHT_CLOSED_REGEX, "").replace(THOUGHT_OPEN_REGEX, "")
        } else {
            raw
        }
        return com.box.gallery.core.BoxEngineBridge.cleanModelOutput(withoutThought, isFinal)
    }

    fun stopGeneration() {
        stateLock.withLock {
            cancelGenerationRequested.set(true)
            generationJob?.cancel()
            isGenerating = false
        }
    }

    fun benchModel(pp: Int = 512, tg: Int = 128, pl: Int = 1, nr: Int = 3): String {
        return if (isModelLoaded.get()) {
            instance.benchModel(pp, tg, pl, nr)
        } else {
            "Model not loaded"
        }
    }

    fun isReady(): Boolean = isModelLoaded.get() && !isGenerating
}
