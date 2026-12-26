package com.box.gallery.ui.glass

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.box.gallery.core.BoxEngineBridge
import com.google.ai.edge.gallery.ui.theme.BoxCodeStyle

/**
 * Liquid Glass modal displaying the full Rust-registered open-source base stack from
 * `BoxEngineBridge.openSourceStack()` (replaces empty Play OSS Licenses task).
 */
@Composable
fun OpenSourceStackDialog(onDismiss: () -> Unit) {
  val context = LocalContext.current
  val entries = remember { BoxEngineBridge.openSourceStack() }

  Dialog(onDismissRequest = onDismiss) {
    BoxGlassCard(
      cornerRadius = 24.dp,
      modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp),
    ) {
      Column(modifier = Modifier.padding(20.dp)) {
        Text(
          text = "Open-source stack",
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
          text = "${entries.size} components · Rust engine v${BoxEngineBridge.engineVersion()}",
          style = BoxCodeStyle,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(14.dp))

        if (entries.isEmpty()) {
          Text(
            text = "Native Rust library is unavailable in this build. Full licence texts remain bundled under assets/licences/.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else {
          LazyColumn(
            modifier = Modifier.weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            items(entries, key = { "${it.category}:${it.name}" }) { item ->
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .clip(RoundedCornerShape(12.dp))
                  .clickable {
                    if (BoxEngineBridge.isSafeDownloadUrl(item.url)) {
                      runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.url)))
                      }
                    }
                  }
                  .padding(vertical = 4.dp, horizontal = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = item.name,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                  )
                  Text(
                    text = item.license,
                    style = BoxCodeStyle,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    softWrap = false,
                  )
                }
                Text(
                  text = "${item.category} — ${item.role}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = item.url,
                  style = BoxCodeStyle,
                  color = MaterialTheme.colorScheme.secondary,
                  maxLines = 1,
                  overflow = TextOverflow.MiddleEllipsis,
                )
              }
              HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
            }
          }
        }

        Spacer(modifier = Modifier.height(14.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
          BoxGlassPill(
            label = "Close",
            tint = MaterialTheme.colorScheme.primary,
            onClick = onDismiss,
          )
        }
      }
    }
  }
}
