package com.box.gallery.ui.atomic

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.box.gallery.ui.glass.Capsule
import com.box.gallery.ui.glass.Feel
import com.box.gallery.ui.glass.GlassCircle
import com.box.gallery.ui.glass.Squircle
import com.box.gallery.ui.glass.flatWash
import com.box.gallery.ui.glass.pressable
import com.box.gallery.ui.theme.Candy
import com.box.gallery.ui.theme.ClearType
import com.box.gallery.ui.theme.clear
import com.google.ai.edge.gallery.data.IMPORTS_DIR
import com.google.ai.edge.gallery.proto.ImportedModel
import com.google.ai.edge.gallery.proto.LlmConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * 1-to-1 recreation of Atomic Chat's "Import local model" sheet styled in Box's Artefact Liquid Glass.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AtomicImportModelSheet(
  onDismiss: () -> Unit,
  onImported: (ImportedModel) -> Unit,
) {
  val c = clear
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  var modelName by remember { mutableStateOf("") }
  var description by remember { mutableStateOf("") }
  var ggufUri by remember { mutableStateOf<Uri?>(null) }
  var ggufFileName by remember { mutableStateOf<String?>(null) }
  var ggufFileSize by remember { mutableStateOf(0L) }
  var mmprojUri by remember { mutableStateOf<Uri?>(null) }
  var mmprojFileName by remember { mutableStateOf<String?>(null) }
  var isImporting by remember { mutableStateOf(false) }
  var importProgress by remember { mutableStateOf(0f) }
  var errorText by remember { mutableStateOf<String?>(null) }

  val ggufPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.StartActivityForResult()
  ) { result ->
    if (result.resultCode == android.app.Activity.RESULT_OK) {
      result.data?.data?.let { uri ->
        val (name, size) = queryFileMeta(context, uri)
        if (name != null && (name.endsWith(".gguf", true) || name.endsWith(".litertlm", true) || name.endsWith(".task", true))) {
          ggufUri = uri
          ggufFileName = name
          ggufFileSize = size
          if (modelName.isBlank()) {
            modelName = name.substringBeforeLast('.')
          }
          errorText = null
        } else {
          errorText = "Please choose a .gguf, .litertlm, or .task model file."
        }
      }
    }
  }

  val mmprojPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.StartActivityForResult()
  ) { result ->
    if (result.resultCode == android.app.Activity.RESULT_OK) {
      result.data?.data?.let { uri ->
        val (name, _) = queryFileMeta(context, uri)
        if (name != null && (name.endsWith(".gguf", true) || name.contains("mmproj", true))) {
          mmprojUri = uri
          mmprojFileName = name
          errorText = null
        } else {
          errorText = "Please choose a valid .mmproj GGUF file."
        }
      }
    }
  }

  val canImport = !isImporting && modelName.isNotBlank() && ggufUri != null && ggufFileName != null

  ModalBottomSheet(
    onDismissRequest = { if (!isImporting) onDismiss() },
    sheetState = sheetState,
    containerColor = if (c.dark) Color(0xFF161614) else Color(0xFFF9F7F3),
    contentColor = c.ink,
    shape = Squircle(28.dp),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)
        .padding(bottom = 24.dp)
        .navigationBarsPadding(),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      // Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text("Import local model", style = ClearType.Title, color = c.ink)
        GlassCircle(
          onClick = { if (!isImporting) onDismiss() },
          size = 36.dp,
          label = "Close",
        ) {
          Icon(Icons.Rounded.Close, contentDescription = null, tint = c.ink, modifier = Modifier.size(18.dp))
        }
      }

      Text(
        text = "Download a GGUF model file from Hugging Face, then choose it from Files. Safetensors and model folders are not supported here. Vision models also need a matching mmproj file.",
        style = ClearType.Body,
        color = c.inkSoft,
      )

      // Name (Required)
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldHeaderRow(title = "Name", badge = "Required")
        OutlinedTextField(
          value = modelName,
          onValueChange = { modelName = it },
          modifier = Modifier.fillMaxWidth(),
          placeholder = { Text("e.g. Qwen 2.5 3B Instruct", color = c.inkFaint, style = ClearType.Body) },
          singleLine = true,
          shape = Squircle(14.dp),
          colors = atomicFieldColors(),
        )
      }

      // Description (Optional)
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldHeaderRow(title = "Description", badge = "Optional")
        OutlinedTextField(
          value = description,
          onValueChange = { description = it },
          modifier = Modifier.fillMaxWidth().height(92.dp),
          placeholder = { Text("Notes for yourself", color = c.inkFaint, style = ClearType.Body) },
          maxLines = 3,
          shape = Squircle(14.dp),
          colors = atomicFieldColors(),
        )
      }

      // Model file (Required)
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FieldHeaderRow(title = "Model file", badge = "Required")

        val dropShape = Squircle(18.dp)
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .pressable(
              enabled = !isImporting,
              shape = dropShape,
              feel = Feel.Tap,
              onClick = {
                val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                  addCategory(Intent.CATEGORY_OPENABLE)
                  type = "*/*"
                  putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
                }
                ggufPicker.launch(intent)
              },
            )
            .flatWash(shape = dropShape, tint = if (c.dark) Color(0xFF222220).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.85f))
            .padding(vertical = 22.dp, horizontal = 16.dp),
          contentAlignment = Alignment.Center,
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Box(
              modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(if (c.dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                Icons.Rounded.FileUpload,
                contentDescription = null,
                tint = if (ggufFileName != null) Candy.Lime else c.ink,
                modifier = Modifier.size(22.dp),
              )
            }
            Text(
              text = ggufFileName ?: "Tap to choose .gguf file",
              style = ClearType.BodyStrong,
              color = c.ink,
              maxLines = 1,
              overflow = TextOverflow.MiddleEllipsis,
            )
            Text(
              text = if (ggufFileSize > 0L) AtomicCatalogRepository.formatBytes(ggufFileSize) else "Browse files on your device",
              style = ClearType.Caption,
              color = c.inkSoft,
            )
          }
        }
      }

      // Optional .mmproj row
      val mmprojShape = Squircle(16.dp)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .pressable(
            enabled = !isImporting,
            shape = mmprojShape,
            feel = Feel.Tap,
            onClick = {
              val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_ALLOW_MULTIPLE, false)
              }
              mmprojPicker.launch(intent)
            },
          )
          .flatWash(shape = mmprojShape, tint = if (c.dark) Color(0xFF222220).copy(alpha = 0.78f) else Color.White.copy(alpha = 0.80f))
          .padding(horizontal = 14.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Icon(Icons.Rounded.Image, contentDescription = null, tint = c.ink, modifier = Modifier.size(22.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = mmprojFileName ?: "Tap to choose .mmproj file",
            style = ClearType.BodyStrong,
            color = c.ink,
            maxLines = 1,
            overflow = TextOverflow.MiddleEllipsis,
          )
          Text(
            text = "Browse files on your device",
            style = ClearType.Caption,
            color = c.inkSoft,
          )
        }
        TagPill("Optional")
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(20.dp))
      }

      if (errorText != null) {
        Text(text = errorText!!, style = ClearType.Caption, color = Candy.Tomato)
      }

      Spacer(Modifier.height(2.dp))

      // Primary Import Button
      val buttonShape = Capsule
      val btnBg = if (canImport) {
        if (c.dark) Color(0xFFF4F3EE) else Color(0xFF191816)
      } else {
        if (c.dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.08f)
      }
      val btnInk = if (canImport) {
        if (c.dark) Color(0xFF141413) else Color.White
      } else {
        c.inkFaint
      }
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(52.dp)
          .pressable(
            enabled = canImport,
            shape = buttonShape,
            feel = Feel.Confirm,
            onClick = {
              val srcUri = ggufUri ?: return@pressable
              val srcName = ggufFileName ?: return@pressable
              isImporting = true
              errorText = null
              scope.launch {
                val res = copyModelIntoImports(
                  context = context,
                  modelUri = srcUri,
                  fileName = srcName,
                  mmprojUri = mmprojUri,
                  mmprojFileName = mmprojFileName,
                  onProgress = { importProgress = it },
                )
                isImporting = false
                res.onSuccess { copiedSize ->
                  if (description.isNotBlank()) {
                    context.getSharedPreferences("box_atomic_model_notes", Context.MODE_PRIVATE)
                      .edit().putString(srcName, description.trim()).apply()
                  }
                  val importedModel = ImportedModel.newBuilder()
                    .setFileName(srcName)
                    .setFileSize(copiedSize)
                    .setLlmConfig(
                      LlmConfig.newBuilder()
                        .addAllCompatibleAccelerators(listOf("CPU"))
                        .setDefaultMaxTokens(4096)
                        .setDefaultTopk(40)
                        .setDefaultTopp(0.9f)
                        .setDefaultTemperature(0.7f)
                        .setSupportImage(mmprojUri != null)
                        .setSupportAudio(false)
                        .setSupportMobileActions(false)
                        .setSupportThinking(
                          srcName.contains("qwen3", true) ||
                            srcName.contains("r1", true) ||
                            srcName.contains("think", true) ||
                            srcName.contains("gemma-4", true) ||
                            srcName.contains("gemma4", true)
                        )
                        .build()
                    )
                    .build()
                  onImported(importedModel)
                }.onFailure { err ->
                  errorText = err.message ?: "Failed to import model file."
                }
              }
            },
          )
          .clip(buttonShape)
          .background(btnBg),
        contentAlignment = Alignment.Center,
      ) {
        if (isImporting) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            CircularProgressIndicator(
              modifier = Modifier.size(18.dp),
              strokeWidth = 2.dp,
              color = btnInk,
            )
            Text(
              "Importing ${(importProgress * 100).toInt()}%",
              style = ClearType.BodyStrong,
              color = btnInk,
            )
          }
        } else {
          Text("Import", style = ClearType.BodyStrong, color = btnInk, fontWeight = FontWeight.SemiBold)
        }
      }
    }
  }
}

@Composable
private fun FieldHeaderRow(title: String, badge: String) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(title, style = ClearType.Body, color = clear.inkSoft)
    TagPill(badge)
  }
}

@Composable
private fun TagPill(label: String) {
  val c = clear
  Box(
    modifier = Modifier
      .clip(Capsule)
      .background(if (c.dark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.06f))
      .padding(horizontal = 9.dp, vertical = 3.dp),
  ) {
    Text(label, style = ClearType.Caption, color = c.ink, maxLines = 1, softWrap = false)
  }
}

@Composable
private fun atomicFieldColors() = OutlinedTextFieldDefaults.colors(
  focusedTextColor = clear.ink,
  unfocusedTextColor = clear.ink,
  focusedContainerColor = if (clear.dark) Color(0xFF222220) else Color.White,
  unfocusedContainerColor = if (clear.dark) Color(0xFF20201E) else Color.White.copy(alpha = 0.9f),
  focusedBorderColor = clear.ink.copy(alpha = 0.35f),
  unfocusedBorderColor = clear.line,
  cursorColor = Candy.Terracotta,
)

private fun queryFileMeta(context: Context, uri: Uri): Pair<String?, Long> {
  var name: String? = null
  var size = 0L
  context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
    if (cursor.moveToFirst()) {
      val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
      val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
      if (nameIdx >= 0) name = cursor.getString(nameIdx)
      if (sizeIdx >= 0) size = cursor.getLong(sizeIdx)
    }
  }
  return name to size
}

private suspend fun copyModelIntoImports(
  context: Context,
  modelUri: Uri,
  fileName: String,
  mmprojUri: Uri?,
  mmprojFileName: String?,
  onProgress: (Float) -> Unit,
): Result<Long> = withContext(Dispatchers.IO) {
  runCatching {
    val importsDir = File(context.getExternalFilesDir(null), IMPORTS_DIR).apply { mkdirs() }
    val destFile = File(importsDir, fileName)
    val (_, totalSize) = queryFileMeta(context, modelUri)
    var copied = 0L
    context.contentResolver.openInputStream(modelUri)?.use { input ->
      FileOutputStream(destFile).use { output ->
        val buf = ByteArray(1024 * 1024)
        while (true) {
          val read = input.read(buf)
          if (read <= 0) break
          output.write(buf, 0, read)
          copied += read
          if (totalSize > 0L) {
            withContext(Dispatchers.Main) { onProgress((copied.toFloat() / totalSize).coerceIn(0f, 1f)) }
          }
        }
      }
    } ?: throw IllegalStateException("Unable to read selected model file.")

    if (mmprojUri != null && !mmprojFileName.isNullOrBlank()) {
      val mmprojDest = File(importsDir, mmprojFileName)
      context.contentResolver.openInputStream(mmprojUri)?.use { input ->
        FileOutputStream(mmprojDest).use { output ->
          input.copyTo(output, bufferSize = 256 * 1024)
        }
      }
    }
    copied.takeIf { it > 0L } ?: destFile.length()
  }
}
