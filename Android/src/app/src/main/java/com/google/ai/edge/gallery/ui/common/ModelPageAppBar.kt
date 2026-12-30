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

package com.google.ai.edge.gallery.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ShortText
import androidx.compose.material.icons.rounded.MapsUgc
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.box.gallery.ui.glass.LiquidGlassIconButton
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.ConfigKeys
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.ModelDownloadStatusType
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.data.convertValueToTargetType
import com.google.ai.edge.gallery.ui.modelmanager.ModelInitializationStatusType
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelPageAppBar(
  task: Task,
  model: Model,
  modelManagerViewModel: ModelManagerViewModel,
  onBackClicked: () -> Unit,
  onModelSelected: (prev: Model, cur: Model) -> Unit,
  inProgress: Boolean,
  modelPreparing: Boolean,
  modifier: Modifier = Modifier,
  isResettingSession: Boolean = false,
  onResetSessionClicked: (Model) -> Unit = {},
  canShowResetSessionButton: Boolean = false,
  hideModelSelector: Boolean = false,
  useThemeColor: Boolean = false,
  onConfigChanged: (oldConfigValues: Map<String, Any>, newConfigValues: Map<String, Any>) -> Unit =
    { _, _ ->
    },
  allowEditingSystemPrompt: Boolean = false,
  curSystemPrompt: String = "",
  onSystemPromptChanged: (String) -> Unit = {},
  onBrowseModels: () -> Unit = {},
  onMenuClicked: (() -> Unit)? = null,
) {
  var showConfigDialog by remember { mutableStateOf(false) }
  val modelManagerUiState by modelManagerViewModel.uiState.collectAsState()
  val context = LocalContext.current
  val curDownloadStatus = modelManagerUiState.modelDownloadStatus[model.name]
  val modelInitializationStatus = modelManagerUiState.modelInitializationStatus[model.name]
  val isModelInitializing =
    modelInitializationStatus?.status == ModelInitializationStatusType.INITIALIZING
  val isModelInitialized =
    modelInitializationStatus?.status == ModelInitializationStatusType.INITIALIZED
  val isModelError =
    modelInitializationStatus?.status == ModelInitializationStatusType.ERROR

  CenterAlignedTopAppBar(
    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
      containerColor = Color.Transparent,
      scrolledContainerColor = Color.Transparent,
    ),
    title = {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        if (hideModelSelector) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            val tintColor =
              if (useThemeColor) MaterialTheme.colorScheme.onSurface
              else getTaskIconColor(task = task)
            Icon(
              task.icon ?: ImageVector.vectorResource(task.iconVectorResourceId!!),
              tint = tintColor,
              modifier = Modifier.size(20.dp),
              contentDescription = null,
            )
            Text(task.label, style = MaterialTheme.typography.titleMedium, color = tintColor)
          }
        } else {
          val enableModelPickerChip = !isModelInitializing && !inProgress
          ModelPickerChip(
            enabled = enableModelPickerChip,
            task = task,
            initialModel = model,
            modelManagerViewModel = modelManagerViewModel,
            onModelSelected = onModelSelected,
            onBrowseModels = onBrowseModels,
          )
        }
      }
    },
    modifier = modifier.padding(horizontal = 8.dp),
    navigationIcon = {
      if (onMenuClicked != null) {
        LiquidGlassIconButton(
          onClick = onMenuClicked,
          enabled = !inProgress,
          contentDescription = "Chat history",
        ) {
          Icon(
            imageVector = androidx.compose.material.icons.Icons.AutoMirrored.Rounded.ShortText,
            contentDescription = null,
            modifier = Modifier.size(22.dp),
          )
        }
      } else {
        val enableBackButton = !isModelInitializing && !inProgress
        LiquidGlassIconButton(
          onClick = onBackClicked,
          enabled = enableBackButton,
          contentDescription = stringResource(R.string.cd_navigate_back_icon),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
          )
        }
      }
    },
    actions = {
      val downloadSucceeded = curDownloadStatus?.status == ModelDownloadStatusType.SUCCEEDED
      val showConfigButton = model.configs.isNotEmpty() && downloadSucceeded
      val showResetSessionButton = canShowResetSessionButton && downloadSucceeded

      Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (showConfigButton) {
          val enableConfigButton =
            !isModelInitializing && !inProgress && (isModelInitialized || isModelError)
          LiquidGlassIconButton(
            onClick = { showConfigDialog = true },
            enabled = enableConfigButton,
            contentDescription = stringResource(R.string.cd_model_settings_icon),
            size = 40.dp,
          ) {
            Icon(
              imageVector = Icons.Rounded.Tune,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
          }
        }
        if (showResetSessionButton) {
          if (isResettingSession) {
            Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
              CircularProgressIndicator(
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                strokeWidth = 2.dp,
                modifier = Modifier.size(18.dp),
              )
            }
          } else {
            val enableResetButton =
              !isModelInitializing && !modelPreparing && !inProgress && isModelInitialized
            LiquidGlassIconButton(
              onClick = { onResetSessionClicked(model) },
              enabled = enableResetButton,
              contentDescription = stringResource(R.string.cd_reset_session_icon),
              size = 40.dp,
            ) {
              Icon(
                imageVector = Icons.Rounded.MapsUgc,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }
      }
    },
  )

  if (showConfigDialog) {
    val modelConfigs = model.configs.toMutableList()
    if (task.id != BuiltInTaskId.LLM_TINY_GARDEN) {
      modelConfigs.removeIf { it.key == ConfigKeys.RESET_CONVERSATION_TURN_COUNT }
    }
    if (!task.allowThinking() || task.id == BuiltInTaskId.LLM_CHAT) {
      modelConfigs.removeIf { it.key == ConfigKeys.ENABLE_THINKING }
    }
    if (task.id == BuiltInTaskId.LLM_CHAT) {
      modelConfigs.removeIf { it.key == ConfigKeys.ACCELERATOR }
    }
    ConfigDialog(
      title = "Configurations",
      configs = modelConfigs,
      initialValues = model.configValues,
      onDismissed = { showConfigDialog = false },
      onOk = { curConfigValues, oldSystemPrompt, newSystemPrompt ->
        showConfigDialog = false

        var same = true
        var needReinitialization = false
        for (config in modelConfigs) {
          val key = config.key.label
          val oldValue =
            convertValueToTargetType(
              value = model.configValues.getValue(key),
              valueType = config.valueType,
            )
          val newValue =
            convertValueToTargetType(
              value = curConfigValues.getValue(key),
              valueType = config.valueType,
            )
          if (oldValue != newValue) {
            same = false
            if (config.needReinitialization) {
              needReinitialization = true
            }
            break
          }
        }
        if (same) {
          if (newSystemPrompt != oldSystemPrompt) {
            onSystemPromptChanged(newSystemPrompt)
          }
          return@ConfigDialog
        }

        val oldConfigValues = model.configValues
        model.prevConfigValues = oldConfigValues
        model.configValues = curConfigValues
        modelManagerViewModel.updateConfigValuesUpdateTrigger()

        if (!task.handleModelConfigChangesInTask) {
          if (needReinitialization) {
            modelManagerViewModel.initializeModel(
              context = context,
              task = task,
              model = model,
              force = true,
              onDone = {
                if (oldSystemPrompt != newSystemPrompt) {
                  onSystemPromptChanged(newSystemPrompt)
                }
              },
            )
          }
          onConfigChanged(oldConfigValues, model.configValues)
        }
      },
      showSystemPromptEditorTab = allowEditingSystemPrompt,
      defaultSystemPrompt = task.defaultSystemPrompt,
      curSystemPrompt = curSystemPrompt,
      showKvCompression = model.downloadFileName.endsWith(".gguf", ignoreCase = true),
      onKvCompressionChanged = {
        modelManagerViewModel.initializeModel(
          context = context,
          task = task,
          model = model,
          force = true,
        )
      },
    )
  }
}
