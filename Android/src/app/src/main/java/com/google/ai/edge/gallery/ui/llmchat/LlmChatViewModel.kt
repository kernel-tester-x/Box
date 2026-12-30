/*
 * Copyright 2025 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.google.ai.edge.gallery.ui.llmchat

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.viewModelScope
import com.google.ai.edge.gallery.data.ConfigKeys
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.data.local.ChatRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.google.ai.edge.gallery.runtime.runtimeHelper
import com.google.ai.edge.gallery.security.SecurityUtils
import com.google.ai.edge.gallery.ui.common.chat.ChatMessageAudioClip
import com.google.ai.edge.gallery.ui.common.chat.ChatMessageError
import com.google.ai.edge.gallery.ui.common.chat.ChatMessageLoading
import com.google.ai.edge.gallery.ui.common.chat.ChatMessageText
import com.google.ai.edge.gallery.ui.common.chat.ChatMessageThinking
import com.google.ai.edge.gallery.ui.common.chat.ChatMessageType
import com.google.ai.edge.gallery.ui.common.chat.ChatMessageWarning
import com.google.ai.edge.gallery.ui.common.chat.ChatSide
import com.google.ai.edge.gallery.ui.common.chat.ChatViewModel
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.ToolProvider
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "AGLlmChatViewModel"

@OptIn(ExperimentalApi::class)
open class LlmChatViewModelBase() : ChatViewModel() {

  // Box: Chat persistence — will be injected by Hilt in concrete subclasses
  override lateinit var chatRepository: ChatRepository
  private var currentConversationId: String? = null
  private val conversationMutex = Mutex()

  private val _currentSystemPrompt = MutableStateFlow("")
  val currentSystemPrompt: StateFlow<String> = _currentSystemPrompt.asStateFlow()

  // Atomic Chat in-chat feature toggles
  private val _thinkingEnabled = MutableStateFlow(false)
  val thinkingEnabled: StateFlow<Boolean> = _thinkingEnabled.asStateFlow()

  private val _reasoningEffort = MutableStateFlow(com.box.gallery.ui.atomic.ReasoningEffort.MEDIUM)
  val reasoningEffort: StateFlow<com.box.gallery.ui.atomic.ReasoningEffort> = _reasoningEffort.asStateFlow()

  private val _webSearchEnabled = MutableStateFlow(false)
  val webSearchEnabled: StateFlow<Boolean> = _webSearchEnabled.asStateFlow()

  fun setThinkingEnabled(enabled: Boolean) { _thinkingEnabled.value = enabled }
  fun setReasoningEffort(effort: com.box.gallery.ui.atomic.ReasoningEffort) { _reasoningEffort.value = effort }
  fun setWebSearchEnabled(enabled: Boolean) { _webSearchEnabled.value = enabled }

  fun getCurrentConversationId(): String? = currentConversationId

  fun observeConversations(): kotlinx.coroutines.flow.Flow<List<com.google.ai.edge.gallery.data.local.entities.Conversation>> =
    if (::chatRepository.isInitialized) chatRepository.getAllConversations()
    else kotlinx.coroutines.flow.flowOf(emptyList())

  fun deleteConversationFromDrawer(conversation: com.google.ai.edge.gallery.data.local.entities.Conversation) {
    if (!::chatRepository.isInitialized) return
    viewModelScope.launch(Dispatchers.IO) {
      runCatching { chatRepository.deleteConversation(conversation) }
    }
  }

  fun setCurrentSystemPrompt(prompt: String) {
    _currentSystemPrompt.value = prompt
  }

  fun updateSystemPrompt(prompt: String) {
    _currentSystemPrompt.value = prompt
    val convId = currentConversationId ?: return
    viewModelScope.launch(Dispatchers.IO) {
      try {
        val conv = chatRepository.getConversationById(convId) ?: return@launch
        chatRepository.updateConversation(conv.copy(systemPrompt = prompt))
      } catch (e: Exception) {
        Log.e(TAG, "Failed to persist system prompt", e)
      }
    }
  }

  suspend fun getConversationById(conversationId: String) =
    chatRepository.getConversationById(conversationId)

  /**
   * Box: Set the current conversation ID for continuing an existing conversation
   */
  fun setCurrentConversationId(conversationId: String) {
    currentConversationId = conversationId
  }

  /**
   * Box: Look up the most recent conversation for a model (for auto-resume).
   */
  suspend fun getLatestConversationForModel(modelName: String): com.google.ai.edge.gallery.data.local.entities.Conversation? {
    return try {
      chatRepository.getLatestConversationForModel(modelName)
    } catch (e: Exception) {
      Log.e(TAG, "Failed to get latest conversation for model", e)
      null
    }
  }

  /**
   * Box: Load conversation history for continuing a conversation
   */
  suspend fun loadConversationHistory(conversationId: String): List<com.google.ai.edge.gallery.data.local.entities.Message>? {
    val repo = chatRepository ?: return null
    return try {
      repo.getMessagesSync(conversationId)
    } catch (e: Exception) {
      Log.e(TAG, "Failed to load conversation history", e)
      null
    }
  }

  /**
   * Box: Persist a user message to the encrypted database.
   */
  private fun persistUserMessage(model: Model, content: String) {
    val repo = chatRepository ?: return
    Log.d(TAG, "Attempting to persist user message for model: ${model.name}")
    viewModelScope.launch(Dispatchers.IO) {
      try {
        // Use Mutex to ensure thread-safe conversation creation
        conversationMutex.withLock {
          // Get or create conversation ID
          val convId = if (currentConversationId == null) {
            Log.d(TAG, "Creating new conversation for model: ${model.name}")
            val conv = repo.createConversation(
              title = content.take(50),
              taskType = "llm_chat",
              modelName = model.name,
              systemPrompt = _currentSystemPrompt.value,
            )
            currentConversationId = conv.id
            Log.d(TAG, "Created conversation with ID: ${conv.id}")
            conv.id
          } else {
            currentConversationId!!
          }
          
          // Now save the message with the guaranteed conversation ID
          try {
            repo.saveMessage(
              conversationId = convId,
              role = "user",
              content = SecurityUtils.sanitizePrompt(content),
            )
            Log.d(TAG, "Successfully persisted user message to conversation: $convId")
          } catch (fkException: android.database.sqlite.SQLiteConstraintException) {
            Log.w(TAG, "Foreign key constraint failed, conversation might not be committed yet. Retrying...", fkException)
            // Retry after a short delay to ensure conversation is committed
            kotlinx.coroutines.delay(100)
            repo.saveMessage(
              conversationId = convId,
              role = "user",
              content = SecurityUtils.sanitizePrompt(content),
            )
            Log.d(TAG, "Successfully persisted user message to conversation on retry: $convId")
          }
        }
      } catch (e: Exception) {
        Log.e(TAG, "Failed to persist user message", e)
      }
    }
  }

  /**
   * Box: Persist an assistant response to the encrypted database.
   */
  private fun persistAssistantMessage(model: Model, content: String, latencyMs: Long = 0) {
    val repo = chatRepository ?: return
    Log.d(TAG, "Attempting to persist assistant message for model: ${model.name}")
    viewModelScope.launch(Dispatchers.IO) {
      try {
        // Use Mutex to ensure thread-safe message saving
        conversationMutex.withLock {
          val convId = currentConversationId
          if (convId == null) {
            Log.w(TAG, "No conversation ID available for assistant message, skipping persistence")
            return@withLock
          }
          
          try {
            repo.saveMessage(
              conversationId = convId,
              role = "assistant",
              content = content,
              latencyMs = latencyMs,
            )
            Log.d(TAG, "Successfully persisted assistant message to conversation: $convId")
          } catch (fkException: android.database.sqlite.SQLiteConstraintException) {
            Log.w(TAG, "Foreign key constraint failed for assistant message, conversation might not be committed yet. Retrying...", fkException)
            // Retry after a short delay to ensure conversation is committed
            kotlinx.coroutines.delay(100)
            repo.saveMessage(
              conversationId = convId,
              role = "assistant",
              content = content,
              latencyMs = latencyMs,
            )
            Log.d(TAG, "Successfully persisted assistant message to conversation on retry: $convId")
          }
        }
      } catch (e: Exception) {
        Log.e(TAG, "Failed to persist assistant message", e)
      }
    }
  }

  fun generateResponse(
    model: Model,
    input: String,
    images: List<Bitmap> = listOf(),
    audioMessages: List<ChatMessageAudioClip> = listOf(),
    onFirstToken: (Model) -> Unit = {},
    onDone: () -> Unit = {},
    onError: (String) -> Unit,
    allowThinking: Boolean = false,
    context: Context? = null,
  ) {
    val accelerator = model.getStringConfigValue(key = ConfigKeys.ACCELERATOR, defaultValue = "")
    viewModelScope.launch(Dispatchers.Default) {
      setInProgress(true)
      setPreparing(true)

      // Box: Persist user message to encrypted DB
      if (input.isNotEmpty()) {
        persistUserMessage(model, input)
      }

      // Loading.
      addMessage(model = model, message = ChatMessageLoading(accelerator = accelerator))

      // Wait for instance to be initialized with bounded timeout & fail-fast on failed init.
      val waitStartMs = System.currentTimeMillis()
      val maxInitWaitMs = 60_000L
      while (model.instance == null) {
        val waitedMs = System.currentTimeMillis() - waitStartMs
        if (!model.initializing && waitedMs > 1_000L) {
          if (getLastMessage(model = model) is ChatMessageLoading) {
            removeLastMessage(model = model)
          }
          setInProgress(false)
          setPreparing(false)
          onError("Model isn't loaded yet. Please reopen the model or switch backend to CPU.")
          return@launch
        }
        if (waitedMs > maxInitWaitMs) {
          if (getLastMessage(model = model) is ChatMessageLoading) {
            removeLastMessage(model = model)
          }
          setInProgress(false)
          setPreparing(false)
          onError("Model load timed out after 60s. Try a smaller model or CPU backend.")
          return@launch
        }
        delay(50)
      }

      // Run inference.
      val audioClips: MutableList<ByteArray> = mutableListOf()
      for (audioMessage in audioMessages) {
        audioClips.add(audioMessage.genByteArrayForWav())
      }

      var firstRun = true
      val start = System.currentTimeMillis()
      val tokenBufferLock = Any()
      val pendingTokens = StringBuilder()
      var lastUiFlushMs = 0L
      val uiFlushIntervalMs = 28L

      fun flushPendingTokens(latencyMs: Float) {
        val chunk =
          synchronized(tokenBufferLock) {
            if (pendingTokens.isEmpty()) return@synchronized ""
            val text = pendingTokens.toString()
            pendingTokens.setLength(0)
            lastUiFlushMs = System.currentTimeMillis()
            text
          }
        if (chunk.isNotEmpty() || latencyMs >= 0f) {
          updateLastTextMessageContentIncrementally(
            model = model,
            partialContent = chunk,
            latencyMs = latencyMs,
          )
        }
      }

      try {
        val resultListener: (String, Boolean, String?) -> Unit =
          { partialResult, done, partialThinkingResult ->
            if (partialResult.startsWith("<ctrl") && !done) {
              // Ignore intermediate control tokens, but never swallow done=true.
            } else {
              // Remove the last message if it is a "loading" message.
              // This will only be done once.
              val lastMessage = getLastMessage(model = model)
              val wasLoading = lastMessage?.type == ChatMessageType.LOADING
              if (wasLoading) {
                removeLastMessage(model = model)
              }

              val thinkingText = if (allowThinking && _thinkingEnabled.value) partialThinkingResult else null
              val isThinking = thinkingText != null && thinkingText.isNotEmpty()
              var currentLastMessage = getLastMessage(model = model)

              // If thinking is enabled, add a thinking message.
              if (isThinking) {
                if (currentLastMessage?.type != ChatMessageType.THINKING) {
                  addMessage(
                    model = model,
                    message =
                      ChatMessageThinking(
                        content = "",
                        inProgress = true,
                        side = ChatSide.AGENT,
                        accelerator = accelerator,
                        hideSenderLabel =
                          currentLastMessage?.type == ChatMessageType.COLLAPSABLE_PROGRESS_PANEL,
                      ),
                  )
                }
                updateLastThinkingMessageContentIncrementally(
                  model = model,
                  partialContent = thinkingText!!,
                )
              } else {
                if (currentLastMessage?.type == ChatMessageType.THINKING) {
                  val thinkingMsg = currentLastMessage as ChatMessageThinking
                  if (thinkingMsg.inProgress) {
                    replaceLastMessage(
                      model = model,
                      message =
                        ChatMessageThinking(
                          content = thinkingMsg.content,
                          inProgress = false,
                          side = thinkingMsg.side,
                          accelerator = thinkingMsg.accelerator,
                          hideSenderLabel = thinkingMsg.hideSenderLabel,
                        ),
                      type = ChatMessageType.THINKING,
                    )
                  }
                }
                currentLastMessage = getLastMessage(model = model)
                if (
                  currentLastMessage?.type != ChatMessageType.TEXT ||
                    currentLastMessage.side != ChatSide.AGENT
                ) {
                  // Add an empty message that will receive streaming results.
                  addMessage(
                    model = model,
                    message =
                      ChatMessageText(
                        content = "",
                        side = ChatSide.AGENT,
                        accelerator = accelerator,
                        hideSenderLabel =
                          currentLastMessage?.type == ChatMessageType.COLLAPSABLE_PROGRESS_PANEL ||
                            currentLastMessage?.type == ChatMessageType.THINKING,
                      ),
                  )
                }

                // Coalesce high-frequency tokens to ~35 Hz UI commits for smooth 120 Hz scrolling,
                // while flushing immediately on first token and completion.
                val nowMs = System.currentTimeMillis()
                val latencyMs: Long = if (done) nowMs - start else -1
                val shouldFlushNow =
                  synchronized(tokenBufferLock) {
                    if (partialResult.isNotEmpty()) {
                      pendingTokens.append(partialResult)
                    }
                    wasLoading || firstRun || done || (nowMs - lastUiFlushMs) >= uiFlushIntervalMs
                  }
                if (shouldFlushNow) {
                  flushPendingTokens(latencyMs = latencyMs.toFloat())
                }
              }

              if (firstRun) {
                firstRun = false
                setPreparing(false)
                onFirstToken(model)
              }

              if (done) {
                val finalLastMessage = getLastMessage(model = model)
                if (finalLastMessage?.type == ChatMessageType.THINKING) {
                  val thinkingMsg = finalLastMessage as ChatMessageThinking
                  if (thinkingMsg.inProgress) {
                    replaceLastMessage(
                      model = model,
                      message =
                        ChatMessageThinking(
                          content = thinkingMsg.content,
                          inProgress = false,
                          side = thinkingMsg.side,
                          accelerator = thinkingMsg.accelerator,
                          hideSenderLabel = thinkingMsg.hideSenderLabel,
                        ),
                      type = ChatMessageType.THINKING,
                    )
                  }
                }
                setInProgress(false)
                onDone()

                // Box: Persist assistant response to encrypted DB
                val assistantMsg = getLastMessageWithTypeAndSide(model, ChatMessageType.TEXT, ChatSide.AGENT)
                if (assistantMsg is ChatMessageText && assistantMsg.content.isNotEmpty()) {
                  persistAssistantMessage(model, assistantMsg.content, assistantMsg.latencyMs.toLong())
                }
              }
            }
          }

        val cleanUpListener: () -> Unit = {
          flushPendingTokens(latencyMs = -1f)
          setInProgress(false)
          setPreparing(false)
        }

        val errorListener: (String) -> Unit = { message ->
          Log.e(TAG, "Error occurred while running inference: $message")
          if (getLastMessage(model = model) is ChatMessageLoading) {
            removeLastMessage(model = model)
          }
          setInProgress(false)
          setPreparing(false)
          onError(message)
        }

        val enableThinking = allowThinking && _thinkingEnabled.value
        val effortName = _reasoningEffort.value.name.lowercase()
        val extraContext = mapOf(
          "enable_thinking" to if (enableThinking) "true" else "false",
          "reasoning_effort" to effortName,
        )

        // Optional Web Search augmentation (strictly respects Box OfflineMode)
        var effectiveInput = input
        if (_webSearchEnabled.value && context != null && input.isNotBlank()) {
          val searchResult = com.box.gallery.ui.atomic.AtomicWebSearchEngine.search(context, input)
          searchResult.onSuccess { results ->
            if (results.isNotEmpty()) {
              addMessage(
                model = model,
                message = com.google.ai.edge.gallery.ui.common.chat.ChatMessageInfo(
                  content = "Web search · ${results.size} sources found"
                ),
              )
              effectiveInput = com.box.gallery.ui.atomic.AtomicWebSearchEngine.buildAugmentedPrompt(input, results)
            } else {
              addMessage(
                model = model,
                message = com.google.ai.edge.gallery.ui.common.chat.ChatMessageInfo(
                  content = "Web search · No results returned, answering locally"
                ),
              )
            }
          }.onFailure { err ->
            addMessage(
              model = model,
              message = com.google.ai.edge.gallery.ui.common.chat.ChatMessageInfo(
                content = err.message ?: "Web search unavailable"
              ),
            )
          }
        }

        // Real Thinking Mode wiring for GGUF models (native /think + universal <think> tags)
        val isGguf = model.downloadFileName.endsWith(".gguf", ignoreCase = true) ||
          model.name.endsWith(".gguf", ignoreCase = true)
        if (isGguf) {
          val lowerName = (model.name + " " + model.downloadFileName).lowercase()
          val isNativeReasoning = model.llmSupportThinking ||
            lowerName.contains("qwen3") ||
            lowerName.contains("deepseek-r1") ||
            lowerName.contains("qwq") ||
            lowerName.contains("think") ||
            lowerName.contains("reason")
          if (!enableThinking) {
            effectiveInput = "/no_think\n$effectiveInput"
          } else {
            effectiveInput = if (isNativeReasoning) {
              when (_reasoningEffort.value) {
                com.box.gallery.ui.atomic.ReasoningEffort.LOW -> "/think\nKeep your reasoning brief.\n$effectiveInput"
                com.box.gallery.ui.atomic.ReasoningEffort.MEDIUM -> "/think\n$effectiveInput"
                com.box.gallery.ui.atomic.ReasoningEffort.HIGH -> "/think\nThink deeply and verify every detail step by step.\n$effectiveInput"
              }
            } else {
              val effortHint = when (_reasoningEffort.value) {
                com.box.gallery.ui.atomic.ReasoningEffort.LOW ->
                  "Briefly reason inside <think>...</think> tags, then give a clear final answer."
                com.box.gallery.ui.atomic.ReasoningEffort.MEDIUM ->
                  "Reason step by step inside <think>...</think> tags before giving your final answer."
                com.box.gallery.ui.atomic.ReasoningEffort.HIGH ->
                  "Think deeply step by step inside <think>...</think> tags, then provide a thorough final answer."
              }
              "$effortHint\n\n$effectiveInput"
            }
          }
        }

        model.runtimeHelper.runInference(
          model = model,
          input = effectiveInput,
          images = images,
          audioClips = audioClips,
          resultListener = resultListener,
          cleanUpListener = cleanUpListener,
          onError = errorListener,
          coroutineScope = viewModelScope,
          extraContext = extraContext,
        )
      } catch (e: Exception) {
        Log.e(TAG, "Error occurred while running inference", e)
        setInProgress(false)
        setPreparing(false)
        onError(e.message ?: "")
      }
    }
  }

  fun stopResponse(model: Model) {
    Log.d(TAG, "Stopping response for model ${model.name}...")
    if (getLastMessage(model = model) is ChatMessageLoading) {
      removeLastMessage(model = model)
    }
    setInProgress(false)
    setPreparing(false)
    model.runtimeHelper.stopResponse(model)
    Log.d(TAG, "Done stopping response")
  }

  fun resetSession(
    task: Task,
    model: Model,
    systemInstruction: Contents? = null,
    tools: List<ToolProvider> = listOf(),
    supportImage: Boolean = false,
    supportAudio: Boolean = false,
    onDone: () -> Unit = {},
    enableConversationConstrainedDecoding: Boolean = false,
  ) {
    viewModelScope.launch(Dispatchers.Default) {
      setIsResettingSession(true)
      clearAllMessages(model = model)
      stopResponse(model = model)

      try {
        var attempt = 0
        while (attempt < 5) {
          try {
            model.runtimeHelper.resetConversation(
              model = model,
              supportImage = supportImage,
              supportAudio = supportAudio,
              systemInstruction = systemInstruction,
              tools = tools,
              enableConversationConstrainedDecoding = enableConversationConstrainedDecoding,
            )
            break
          } catch (e: Exception) {
            attempt++
            Log.w(TAG, "Failed to reset session (attempt $attempt/5)", e)
          }
          delay(200)
        }
      } finally {
        setIsResettingSession(false)
      }
      onDone()
    }
  }

  fun runAgain(
    model: Model,
    message: ChatMessageText,
    onError: (String) -> Unit,
    allowThinking: Boolean = false,
  ) {
    viewModelScope.launch(Dispatchers.Default) {
      // Wait for model to be initialized with bounded timeout.
      val againStartMs = System.currentTimeMillis()
      while (model.instance == null) {
        val waitedMs = System.currentTimeMillis() - againStartMs
        if ((!model.initializing && waitedMs > 1_000L) || waitedMs > 60_000L) {
          onError("Model isn't loaded yet. Please reopen the model before retrying.")
          return@launch
        }
        delay(100)
      }

      // Clone the clicked message and add it.
      addMessage(model = model, message = message.clone())

      // Run inference.
      generateResponse(
        model = model,
        input = message.content,
        onError = onError,
        allowThinking = allowThinking,
      )
    }
  }

  fun handleError(
    context: Context,
    task: Task,
    model: Model,
    modelManagerViewModel: ModelManagerViewModel,
    errorMessage: String,
  ) {
    // Remove the "loading" message.
    if (getLastMessage(model = model) is ChatMessageLoading) {
      removeLastMessage(model = model)
    }

    // Show error message.
    addMessage(model = model, message = ChatMessageError(content = errorMessage))

    // Reset generation flags cleanly; only re-initialize when a live instance errored.
    setInProgress(false)
    setPreparing(false)
    if (model.instance != null) {
      viewModelScope.launch(Dispatchers.Default) {
        modelManagerViewModel.cleanupModel(
          context = context,
          task = task,
          model = model,
          onDone = {
            modelManagerViewModel.initializeModel(context = context, task = task, model = model)
            addMessage(
              model = model,
              message = ChatMessageWarning(content = "Session re-initialized"),
            )
          },
        )
      }
    }
  }
}

@HiltViewModel class LlmChatViewModel @Inject constructor(
  repo: ChatRepository
) : LlmChatViewModelBase() {
  init { chatRepository = repo }
}

@HiltViewModel class LlmAskImageViewModel @Inject constructor(
  repo: ChatRepository
) : LlmChatViewModelBase() {
  init { chatRepository = repo }
}

@HiltViewModel class LlmAskAudioViewModel @Inject constructor(
  repo: ChatRepository
) : LlmChatViewModelBase() {
  init { chatRepository = repo }
}
