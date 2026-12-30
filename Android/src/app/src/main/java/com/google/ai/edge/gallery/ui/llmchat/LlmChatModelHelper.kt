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
import com.google.ai.edge.gallery.common.cleanUpMediapipeTaskErrorMessage
import com.google.ai.edge.gallery.data.Accelerator
import com.google.ai.edge.gallery.data.ConfigKeys
import com.google.ai.edge.gallery.data.DEFAULT_MAX_TOKEN
import com.google.ai.edge.gallery.data.DEFAULT_TEMPERATURE
import com.google.ai.edge.gallery.data.DEFAULT_TOPK
import com.google.ai.edge.gallery.data.DEFAULT_TOPP
import com.google.ai.edge.gallery.data.DEFAULT_VISION_ACCELERATOR
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.runtime.CleanUpListener
import com.google.ai.edge.gallery.runtime.LlmModelHelper
import com.google.ai.edge.gallery.runtime.ResultListener
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.ExperimentalApi
import com.google.ai.edge.litertlm.ExperimentalFlags
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ToolProvider
import java.io.ByteArrayOutputStream
import java.util.concurrent.CancellationException
import kotlinx.coroutines.CoroutineScope

private const val TAG = "AGLlmChatModelHelper"

data class LlmModelInstance(
  val engine: Engine,
  var conversation: Conversation,
  var systemInstruction: Contents? = null,
  var tools: List<ToolProvider> = emptyList(),
  var enableConversationConstrainedDecoding: Boolean = false,
  var samplerConfig: SamplerConfig? = null,
  var lastEnableThinking: Boolean? = null,
  val history: MutableList<Message> = mutableListOf(),
)

object LlmChatModelHelper : LlmModelHelper {
  // Indexed by model name.
  private val cleanUpListeners: MutableMap<String, CleanUpListener> = mutableMapOf()

  @OptIn(ExperimentalApi::class) // opt-in experimental flags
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
    // Prepare options.
    val maxTokens =
      model.getIntConfigValue(key = ConfigKeys.MAX_TOKENS, defaultValue = DEFAULT_MAX_TOKEN)
    val topK = model.getIntConfigValue(key = ConfigKeys.TOPK, defaultValue = DEFAULT_TOPK)
    val topP = model.getFloatConfigValue(key = ConfigKeys.TOPP, defaultValue = DEFAULT_TOPP)
    val temperature =
      model.getFloatConfigValue(key = ConfigKeys.TEMPERATURE, defaultValue = DEFAULT_TEMPERATURE)
    val accelerator =
      model.getStringConfigValue(key = ConfigKeys.ACCELERATOR, defaultValue = Accelerator.GPU.label)
    val visionAccelerator =
      model.getStringConfigValue(
        key = ConfigKeys.VISION_ACCELERATOR,
        defaultValue = DEFAULT_VISION_ACCELERATOR.label,
      )
    val visionBackend =
      when (visionAccelerator) {
        Accelerator.CPU.label -> Backend.CPU()
        Accelerator.GPU.label -> Backend.GPU()
        Accelerator.NPU.label, Accelerator.TPU.label ->
          Backend.NPU(nativeLibraryDir = context.applicationInfo.nativeLibraryDir)
        else -> Backend.GPU()
      }
    val shouldEnableImage = supportImage
    val shouldEnableAudio = supportAudio
    val preferredBackend =
      when (accelerator) {
        Accelerator.CPU.label -> Backend.CPU()
        Accelerator.GPU.label -> Backend.GPU()
        Accelerator.NPU.label, Accelerator.TPU.label ->
          Backend.NPU(nativeLibraryDir = context.applicationInfo.nativeLibraryDir)
        else -> Backend.CPU()
      }
    Log.d(TAG, "Preferred backend: $preferredBackend")

    val modelPath = model.getPath(context = context)
    val engineConfig =
      EngineConfig(
        modelPath = modelPath,
        backend = preferredBackend,
        visionBackend = if (shouldEnableImage) visionBackend else null, // must be GPU for Gemma 3n
        audioBackend = if (shouldEnableAudio) Backend.CPU() else null, // must be CPU for Gemma 3n
        maxNumTokens = maxTokens,
        cacheDir =
          if (modelPath.startsWith("/data/local/tmp")) {
            context.getExternalFilesDir(null)?.absolutePath
          } else {
            val baseCache = context.codeCacheDir ?: context.cacheDir
            java.io.File(baseCache, "litert_lm_cache").apply { mkdirs() }.absolutePath
          },
      )

    // Create an instance of LiteRT LM engine and conversation.
    // Lower thread priority during heavy model/shader loading so the Android UI thread never hits ANR.
    val prevPriority =
      try {
        android.os.Process.getThreadPriority(android.os.Process.myTid())
      } catch (_: Throwable) {
        android.os.Process.THREAD_PRIORITY_DEFAULT
      }
    try {
      try {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
      } catch (_: Throwable) {}
      val engine = Engine(engineConfig)
      engine.initialize()

      ExperimentalFlags.enableConversationConstrainedDecoding =
        enableConversationConstrainedDecoding
      val samplerConfig =
        if (preferredBackend is Backend.NPU) {
          null
        } else {
          SamplerConfig(
            topK = topK,
            topP = topP.toDouble(),
            temperature = temperature.toDouble(),
          )
        }
      val conversation =
        engine.createConversation(
          ConversationConfig(
            samplerConfig = samplerConfig,
            systemInstruction = systemInstruction,
            tools = tools,
          )
        )
      ExperimentalFlags.enableConversationConstrainedDecoding = false
      model.instance =
        LlmModelInstance(
          engine = engine,
          conversation = conversation,
          systemInstruction = systemInstruction,
          tools = tools,
          enableConversationConstrainedDecoding = enableConversationConstrainedDecoding,
          samplerConfig = samplerConfig,
        )
    } catch (e: Exception) {
      onDone(cleanUpMediapipeTaskErrorMessage(e.message ?: "Unknown error"))
      return
    } finally {
      try {
        android.os.Process.setThreadPriority(prevPriority)
      } catch (_: Throwable) {}
    }
    onDone("")
  }

  @OptIn(ExperimentalApi::class) // opt-in experimental flags
  override fun resetConversation(
    model: Model,
    supportImage: Boolean,
    supportAudio: Boolean,
    systemInstruction: Contents?,
    tools: List<ToolProvider>,
    enableConversationConstrainedDecoding: Boolean,
  ) {
    try {
      Log.d(TAG, "Resetting conversation for model '${model.name}'")

      val instance = model.instance as LlmModelInstance? ?: return
      instance.conversation.close()

      val engine = instance.engine
      val topK = model.getIntConfigValue(key = ConfigKeys.TOPK, defaultValue = DEFAULT_TOPK)
      val topP = model.getFloatConfigValue(key = ConfigKeys.TOPP, defaultValue = DEFAULT_TOPP)
      val temperature =
        model.getFloatConfigValue(key = ConfigKeys.TEMPERATURE, defaultValue = DEFAULT_TEMPERATURE)
      val shouldEnableImage = supportImage
      val shouldEnableAudio = supportAudio
      Log.d(TAG, "Enable image: $shouldEnableImage, enable audio: $shouldEnableAudio")

      val accelerator =
        model.getStringConfigValue(
          key = ConfigKeys.ACCELERATOR,
          defaultValue = Accelerator.GPU.label,
        )
      ExperimentalFlags.enableConversationConstrainedDecoding =
        enableConversationConstrainedDecoding
      val samplerConfig =
        if (accelerator == Accelerator.NPU.label) {
          null
        } else {
          SamplerConfig(
            topK = topK,
            topP = topP.toDouble(),
            temperature = temperature.toDouble(),
          )
        }
      val newConversation =
        engine.createConversation(
          ConversationConfig(
            samplerConfig = samplerConfig,
            systemInstruction = systemInstruction,
            tools = tools,
          )
        )
      ExperimentalFlags.enableConversationConstrainedDecoding = false
      instance.conversation = newConversation
      instance.systemInstruction = systemInstruction
      instance.tools = tools
      instance.enableConversationConstrainedDecoding = enableConversationConstrainedDecoding
      instance.samplerConfig = samplerConfig
      instance.lastEnableThinking = null
      instance.history.clear()

      Log.d(TAG, "Resetting done")
    } catch (e: Exception) {
      Log.d(TAG, "Failed to reset conversation", e)
    }
  }

  override fun cleanUp(model: Model, onDone: () -> Unit) {
    if (model.instance == null) {
      return
    }

    val instance = model.instance as LlmModelInstance

    try {
      instance.conversation.close()
    } catch (e: Exception) {
      Log.e(TAG, "Failed to close the conversation: ${e.message}")
    }

    try {
      instance.engine.close()
    } catch (e: Exception) {
      Log.e(TAG, "Failed to close the engine: ${e.message}")
    }

    val onCleanUp = cleanUpListeners.remove(model.name)
    if (onCleanUp != null) {
      onCleanUp()
    }
    model.instance = null

    onDone()
    Log.d(TAG, "Clean up done.")
  }

  override fun stopResponse(model: Model) {
    val instance = model.instance as? LlmModelInstance ?: return
    instance.conversation.cancelProcess()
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
    val instance = model.instance as? LlmModelInstance
    if (instance == null) {
      onError("LlmModelInstance is not initialized.")
      return
    }

    // Set listener.
    if (!cleanUpListeners.containsKey(model.name)) {
      cleanUpListeners[model.name] = cleanUpListener
    }

    val enableThinking: Boolean? =
      extraContext?.get("enable_thinking")?.let { it.equals("true", ignoreCase = true) }
    val prevEnableThinking = instance.lastEnableThinking
    var didRecreate = false
    if (enableThinking != null && prevEnableThinking != null && prevEnableThinking != enableThinking) {
      try {
        recreateConversationForThinking(instance, enableThinking)
        didRecreate = true
      } catch (e: Exception) {
        Log.e(TAG, "Failed to recreate conversation for enable_thinking=$enableThinking", e)
      }
    }
    if (enableThinking != null) {
      instance.lastEnableThinking = enableThinking
    }

    val conversation = instance.conversation

    val contents = mutableListOf<Content>()
    for (image in images) {
      contents.add(Content.ImageBytes(image.toPngByteArray()))
    }
    for (audioClip in audioClips) {
      contents.add(Content.AudioBytes(audioClip))
    }
    // add the text after image and audio for the accurate last token
    if (input.trim().isNotEmpty()) {
      contents.add(Content.Text(input))
    }

    val userContents = Contents.of(contents)
    val assistantReply = StringBuilder()
    var loggedThoughtChunk = false

    Log.d(
      TAG,
      "sendMessageAsync enable_thinking=$enableThinking (prev=$prevEnableThinking, recreated=$didRecreate, history=${instance.history.size})",
    )

    conversation.sendMessageAsync(
      userContents,
      object : MessageCallback {
        override fun onMessage(message: Message) {
          val textChunk = message.toString()
          val thoughtChunk = message.channels["thought"]
          if (textChunk.isNotEmpty()) {
            assistantReply.append(textChunk)
          }
          if (!loggedThoughtChunk && !thoughtChunk.isNullOrEmpty()) {
            loggedThoughtChunk = true
            Log.d(
              TAG,
              "Thought channel active (${thoughtChunk.length} chars) enable_thinking=$enableThinking recreated=$didRecreate",
            )
          }
          resultListener(textChunk, false, thoughtChunk)
        }

        override fun onDone() {
          if (contents.isNotEmpty()) {
            synchronized(instance.history) {
              instance.history.add(Message.user(userContents))
              if (assistantReply.isNotEmpty()) {
                instance.history.add(Message.model(assistantReply.toString()))
              }
            }
          }
          resultListener("", true, null)
        }

        override fun onError(throwable: Throwable) {
          if (throwable is CancellationException) {
            Log.i(TAG, "The inference is cancelled.")
            resultListener("", true, null)
          } else {
            Log.e(TAG, "onError", throwable)
            onError("Error: ${throwable.message}")
          }
        }
      },
      buildMap<String, Any> {
        extraContext?.forEach { (k, v) ->
          when {
            v.equals("true", ignoreCase = true) -> put(k, true)
            v.equals("false", ignoreCase = true) -> put(k, false)
            else -> put(k, v)
          }
        }
      },
    )
  }

  @OptIn(ExperimentalApi::class)
  private fun recreateConversationForThinking(instance: LlmModelInstance, enableThinking: Boolean) {
    val replayMessages = synchronized(instance.history) { instance.history.toList() }
    try {
      instance.conversation.close()
    } catch (e: Exception) {
      Log.w(TAG, "Ignoring close error during thinking-mode conversation rebuild: ${e.message}")
    }
    ExperimentalFlags.enableConversationConstrainedDecoding =
      instance.enableConversationConstrainedDecoding
    val newConversation =
      instance.engine.createConversation(
        ConversationConfig(
          samplerConfig = instance.samplerConfig,
          systemInstruction = instance.systemInstruction,
          initialMessages = replayMessages,
          tools = instance.tools,
        )
      )
    ExperimentalFlags.enableConversationConstrainedDecoding = false
    instance.conversation = newConversation
    instance.lastEnableThinking = enableThinking
    Log.d(
      TAG,
      "Recreated LiteRT-LM conversation for enable_thinking=$enableThinking (replayed ${replayMessages.size} history messages)",
    )
  }

  private fun Bitmap.toPngByteArray(): ByteArray {
    val stream = ByteArrayOutputStream()
    this.compress(Bitmap.CompressFormat.PNG, 100, stream)
    return stream.toByteArray()
  }
}
