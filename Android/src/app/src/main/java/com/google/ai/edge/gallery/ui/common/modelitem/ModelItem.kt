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

package com.google.ai.edge.gallery.ui.common.modelitem

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.box.gallery.ui.glass.RoundedRectangle
import com.box.gallery.ui.glass.pressable
import com.box.gallery.ui.theme.clear
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.ModelDownloadStatusType
import com.google.ai.edge.gallery.data.RuntimeType
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.ui.common.MarkdownText
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel

/**
 * Composable function to display a model item in the model manager list.
 * Optimized for smooth 120 Hz LazyColumn scrolling without per-item SharedTransitionLayout overhead.
 */
@Composable
fun ModelItem(
  model: Model,
  task: Task?,
  modelManagerViewModel: ModelManagerViewModel,
  onModelClicked: (Model) -> Unit,
  onBenchmarkClicked: (Model) -> Unit,
  modifier: Modifier = Modifier,
  expanded: Boolean? = null,
  showDeleteButton: Boolean = true,
  canExpand: Boolean = true,
  showBenchmarkButton: Boolean = false,
  onExpanded: (Boolean) -> Unit = {},
) {
  val downloadStatusFlow = remember(model.name, modelManagerViewModel) {
    modelManagerViewModel.uiState
      .map { it.modelDownloadStatus[model.name] }
      .distinctUntilChanged()
  }
  val downloadStatus by downloadStatusFlow.collectAsState(
    initial = modelManagerViewModel.uiState.value.modelDownloadStatus[model.name]
  )

  val isBestOverall = remember(model.name, task?.id) {
    model.bestForTaskIds.contains(task?.id ?: "")
  }
  var isExpanded by remember(model.name) { mutableStateOf(expanded ?: isBestOverall) }

  val isDownloadFailed = downloadStatus?.status == ModelDownloadStatusType.FAILED
  val isAicore = model.runtimeType == RuntimeType.AICORE

  val isDark = clear.dark
  val cardShape = remember { RoundedRectangle(24.dp) }
  val cardWash = remember(isDark) {
    if (isDark) Color(0xFF21201E).copy(alpha = 0.84f)
    else Color(0xFFFFFFFF).copy(alpha = 0.88f)
  }
  val borderBrush = remember(isDark) {
    Brush.verticalGradient(
      listOf(
        if (isDark) Color(0xFFF4F3EE).copy(alpha = 0.08f) else Color(0xFF191816).copy(alpha = 0.06f),
        Color.Transparent,
      )
    )
  }

  var boxModifier =
    modifier
      .fillMaxWidth()
      .clip(cardShape)
      .background(cardWash)
      .border(0.5.dp, borderBrush, cardShape)
  boxModifier =
    if (canExpand) {
      boxModifier.pressable(
        onClick = {
          if (!model.imported) {
            isExpanded = !isExpanded
            onExpanded(isExpanded)
          } else if (!showBenchmarkButton) {
            onModelClicked(model)
          }
        },
        shape = cardShape,
        lightweight = true,
      )
    } else {
      boxModifier
    }

  Box(modifier = boxModifier) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Box(
        modifier = Modifier.semantics { isTraversalGroup = true },
        contentAlignment = Alignment.CenterStart,
      ) {
        ModelNameAndStatus(
          model = model,
          task = task,
          downloadStatus = downloadStatus,
          isExpanded = isExpanded,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.Top, modifier = Modifier.align(Alignment.TopEnd)) {
          if (model.localFileRelativeDirPathOverride.isEmpty()) {
            DeleteModelButton(
              model = model,
              modelManagerViewModel = modelManagerViewModel,
              downloadStatus = downloadStatus,
              modifier = Modifier.offset(y = (-12).dp, x = if (model.imported) 12.dp else 0.dp),
              showDeleteButton = showDeleteButton && !isAicore,
            )
          }
          if (!model.imported) {
            Icon(
              if (isExpanded) Icons.Rounded.UnfoldLess else Icons.Rounded.UnfoldMore,
              contentDescription =
                stringResource(
                  if (isExpanded) R.string.cd_collapse_icon else R.string.cd_expand_icon
                ),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.alpha(0.6f),
            )
          }
        }
      }

      AnimatedVisibility(
        visible = isExpanded && (model.info.isNotEmpty() || (isAicore && isDownloadFailed)),
        enter = fadeIn(tween(180, easing = FastOutSlowInEasing)) + expandVertically(tween(220, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(140, easing = FastOutSlowInEasing)) + shrinkVertically(tween(180, easing = FastOutSlowInEasing)),
      ) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
          if (model.info.isNotEmpty()) {
            MarkdownText(
              model.info,
              smallFontSize = true,
              textColor = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(top = 12.dp),
            )
          }
          if (isAicore && isDownloadFailed) {
            AICoreAccessPanel()
          }
        }
      }

      DownloadModelPanel(
        task = task,
        model = model,
        downloadStatus = downloadStatus,
        modifier = Modifier.padding(top = if (isExpanded) 12.dp else 0.dp),
        modelManagerViewModel = modelManagerViewModel,
        isExpanded = isExpanded,
        onTryItClicked = { onModelClicked(model) },
        onBenchmarkClicked = { onBenchmarkClicked(model) },
        showBenchmarkButton = showBenchmarkButton,
      )
    }
  }
}
