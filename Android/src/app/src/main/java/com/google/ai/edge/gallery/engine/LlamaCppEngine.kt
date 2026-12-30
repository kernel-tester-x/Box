package com.google.ai.edge.gallery.engine

import android.os.SystemClock
import com.jegly.offlineLLM.smollm.SmolLM
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlin.time.measureTime

/**
 * Box: llama.cpp inference engine wrapper.
 * Backed by Atomic TurboQuant llama.cpp via smollm JNI with 40ms UI token batching.
 */
class LlamaCppEngine {

    companion object {
        private const val UI_FLUSH_INTERVAL_MS = 40L
    }

    private var instance = SmolLM()
    private val stateLock = ReentrantLock()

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
            loadJob?.cancel()

            loadJob = CoroutineScope(Dispatchers.IO).launch {
                try {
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
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        onError(e)
                    }
                }
            }
        }
    }

    fun unloadModel() {
        stateLock.withLock {
            generationJob?.cancel()
            loadJob?.cancel()
            isModelLoaded.set(false)
            isGenerating = false
            try {
                instance.close()
            } catch (_: Exception) {}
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
            generationJob?.cancel()
            isGenerating = false

            CoroutineScope(Dispatchers.IO).launch {
                try {
                    instance.close()
                    instance = SmolLM()
                    instance.load(modelPath, params)

                    if (systemPrompt.isNotBlank()) {
                        instance.addSystemPrompt(systemPrompt)
                    }

                    isModelLoaded.set(true)
                    withContext(Dispatchers.Main) { onSuccess() }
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

            generationJob?.cancel()

            generationJob = CoroutineScope(Dispatchers.Default).launch {
                try {
                    isGenerating = true
                    var fullResponse = ""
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
                            .takeWhile { !shouldStop }
                            .collect { piece ->
                                fullResponse += piece

                                val stopIdx = com.box.gallery.core.BoxEngineBridge.findEarliestStopSequence(fullResponse)
                                if (stopIdx >= 0) {
                                    fullResponse = fullResponse.substring(0, stopIdx)
                                    shouldStop = true
                                    return@collect
                                }

                                val thinkingNow = extractThinkingContent(fullResponse)
                                if (thinkingNow.length > lastThinkingDisplayed.length) {
                                    val thinkDelta = thinkingNow.substring(lastThinkingDisplayed.length)
                                    lastThinkingDisplayed = thinkingNow
                                    if (thinkDelta.isNotEmpty()) pendingThinking.append(thinkDelta)
                                }

                                val displayResponse = cleanModelOutput(fullResponse, isFinal = false)
                                if (displayResponse.length > lastDisplayed.length) {
                                    val delta = displayResponse.substring(lastDisplayed.length)
                                    lastDisplayed = displayResponse
                                    if (delta.isNotEmpty()) pendingText.append(delta)
                                }

                                flushPending(force = false)
                            }
                    }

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
        val withoutThought = raw
            .replace(Regex("<thought>.*?</thought>", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("<thought>.*", RegexOption.DOT_MATCHES_ALL), "")
        return com.box.gallery.core.BoxEngineBridge.cleanModelOutput(withoutThought, isFinal)
    }

    fun stopGeneration() {
        stateLock.withLock {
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
