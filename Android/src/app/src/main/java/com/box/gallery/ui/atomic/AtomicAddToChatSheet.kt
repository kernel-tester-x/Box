package com.box.gallery.ui.atomic

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.unit.dp
import com.box.gallery.ui.glass.Capsule
import com.box.gallery.ui.glass.Feel
import com.box.gallery.ui.glass.GlassToggle
import com.box.gallery.ui.glass.Squircle
import com.box.gallery.ui.glass.pressable
import com.box.gallery.ui.theme.Candy
import com.box.gallery.ui.theme.ClearType
import com.box.gallery.ui.theme.clear
import com.google.ai.edge.gallery.data.Accelerator
import com.google.ai.edge.gallery.security.OfflineMode

enum class ReasoningEffort(val label: String) {
  LOW("Low"),
  MEDIUM("Med"),
  HIGH("High"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AtomicAddToChatSheet(
  supportsPhoto: Boolean,
  thinkingEnabled: Boolean,
  reasoningEffort: ReasoningEffort,
  webSearchEnabled: Boolean,
  currentAccelerator: String = Accelerator.GPU.label,
  availableAccelerators: List<String> = listOf(Accelerator.CPU.label, Accelerator.GPU.label),
  onDismiss: () -> Unit,
  onPickPhoto: () -> Unit,
  onTakePhoto: () -> Unit,
  onBrowsePhotoModels: () -> Unit,
  onAddFiles: () -> Unit,
  onThinkingToggle: (Boolean) -> Unit,
  onReasoningEffortChange: (ReasoningEffort) -> Unit,
  onWebSearchToggle: (Boolean) -> Unit,
  onAcceleratorChange: (String) -> Unit = {},
) {
  val c = clear
  val isOffline by OfflineMode.isEnabled.collectAsState()
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val cardShape = Squircle(20.dp)
  val sheetBg = if (c.dark) Color(0xFF14161A) else Color(0xFFF6F7F9)
  val cardBg = if (c.dark) Color(0xFF1E2128) else Color.White
  val chipIdleBg = if (c.dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.05f)
  val dividerColor = if (c.dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.06f)

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    containerColor = sheetBg,
    contentColor = c.ink,
    shape = Squircle(28.dp),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 18.dp)
        .padding(bottom = 24.dp)
        .navigationBarsPadding(),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text("Add to chat", style = ClearType.Title, color = c.ink)
      }

      Column(
        modifier = Modifier
          .fillMaxWidth()
          .clip(cardShape)
          .background(cardBg),
      ) {
        if (!supportsPhoto) {
          Text(
            text = "Photo input is unavailable for this model.",
            style = ClearType.Caption,
            color = c.inkSoft,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp),
          )
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .pressable(
                onClick = {
                  onDismiss()
                  onBrowsePhotoModels()
                },
                feel = Feel.Tap,
                lightweight = true,
              )
              .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(Icons.Outlined.Image, contentDescription = null, tint = c.ink, modifier = Modifier.size(22.dp))
            Text(
              "Browse models with photo support",
              style = ClearType.BodyStrong,
              color = c.ink,
              modifier = Modifier.weight(1f),
            )
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(20.dp))
          }
        } else {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .pressable(
                onClick = {
                  onDismiss()
                  onPickPhoto()
                },
                feel = Feel.Tap,
                lightweight = true,
              )
              .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(Icons.Outlined.Image, contentDescription = null, tint = c.ink, modifier = Modifier.size(22.dp))
            Text("Choose photo from gallery", style = ClearType.BodyStrong, color = c.ink, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(20.dp))
          }
          HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 16.dp))
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .pressable(
                onClick = {
                  onDismiss()
                  onTakePhoto()
                },
                feel = Feel.Tap,
                lightweight = true,
              )
              .padding(horizontal = 16.dp, vertical = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(Icons.Rounded.PhotoCamera, contentDescription = null, tint = c.ink, modifier = Modifier.size(22.dp))
            Text("Take a photo", style = ClearType.BodyStrong, color = c.ink, modifier = Modifier.weight(1f))
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(20.dp))
          }
        }
      }

      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(cardShape)
          .background(cardBg)
          .pressable(
            onClick = {
              onDismiss()
              onAddFiles()
            },
            shape = cardShape,
            feel = Feel.Tap,
            lightweight = true,
          )
          .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Icon(Icons.Outlined.Description, contentDescription = null, tint = c.ink, modifier = Modifier.size(22.dp))
        Text("Add files", style = ClearType.BodyStrong, color = c.ink, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(20.dp))
      }

      Column(
        modifier = Modifier
          .fillMaxWidth()
          .clip(cardShape)
          .background(cardBg),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(Icons.Outlined.Lightbulb, contentDescription = null, tint = if (thinkingEnabled) Candy.Grape else c.ink, modifier = Modifier.size(22.dp))
          Text("Thinking", style = ClearType.BodyStrong, color = c.ink, modifier = Modifier.weight(1f))
          GlassToggle(
            checked = thinkingEnabled,
            onChange = onThinkingToggle,
            accent = Candy.Grape,
          )
        }

        AnimatedVisibility(visible = thinkingEnabled) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 50.dp, end = 16.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            ReasoningEffort.entries.forEach { level ->
              val selected = level == reasoningEffort
              Box(
                modifier = Modifier
                  .clip(Capsule)
                  .background(if (selected) Candy.Grape.copy(alpha = 0.22f) else chipIdleBg)
                  .pressable(
                    onClick = { onReasoningEffortChange(level) },
                    shape = Capsule,
                    feel = Feel.Tick,
                    lightweight = true,
                  )
                  .padding(horizontal = 12.dp, vertical = 5.dp),
              ) {
                Text(
                  text = level.label,
                  style = ClearType.Caption,
                  fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                  color = if (selected) Candy.Grape else c.inkSoft,
                  maxLines = 1,
                  softWrap = false,
                )
              }
            }
          }
        }

        HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 16.dp))

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(
            Icons.Outlined.Language,
            contentDescription = null,
            tint = if (webSearchEnabled && !isOffline) Candy.Sky else c.ink,
            modifier = Modifier.size(22.dp),
          )
          Column(modifier = Modifier.weight(1f)) {
            Text("Web search", style = ClearType.BodyStrong, color = c.ink)
            if (isOffline) {
              Text("Disabled while Offline Mode is ON", style = ClearType.Caption, color = Candy.Tangerine)
            }
          }
          GlassToggle(
            checked = webSearchEnabled && !isOffline,
            onChange = { enabled -> if (!isOffline) onWebSearchToggle(enabled) },
            accent = Candy.Sky,
          )
        }

        HorizontalDivider(color = dividerColor, modifier = Modifier.padding(horizontal = 16.dp))

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(
            Icons.Outlined.Memory,
            contentDescription = null,
            tint = if (currentAccelerator == Accelerator.GPU.label) Candy.Mint else c.ink,
            modifier = Modifier.size(22.dp),
          )
          Text("Accelerator", style = ClearType.BodyStrong, color = c.ink, modifier = Modifier.weight(1f))
          Row(
            modifier = Modifier
              .clip(Capsule)
              .background(chipIdleBg)
              .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            val options = availableAccelerators.ifEmpty { listOf(Accelerator.CPU.label, Accelerator.GPU.label) }
            options.forEach { accel ->
              val selected = accel.equals(currentAccelerator, ignoreCase = true)
              Box(
                modifier = Modifier
                  .clip(Capsule)
                  .background(if (selected) Candy.Mint.copy(alpha = 0.22f) else Color.Transparent)
                  .pressable(
                    onClick = { if (!selected) onAcceleratorChange(accel) },
                    shape = Capsule,
                    feel = Feel.Tick,
                    lightweight = true,
                  )
                  .padding(horizontal = 12.dp, vertical = 6.dp),
              ) {
                Text(
                  text = accel,
                  style = ClearType.Caption,
                  fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                  color = if (selected) Candy.Mint else c.inkSoft,
                  maxLines = 1,
                  softWrap = false,
                )
              }
            }
          }
        }
      }
    }
  }
}
