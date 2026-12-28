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

package com.google.ai.edge.gallery.ui.modelmanager

// import androidx.compose.ui.tooling.preview.Preview
// import com.google.ai.edge.gallery.ui.preview.PreviewModelManagerViewModel
// import com.google.ai.edge.gallery.ui.preview.TASK_TEST1
// import com.google.ai.edge.gallery.ui.theme.GalleryTheme

import androidx.compose.ui.platform.LocalContext

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.automirrored.outlined.NoteAdd
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import com.box.gallery.ui.glass.RoundedRectangle
import com.box.gallery.ui.glass.glass
import com.box.gallery.ui.glass.pressable
import com.box.gallery.ui.theme.Candy
import com.box.gallery.ui.theme.clear
import com.google.ai.edge.gallery.proto.ImportedModel
import kotlinx.coroutines.launch
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.ui.common.ClickableLink
import com.google.ai.edge.gallery.ui.common.RevealingText
import com.google.ai.edge.gallery.ui.common.TaskIcon
import com.google.ai.edge.gallery.ui.common.getTaskBgColor
import com.google.ai.edge.gallery.ui.common.getTaskBgGradientColors
import com.google.ai.edge.gallery.ui.common.modelitem.ModelItem
import com.google.ai.edge.gallery.ui.common.rememberDelayedAnimationProgress
import com.google.ai.edge.gallery.ui.theme.bodyLargeNarrow
import com.google.ai.edge.gallery.ui.theme.headlineLargeMedium

private const val TAG = "AGModelList"
private val CONTENT_ANIMATION_OFFSET = 16.dp
private const val ANIMATION_INIT_DELAY = 80L
private const val TASK_DESCRIPTION_SECTION_ANIMATION_START = 400
private const val MODEL_LIST_ANIMATION_START = TASK_DESCRIPTION_SECTION_ANIMATION_START + 150
private const val DEFAULT_ANIMATION_DURATION = 700
private const val TASK_ICON_ANIMATION_DURATION = 1100

/** The list of models in the model manager. */
@Composable
fun ModelList(
  task: Task,
  modelManagerViewModel: ModelManagerViewModel,
  contentPadding: PaddingValues,
  enableAnimation: Boolean,
  onModelClicked: (Model) -> Unit,
  onBenchmarkClicked: (Model) -> Unit,
  modifier: Modifier = Modifier,
) {
  // This is just to update "models" list when task.updateTrigger is updated so that the UI can
  // be properly updated.
  val models by
    remember(task) {
      derivedStateOf {
        val trigger = task.updateTrigger.value
        if (trigger >= 0) {
          task.models.toList().filter { !it.imported }
        } else {
          listOf()
        }
      }
    }
  val importedModels by
    remember(task) {
      derivedStateOf {
        val trigger = task.updateTrigger.value
        if (trigger >= 0) {
          task.models.toList().filter { it.imported }
        } else {
          listOf()
        }
      }
    }

  val listState = rememberLazyListState()

  val taskIconProgress =
    if (!enableAnimation) 1f
    else
      rememberDelayedAnimationProgress(
        initialDelay = ANIMATION_INIT_DELAY,
        animationDurationMs = TASK_ICON_ANIMATION_DURATION,
        animationLabel = "task icon",
      )

  val taskLabelProgress =
    if (!enableAnimation) 1f
    else
      rememberDelayedAnimationProgress(
        initialDelay = ANIMATION_INIT_DELAY + 300,
        animationDurationMs = TASK_ICON_ANIMATION_DURATION,
        animationLabel = "task label",
      )

  val descriptionProgress =
    if (!enableAnimation) 1f
    else
      rememberDelayedAnimationProgress(
        initialDelay = ANIMATION_INIT_DELAY + TASK_DESCRIPTION_SECTION_ANIMATION_START,
        animationDurationMs = DEFAULT_ANIMATION_DURATION,
        animationLabel = "description",
      )

  val modelListProgress =
    if (!enableAnimation) 1f
    else
      rememberDelayedAnimationProgress(
        initialDelay = ANIMATION_INIT_DELAY + MODEL_LIST_ANIMATION_START,
        animationDurationMs = DEFAULT_ANIMATION_DURATION,
        animationLabel = "model_list",
      )
  val modelItemExpandedStates = remember { mutableStateMapOf<String, Boolean>() }

  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }
  var showUnsupportedFileTypeDialog by remember { mutableStateOf(false) }
  var showUnsupportedWebModelDialog by remember { mutableStateOf(false) }
  val selectedLocalModelFileUri = remember { mutableStateOf<Uri?>(null) }
  val selectedImportedModelInfo = remember { mutableStateOf<ImportedModel?>(null) }
  var showImportDialog by remember { mutableStateOf(false) }
  var showImportingDialog by remember { mutableStateOf(false) }

  val filePickerLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
      if (result.resultCode == android.app.Activity.RESULT_OK) {
        result.data?.data?.let { uri ->
          val fileName = getModelListFileName(context = context, uri = uri)
          if (
            fileName != null &&
              !fileName.endsWith(".task", ignoreCase = true) &&
              !fileName.endsWith(".litertlm", ignoreCase = true) &&
              !fileName.endsWith(".gguf", ignoreCase = true)
          ) {
            showUnsupportedFileTypeDialog = true
          } else if (fileName != null && fileName.lowercase().contains("-web")) {
            showUnsupportedWebModelDialog = true
          } else {
            selectedLocalModelFileUri.value = uri
            showImportDialog = true
          }
        }
      }
    }

  val bgColor = clear.canvas
  Box(
    contentAlignment = Alignment.BottomEnd,
    modifier = Modifier.background(color = bgColor),
  ) {
    LazyColumn(
      modifier = modifier.padding(horizontal = 16.dp),
      contentPadding =
        PaddingValues(
          top = contentPadding.calculateTopPadding() + 18.dp,
          bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
      verticalArrangement = Arrangement.spacedBy(10.dp),
      state = listState,
    ) {
      // Task header area.
      item(key = "taskHeader") {
        Spacer(modifier = Modifier.height(4.dp))
        Column(
          verticalArrangement = Arrangement.spacedBy(8.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
        ) {
          // Task icon.
          TaskIcon(task = task, width = 64.dp, animationProgress = taskIconProgress)

          // Task name.
          Box(
            modifier =
              Modifier.offset(x = (20f * (1f - taskIconProgress)).dp).semantics {
                contentDescription = task.label
              }
          ) {
            RevealingText(
              text = task.label,
              style =
                headlineLargeMedium.copy(
                  brush = Brush.linearGradient(getTaskBgGradientColors(task = task))
                ),
              textAlign = TextAlign.Center,
              animationProgress = taskIconProgress,
            )
            RevealingText(
              text = task.label,
              style = headlineLargeMedium,
              textAlign = TextAlign.Center,
              animationProgress = taskLabelProgress,
            )
          }

          // Experimental pill
          if (task.experimental) {
            Box(modifier = Modifier.fillMaxWidth()) {
              Surface(
                shape = CircleShape, // This creates the "pill" effect
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier =
                  Modifier.align(Alignment.Center).graphicsLayer {
                    alpha = descriptionProgress
                    translationY = (CONTENT_ANIMATION_OFFSET * (1 - descriptionProgress)).toPx()
                  },
              ) {
                Text(
                  text = stringResource(R.string.model_list_experimental_label),
                  style = bodyLargeNarrow.copy(fontWeight = FontWeight.Bold),
                  modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                )
              }
            }
          }

          // Description.
          Text(
            task.description,
            textAlign = TextAlign.Center,
            style = bodyLargeNarrow,
            modifier =
              Modifier.graphicsLayer {
                alpha = descriptionProgress
                translationY = (CONTENT_ANIMATION_OFFSET * (1 - descriptionProgress)).toPx()
              },
          )

          // Urls.
          if (task.docUrl.isNotEmpty() || task.sourceCodeUrl.isNotEmpty()) {
            Box(
              modifier =
                Modifier.padding(vertical = 8.dp).graphicsLayer {
                  alpha = descriptionProgress
                  translationY = (CONTENT_ANIMATION_OFFSET * (1 - descriptionProgress)).toPx()
                }
            ) {
              Column(
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                if (task.docUrl.isNotEmpty()) {
                  ClickableLink(
                    url = task.docUrl,
                    linkText = "API Documentation",
                    icon = Icons.Outlined.Description,
                  )
                }
                if (task.sourceCodeUrl.isNotEmpty()) {
                  ClickableLink(
                    url = task.sourceCodeUrl,
                    linkText = "Example code",
                    icon = Icons.Outlined.Code,
                  )
                }
              }
            }
          }

          // Models available.
          val resources = LocalContext.current.resources
          Text(
            resources.getQuantityString(
              R.plurals.model_list_number_of_models_available,
              models.size + importedModels.size,
              models.size + importedModels.size,
            ),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodyMedium,
            modifier =
              Modifier.alpha(0.6f).graphicsLayer {
                alpha = descriptionProgress * 0.6f
                translationY = (CONTENT_ANIMATION_OFFSET * (1 - descriptionProgress)).toPx()
              },
          )
        }
      }

      // Import Local Model card right inside AI Chat / task model manager
      item(key = "importLocalModelCard") {
        val importShape = RoundedRectangle(24.dp)
        val importWash =
          if (clear.dark) Color(0xFF21201E).copy(alpha = 0.86f)
          else Color(0xFFFFFFFF).copy(alpha = 0.90f)
        Row(
          modifier =
            Modifier.fillMaxWidth()
              .padding(bottom = 6.dp)
              .pressable(
                onClick = {
                  val intent =
                    Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                      addCategory(Intent.CATEGORY_OPENABLE)
                      type = "*/*"
                      putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
                    }
                  filePickerLauncher.launch(intent)
                },
                shape = importShape,
                lightweight = true,
              )
              .clip(importShape)
              .background(importWash)
              .border(
                0.5.dp,
                Brush.verticalGradient(
                  listOf(
                    if (clear.dark) Color(0xFFF4F3EE).copy(alpha = 0.08f) else Color(0xFF191816).copy(alpha = 0.06f),
                    Color.Transparent,
                  )
                ),
                importShape,
              )
              .padding(horizontal = 16.dp, vertical = 14.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Box(
            modifier =
              Modifier.size(40.dp)
                .clip(RoundedRectangle(14.dp))
                .background(Candy.Terracotta.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
          ) {
            Icon(
              Icons.AutoMirrored.Outlined.NoteAdd,
              contentDescription = null,
              tint = Candy.Terracotta,
              modifier = Modifier.size(20.dp),
            )
          }
          Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
              text = "Import local model",
              color = clear.ink,
              style = MaterialTheme.typography.titleMedium,
            )
            Text(
              text = "Load .gguf, .task, or .litertlm from your phone",
              color = clear.inkSoft,
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }
      }

      // Title for recommended models.
      if (!models.isEmpty())
        item(key = "recommendedModelsTitle") {
          Text(
            stringResource(R.string.model_list_recommended_models_title),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelLarge,
            modifier =
              Modifier.padding(horizontal = 16.dp, vertical = 8.dp).graphicsLayer {
                alpha = modelListProgress
                translationY = (CONTENT_ANIMATION_OFFSET * (1 - modelListProgress)).toPx()
              },
          )
        }

      // List of models within a task.
      items(items = models, key = { it.name }, contentType = { "model_item" }) { model ->
        val expanded = modelItemExpandedStates.getOrDefault(model.name, null)
        ModelItem(
          model = model,
          task = task,
          modelManagerViewModel = modelManagerViewModel,
          onModelClicked = onModelClicked,
          onBenchmarkClicked = onBenchmarkClicked,
          expanded = expanded,
          onExpanded = { modelItemExpandedStates[model.name] = it },
          modifier =
            Modifier.graphicsLayer {
              alpha = modelListProgress
              translationY = (CONTENT_ANIMATION_OFFSET * (1 - modelListProgress)).toPx()
            },
        )
      }

      // Title for imported models.
      if (importedModels.isNotEmpty()) {
        item(key = "importedModelsTitle") {
          Text(
            stringResource(R.string.model_list_imported_models_title),
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelLarge,
            modifier =
              Modifier.padding(horizontal = 16.dp)
                .padding(top = 32.dp, bottom = 8.dp)
                .graphicsLayer {
                  alpha = modelListProgress
                  translationY = (CONTENT_ANIMATION_OFFSET * (1 - modelListProgress)).toPx()
                },
          )
        }
      }

      // List of imported models within a task.
      items(items = importedModels, key = { it.name }, contentType = { "model_item" }) { model ->
        Box {
          ModelItem(
            model = model,
            task = task,
            modelManagerViewModel = modelManagerViewModel,
            onModelClicked = onModelClicked,
            onBenchmarkClicked = onBenchmarkClicked,
            modifier =
              Modifier.graphicsLayer {
                alpha = modelListProgress
                translationY = (CONTENT_ANIMATION_OFFSET * (1 - modelListProgress)).toPx()
              },
          )
        }
      }
    }

    // Eased top scrim so scrolled task icons and titles fade cleanly below the status bar.
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .height(contentPadding.calculateTopPadding() + 10.dp)
          .background(
            Brush.verticalGradient(
              colorStops = arrayOf(
                0.00f to bgColor,
                0.55f to bgColor.copy(alpha = 0.90f),
                0.82f to bgColor.copy(alpha = 0.42f),
                1.00f to Color.Transparent,
              )
            )
          )
          .align(Alignment.TopCenter)
    )

    // Gradient overlay at the bottom.
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .height(contentPadding.calculateBottomPadding())
          .background(
            Brush.verticalGradient(
              colors = listOf(Color.Transparent, bgColor)
            )
          )
          .align(Alignment.BottomCenter)
    )

    SnackbarHost(
      hostState = snackbarHostState,
      modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
    )
  }

  if (showImportDialog) {
    selectedLocalModelFileUri.value?.let { uri ->
      ModelImportDialog(
        uri = uri,
        onDismiss = { showImportDialog = false },
        onDone = { info ->
          selectedImportedModelInfo.value = info
          showImportDialog = false
          showImportingDialog = true
        },
      )
    }
  }

  if (showImportingDialog) {
    selectedLocalModelFileUri.value?.let { uri ->
      selectedImportedModelInfo.value?.let { info ->
        ModelImportingDialog(
          uri = uri,
          info = info,
          onDismiss = { showImportingDialog = false },
          onDone = {
            modelManagerViewModel.addImportedLlmModel(info = it)
            showImportingDialog = false
            scope.launch { snackbarHostState.showSnackbar("Model imported successfully") }
          },
        )
      }
    }
  }

  if (showUnsupportedFileTypeDialog) {
    AlertDialog(
      icon = {
        Icon(
          Icons.Rounded.Error,
          contentDescription = stringResource(R.string.cd_error),
          tint = MaterialTheme.colorScheme.error,
        )
      },
      onDismissRequest = { showUnsupportedFileTypeDialog = false },
      title = { Text("Unsupported file type") },
      text = { Text("Only \".task\", \".litertlm\", or \".gguf\" file types are supported.") },
      confirmButton = {
        Button(onClick = { showUnsupportedFileTypeDialog = false }) {
          Text(stringResource(R.string.ok))
        }
      },
    )
  }

  if (showUnsupportedWebModelDialog) {
    AlertDialog(
      icon = {
        Icon(
          Icons.Rounded.Error,
          contentDescription = stringResource(R.string.cd_error),
          tint = MaterialTheme.colorScheme.error,
        )
      },
      onDismissRequest = { showUnsupportedWebModelDialog = false },
      title = { Text("Unsupported model type") },
      text = { Text("Looks like the model is a web-only model and is not supported by the app.") },
      confirmButton = {
        Button(onClick = { showUnsupportedWebModelDialog = false }) {
          Text(stringResource(R.string.ok))
        }
      },
    )
  }
}

private fun getModelListFileName(context: Context, uri: Uri): String? {
  if (uri.scheme == "content") {
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
      if (cursor.moveToFirst()) {
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (nameIndex != -1) {
          return cursor.getString(nameIndex)
        }
      }
    }
  } else if (uri.scheme == "file") {
    return uri.lastPathSegment
  }
  return null
}

// @Preview(showBackground = true)
// @Composable
// fun ModelListPreview() {
//   val context = LocalContext.current

//   GalleryTheme {
//     ModelList(
//       task = TASK_TEST1,
//       modelManagerViewModel = PreviewModelManagerViewModel(context = context),
//       onModelClicked = {},
//       contentPadding = PaddingValues(all = 16.dp),
//     )
//   }
// }
