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
 * Backed by Atomic TurboQuant llama.cpp via smollm JNI with O(1) incremental token streaming
 * and immediate first-token UI flush (16ms steady-state batching).
 * All native calls (load, generate, reset, close) are strictly serialized on a single
 * dedicated thread so they never race (preventing SIGSEGV).
 */
class LlamaCppEngine {

    companion object {
        private const val UI_FLUSH_INTERVAL_MS = 16L
        private const val STOP_TAIL_WINDOW = 64
        private val THOUGHT_CLOSED_REGEX = Regex("<thought>.*?</thought>", RegexOption.DOT_MATCHES_ALL)
        private val THOUGHT_OPEN_REGEX = Regex("<thought>.*", RegexOption.DOT_MATCHES_ALL)
        private val STOP_SEQUENCES = arrayOf("<|im_end|>", "<|eot_id|>", "<|endoftext|>", "<|im_start|>")
        private val PARTIAL_CONTROL_PREFIXES = arrayOf("<|", "<think", "</think", "<thought", "</thought", "<turn|", "<end_of_turn")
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

    /** O(1) tail-window check for stop sequences (avoids O(N^2) full-string copies & JNI calls per token). */
    private fun findStopInTail(buf: StringBuilder): Int {
        val start = (buf.length - STOP_TAIL_WINDOW).coerceAtLeast(0)
        val tail = buf.substring(start)
        var best = -1
        for (seq in STOP_SEQUENCES) {
            val idx = tail.indexOf(seq)
            if (idx >= 0 && (best < 0 || idx < best)) best = idx
        }
        return if (best >= 0) start + best else -1
    }

    /** Length of any trailing partial control-tag prefix so tags never flash before completing. */
    private fun trailingPartialTagLen(text: CharSequence): Int {
        val len = text.length
        var hold = 0
        for (tag in PARTIAL_CONTROL_PREFIXES) {
            val maxK = minOf(tag.length - 1, len)
            for (k in maxK downTo 1) {
                var matches = true
                for (i in 0 until k) {
                    if (text[len - k + i] != tag[i]) {
                        matches = false
                        break
                    }
                }
                if (matches) {
                    if (k > hold) hold = k
                    break
                }
            }
        }
        return hold
    }

    fun generateResponse(
        query: String,
        thinkingEnabled: Boolean = true,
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
                    // Normal foreground priority (nice 0) so Android EAS schedules decode on big P-cores
                    // instead of demoting to slow LITTLE E-cores, while still staying below RenderThread (-4).
                    runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_FOREGROUND) }
                    isGenerating = true
                    val fullResponseBuf = StringBuilder(512)
                    val pendingText = StringBuilder(128)
                    val pendingThinking = StringBuilder(128)
                    var lastFlushMs = 0L
                    var emittedFirstVisible = false

                    // O(1) incremental streaming parser state (zero full-string scans per token)
                    var inThinking = false
                    var activeCloseTag = ""
                    var leadingTrimmed = false
                    var thinkingLeadingTrimmed = false
                    val scanBuf = StringBuilder(64)

                    suspend fun flushPending(force: Boolean = false) {
                        val now = SystemClock.uptimeMillis()
                        if (!force && emittedFirstVisible && now - lastFlushMs < UI_FLUSH_INTERVAL_MS) return
                        val thinkChunk = if (pendingThinking.isNotEmpty()) {
                            pendingThinking.toString().also { pendingThinking.setLength(0) }
                        } else ""
                        val textChunk = if (pendingText.isNotEmpty()) {
                            pendingText.toString().also { pendingText.setLength(0) }
                        } else ""
                        if (thinkChunk.isNotEmpty() || textChunk.isNotEmpty()) {
                            lastFlushMs = now
                            emittedFirstVisible = true
                            withContext(Dispatchers.Main) {
                                if (thinkChunk.isNotEmpty()) onThinkingToken(thinkChunk)
                                if (textChunk.isNotEmpty()) onToken(textChunk)
                            }
                        }
                    }

                    var shouldStop = false
                    var displayedLength = 0

                    val duration = measureTime {
                        instance.getResponseAsFlow(query)
                            .takeWhile { !shouldStop && !cancelGenerationRequested.get() }
                            .collect { piece ->
                                if (piece.isEmpty()) return@collect
                                fullResponseBuf.append(piece)

                                val stopIdx = findStopInTail(fullResponseBuf)
                                if (stopIdx >= 0) {
                                    fullResponseBuf.setLength(stopIdx)
                                    shouldStop = true
                                    return@collect
                                }

                                scanBuf.append(piece)
                                // Drain scanBuf incrementally through <think>/<thought> state machine
                                while (scanBuf.isNotEmpty()) {
                                    val cur = scanBuf.toString()
                                    if (inThinking) {
                                        val closeIdx = cur.indexOf(activeCloseTag)
                                        if (closeIdx >= 0) {
                                            var chunk = cur.substring(0, closeIdx)
                                            if (!thinkingLeadingTrimmed) {
                                                chunk = chunk.trimStart('\r', '\n')
                                                if (chunk.isNotEmpty()) thinkingLeadingTrimmed = true
                                            }
                                            if (thinkingEnabled && chunk.isNotEmpty()) pendingThinking.append(chunk)
                                            scanBuf.delete(0, closeIdx + activeCloseTag.length)
                                            inThinking = false
                                            activeCloseTag = ""
                                        } else {
                                            val hold = trailingPartialTagLen(cur)
                                            val emitLen = cur.length - hold
                                            if (emitLen > 0) {
                                                var chunk = cur.substring(0, emitLen)
                                                if (!thinkingLeadingTrimmed) {
                                                    chunk = chunk.trimStart('\r', '\n')
                                                    if (chunk.isNotEmpty()) thinkingLeadingTrimmed = true
                                                }
                                                if (thinkingEnabled && chunk.isNotEmpty()) pendingThinking.append(chunk)
                                                scanBuf.delete(0, emitLen)
                                            }
                                            break
                                        }
                                    } else {
                                        // Strip any stray closing </think> or </thought> tag so raw tags never leak into visible output
                                        val strayCloseThink = cur.indexOf("</think>")
                                        val strayCloseThought = cur.indexOf("</thought>")
                                        val strayIdx = when {
                                            strayCloseThink >= 0 && strayCloseThought >= 0 -> minOf(strayCloseThink, strayCloseThought)
                                            strayCloseThink >= 0 -> strayCloseThink
                                            else -> strayCloseThought
                                        }
                                        val thinkIdx = cur.indexOf("<think>")
                                        val thoughtIdx = cur.indexOf("<thought>")
                                        val openIdx = when {
                                            thinkIdx >= 0 && thoughtIdx >= 0 -> minOf(thinkIdx, thoughtIdx)
                                            thinkIdx >= 0 -> thinkIdx
                                            else -> thoughtIdx
                                        }
                                        if (strayIdx >= 0 && (openIdx < 0 || strayIdx < openIdx)) {
                                            if (strayIdx > 0) {
                                                var chunk = cur.substring(0, strayIdx)
                                                if (!leadingTrimmed) {
                                                    chunk = chunk.trimStart()
                                                    if (chunk.isNotEmpty()) leadingTrimmed = true
                                                }
                                                if (chunk.isNotEmpty()) {
                                                    pendingText.append(chunk)
                                                    displayedLength += chunk.length
                                                }
                                            }
                                            val strayLen = if (strayIdx == strayCloseThought) "</thought>".length else "</think>".length
                                            scanBuf.delete(0, strayIdx + strayLen)
                                            leadingTrimmed = false
                                        } else if (openIdx >= 0) {
                                            if (openIdx > 0) {
                                                var chunk = cur.substring(0, openIdx)
                                                if (!leadingTrimmed) {
                                                    chunk = chunk.trimStart()
                                                    if (chunk.isNotEmpty()) leadingTrimmed = true
                                                }
                                                if (chunk.isNotEmpty()) {
                                                    pendingText.append(chunk)
                                                    displayedLength += chunk.length
                                                }
                                            }
                                            val isThought = (openIdx == thoughtIdx)
                                            val openLen = if (isThought) "<thought>".length else "<think>".length
                                            activeCloseTag = if (isThought) "</thought>" else "</think>"
                                            scanBuf.delete(0, openIdx + openLen)
                                            inThinking = true
                                            thinkingLeadingTrimmed = false
                                        } else {
                                            val hold = trailingPartialTagLen(cur)
                                            val emitLen = cur.length - hold
                                            if (emitLen > 0) {
                                                var chunk = cur.substring(0, emitLen)
                                                if (!leadingTrimmed) {
                                                    chunk = chunk.trimStart()
                                                    if (chunk.isNotEmpty()) leadingTrimmed = true
                                                }
                                                if (chunk.isNotEmpty()) {
                                                    pendingText.append(chunk)
                                                    displayedLength += chunk.length
                                                }
                                                scanBuf.delete(0, emitLen)
                                            }
                                            break
                                        }
                                    }
                                }

                                flushPending(force = false)
                            }
                    }

                    if (cancelGenerationRequested.get()) {
                        withContext(Dispatchers.Main) { onCancelled() }
                        return@launch
                    }

                    // Flush any remaining non-tag characters held in scanBuf at EOG
                    if (!inThinking && scanBuf.isNotEmpty()) {
                        var tail = scanBuf.toString()
                        if (!leadingTrimmed) {
                            tail = tail.trimStart()
                            if (tail.isNotEmpty()) leadingTrimmed = true
                        }
                        if (tail.isNotEmpty()) {
                            pendingText.append(tail)
                            displayedLength += tail.length
                        }
                        scanBuf.setLength(0)
                    }

                    val fullResponse = fullResponseBuf.toString()
                    val finalClean = cleanModelOutput(fullResponse, isFinal = true)
                    if (displayedLength == 0 && pendingText.isEmpty() && pendingThinking.isEmpty()) {
                        val fallback = finalClean.ifBlank {
                            if (fullResponse.isNotBlank()) "(No visible content produced)" else "(Empty response)"
                        }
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
