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

package com.google.ai.edge.gallery.ui.home

import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MultiChoiceSegmentedButtonRow
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.fragment.app.FragmentActivity
import com.box.gallery.ui.glass.ArtefactGlassStyle
import com.box.gallery.ui.glass.DeskChip
import com.box.gallery.ui.glass.EaseCurve
import com.box.gallery.ui.glass.GlassCard
import com.box.gallery.ui.glass.GlassChip
import com.box.gallery.ui.glass.GlassCircle
import com.box.gallery.ui.glass.GlassIcon
import com.box.gallery.ui.glass.GlassPill
import com.box.gallery.ui.glass.GlassSettings
import com.box.gallery.ui.glass.GlassToggle
import com.box.gallery.ui.glass.MotionSettings
import com.box.gallery.ui.glass.MotionStyle
import com.box.gallery.ui.glass.RoundedRectangle
import com.box.gallery.ui.glass.Wallpaper
import com.box.gallery.ui.theme.AppFont
import com.box.gallery.ui.theme.Candy
import com.box.gallery.ui.theme.ClearAppearance
import com.box.gallery.ui.theme.ClearType
import com.box.gallery.ui.theme.clear
import com.google.ai.edge.gallery.BuildConfig
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.rememberCoroutineScope
import com.box.gallery.update.BoxAppUpdater
import com.box.gallery.update.BoxReleaseUpdate
import com.box.gallery.update.InstallLaunchResult
import com.box.gallery.update.UpdateCheckResult
import java.io.File
import kotlinx.coroutines.launch
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.proto.Theme
import com.google.ai.edge.gallery.security.AppLockManager
import com.google.ai.edge.gallery.security.BiometricEncryptionManager
import com.google.ai.edge.gallery.security.OfflineMode
import com.google.ai.edge.gallery.security.PassphraseHolder
import com.google.ai.edge.gallery.security.SecurityUtils
import com.google.ai.edge.gallery.ui.common.ClickableLink
import com.google.ai.edge.gallery.ui.common.tos.AppTosDialog
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import com.google.ai.edge.gallery.ui.theme.ThemeSettings
import com.google.ai.edge.gallery.ui.theme.labelSmallNarrow
import com.google.ai.edge.gallery.ui.theme.telemetryPillStyle
import com.google.android.gms.oss.licenses.OssLicensesMenuActivity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.min

private val THEME_OPTIONS = listOf(Theme.THEME_AUTO, Theme.THEME_LIGHT, Theme.THEME_DARK)
private val GLASS_PRESET_NAMES = listOf("Clear", "Frosted", "Crystal", "Lite")
private val MOTION_PRESET_NAMES = listOf("Calm", "Normal", "Bouncy", "Jelly")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsDialog(
  curThemeOverride: Theme,
  modelManagerViewModel: ModelManagerViewModel,
  onDismissed: () -> Unit,
) {
  var selectedTheme by remember { mutableStateOf(curThemeOverride) }
  var hfToken by remember { mutableStateOf(modelManagerViewModel.getTokenStatusAndData().data) }
  val dateFormatter = remember {
    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
      .withZone(ZoneId.systemDefault())
      .withLocale(Locale.getDefault())
  }
  var customHfToken by remember { mutableStateOf("") }
  var isFocused by remember { mutableStateOf(false) }
  val focusRequester = remember { FocusRequester() }
  val interactionSource = remember { MutableInteractionSource() }
  var showTos by remember { mutableStateOf(false) }
  val c = clear

  Dialog(onDismissRequest = onDismissed) {
    val focusManager = LocalFocusManager.current
    Card(
      modifier =
        Modifier.fillMaxWidth().clickable(
          interactionSource = interactionSource,
          indication = null,
        ) {
          focusManager.clearFocus()
        },
      shape = RoundedCornerShape(30.dp),
      colors = CardDefaults.cardColors(
        containerColor = c.solidPanel,
      ),
      border = BorderStroke(
        width = 0.75.dp,
        color = c.line,
      ),
    ) {
      Column(
        modifier = Modifier.padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        // Header
        Column {
          Text(
            "Settings",
            style = ClearType.Headline,
            color = c.ink,
            modifier = Modifier.padding(bottom = 6.dp),
          )
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.offset(y = (-2).dp),
          ) {
            Text(
              "Version ${BuildConfig.VERSION_NAME}",
              style = labelSmallNarrow,
              color = c.inkSoft,
            )
            Text(
              "RUST CORE · ARTEFACT GLASS",
              style = telemetryPillStyle,
              color = Candy.Terracotta,
            )
          }
        }

        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()).weight(1f, fill = false),
          verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          val context = LocalContext.current

          InAppUpdateCard()

          // ── Artefact Live Preview Stage ──────────────────────────────────────
          GlassCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedRectangle(24.dp),
          ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                GlassPill(onClick = {}, tint = Candy.Terracotta, height = 40.dp, onLongClick = {}) {
                  Text("Press me", style = ClearType.BodyStrong, color = Color.White, maxLines = 1, softWrap = false)
                }
                GlassCircle(onClick = {}, size = 40.dp, onLongClick = {}) {
                  GlassIcon(Icons.Rounded.AutoAwesome, null, Modifier.size(18.dp))
                }
                GlassChip(onClick = {}, height = 38.dp, bloom = true) {
                  Text("Glass", style = ClearType.Caption, color = c.ink, maxLines = 1, softWrap = false)
                }
              }
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  "Try pressing or holding to feel glass & springs",
                  style = ClearType.Label,
                  color = c.inkSoft,
                  modifier = Modifier.weight(1f),
                )
                var previewOn by remember { mutableStateOf(true) }
                GlassToggle(checked = previewOn, onChange = { previewOn = it }, accent = Candy.Terracotta)
              }
            }
          }

          // ── Artefact Liquid Glass & Motion Controls ──────────────────────────
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Liquid Glass & Motion", style = ClearType.Title, color = c.ink)

            // Appearance: Liquid Glass vs Clean
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              DeskChip(
                label = "Liquid Glass",
                selected = !ClearAppearance.clean,
                onClick = { ClearAppearance.update(context, false) },
                modifier = Modifier.weight(1f),
              )
              DeskChip(
                label = "Clean",
                selected = ClearAppearance.clean,
                onClick = { ClearAppearance.update(context, true) },
                modifier = Modifier.weight(1f),
              )
            }

            // Wallpaper: Minimal (default) vs Aurora vs Liquid
            if (!ClearAppearance.clean) {
              Text("Wallpaper", style = ClearType.Label, color = c.inkSoft)
              LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                item {
                  DeskChip(
                    label = "Minimal",
                    selected = GlassSettings.wallpaper == Wallpaper.Minimal,
                    onClick = { GlassSettings.updateWallpaper(context, Wallpaper.Minimal) },
                  )
                }
                item {
                  DeskChip(
                    label = "Aurora",
                    selected = GlassSettings.wallpaper == Wallpaper.Aurora,
                    onClick = { GlassSettings.updateWallpaper(context, Wallpaper.Aurora) },
                  )
                }
                item {
                  DeskChip(
                    label = "Liquid",
                    selected = GlassSettings.wallpaper == Wallpaper.Liquid,
                    onClick = { GlassSettings.updateWallpaper(context, Wallpaper.Liquid) },
                  )
                }
              }
            }

            // Glass Style Presets (Clear / Frosted / Crystal / Lite)
            Text("Glass look", style = ClearType.Label, color = c.inkSoft)
            LazyRow(
              modifier = Modifier.fillMaxWidth(),
              contentPadding = PaddingValues(horizontal = 2.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              itemsIndexed(ArtefactGlassStyle.Presets) { idx, preset ->
                DeskChip(
                  label = GLASS_PRESET_NAMES[idx],
                  selected = GlassSettings.style == preset,
                  onClick = { GlassSettings.update(context, preset) },
                )
              }
            }

            // Motion Spring Presets (Calm / Normal / Bouncy / Jelly)
            Text("Motion springs", style = ClearType.Label, color = c.inkSoft)
            LazyRow(
              modifier = Modifier.fillMaxWidth(),
              contentPadding = PaddingValues(horizontal = 2.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              itemsIndexed(MotionStyle.Presets) { idx, preset ->
                DeskChip(
                  label = MOTION_PRESET_NAMES[idx],
                  selected = MotionSettings.style == preset,
                  onClick = { MotionSettings.update(context, preset) },
                )
              }
            }

            // Adaptive luminance toggle
            ArtefactToggleSettingRow(
              title = "Adaptive luminance",
              subtitle = "Samples the screen behind glass to adjust frost and contrast live.",
              checked = GlassSettings.adaptive,
              accent = Candy.Terracotta,
              onChange = { GlassSettings.updateAdaptive(context, it) },
            )

            // Reduce transparency toggle
            ArtefactToggleSettingRow(
              title = "Reduce transparency",
              subtitle = "Use crisp solid surfaces instead of refractive Liquid Glass.",
              checked = ThemeSettings.reducedTransparency.value,
              accent = Candy.Terracotta,
              onChange = { ThemeSettings.reducedTransparency.value = it },
            )

            // System font toggle
            ArtefactToggleSettingRow(
              title = "System font",
              subtitle = "Switch between Artefact's Outfit font and your device font.",
              checked = AppFont.system,
              accent = Candy.Terracotta,
              onChange = { AppFont.update(context, it) },
            )

            // Haptic feedback toggle
            ArtefactToggleSettingRow(
              title = "Haptic feedback",
              subtitle = "Crisp tactile pulses on glass presses, switches, and blooms.",
              checked = GlassSettings.haptics,
              accent = Candy.Terracotta,
              onChange = { GlassSettings.updateHaptics(context, it) },
            )

            TextButton(
              onClick = {
                GlassSettings.update(context, ArtefactGlassStyle.Default)
                GlassSettings.updateAdaptive(context, false)
                GlassSettings.updateWallpaper(context, Wallpaper.Minimal)
                GlassSettings.updateHaptics(context, true)
                MotionSettings.update(context, MotionStyle.Default)
                MotionSettings.updateCurve(context, EaseCurve.Drawer)
                MotionSettings.updateDuration(context, 1f)
                ClearAppearance.update(context, false)
                AppFont.update(context, false)
                ThemeSettings.reducedTransparency.value = false
              },
            ) {
              Text("Reset glass & motion defaults", color = Candy.Tomato, maxLines = 1, softWrap = false)
            }
          }

          HorizontalDivider(color = c.line)

          // ── Theme switcher ───────────────────────────────────────────────────
          Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
            Text(
              "Theme",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            )
            MultiChoiceSegmentedButtonRow {
              THEME_OPTIONS.forEachIndexed { index, theme ->
                SegmentedButton(
                  shape =
                    SegmentedButtonDefaults.itemShape(index = index, count = THEME_OPTIONS.size),
                  onCheckedChange = {
                    selectedTheme = theme
                    ThemeSettings.themeOverride.value = theme
                    modelManagerViewModel.saveThemeOverride(theme)
                    val uiModeManager =
                      context.applicationContext.getSystemService(Context.UI_MODE_SERVICE)
                        as UiModeManager
                    if (theme == Theme.THEME_AUTO) {
                      uiModeManager.setApplicationNightMode(UiModeManager.MODE_NIGHT_AUTO)
                    } else if (theme == Theme.THEME_LIGHT) {
                      uiModeManager.setApplicationNightMode(UiModeManager.MODE_NIGHT_NO)
                    } else {
                      uiModeManager.setApplicationNightMode(UiModeManager.MODE_NIGHT_YES)
                    }
                  },
                  checked = theme == selectedTheme,
                  label = { Text(themeLabel(theme), maxLines = 1, softWrap = false) },
                )
              }
            }
          }

          // ── HF Token management ──────────────────────────────────────────────
          Column(
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text(
              "HuggingFace access token",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            )
            val curHfToken = hfToken
            if (curHfToken != null && curHfToken.accessToken.isNotEmpty()) {
              Text(
                "Active · " + curHfToken.accessToken.substring(0, min(16, curHfToken.accessToken.length)) + "…",
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum, zero"),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                "Expires at: ${dateFormatter.format(Instant.ofEpochMilli(curHfToken.expiresAtMs))}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            } else {
              Text(
                "Not available",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                "The token will be automatically retrieved when a gated model is downloaded",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              OutlinedButton(
                onClick = {
                  modelManagerViewModel.clearAccessToken()
                  hfToken = null
                },
                enabled = curHfToken != null,
              ) {
                Text("Clear")
              }
              val handleSaveToken = {
                modelManagerViewModel.saveAccessToken(
                  accessToken = customHfToken,
                  refreshToken = "",
                  expiresAt = System.currentTimeMillis() + 1000L * 60 * 60 * 24 * 365 * 10,
                )
                hfToken = modelManagerViewModel.getTokenStatusAndData().data
                focusManager.clearFocus()
              }
              BasicTextField(
                value = customHfToken,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { handleSaveToken() }),
                modifier =
                  Modifier.fillMaxWidth()
                    .padding(top = 4.dp)
                    .focusRequester(focusRequester)
                    .onFocusChanged { isFocused = it.isFocused },
                onValueChange = { customHfToken = it },
                textStyle = TextStyle(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
              ) { innerTextField ->
                Box(
                  modifier =
                    Modifier.border(
                        width = if (isFocused) 2.dp else 1.dp,
                        color =
                          if (isFocused) MaterialTheme.colorScheme.primary
                          else MaterialTheme.colorScheme.outline,
                        shape = CircleShape,
                      )
                      .height(40.dp),
                  contentAlignment = Alignment.CenterStart,
                ) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.padding(start = 16.dp).weight(1f)) {
                      if (customHfToken.isEmpty()) {
                        Text(
                          "Enter token manually",
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                          style = MaterialTheme.typography.bodySmall,
                        )
                      }
                      innerTextField()
                    }
                    if (customHfToken.isNotEmpty()) {
                      IconButton(modifier = Modifier.offset(x = 1.dp), onClick = handleSaveToken) {
                        Icon(
                          Icons.Rounded.CheckCircle,
                          contentDescription = stringResource(R.string.cd_done_icon),
                        )
                      }
                    }
                  }
                }
              }
            }
          }

          // ── Box Security: Biometric lock toggle ──────────────────────────────
          val dbEncEnabled by BiometricEncryptionManager.isEnabledFlow.collectAsState()
          val biometricLockEnabled = remember { mutableStateOf(AppLockManager.isBiometricLockEnabled()) }
          ArtefactToggleSettingRow(
            title = "Biometric lock",
            subtitle = if (dbEncEnabled) {
              "Covered by database encryption — disable that first to use this."
            } else {
              "Require biometric authentication to access the app."
            },
            checked = biometricLockEnabled.value,
            accent = Candy.Terracotta,
            onChange = {
              if (!dbEncEnabled) {
                AppLockManager.setBiometricLockEnabled(context, it)
                biometricLockEnabled.value = it
              }
            },
          )

          // ── Box Security: Allow screenshots toggle ───────────────────────────
          val screenshotsEnabled = remember { mutableStateOf(AppLockManager.isScreenshotsEnabled()) }
          ArtefactToggleSettingRow(
            title = "Allow screenshots",
            subtitle = "Allow the app to appear in screenshots and screen recordings. Off by default for privacy.",
            checked = screenshotsEnabled.value,
            accent = Candy.Terracotta,
            onChange = {
              AppLockManager.setScreenshotsEnabled(context, it)
              screenshotsEnabled.value = it
            },
          )

          // ── Box Security: Biometric database encryption toggle ───────────────
          BiometricEncryptionSection(context)

          // ── Box Security: Offline mode toggle ────────────────────────────────
          val offlineEnabled = OfflineMode.isEnabled.collectAsState()
          ArtefactToggleSettingRow(
            title = "Offline mode",
            subtitle = "Block all network requests. Models must be pre-downloaded.",
            checked = offlineEnabled.value,
            accent = Candy.Terracotta,
            onChange = { OfflineMode.setEnabled(context, it) },
          )

          // Privacy notice
          Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
            Text(
              "Privacy",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            )
            Text(
              "Box is a privacy-focused fork of Google AI Edge Gallery. " +
                "Chat history is encrypted with SQLCipher. " +
                "Biometric authentication protects app access. " +
                "Not affiliated with Google.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          // Third party licenses
          Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
            Text(
              "Third-party libraries",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            )
            OutlinedButton(
              onClick = {
                val intent = Intent(context, OssLicensesMenuActivity::class.java)
                context.startActivity(intent)
              },
            ) {
              Text("View licenses")
            }
          }

          // About
          Column(
            modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text(
              "About",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            )
            Text(
              "Box · Private on-device AI studio",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              "Version: v${BuildConfig.VERSION_NAME}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ClickableLink(
              url = "https://github.com/kernel-tester-x/Box",
              linkText = "github.com/kernel-tester-x/Box",
              modifier = Modifier.padding(top = 2.dp),
            )
            ClickableLink(
              url = "https://kernel-tester-x.github.io/Box/",
              linkText = "kernel-tester-x.github.io/Box",
              modifier = Modifier.padding(top = 2.dp),
            )
          }

          // Privacy & Legal
          Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
            Text(
              "Privacy & Legal",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            )
            ClickableLink(
              url = "https://ai.google.dev/gemma/terms",
              linkText = stringResource(R.string.tos_dialog_title_gemma),
              modifier = Modifier.padding(top = 4.dp),
            )
            ClickableLink(
              url = "https://ai.google.dev/gemma/prohibited_use_policy",
              linkText = stringResource(R.string.settings_dialog_gemma_prohibited_use_policy),
              modifier = Modifier.padding(top = 8.dp),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
          horizontalArrangement = Arrangement.End,
        ) {
          Button(onClick = { onDismissed() }) { Text("Close", maxLines = 1, softWrap = false) }
        }
      }
    }
  }

  if (showTos) {
    AppTosDialog(onTosAccepted = { showTos = false }, viewingMode = true)
  }
}

@Composable
private fun ArtefactToggleSettingRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  accent: Color,
  onChange: (Boolean) -> Unit,
) {
  val c = clear
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(
      modifier = Modifier.weight(1f).padding(end = 12.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(title, style = ClearType.BodyStrong, color = c.ink)
      Text(subtitle, style = ClearType.Label, color = c.inkSoft)
    }
    GlassToggle(checked = checked, onChange = onChange, accent = accent)
  }
}

@Composable
private fun BiometricEncryptionSection(context: Context) {
  val activity = remember(context) {
    var ctx: Context = context
    while (ctx is android.content.ContextWrapper && ctx !is FragmentActivity) {
      ctx = ctx.baseContext
    }
    ctx as? FragmentActivity
  }
  var isEnabled by remember { mutableStateOf(BiometricEncryptionManager.isEnabled(context)) }
  var hardwareLevel by remember {
    mutableStateOf(if (isEnabled) BiometricEncryptionManager.getHardwareLevel() else "")
  }
  var showEnableDialog by remember { mutableStateOf(false) }
  var showDisableDialog by remember { mutableStateOf(false) }
  var statusText by remember { mutableStateOf("") }

  Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
    ArtefactToggleSettingRow(
      title = "Biometric database encryption",
      subtitle = "Protect the database key with biometrics. If your biometrics change, you may lose access to chat history.",
      checked = isEnabled,
      accent = Candy.Terracotta,
      onChange = {
        statusText = ""
        if (it) showEnableDialog = true else showDisableDialog = true
      },
    )
    if (isEnabled && hardwareLevel.isNotEmpty()) {
      Spacer(modifier = Modifier.height(4.dp))
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          if (hardwareLevel == "StrongBox") Icons.Rounded.Security else Icons.Rounded.Shield,
          contentDescription = null,
          tint = Candy.Terracotta,
          modifier = Modifier.padding(end = 4.dp).size(16.dp),
        )
        Text(
          "Protected by $hardwareLevel",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }
    }
    if (statusText.isNotEmpty()) {
      Text(
        statusText,
        style = MaterialTheme.typography.bodySmall,
        color = Candy.Tomato,
      )
    }
  }

  if (showEnableDialog) {
    AlertDialog(
      onDismissRequest = { showEnableDialog = false },
      title = { Text("Enable biometric encryption?") },
      text = {
        Text(
          "Your database key will be encrypted with your biometrics. " +
            "If you change or remove your biometrics, you will lose access to your chat history.\n\n" +
            "Biometric lock will be disabled automatically (database encryption already protects app access).\n\n" +
            "Export important chats before enabling.",
        )
      },
      confirmButton = {
        TextButton(onClick = {
          showEnableDialog = false
          if (activity == null) return@TextButton
          BiometricEncryptionManager.promptEncrypt(
            activity = activity,
            onSuccess = { cipher ->
              val plain = SecurityUtils.getOrCreatePlainPassphrase(context)
              BiometricEncryptionManager.storeEncryptedPassphrase(context, cipher, plain)
              SecurityUtils.clearPlainPassphrase(context)
              PassphraseHolder.set(plain)
              isEnabled = true
              hardwareLevel = BiometricEncryptionManager.getHardwareLevel()
              AppLockManager.setBiometricLockEnabled(context, false)
            },
            onFailure = { _, _ -> statusText = "Authentication failed" },
            onError = { _, msg -> statusText = msg.toString() },
          )
        }) {
          Text("Enable")
        }
      },
      dismissButton = {
        TextButton(onClick = { showEnableDialog = false }) { Text("Cancel") }
      },
    )
  }

  if (showDisableDialog) {
    AlertDialog(
      onDismissRequest = { showDisableDialog = false },
      title = { Text("Disable biometric encryption?") },
      text = { Text("Authenticate to confirm. The database key will be stored without biometric protection.") },
      confirmButton = {
        TextButton(onClick = {
          showDisableDialog = false
          if (activity == null) return@TextButton
          BiometricEncryptionManager.promptDecrypt(
            activity = activity,
            context = context,
            onSuccess = { cipher ->
              val plain = BiometricEncryptionManager.decryptPassphrase(context, cipher)
              SecurityUtils.storePlainPassphrase(context, plain)
              BiometricEncryptionManager.disable(context)
              PassphraseHolder.clear()
              isEnabled = false
              hardwareLevel = ""
            },
            onFailure = { _, _ -> statusText = "Authentication failed" },
            onError = { _, msg -> statusText = msg.toString() },
          )
        }) {
          Text("Disable")
        }
      },
      dismissButton = {
        TextButton(onClick = { showDisableDialog = false }) { Text("Cancel") }
      },
    )
  }
}

private fun themeLabel(theme: Theme): String {
  return when (theme) {
    Theme.THEME_AUTO -> "Auto"
    Theme.THEME_LIGHT -> "Light"
    Theme.THEME_DARK -> "Dark"
    else -> "Unknown"
  }
}

@Composable
private fun InAppUpdateCard() {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val c = clear
  var isChecking by remember { mutableStateOf(false) }
  var isDownloading by remember { mutableStateOf(false) }
  var progress by remember { mutableStateOf(0f) }
  var statusText by remember { mutableStateOf("Tap to check for smart delta patches") }
  var availableUpdate by remember { mutableStateOf<BoxReleaseUpdate?>(null) }
  var preparedApk by remember { mutableStateOf<File?>(null) }
  var showInstalledNotes by remember { mutableStateOf(false) }
  val isOffline by OfflineMode.isEnabled.collectAsState()

  GlassCard(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedRectangle(24.dp),
  ) {
    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            "App Updates",
            style = ClearType.BodyStrong,
            color = c.ink,
          )
          Text(
            statusText,
            style = ClearType.Label,
            color = c.inkSoft,
          )
        }
        Spacer(modifier = Modifier.size(8.dp))
        when {
          preparedApk != null -> {
            GlassPill(
              onClick = {
                val apk = preparedApk ?: return@GlassPill
                when (BoxAppUpdater.launchInstaller(context, apk)) {
                  InstallLaunchResult.LAUNCHED -> {
                    statusText = "Installer opened. Tap Update to finish."
                  }
                  InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION -> {
                    statusText = "Allow 'Install unknown apps' for Box, then tap Install again."
                  }
                }
              },
              tint = Candy.Terracotta,
              height = 38.dp,
            ) {
              Text(
                "Install",
                style = ClearType.BodyStrong,
                color = Color.White,
                maxLines = 1,
                softWrap = false,
              )
            }
          }
          availableUpdate != null && !isDownloading -> {
            val upd = availableUpdate!!
            val label =
              if (upd.hasSmartPatch) {
                "Patch (${BoxAppUpdater.formatBytes(upd.patchSizeBytes)})"
              } else {
                "Update (${BoxAppUpdater.formatBytes(upd.fullApkSizeBytes)})"
              }
            GlassPill(
              onClick = {
                if (isOffline) {
                  statusText = "Offline mode is on — disable it below to download updates."
                  return@GlassPill
                }
                isDownloading = true
                progress = 0f
                scope.launch {
                  try {
                    val apk =
                      BoxAppUpdater.downloadAndPrepareApk(context, upd) { stage, frac ->
                        statusText = stage
                        progress = frac
                      }
                    preparedApk = apk
                    isDownloading = false
                    when (BoxAppUpdater.launchInstaller(context, apk)) {
                      InstallLaunchResult.LAUNCHED -> {
                        statusText = "Installer opened. Tap Update to finish."
                      }
                      InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION -> {
                        statusText = "Allow 'Install unknown apps' for Box, then tap Install."
                      }
                    }
                  } catch (e: Exception) {
                    isDownloading = false
                    statusText = "Update failed: ${e.message ?: "unknown error"}"
                  }
                }
              },
              tint = Candy.Terracotta,
              height = 38.dp,
            ) {
              Text(
                label,
                style = ClearType.BodyStrong,
                color = Color.White,
                maxLines = 1,
                softWrap = false,
              )
            }
          }
          else -> {
            GlassPill(
              onClick = {
                if (isChecking || isDownloading) return@GlassPill
                if (isOffline) {
                  statusText = "Offline mode is on — disable it below to check updates."
                  return@GlassPill
                }
                isChecking = true
                statusText = "Checking GitHub Releases…"
                scope.launch {
                  when (val res = BoxAppUpdater.checkForUpdate(BuildConfig.VERSION_NAME)) {
                    is UpdateCheckResult.UpToDate -> {
                      availableUpdate = null
                      statusText = "Up to date (${res.currentTag})"
                    }
                    is UpdateCheckResult.Available -> {
                      availableUpdate = res.update
                      statusText =
                        if (res.update.hasSmartPatch) {
                          "${res.update.latestTag} ready · Smart patch ${BoxAppUpdater.formatBytes(res.update.patchSizeBytes)}"
                        } else {
                          "${res.update.latestTag} ready · Full APK ${BoxAppUpdater.formatBytes(res.update.fullApkSizeBytes)}"
                        }
                    }
                    is UpdateCheckResult.Error -> {
                      statusText = res.message
                    }
                  }
                  isChecking = false
                }
              },
              tint = Candy.Terracotta,
              height = 38.dp,
            ) {
              Text(
                if (isChecking) "Checking…" else if (isDownloading) "${(progress * 100).toInt()}%" else "Check",
                style = ClearType.BodyStrong,
                color = Color.White,
                maxLines = 1,
                softWrap = false,
              )
            }
          }
        }
      }
      if (isDownloading) {
        LinearProgressIndicator(
          progress = { progress.coerceIn(0f, 1f) },
          modifier = Modifier.fillMaxWidth().height(6.dp),
          color = Candy.Terracotta,
        )
      }
      val updNotes = availableUpdate?.releaseNotes.orEmpty()
      if (availableUpdate != null && updNotes.isNotBlank()) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            "What's new in ${availableUpdate?.latestTag.orEmpty()}",
            style = ClearType.Label,
            color = Candy.Terracotta,
          )
          Text(
            updNotes,
            style = ClearType.Caption,
            color = c.inkSoft,
          )
        }
      } else {
        Text(
          if (showInstalledNotes) "Hide changelog ▲" else "What's new in v${BuildConfig.VERSION_NAME} ▼",
          style = ClearType.Caption,
          color = Candy.Terracotta,
          modifier = Modifier.clickable { showInstalledNotes = !showInstalledNotes }.padding(top = 2.dp),
        )
        if (showInstalledNotes) {
          Text(
            BoxAppUpdater.CURRENT_VERSION_NOTES,
            style = ClearType.Caption,
            color = c.inkSoft,
          )
        }
      }
    }
  }
}
