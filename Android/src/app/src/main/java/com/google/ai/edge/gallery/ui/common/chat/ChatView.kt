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

package com.google.ai.edge.gallery.ui.common.chat

import android.graphics.Bitmap
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.box.gallery.ui.atomic.AtomicHistoryDrawerOverlay
import com.box.gallery.ui.glass.LocalLiquidBackdrop
import com.google.ai.edge.gallery.ui.home.SettingsDialog
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.ConfigKeys
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.ModelDownloadStatusType
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.ui.common.ModelPageAppBar
import com.google.ai.edge.gallery.ui.modelmanager.ModelInitializationStatusType
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private const val TAG = "AGChatView"

data class SendMessageTrigger(val model: Model, val messages: List<ChatMessage>)

@Composable
fun ChatView(
  task: Task,
  viewModel: ChatViewModel,
  modelManagerViewModel: ModelManagerViewModel,
  onSendMessage: (Model, List<ChatMessage>) -> Unit,
  onRunAgainClicked: (Model, ChatMessage) -> Unit,
  onBenchmarkClicked: (Model, ChatMessage, Int, Int) -> Unit,
  navigateUp: () -> Unit,
  modifier: Modifier = Modifier,
  onResetSessionClicked: (Model) -> Unit = {},
  onStreamImageMessage: (Model, ChatMessageImage) -> Unit = { _, _ -> },
  onStopButtonClicked: (Model) -> Unit = {},
  onSkillClicked: () -> Unit = {},
  showStopButtonInInputWhenInProgress: Boolean = false,
  composableBelowMessageList: @Composable (Model) -> Unit = {},
  showImagePicker: Boolean = false,
  showAudioPicker: Boolean = false,
  emptyStateComposable: @Composable (Model) -> Unit = {},
  aboveInputComposable: @Composable (Model) -> Unit = {},
  allowEditingSystemPrompt: Boolean = false,
  conversationId: String? = null,
  autoResumeConversation: Boolean = true,
  curSystemPrompt: String = "",
  onSystemPromptChanged: (String) -> Unit = {},
  sendMessageTrigger: SendMessageTrigger? = null,
  onBrowseModels: (String) -> Unit = {},
  onOpenConversation: (String, String) -> Unit = { _, _ -> },
  onOpenImagesWorkspace: () -> Unit = {},
) {
  val uiState by viewModel.uiState.collectAsState()
  val modelManagerUiState by modelManagerViewModel.uiState.collectAsState()
  val selectedModel = modelManagerUiState.selectedModel

  val context = LocalContext.current

  LaunchedEffect(conversationId, selectedModel.name) {
    val llmViewModel = viewModel as? com.google.ai.edge.gallery.ui.llmchat.LlmChatViewModelBase
      ?: return@LaunchedEffect
    val existingMessages = llmViewModel.uiState.value.messagesByModel[selectedModel.name]
    if (!existingMessages.isNullOrEmpty()) return@LaunchedEffect

    val convId = if (conversationId != null) {
      conversationId
    } else if (autoResumeConversation) {
      llmViewModel.getLatestConversationForModel(selectedModel.name)?.id
    } else {
      null
    }

    if (convId != null) {
      Log.d(TAG, "Loading conversation history for: $convId (model=${selectedModel.name})")
      val messages = llmViewModel.loadConversationHistory(convId)
      Log.d(TAG, "Loaded ${messages?.size ?: 0} messages")
      messages?.forEach { message ->
        llmViewModel.addMessage(
          selectedModel,
          ChatMessageText(
            content = message.content,
            side = if (message.role == "user") ChatSide.USER else ChatSide.AGENT,
            latencyMs = message.latencyMs.toFloat(),
          ),
        )
      }
      llmViewModel.setCurrentConversationId(convId)
      val conv = llmViewModel.getConversationById(convId)
      if (conv?.systemPrompt?.isNotEmpty() == true) {
        llmViewModel.setCurrentSystemPrompt(conv.systemPrompt)
      }
    } else {
      Log.d(TAG, "No existing conversation for model ${selectedModel.name}, starting fresh")
    }
  }

  var selectedImageIndex by remember { mutableIntStateOf(-1) }
  var allImageViewerImages by remember { mutableStateOf<List<Bitmap>>(listOf()) }
  var showImageViewer by remember { mutableStateOf(false) }
  var showHistoryDrawer by remember { mutableStateOf(false) }
  var showSettingsDialog by remember { mutableStateOf(false) }

  val scope = rememberCoroutineScope()
  var navigatingUp by remember { mutableStateOf(false) }

  val handleNavigateUp = {
    navigatingUp = true
    navigateUp()

    scope.launch(Dispatchers.Default) {
      for (model in task.models) {
        modelManagerViewModel.cleanupModel(context = context, task = task, model = model)
      }
    }
  }

  val curDownloadStatus = modelManagerUiState.modelDownloadStatus[selectedModel.name]
  LaunchedEffect(curDownloadStatus, selectedModel.name) {
    if (!navigatingUp) {
      if (curDownloadStatus?.status == ModelDownloadStatusType.SUCCEEDED) {
        Log.d(TAG, "Initializing model '${selectedModel.name}' from ChatView launched effect")
        modelManagerViewModel.initializeModel(context, task = task, model = selectedModel)
      }
    }
  }

  LaunchedEffect(sendMessageTrigger) {
    sendMessageTrigger?.let { trigger -> onSendMessage(trigger.model, trigger.messages) }
  }

  BackHandler {
    if (showHistoryDrawer) {
      showHistoryDrawer = false
      return@BackHandler
    }
    val modelInitializationStatus =
      modelManagerUiState.modelInitializationStatus[selectedModel.name]
    val isModelInitializing =
      modelInitializationStatus?.status == ModelInitializationStatusType.INITIALIZING
    if (!isModelInitializing && !uiState.inProgress) {
      handleNavigateUp()
    }
  }

  val chatBackdrop = rememberLayerBackdrop()

  CompositionLocalProvider(LocalLiquidBackdrop provides chatBackdrop) {
    Box(
      modifier = modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .semantics {}
    ) {
      val curModelDownloadStatus = modelManagerUiState.modelDownloadStatus[selectedModel.name]

      composableBelowMessageList(selectedModel)

      Column(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
          targetState = curModelDownloadStatus?.status == ModelDownloadStatusType.SUCCEEDED,
          label = "chat_download_content",
        ) { targetState ->
          when (targetState) {
            true ->
              ChatPanel(
                modelManagerViewModel = modelManagerViewModel,
                task = task,
                selectedModel = selectedModel,
                viewModel = viewModel,
                innerPadding = PaddingValues(top = 68.dp),
                navigateUp = navigateUp,
                onSendMessage = { model, messages -> onSendMessage(model, messages) },
                onRunAgainClicked = onRunAgainClicked,
                onBenchmarkClicked = onBenchmarkClicked,
                onStreamImageMessage = onStreamImageMessage,
                onStreamEnd = { averageFps ->
                  viewModel.addMessage(
                    model = selectedModel,
                    message =
                      ChatMessageInfo(
                        content = "Live camera session ended. Average FPS: $averageFps"
                      ),
                  )
                },
                onStopButtonClicked = { onStopButtonClicked(selectedModel) },
                onImageSelected = { bitmaps, selectedBitmapIndex ->
                  selectedImageIndex = selectedBitmapIndex
                  allImageViewerImages = bitmaps
                  showImageViewer = true
                },
                onSkillClicked = onSkillClicked,
                modifier = Modifier.fillMaxSize(),
                showStopButtonInInputWhenInProgress = showStopButtonInInputWhenInProgress,
                showImagePicker = showImagePicker,
                showAudioPicker = showAudioPicker,
                emptyStateComposable = emptyStateComposable,
                aboveInputComposable = aboveInputComposable,
                onBrowseModels = onBrowseModels,
              )
            false ->
              Box(modifier = Modifier.fillMaxSize().statusBarsPadding().padding(top = 68.dp).navigationBarsPadding()) {
                ModelDownloadStatusInfoPanel(
                  model = selectedModel,
                  task = task,
                  modelManagerViewModel = modelManagerViewModel,
                )
              }
          }
        }
      }

      // Floating Liquid Glass Top Bar refracting live chat content underneath.
      Box(
        modifier = Modifier
          .align(Alignment.TopCenter)
          .fillMaxWidth(),
      ) {
        ModelPageAppBar(
          task = task,
          model = selectedModel,
          modelManagerViewModel = modelManagerViewModel,
          canShowResetSessionButton = task.id != BuiltInTaskId.LLM_CHAT,
          isResettingSession = uiState.isResettingSession,
          inProgress = uiState.inProgress,
          modelPreparing = uiState.preparing,
          onResetSessionClicked = onResetSessionClicked,
          onConfigChanged = { old, new ->
            val filteredOld = old.toMutableMap()
            val filteredNew = new.toMutableMap()
            if (task.id != BuiltInTaskId.LLM_TINY_GARDEN) {
              filteredOld.remove(ConfigKeys.RESET_CONVERSATION_TURN_COUNT.label)
              filteredNew.remove(ConfigKeys.RESET_CONVERSATION_TURN_COUNT.label)
            }
            viewModel.addConfigChangedMessage(
              oldConfigValues = filteredOld,
              newConfigValues = filteredNew,
              model = selectedModel,
            )
          },
          onBackClicked = { handleNavigateUp() },
          onModelSelected = { prevModel, curModel ->
            if (prevModel.name != curModel.name) {
              modelManagerViewModel.cleanupModel(context = context, task = task, model = prevModel)
            }
            modelManagerViewModel.selectModel(model = curModel)
          },
          allowEditingSystemPrompt = allowEditingSystemPrompt,
          curSystemPrompt = curSystemPrompt,
          onSystemPromptChanged = onSystemPromptChanged,
          onBrowseModels = { onBrowseModels("") },
          onMenuClicked = if (task.id == BuiltInTaskId.LLM_CHAT) {
            { showHistoryDrawer = true }
          } else null,
        )
      }

      // Atomic Chat History slide-over drawer (LLM_CHAT only)
      if (task.id == BuiltInTaskId.LLM_CHAT) {
        val llmViewModel = viewModel as? com.google.ai.edge.gallery.ui.llmchat.LlmChatViewModelBase
        val drawerConversations by (
          llmViewModel?.observeConversations()
            ?: remember { kotlinx.coroutines.flow.flowOf(emptyList()) }
        ).collectAsState(initial = emptyList())

        AtomicHistoryDrawerOverlay(
          visible = showHistoryDrawer,
          conversations = drawerConversations,
          activeConversationId = llmViewModel?.getCurrentConversationId(),
          onDismiss = { showHistoryDrawer = false },
          onNewChat = {
            showHistoryDrawer = false
            onResetSessionClicked(selectedModel)
          },
          onSelectConversation = { conv ->
            showHistoryDrawer = false
            onOpenConversation(conv.modelName.ifEmpty { selectedModel.name }, conv.id)
          },
          onDeleteConversation = { conv ->
            llmViewModel?.deleteConversationFromDrawer(conv)
          },
          onImagesClicked = {
            showHistoryDrawer = false
            onOpenImagesWorkspace()
          },
          onSettingsClicked = {
            showHistoryDrawer = false
            showSettingsDialog = true
          },
        )
      }

      if (showSettingsDialog) {
        SettingsDialog(
          curThemeOverride = modelManagerViewModel.readThemeOverride(),
          modelManagerViewModel = modelManagerViewModel,
          onDismissed = { showSettingsDialog = false },
        )
      }

      // Full-screen Image Viewer.
      AnimatedVisibility(
        visible = showImageViewer,
        enter = slideInVertically(initialOffsetY = { fullHeight -> fullHeight }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { fullHeight -> fullHeight }) + fadeOut(),
      ) {
        val pagerState =
          rememberPagerState(
            pageCount = { allImageViewerImages.size },
            initialPage = selectedImageIndex,
          )
        Box(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
          HorizontalPager(
            state = pagerState,
            userScrollEnabled = true,
            modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.95f)),
          ) { page ->
            allImageViewerImages[page].let { image ->
              ZoomableImage(
                bitmap = image.asImageBitmap(),
                pagerState = pagerState,
                modifier = Modifier.fillMaxSize(),
              )
            }
          }

          IconButton(
            onClick = { showImageViewer = false },
            colors =
              IconButtonDefaults.iconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant
              ),
            modifier = Modifier.offset(x = (-8).dp, y = 8.dp).align(Alignment.TopEnd),
          ) {
            Icon(
              Icons.Rounded.Close,
              contentDescription = stringResource(R.string.cd_close_image_viewer_icon),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}
