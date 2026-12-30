package com.box.gallery.ui.atomic

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.box.gallery.ui.glass.Feel
import com.box.gallery.ui.glass.GlassMotion
import com.box.gallery.ui.glass.Squircle
import com.box.gallery.ui.glass.pressable
import com.box.gallery.ui.glass.wash
import com.box.gallery.ui.theme.Candy
import com.box.gallery.ui.theme.ClearType
import com.box.gallery.ui.theme.clear
import com.google.ai.edge.gallery.data.local.entities.Conversation

/**
 * 1-to-1 recreation of Atomic Chat's History slide-over sidebar styled in Box's Artefact Liquid Glass.
 */
@Composable
fun AtomicHistoryDrawerOverlay(
  visible: Boolean,
  conversations: List<Conversation>,
  activeConversationId: String?,
  onDismiss: () -> Unit,
  onNewChat: () -> Unit,
  onSelectConversation: (Conversation) -> Unit,
  onDeleteConversation: (Conversation) -> Unit,
  onImagesClicked: () -> Unit,
  onSettingsClicked: () -> Unit,
) {
  val c = clear
  Box(modifier = Modifier.fillMaxSize()) {
    AnimatedVisibility(
      visible = visible,
      enter = fadeIn(),
      exit = fadeOut(),
    ) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(Color.Black.copy(alpha = 0.48f))
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onDismiss,
          )
      )
    }

    AnimatedVisibility(
      visible = visible,
      enter = slideInHorizontally(initialOffsetX = { -it }),
      exit = slideOutHorizontally(targetOffsetX = { -it }),
    ) {
      Column(
        modifier = Modifier
          .fillMaxHeight()
          .fillMaxWidth(0.82f)
          .wash(shape = Squircle(0.dp), tint = if (c.dark) Color(0xFF141413).copy(alpha = 0.94f) else Color(0xFFF8F6F2).copy(alpha = 0.96f))
          .statusBarsPadding()
          .navigationBarsPadding()
          .padding(horizontal = 20.dp, vertical = 14.dp),
      ) {
        // Header: App glyph + Box + Close X
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              Icons.Rounded.AutoAwesome,
              contentDescription = null,
              tint = c.ink,
              modifier = Modifier.size(24.dp),
            )
            Text(
              "Box",
              style = ClearType.Headline,
              color = c.ink,
              fontWeight = FontWeight.Bold,
            )
          }
          IconButton(onClick = onDismiss) {
            Icon(Icons.Rounded.Close, contentDescription = "Close history", tint = c.ink, modifier = Modifier.size(22.dp))
          }
        }

        Spacer(Modifier.height(14.dp))

        // Quick row: New Chat + Images (matching Atomic Chat's top sidebar items)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .pressable(
              onClick = {
                onDismiss()
                onNewChat()
              },
              shape = Squircle(14.dp),
              feel = Feel.Tap,
              lightweight = true,
            )
            .clip(Squircle(14.dp))
            .background(if (c.dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.05f))
            .padding(horizontal = 12.dp, vertical = 11.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, tint = c.ink, modifier = Modifier.size(20.dp))
          Text("New chat", style = ClearType.BodyStrong, color = c.ink)
        }

        Spacer(Modifier.height(6.dp))

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .pressable(
              onClick = {
                onDismiss()
                onImagesClicked()
              },
              shape = Squircle(14.dp),
              feel = Feel.Tap,
              lightweight = true,
            )
            .padding(horizontal = 12.dp, vertical = 11.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(Icons.Outlined.Image, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(20.dp))
          Text("Images", style = ClearType.BodyStrong, color = c.ink)
        }

        Spacer(Modifier.height(18.dp))

        Text("History", style = ClearType.Label, color = c.inkSoft, modifier = Modifier.padding(horizontal = 4.dp))

        Spacer(Modifier.height(8.dp))

        if (conversations.isEmpty()) {
          Box(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.TopStart,
          ) {
            Text(
              "No conversations yet",
              style = ClearType.Body,
              color = c.inkFaint,
              modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            )
          }
        } else {
          LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            items(conversations, key = { it.id }) { conv ->
              val isCurrent = conv.id == activeConversationId
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .pressable(
                    onClick = {
                      onDismiss()
                      onSelectConversation(conv)
                    },
                    shape = Squircle(12.dp),
                    feel = Feel.Tap,
                    lightweight = true,
                  )
                  .clip(Squircle(12.dp))
                  .background(
                    if (isCurrent) {
                      if (c.dark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.06f)
                    } else Color.Transparent
                  )
                  .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = conv.title.ifBlank { "Untitled chat" },
                    style = ClearType.Body,
                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                    color = c.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                IconButton(
                  onClick = { onDeleteConversation(conv) },
                  modifier = Modifier.size(32.dp),
                ) {
                  Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete chat",
                    tint = c.inkFaint,
                    modifier = Modifier.size(16.dp),
                  )
                }
              }
            }
          }
        }

        HorizontalDivider(color = c.line, modifier = Modifier.padding(vertical = 8.dp))

        // Bottom Settings button matching Atomic Chat
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .pressable(
              onClick = {
                onDismiss()
                onSettingsClicked()
              },
              shape = Squircle(14.dp),
              feel = Feel.Tap,
              lightweight = true,
            )
            .padding(horizontal = 8.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(Icons.Outlined.Settings, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(21.dp))
          Text("Settings", style = ClearType.BodyStrong, color = c.ink)
        }
      }
    }
  }
}
