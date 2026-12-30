package com.box.gallery.ui.atomic

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.box.gallery.ui.glass.Capsule
import com.box.gallery.ui.glass.Feel
import com.box.gallery.ui.glass.GlassCircle
import com.box.gallery.ui.glass.Squircle
import com.box.gallery.ui.glass.flatWash
import com.box.gallery.ui.glass.pressable
import com.box.gallery.ui.theme.ClearType
import com.box.gallery.ui.theme.clear
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.ModelDownloadStatusType
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel

/**
 * 1-to-1 recreation of Atomic Chat's in-chat "Model" switcher sheet with "Browse models" action.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AtomicModelSwitcherSheet(
  task: Task,
  currentModel: Model,
  modelManagerViewModel: ModelManagerViewModel,
  onDismiss: () -> Unit,
  onModelSelected: (Model) -> Unit,
  onBrowseModels: () -> Unit,
) {
  val c = clear
  val uiState by modelManagerViewModel.uiState.collectAsState()
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  val downloadedModels = task.models.filter { model ->
    model.imported ||
      model.url.isEmpty() ||
      uiState.modelDownloadStatus[model.name]?.status == ModelDownloadStatusType.SUCCEEDED
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = if (c.dark) Color(0xFF161614) else Color(0xFFF9F7F3),
    contentColor = c.ink,
    shape = Squircle(28.dp),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 18.dp)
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
        Text("Model", style = ClearType.Title, color = c.ink)
        GlassCircle(onClick = onDismiss, size = 36.dp, label = "Close") {
          Icon(Icons.Rounded.Close, contentDescription = null, tint = c.ink, modifier = Modifier.size(18.dp))
        }
      }

      Text(
        text = "DOWNLOADED",
        style = ClearType.Eyebrow,
        color = c.inkSoft,
      )

      if (downloadedModels.isEmpty()) {
        Text(
          text = "No local models downloaded yet. Tap Browse models to download or import one.",
          style = ClearType.Body,
          color = c.inkSoft,
        )
      } else {
        LazyColumn(
          modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          items(downloadedModels, key = { it.name }) { model ->
            val isSelected = model.name == currentModel.name
            val cardShape = Squircle(18.dp)
            val format = AtomicCatalogRepository.extractFormatFromFileName(model.downloadFileName.ifEmpty { model.name })
            val quant = AtomicCatalogRepository.extractQuantFromFileName(model.downloadFileName.ifEmpty { model.name })

            Row(
              modifier = Modifier
                .fillMaxWidth()
                .pressable(
                  onClick = {
                    onDismiss()
                    onModelSelected(model)
                  },
                  shape = cardShape,
                  feel = Feel.Tick,
                  lightweight = true,
                )
                .flatWash(
                  shape = cardShape,
                  tint = if (c.dark) Color(0xFF1E1E1C).copy(alpha = 0.9f) else Color.White.copy(alpha = 0.9f),
                )
                .border(
                  width = if (isSelected) 1.25.dp else 0.5.dp,
                  color = if (isSelected) c.ink.copy(alpha = 0.72f) else c.line,
                  shape = cardShape,
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = c.ink,
                modifier = Modifier.size(22.dp),
              )
              Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                  text = model.displayName.ifEmpty { model.name },
                  style = ClearType.BodyStrong,
                  color = c.ink,
                  maxLines = 1,
                  overflow = TextOverflow.MiddleEllipsis,
                )
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Box(
                    modifier = Modifier
                      .clip(Squircle(8.dp))
                      .border(1.dp, c.inkSoft.copy(alpha = 0.35f), Squircle(8.dp))
                      .padding(horizontal = 7.dp, vertical = 2.dp),
                  ) {
                    Text(format, style = ClearType.Caption, color = c.ink, maxLines = 1, softWrap = false)
                  }
                  Text(quant, style = ClearType.Label, color = c.inkSoft, maxLines = 1, softWrap = false)
                }
              }

              if (isSelected) {
                Box(
                  modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (c.dark) Color(0xFFF4F3EE) else Color(0xFF191816)),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    Icons.Rounded.Check,
                    contentDescription = "Selected",
                    tint = if (c.dark) Color(0xFF141413) else Color.White,
                    modifier = Modifier.size(16.dp),
                  )
                }
              }
            }
          }
        }
      }

      Spacer(Modifier.height(2.dp))

      // Full-width "Browse models" pill button
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .height(50.dp)
          .pressable(
            onClick = {
              onDismiss()
              onBrowseModels()
            },
            shape = Capsule,
            feel = Feel.Tap,
            lightweight = true,
          )
          .flatWash(
            shape = Capsule,
            tint = if (c.dark) Color(0xFF282826).copy(alpha = 0.92f) else Color(0xFFECE9E2).copy(alpha = 0.92f),
          ),
        contentAlignment = Alignment.Center,
      ) {
        Text(
          "Browse models",
          style = ClearType.BodyStrong,
          color = c.ink,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          softWrap = false,
        )
      }
    }
  }
}
