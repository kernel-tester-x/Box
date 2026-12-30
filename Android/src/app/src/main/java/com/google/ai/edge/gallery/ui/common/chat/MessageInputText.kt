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

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.util.Log
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.camera.core.CameraControl
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlipCameraAndroid
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.common.AudioClip
import com.google.ai.edge.gallery.common.convertWavToMonoWithMaxSeconds
import com.google.ai.edge.gallery.common.decodeSampledBitmapFromUri
import com.google.ai.edge.gallery.common.rotateBitmap
import com.google.ai.edge.gallery.data.MAX_AUDIO_CLIP_COUNT
import com.google.ai.edge.gallery.data.MAX_IMAGE_COUNT
import com.google.ai.edge.gallery.data.MAX_IMAGE_COUNT_AI_CORE
import com.google.ai.edge.gallery.data.RuntimeType
import com.google.ai.edge.gallery.data.SAMPLE_RATE
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.ui.common.getTaskIconColor
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.AutoAwesome
import com.box.gallery.ui.atomic.AtomicAddToChatSheet
import com.box.gallery.ui.atomic.ReasoningEffort
import com.box.gallery.ui.glass.Capsule
import com.box.gallery.ui.glass.flatWash
import com.box.gallery.ui.glass.glass
import com.box.gallery.ui.theme.ClearType
import com.google.ai.edge.gallery.data.BuiltInTaskId
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lightbulb
import com.box.gallery.ui.glass.pressable
import com.box.gallery.ui.theme.Candy
import com.box.gallery.ui.theme.clear
import com.box.gallery.ui.glass.GlassStyle
import com.box.gallery.ui.glass.liquidGlassSurface
import com.google.ai.edge.gallery.ui.theme.bodyLargeNarrow
import java.io.FileInputStream
import java.util.concurrent.Executors
import android.provider.OpenableColumns
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "AGMessageInputText"

/**
 * Composable function to display a text input field for composing chat messages.
 *
 * This function renders a row containing a text field for message input and a send button. It
 * handles message composition, input validation, and sending messages.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageInputText(
  task: Task,
  modelManagerViewModel: ModelManagerViewModel,
  curMessage: String,
  isResettingSession: Boolean,
  inProgress: Boolean,
  imageCount: Int,
  audioClipMessageCount: Int,
  modelInitializing: Boolean,
  @StringRes textFieldPlaceHolderRes: Int,
  onValueChanged: (String) -> Unit,
  onSendMessage: (List<ChatMessage>) -> Unit,
  modelPreparing: Boolean = false,
  onOpenPromptTemplatesClicked: () -> Unit = {},
  onStopButtonClicked: () -> Unit = {},
  onSetAudioRecorderVisible: (visible: Boolean) -> Unit = {},
  onAmplitudeChanged: (Int) -> Unit,
  onSkillsClicked: () -> Unit = {},
  onPickedImagesChanged: (List<Bitmap>) -> Unit = {},
  onPickedAudioClipsChanged: (List<AudioClip>) -> Unit = {},
  showPromptTemplatesInMenu: Boolean = false,
  showSkillsPicker: Boolean = false,
  showImagePicker: Boolean = false,
  showAudioPicker: Boolean = false,
  showStopButtonWhenInProgress: Boolean = false,
  onImageLimitExceeded: () -> Unit = {},
  showDocumentPicker: Boolean = false,
  onBrowseModels: (String) -> Unit = {},
  thinkingEnabled: Boolean = true,
  reasoningEffort: ReasoningEffort = ReasoningEffort.MEDIUM,
  webSearchEnabled: Boolean = false,
  onThinkingToggle: (Boolean) -> Unit = {},
  onReasoningEffortChange: (ReasoningEffort) -> Unit = {},
  onWebSearchToggle: (Boolean) -> Unit = {},
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val scope = rememberCoroutineScope()
  val modelManagerUiState by modelManagerViewModel.uiState.collectAsState()
  var showAddContentMenu by remember { mutableStateOf(false) }
  var showTextInputHistorySheet by remember { mutableStateOf(false) }
  var showCameraCaptureBottomSheet by remember { mutableStateOf(false) }
  val cameraCaptureSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var showAudioRecorder by remember { mutableStateOf(false) }
  val audioRecorderSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var pickedImages by remember { mutableStateOf<List<Bitmap>>(listOf()) }
  var pickedAudioClips by remember { mutableStateOf<List<AudioClip>>(listOf()) }
  var hasFrontCamera by remember { mutableStateOf(false) }
  val sensorObserver = remember { SensorObserver(context) }
  var pendingDocument by remember { mutableStateOf<Pair<String, String>?>(null) }

  val updatePickedImages: (List<Bitmap>) -> Unit = { bitmaps ->
    val isAiCore = modelManagerUiState.selectedModel.runtimeType == RuntimeType.AICORE
    var limit = MAX_IMAGE_COUNT
    if (isAiCore) {
      limit = MAX_IMAGE_COUNT_AI_CORE
    }
    val maxAllowedForThisMessage = (limit - imageCount).coerceAtLeast(0)

    val combinedSize = pickedImages.size + bitmaps.size
    val withinLimit = combinedSize <= maxAllowedForThisMessage

    pickedImages =
      if (withinLimit) {
        pickedImages + bitmaps
      } else {
        if (isAiCore) {
          scope.launch(Dispatchers.Main) { onImageLimitExceeded() }
        }
        (pickedImages + bitmaps).take(maxAllowedForThisMessage)
      }
  }

  val updatePickedAudioClips: (List<AudioClip>) -> Unit = { audioDataList ->
    val maxAllowedForThisMessage = (MAX_AUDIO_CLIP_COUNT - audioClipMessageCount).coerceAtLeast(0)

    val combinedSize = pickedAudioClips.size + audioDataList.size
    val withinLimit = combinedSize <= maxAllowedForThisMessage

    pickedAudioClips =
      if (withinLimit) {
        pickedAudioClips + audioDataList
      } else {
        (pickedAudioClips + audioDataList).take(maxAllowedForThisMessage)
      }
  }

  LaunchedEffect(Unit) { checkFrontCamera(context = context, callback = { hasFrontCamera = it }) }

  LaunchedEffect(pickedImages) { onPickedImagesChanged(pickedImages) }

  LaunchedEffect(pickedAudioClips) { onPickedAudioClipsChanged(pickedAudioClips) }

  // Permission request when taking picture.
  val takePicturePermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
      permissionGranted ->
      if (permissionGranted) {
        showAddContentMenu = false
        showCameraCaptureBottomSheet = true
      }
    }

  val handleClickRecordAudioClip = {
    showAddContentMenu = false
    showAudioRecorder = true
    onSetAudioRecorderVisible(true)
  }

  // Permission request when recording audio clips.
  val recordAudioClipsPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
      permissionGranted ->
      if (permissionGranted) {
        handleClickRecordAudioClip()
      }
    }

  // Registers a photo picker activity launcher in single-select mode.
  val pickMedia =
    rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
      // Callback is invoked after the user selects media items or closes the
      // photo picker.
      if (uris.isNotEmpty()) {
        scope.launch(Dispatchers.IO) {
          handleImagesSelected(
            context = context,
            uris = uris,
            onImagesSelected = { bitmaps -> updatePickedImages(bitmaps) },
          )
        }
      }
    }

  val pickWav =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
      if (result.resultCode == android.app.Activity.RESULT_OK) {
        result.data?.data?.let { uri ->
          Log.d(TAG, "Picked wav file: $uri")
          scope.launch(Dispatchers.IO) {
            handleAudioWavSelected(
              context = context,
              uri = uri,
              onAudioSelected = { audioClip ->
                updatePickedAudioClips(
                  listOf(
                    AudioClip(audioData = audioClip.audioData, sampleRate = audioClip.sampleRate)
                  )
                )
              },
            )
          }
        }
      } else {
        Log.d(TAG, "Wav picking cancelled.")
      }
    }

  val pickDocument =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
      if (result.resultCode == android.app.Activity.RESULT_OK) {
        result.data?.data?.let { uri ->
          scope.launch(Dispatchers.IO) {
            val doc = try { readDocumentContent(context, uri) } catch (e: Exception) { null }
            withContext(Dispatchers.Main) { pendingDocument = doc }
          }
        }
      }
    }

  DisposableEffect(lifecycleOwner) {
    lifecycleOwner.lifecycle.addObserver(sensorObserver)
    onDispose { lifecycleOwner.lifecycle.removeObserver(sensorObserver) }
  }

  Column {
    if (task.id == BuiltInTaskId.LLM_CHAT && (webSearchEnabled || !thinkingEnabled)) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (webSearchEnabled) {
          Row(
            modifier = Modifier
              .clip(Capsule)
              .background(Candy.Sky.copy(alpha = 0.18f))
              .clickable { onWebSearchToggle(false) }
              .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            Icon(Icons.Outlined.Language, contentDescription = null, tint = Candy.Sky, modifier = Modifier.size(13.dp))
            Text("Web search", style = ClearType.Caption, color = Candy.Sky)
            Icon(Icons.Rounded.Close, contentDescription = null, tint = Candy.Sky, modifier = Modifier.size(12.dp))
          }
        }
        if (!thinkingEnabled) {
          Row(
            modifier = Modifier
              .clip(Capsule)
              .background(clear.ink.copy(alpha = 0.08f))
              .clickable { onThinkingToggle(true) }
              .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            Icon(Icons.Outlined.Lightbulb, contentDescription = null, tint = clear.inkSoft, modifier = Modifier.size(13.dp))
            Text("Thinking off", style = ClearType.Caption, color = clear.inkSoft)
          }
        }
      }
    }

    // A preview panel for the selected images, audio clips, and attached documents.
    if (pickedImages.isNotEmpty() || pickedAudioClips.isNotEmpty() || pendingDocument != null) {
      Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Spacer(modifier = Modifier.width(16.dp))

        for (image in pickedImages) {
          Box(contentAlignment = Alignment.TopEnd) {
            Image(
              bitmap = image.asImageBitmap(),
              contentDescription = stringResource(R.string.cd_image_thumbnail),
              modifier =
                Modifier.height(80.dp)
                  .shadow(2.dp, shape = RoundedCornerShape(8.dp))
                  .clip(RoundedCornerShape(8.dp))
                  .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)),
            )
            MediaPanelCloseButton { pickedImages = pickedImages.filter { image != it } }
          }
        }

        for ((index, audioClip) in pickedAudioClips.withIndex()) {
          Box(contentAlignment = Alignment.TopEnd) {
            Box(
              modifier =
                Modifier.shadow(2.dp, shape = RoundedCornerShape(8.dp))
                  .clip(RoundedCornerShape(8.dp))
                  .background(MaterialTheme.colorScheme.surface)
                  .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
            ) {
              AudioPlaybackPanel(
                audioData = audioClip.audioData,
                sampleRate = audioClip.sampleRate,
                isRecording = false,
                modifier = Modifier.padding(end = 16.dp),
              )
            }
            MediaPanelCloseButton {
              pickedAudioClips = pickedAudioClips.filterIndexed { curIndex, curAudioData ->
                curIndex != index
              }
            }
          }
        }

        // Document chip.
        pendingDocument?.let { (filename, _) ->
          Box(contentAlignment = Alignment.TopEnd) {
            Row(
              modifier =
                Modifier.shadow(2.dp, RoundedCornerShape(8.dp))
                  .clip(RoundedCornerShape(8.dp))
                  .background(MaterialTheme.colorScheme.surface)
                  .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                  .padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                Icons.Rounded.AttachFile,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary,
              )
              Text(
                filename,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            MediaPanelCloseButton { pendingDocument = null }
          }
        }

        Spacer(modifier = Modifier.width(16.dp))
      }
    }

    Box(contentAlignment = Alignment.Center, modifier = Modifier.heightIn(min = 76.dp)) {
      AnimatedContent(targetState = showAudioRecorder) { curShowAudioRecorder ->
        when (curShowAudioRecorder) {
          // Input — Claude-inspired floating Liquid Glass pill composer
          false -> {
            val enableControls = !inProgress && !isResettingSession && !modelInitializing
            val canSend =
              !inProgress &&
                !isResettingSession &&
                (curMessage.isNotBlank() ||
                  pickedAudioClips.isNotEmpty() ||
                  pendingDocument != null ||
                  pickedImages.isNotEmpty())
            val circleSurface =
              if (clear.dark) Color(0xFF343330) else Color(0xFFE7E4DC)
            val primaryCircleBg =
              if (clear.dark) Color(0xFFF4F3EE) else Color(0xFF141413)
            val primaryCircleInk =
              if (clear.dark) Color(0xFF141413) else Color(0xFFF4F3EE)
            val pillShape = RoundedCornerShape(30.dp)

            val triggerVoiceRecord: () -> Unit = {
              when (PackageManager.PERMISSION_GRANTED) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) -> {
                  handleClickRecordAudioClip()
                }
                else -> {
                  recordAudioClipsPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
              }
            }

            val triggerSend: () -> Unit = {
              val baseMessage = curMessage.trim()
              val doc = pendingDocument
              val fullText =
                if (doc != null) {
                  val docBlock =
                    "\n\n---\n📄 **Attached Document: ${doc.first}**\n```\n${doc.second}\n```\n---\n"
                  if (baseMessage.isEmpty()) docBlock.trimStart('\n') else baseMessage + docBlock
                } else {
                  baseMessage
                }
              onSendMessage(
                createMessagesToSend(
                  pickedImages = pickedImages,
                  audioClips = pickedAudioClips,
                  text = fullText,
                )
              )
              pickedImages = listOf()
              pickedAudioClips = listOf()
              pendingDocument = null
            }

            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .padding(horizontal = 12.dp, vertical = 8.dp)
                  .glass(shape = pillShape, wash = clear.capsule, blur = 18.dp).clip(pillShape)
                  .border(1.dp, clear.rim, pillShape)
                  .padding(horizontal = 8.dp, vertical = 5.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              // Left: circular "+" attachment & menu button with liquid stretch
              Box {
                val cdAdd = stringResource(R.string.cd_add_content_icon)
                Box(
                  modifier =
                    Modifier.size(40.dp)
                      .pressable(enabled = enableControls,
                        onClick = { showAddContentMenu = true },
                      )
                      .clip(CircleShape)
                      .background(circleSurface.copy(alpha = if (enableControls) 1f else 0.45f))
                      .semantics { contentDescription = cdAdd },
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    Icons.Outlined.Add,
                    contentDescription = null,
                    tint = clear.ink.copy(alpha = if (enableControls) 1f else 0.35f),
                    modifier = Modifier.size(22.dp),
                  )
                }

                DropdownMenu(
                  expanded = showAddContentMenu && task.id != BuiltInTaskId.LLM_CHAT,
                  onDismissRequest = { showAddContentMenu = false },
                  containerColor = if (clear.dark) Color(0xFF21201E) else Color(0xFFFDFCF9),
                ) {
                  if (showImagePicker) {
                    val isImageLimitExceededForAiCore =
                      modelManagerUiState.selectedModel.runtimeType == RuntimeType.AICORE &&
                        (imageCount + pickedImages.size) >= MAX_IMAGE_COUNT_AI_CORE
                    val enableAddImageMenuItems =
                      (imageCount + pickedImages.size) < MAX_IMAGE_COUNT
                    DropdownMenuItem(
                      text = {
                        Row(
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                          Icon(Icons.Rounded.PhotoCamera, contentDescription = null, tint = clear.ink)
                          Text("Take a picture", color = clear.ink)
                        }
                      },
                      enabled = enableAddImageMenuItems,
                      onClick = {
                        if (isImageLimitExceededForAiCore) {
                          onImageLimitExceeded()
                          showAddContentMenu = false
                          return@DropdownMenuItem
                        }
                        when (PackageManager.PERMISSION_GRANTED) {
                          ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) -> {
                            showAddContentMenu = false
                            showCameraCaptureBottomSheet = true
                          }
                          else -> {
                            takePicturePermissionLauncher.launch(Manifest.permission.CAMERA)
                          }
                        }
                      },
                    )
                    DropdownMenuItem(
                      text = {
                        Row(
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                          Icon(Icons.Rounded.Photo, contentDescription = null, tint = clear.ink)
                          Text("Pick from album", color = clear.ink)
                        }
                      },
                      enabled = enableAddImageMenuItems,
                      onClick = {
                        if (isImageLimitExceededForAiCore) {
                          onImageLimitExceeded()
                          showAddContentMenu = false
                          return@DropdownMenuItem
                        }
                        pickMedia.launch(
                          PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                        showAddContentMenu = false
                      },
                    )
                  }

                  if (showAudioPicker) {
                    val enableRecordAudioClipMenuItems =
                      (audioClipMessageCount + pickedAudioClips.size) < MAX_AUDIO_CLIP_COUNT
                    DropdownMenuItem(
                      text = {
                        Row(
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                          Icon(Icons.Rounded.Mic, contentDescription = null, tint = clear.ink)
                          Text("Record audio clip", color = clear.ink)
                        }
                      },
                      enabled = enableRecordAudioClipMenuItems,
                      onClick = { triggerVoiceRecord() },
                    )
                    DropdownMenuItem(
                      text = {
                        Row(
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                          Icon(Icons.Rounded.AudioFile, contentDescription = null, tint = clear.ink)
                          Text("Pick wav file", color = clear.ink)
                        }
                      },
                      enabled = enableRecordAudioClipMenuItems,
                      onClick = {
                        showAddContentMenu = false
                        val intent =
                          Intent(Intent.ACTION_GET_CONTENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "audio/*"
                            val mimeTypes = arrayOf("audio/wav", "audio/x-wav")
                            putExtra(Intent.EXTRA_MIME_TYPES, mimeTypes)
                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
                              .addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
                              .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                          }
                        pickWav.launch(intent)
                      },
                    )
                  }

                  if (showDocumentPicker) {
                    DropdownMenuItem(
                      text = {
                        Row(
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                          Icon(Icons.Rounded.AttachFile, contentDescription = null, tint = clear.ink)
                          Text("Attach document", color = clear.ink)
                        }
                      },
                      onClick = {
                        showAddContentMenu = false
                        val intent =
                          Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                            putExtra(
                              Intent.EXTRA_MIME_TYPES,
                              arrayOf(
                                "text/plain",
                                "text/markdown",
                                "text/csv",
                                "application/json",
                                "text/xml",
                                "text/html",
                                "text/x-python",
                                "text/javascript",
                                "text/x-java-source",
                                "text/x-kotlin",
                              ),
                            )
                            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
                          }
                        pickDocument.launch(intent)
                      },
                    )
                  }

                  if (showSkillsPicker) {
                    DropdownMenuItem(
                      text = {
                        Row(
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                          Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = Candy.Terracotta)
                          Text(stringResource(R.string.skills), color = clear.ink)
                        }
                      },
                      onClick = {
                        showAddContentMenu = false
                        onSkillsClicked()
                      },
                    )
                  }

                  DropdownMenuItem(
                    text = {
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                      ) {
                        Icon(Icons.Rounded.History, contentDescription = null, tint = clear.ink)
                        Text("Input history", color = clear.ink)
                      }
                    },
                    onClick = {
                      showAddContentMenu = false
                      showTextInputHistorySheet = true
                    },
                  )
                }
              }

              // Center: borderless "Ask Box" text field
              val cdPromptInput = stringResource(R.string.cd_prompt_input_text_field)
              TextField(
                value = curMessage,
                minLines = 1,
                maxLines = 4,
                onValueChange = onValueChanged,
                colors =
                  TextFieldDefaults.colors(
                    focusedTextColor = clear.ink,
                    unfocusedTextColor = clear.ink,
                    cursorColor = Candy.Terracotta,
                    unfocusedContainerColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    disabledIndicatorColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                  ),
                textStyle = bodyLargeNarrow.copy(color = clear.ink),
                modifier = Modifier.weight(1f).semantics { contentDescription = cdPromptInput },
                placeholder = {
                  Text(
                    text = if (task.id == BuiltInTaskId.LLM_CHAT) "Ask AI anything" else "Ask Box",
                    color = clear.inkSoft,
                    style = bodyLargeNarrow,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                },
              )

              // Right 1: circular mic button with liquid stretch
              Box(
                modifier =
                  Modifier.size(40.dp)
                    .pressable(enabled = enableControls,
                      onClick = triggerVoiceRecord,
                    )
                    .clip(CircleShape)
                    .background(circleSurface.copy(alpha = if (enableControls) 1f else 0.45f)),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  Icons.Rounded.Mic,
                  contentDescription = "Voice input",
                  tint = clear.inkSoft.copy(alpha = if (enableControls) 1f else 0.4f),
                  modifier = Modifier.size(20.dp),
                )
              }

              // Right 2: bone-white circular primary button (Stop / Send arrow-up / Voice waveform)
              if (inProgress && showStopButtonWhenInProgress && !modelInitializing) {
                val cdStop = stringResource(R.string.cd_stop_icon)
                Box(
                  modifier =
                    Modifier.size(40.dp)
                      .pressable(onClick = onStopButtonClicked)
                      .clip(CircleShape)
                      .background(primaryCircleBg)
                      .semantics { contentDescription = cdStop },
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    Icons.Rounded.Stop,
                    contentDescription = null,
                    tint = primaryCircleInk,
                    modifier = Modifier.size(20.dp),
                  )
                }
              } else if (canSend) {
                val cdSend = stringResource(R.string.cd_send_prompt_icon)
                Box(
                  modifier =
                    Modifier.size(40.dp)
                      .pressable(onClick = triggerSend)
                      .clip(CircleShape)
                      .background(primaryCircleBg)
                      .semantics { contentDescription = cdSend },
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    Icons.Rounded.ArrowUpward,
                    contentDescription = null,
                    tint = primaryCircleInk,
                    modifier = Modifier.size(20.dp),
                  )
                }
              } else {
                Box(
                  modifier =
                    Modifier.size(40.dp)
                      .pressable(enabled = enableControls,
                        onClick = triggerVoiceRecord,
                      )
                      .clip(CircleShape)
                      .background(primaryCircleBg.copy(alpha = if (enableControls) 1f else 0.45f)),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    Icons.Rounded.GraphicEq,
                    contentDescription = "Voice mode",
                    tint = primaryCircleInk,
                    modifier = Modifier.size(20.dp),
                  )
                }
              }
            }
          }

          // Audio recorder.
          true ->
            AudioRecorderPanel(
              task = task,
              onSendAudioClip = { audioData ->
                scope.launch {
                  updatePickedAudioClips(
                    listOf(AudioClip(audioData = audioData, sampleRate = SAMPLE_RATE))
                  )
                  audioRecorderSheetState.hide()
                  showAudioRecorder = false
                  onSetAudioRecorderVisible(false)
                }
              },
              onAmplitudeChanged = onAmplitudeChanged,
              onClose = {
                showAudioRecorder = false
                onSetAudioRecorderVisible(false)
              },
            )
        }
      }
    }
  }

  // A bottom sheet to show the text input history to pick from.
  if (showAddContentMenu && task.id == BuiltInTaskId.LLM_CHAT) {
    val activeModel = modelManagerUiState.selectedModel
    val currentAccel = activeModel.getStringConfigValue(
      key = com.google.ai.edge.gallery.data.ConfigKeys.ACCELERATOR,
      defaultValue = com.google.ai.edge.gallery.data.Accelerator.GPU.label,
    )
    val accelConfig = activeModel.configs.filterIsInstance<com.google.ai.edge.gallery.data.SegmentedButtonConfig>()
      .firstOrNull { it.key == com.google.ai.edge.gallery.data.ConfigKeys.ACCELERATOR }
    val accelOptions = accelConfig?.options?.takeIf { it.isNotEmpty() }
      ?: listOf(com.google.ai.edge.gallery.data.Accelerator.CPU.label, com.google.ai.edge.gallery.data.Accelerator.GPU.label)
    AtomicAddToChatSheet(
      supportsPhoto = activeModel.llmSupportImage,
      thinkingEnabled = thinkingEnabled,
      reasoningEffort = reasoningEffort,
      webSearchEnabled = webSearchEnabled,
      currentAccelerator = currentAccel,
      availableAccelerators = accelOptions,
      onAcceleratorChange = { newAccel ->
        val updated = activeModel.configValues.toMutableMap()
        updated[com.google.ai.edge.gallery.data.ConfigKeys.ACCELERATOR.label] = newAccel
        activeModel.prevConfigValues = activeModel.configValues
        activeModel.configValues = updated
        modelManagerViewModel.updateConfigValuesUpdateTrigger()
        modelManagerViewModel.initializeModel(
          context = context,
          task = task,
          model = activeModel,
          force = true,
        )
      },
      onDismiss = { showAddContentMenu = false },
      onPickPhoto = {
        showAddContentMenu = false
        pickMedia.launch(
          PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
      },
      onTakePhoto = {
        when (PackageManager.PERMISSION_GRANTED) {
          ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) -> {
            showAddContentMenu = false
            showCameraCaptureBottomSheet = true
          }
          else -> {
            takePicturePermissionLauncher.launch(Manifest.permission.CAMERA)
          }
        }
      },
      onBrowsePhotoModels = {
        showAddContentMenu = false
        onBrowseModels("vision")
      },
      onAddFiles = {
        showAddContentMenu = false
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
          addCategory(Intent.CATEGORY_OPENABLE)
          type = "*/*"
          putExtra(
            Intent.EXTRA_MIME_TYPES,
            arrayOf(
              "text/plain",
              "text/markdown",
              "text/csv",
              "application/json",
              "application/pdf",
              "text/xml",
              "text/html",
              "text/x-python",
              "text/javascript",
              "text/x-java-source",
              "text/x-kotlin",
            ),
          )
          putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
        }
        pickDocument.launch(intent)
      },
      onThinkingToggle = onThinkingToggle,
      onReasoningEffortChange = onReasoningEffortChange,
      onWebSearchToggle = onWebSearchToggle,
    )
  }

  if (showTextInputHistorySheet) {
    TextInputHistorySheet(
      history = modelManagerUiState.textInputHistory,
      onDismissed = { showTextInputHistorySheet = false },
      onHistoryItemClicked = { item ->
        onSendMessage(
          createMessagesToSend(
            pickedImages = pickedImages,
            audioClips = pickedAudioClips,
            text = item,
          )
        )
        pickedImages = listOf()
        pickedAudioClips = listOf()
        modelManagerViewModel.promoteTextInputHistoryItem(item)
      },
      onHistoryItemDeleted = { item -> modelManagerViewModel.deleteTextInputHistory(item) },
      onHistoryItemsDeleteAll = { modelManagerViewModel.clearTextInputHistory() },
    )
  }

  if (showCameraCaptureBottomSheet) {
    ModalBottomSheet(
      sheetState = cameraCaptureSheetState,
      onDismissRequest = { showCameraCaptureBottomSheet = false },
    ) {
      val lifecycleOwner = LocalLifecycleOwner.current
      val previewUseCase = remember { androidx.camera.core.Preview.Builder().build() }
      val imageCaptureUseCase = remember {
        // Try to limit the image size.
        val preferredSize = Size(512, 512)
        val resolutionStrategy =
          ResolutionStrategy(
            preferredSize,
            ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
          )
        val resolutionSelector =
          ResolutionSelector.Builder()
            .setResolutionStrategy(resolutionStrategy)
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .build()

        ImageCapture.Builder().setResolutionSelector(resolutionSelector).build()
      }
      var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
      var cameraControl by remember { mutableStateOf<CameraControl?>(null) }
      val localContext = LocalContext.current
      var cameraSide by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
      val executor = remember { Executors.newSingleThreadExecutor() }

      fun rebindCameraProvider() {
        cameraProvider?.let { cameraProvider ->
          val cameraSelector = CameraSelector.Builder().requireLensFacing(cameraSide).build()
          try {
            cameraProvider.unbindAll()
            val camera =
              cameraProvider.bindToLifecycle(
                lifecycleOwner = lifecycleOwner,
                cameraSelector = cameraSelector,
                previewUseCase,
                imageCaptureUseCase,
              )
            cameraControl = camera.cameraControl
          } catch (e: Exception) {
            Log.d(TAG, "Failed to bind camera", e)
          }
        }
      }

      LaunchedEffect(Unit) {
        cameraProvider = ProcessCameraProvider.awaitInstance(localContext)
        rebindCameraProvider()
      }

      LaunchedEffect(cameraSide) { rebindCameraProvider() }

      DisposableEffect(Unit) { // Or key on lifecycleOwner if it makes more sense
        onDispose {
          cameraProvider?.unbindAll() // Unbind all use cases from the camera provider
          if (!executor.isShutdown) {
            executor.shutdown() // Shut down the executor service
          }
        }
      }

      Box(modifier = Modifier.fillMaxSize()) {
        // PreviewView for the camera feed.
        AndroidView(
          modifier = Modifier.fillMaxSize(),
          factory = { ctx ->
            PreviewView(ctx).also {
              previewUseCase.surfaceProvider = it.surfaceProvider
              rebindCameraProvider()
            }
          },
        )

        // Close button.
        IconButton(
          onClick = {
            scope.launch {
              cameraCaptureSheetState.hide()
              showCameraCaptureBottomSheet = false
            }
          },
          colors =
            IconButtonDefaults.iconButtonColors(
              containerColor = MaterialTheme.colorScheme.surfaceVariant
            ),
          modifier = Modifier.offset(x = (-8).dp, y = 8.dp).align(Alignment.TopEnd),
        ) {
          Icon(
            Icons.Rounded.Close,
            contentDescription = stringResource(R.string.cd_close_icon),
            tint = MaterialTheme.colorScheme.primary,
          )
        }

        // Button that triggers the image capture process
        IconButton(
          colors =
            IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.primary),
          modifier =
            Modifier.align(Alignment.BottomCenter)
              .padding(bottom = 32.dp)
              .size(size = 64.dp)
              .border(width = 2.dp, color = MaterialTheme.colorScheme.onPrimary, CircleShape),
          onClick = {
            val callback =
              object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                  try {
                    var bitmap = image.toBitmap()
                    val rotation = sensorObserver.currentRotation + image.imageInfo.rotationDegrees
                    bitmap =
                      if (rotation != 0) {
                        val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                      } else bitmap
                    bitmap = resizeBitmap(originalBitmap = bitmap)
                    updatePickedImages(listOf(bitmap))
                  } catch (e: Exception) {
                    Log.e(TAG, "Failed to process image", e)
                  } finally {
                    image.close()
                    scope.launch {
                      cameraCaptureSheetState.hide()
                      showCameraCaptureBottomSheet = false
                    }
                  }
                }
              }
            imageCaptureUseCase.takePicture(executor, callback)
          },
        ) {
          Icon(
            Icons.Rounded.PhotoCamera,
            contentDescription = stringResource(R.string.cd_camera_shutter_icon),
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(36.dp),
          )
        }

        // Button that toggles the front and back camera.
        if (hasFrontCamera) {
          IconButton(
            colors =
              IconButtonDefaults.iconButtonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer
              ),
            modifier =
              Modifier.align(Alignment.BottomEnd).padding(bottom = 40.dp, end = 32.dp).size(48.dp),
            onClick = {
              cameraSide =
                when (cameraSide) {
                  CameraSelector.LENS_FACING_BACK -> CameraSelector.LENS_FACING_FRONT
                  else -> CameraSelector.LENS_FACING_BACK
                }
            },
          ) {
            Icon(
              Icons.Rounded.FlipCameraAndroid,
              contentDescription = stringResource(R.string.cd_toggle_front_back_camera_icon),
              tint = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.size(24.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun MediaPanelCloseButton(onClicked: () -> Unit) {
  Box(
    modifier =
      Modifier.offset(x = 10.dp, y = (-10).dp)
        .clip(CircleShape)
        .background(MaterialTheme.colorScheme.surface)
        .border((1.5).dp, MaterialTheme.colorScheme.outline, CircleShape)
        .clickable { onClicked() }
  ) {
    Icon(
      Icons.Rounded.Close,
      contentDescription = stringResource(R.string.cd_delete_icon),
      modifier = Modifier.padding(3.dp).size(16.dp),
    )
  }
}

private fun handleImagesSelected(
  context: Context,
  uris: List<Uri>,
  onImagesSelected: (List<Bitmap>) -> Unit,
) {
  val images: MutableList<Bitmap> = mutableListOf()
  for (uri in uris) {
    val bitmap: Bitmap? =
      try {
        val inputStream =
          if (uri.scheme == null || uri.scheme == "file") {
            FileInputStream(uri.path ?: "")
          } else {
            context.contentResolver.openInputStream(uri)
          }
        if (inputStream != null) {
          // Read the EXIF metadata from the picture and rotate it correctly.
          val exif = ExifInterface(inputStream)
          val orientation =
            exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
          // You MUST close the first input stream before opening another one on the same URI.
          inputStream.close()

          // The let block will now return the rotated bitmap
          decodeSampledBitmapFromUri(context, uri, 1024, 1024)?.let { originalBitmap ->
            rotateBitmap(bitmap = originalBitmap, orientation = orientation)
          }
        } else {
          null
        }
      } catch (e: Exception) {
        e.printStackTrace()
        null
      }
    if (bitmap != null) {
      images.add(bitmap)
    }
  }
  if (images.isNotEmpty()) {
    onImagesSelected(images)
  }
}

private fun handleAudioWavSelected(
  context: Context,
  uri: Uri,
  onAudioSelected: (AudioClip) -> Unit,
) {
  convertWavToMonoWithMaxSeconds(context = context, stereoUri = uri)?.let { audioClip ->
    onAudioSelected(audioClip)
  }
}

/**
 * Resizes a given Bitmap to fit within a square of a specified size, while maintaining its original
 * aspect ratio.
 */
private fun resizeBitmap(originalBitmap: Bitmap, size: Int = 1024): Bitmap {
  val originalWidth = originalBitmap.width
  val originalHeight = originalBitmap.height

  // Return the original bitmap if it's already within the specified size.
  if (originalWidth <= size && originalHeight <= size) {
    return originalBitmap
  }

  val aspectRatio: Float = originalWidth.toFloat() / originalHeight.toFloat()
  val newWidth: Int
  val newHeight: Int

  if (aspectRatio > 1) {
    // Landscape or square orientation
    newWidth = size
    newHeight = (size / aspectRatio).toInt()
  } else {
    // Portrait orientation
    newHeight = size
    newWidth = (size * aspectRatio).toInt()
  }

  Log.d(TAG, "Resizing image from $originalWidth x $originalHeight to $newWidth x $newHeight")

  // Create a new scaled bitmap using the calculated dimensions
  return originalBitmap.scale(newWidth, newHeight)
}

private fun checkFrontCamera(context: Context, callback: (Boolean) -> Unit) {
  val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
  cameraProviderFuture.addListener(
    {
      val cameraProvider = cameraProviderFuture.get()
      try {
        // Attempt to select the default front camera
        val hasFront = cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA)
        callback(hasFront)
      } catch (e: Exception) {
        e.printStackTrace()
        callback(false)
      }
    },
    ContextCompat.getMainExecutor(context),
  )
}

private fun createMessagesToSend(
  pickedImages: List<Bitmap>,
  audioClips: List<AudioClip>,
  text: String,
): List<ChatMessage> {
  val messages: MutableList<ChatMessage> = mutableListOf()

  // Add image message.
  if (pickedImages.isNotEmpty()) {
    // Cap the number of image messages.
    var curPickedImages = pickedImages.toList()
    if (curPickedImages.size > MAX_IMAGE_COUNT) {
      curPickedImages = curPickedImages.subList(fromIndex = 0, toIndex = MAX_IMAGE_COUNT)
    }
    messages.add(
      ChatMessageImage(
        bitmaps = curPickedImages,
        imageBitMaps = curPickedImages.map { it.asImageBitmap() },
        side = ChatSide.USER,
      )
    )
  }

  // Add audio messages.
  var audioMessages: MutableList<ChatMessageAudioClip> = mutableListOf()
  if (audioClips.isNotEmpty()) {
    for (audioClip in audioClips) {
      audioMessages.add(
        ChatMessageAudioClip(
          audioData = audioClip.audioData,
          sampleRate = audioClip.sampleRate,
          side = ChatSide.USER,
        )
      )
    }
  }
  // Cap the number of audio messages.
  if (audioMessages.size > MAX_AUDIO_CLIP_COUNT) {
    audioMessages = audioMessages.subList(fromIndex = 0, toIndex = MAX_AUDIO_CLIP_COUNT)
  }
  messages.addAll(audioMessages)

  if (text.isNotEmpty()) {
    messages.add(ChatMessageText(content = text, side = ChatSide.USER))
  }

  return messages
}

private fun readDocumentContent(context: Context, uri: Uri): Pair<String, String>? {
  val filename = resolveDocumentFilename(context, uri)
  val content = context.contentResolver.openInputStream(uri)?.use { stream ->
    val text = stream.bufferedReader(Charsets.UTF_8).readText()
    if (text.length > 50_000) text.take(50_000) + "\n\n[Content truncated due to length]" else text
  } ?: return null
  return Pair(filename, content)
}

private fun resolveDocumentFilename(context: Context, uri: Uri): String {
  context.contentResolver.query(
    uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null
  )?.use { cursor ->
    if (cursor.moveToFirst()) {
      val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
      if (idx >= 0) return cursor.getString(idx)
    }
  }
  return uri.lastPathSegment?.substringAfterLast('/') ?: "document"
}

/**
 * A private class that acts as a LifecycleObserver to monitor sensor events for a device's
 * orientation, specifically using the accelerometer.
 *
 * This observer registers for accelerometer events in `onResume` and unregisters in `onPause` to
 * conserve battery and resources. It calculates the device's rotation (0, 90, 180, -90) by checking
 * if the acceleration on the X or Y axis exceeds a threshold of 7.0 m/s^2, which corresponds to
 * gravity's pull when the device is held in a cardinal direction. A 'dead zone' is used to prevent
 * the rotation from "chattering" when the device is held at an angle between the cardinal
 * directions.
 */
private class SensorObserver(context: Context) : DefaultLifecycleObserver, SensorEventListener {
  private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
  private val accelerometer: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

  var currentRotation = 0

  override fun onResume(owner: LifecycleOwner) {
    super.onResume(owner)
    accelerometer?.let {
      sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
    }
  }

  override fun onPause(owner: LifecycleOwner) {
    super.onPause(owner)
    sensorManager.unregisterListener(this)
  }

  override fun onSensorChanged(event: SensorEvent?) {
    if (event?.sensor?.type == Sensor.TYPE_ACCELEROMETER) {
      val x = event.values[0]
      val y = event.values[1]

      // When the phone is on its side, gravity acts primarily along the x-axis.
      // When the phone is upright, gravity acts primarily along the y-axis.
      val newOrientation =
        when {
          x < -7.0 -> 90
          x > 7.0 -> -90
          y < -7.0 -> 180
          y > 7.0 -> 0
          else -> currentRotation // Keep the last known orientation
        }

      if (newOrientation != currentRotation) {
        currentRotation = newOrientation
      }
    }
  }

  override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
