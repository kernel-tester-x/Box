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

import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.box.gallery.ui.atomic.AtomicEnginePrefs
import com.box.gallery.ui.atomic.KvCacheCompression
import com.box.gallery.ui.glass.Capsule
import com.box.gallery.ui.glass.Feel
import com.box.gallery.ui.glass.GlassToggle
import com.box.gallery.ui.glass.Squircle
import com.box.gallery.ui.glass.pressable
import com.box.gallery.ui.theme.Candy
import com.box.gallery.ui.theme.ClearType
import com.box.gallery.ui.theme.clear
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.BooleanSwitchConfig
import com.google.ai.edge.gallery.data.BottomSheetSelectorConfig
import com.google.ai.edge.gallery.data.BottomSheetSelectorItem
import com.google.ai.edge.gallery.data.Config
import com.google.ai.edge.gallery.data.LabelConfig
import com.google.ai.edge.gallery.data.NumberSliderConfig
import com.google.ai.edge.gallery.data.SegmentedButtonConfig
import com.google.ai.edge.gallery.data.ValueType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TAG = "AGConfigDialog"

private data class Tab(@StringRes val labelResId: Int)

private val TABS =
  listOf(
    Tab(labelResId = R.string.config_dialog_tab_model_configs),
    Tab(labelResId = R.string.config_dialog_tab_system_prompt),
  )

/**
 * Redesigned Artefact Liquid Glass configuration sheet matching Atomic Chat's minimal aesthetic.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfigDialog(
  title: String,
  configs: List<Config>,
  initialValues: Map<String, Any>,
  onDismissed: () -> Unit,
  onOk: (values: Map<String, Any>, oldSystemPrompt: String, newSystemPrompt: String) -> Unit,
  okBtnLabel: String = "Apply",
  subtitle: String = "",
  showCancel: Boolean = true,
  showSystemPromptEditorTab: Boolean = false,
  defaultSystemPrompt: String = "",
  curSystemPrompt: String = "",
  showKvCompression: Boolean = false,
  onKvCompressionChanged: (KvCacheCompression) -> Unit = {},
) {
  val c = clear
  val context = LocalContext.current
  val values: SnapshotStateMap<String, Any> = remember {
    mutableStateMapOf<String, Any>().apply { putAll(initialValues) }
  }
  val interactionSource = remember { MutableInteractionSource() }
  var selectedTabIndex by remember { mutableIntStateOf(0) }
  val savedSystemPrompt = remember { curSystemPrompt }
  var systemPrompt by remember { mutableStateOf(curSystemPrompt) }
  val initialKvMode = remember { AtomicEnginePrefs.getKvCacheCompression(context) }
  var selectedKvMode by remember { mutableStateOf(initialKvMode) }

  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val sheetBg = if (c.dark) Color(0xFF14161A) else Color(0xFFF6F7F9)
  val cardBg = if (c.dark) Color(0xFF1E2128) else Color.White
  val pillTrackBg = if (c.dark) Color(0xFF1A1D24) else Color(0xFFE9ECF2)
  val activePillBg = if (c.dark) Color(0xFF2B303A) else Color.White

  ModalBottomSheet(
    onDismissRequest = onDismissed,
    sheetState = sheetState,
    containerColor = sheetBg,
    contentColor = c.ink,
    shape = Squircle(28.dp),
  ) {
    val focusManager = LocalFocusManager.current
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .clickable(interactionSource = interactionSource, indication = null) {
          focusManager.clearFocus()
        }
        .padding(horizontal = 18.dp)
        .padding(bottom = 24.dp)
        .navigationBarsPadding()
        .imePadding()
        .animateContentSize(animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f)),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(title, style = ClearType.Title, color = c.ink)
          if (subtitle.isNotEmpty()) {
            Text(subtitle, style = ClearType.Caption, color = c.inkSoft)
          }
        }
        Box(
          modifier = Modifier
            .size(34.dp)
            .clip(Capsule)
            .background(cardBg)
            .pressable(onClick = onDismissed, shape = Capsule, feel = Feel.Tap, lightweight = true),
          contentAlignment = Alignment.Center,
        ) {
          Icon(Icons.Rounded.Close, contentDescription = "Close", tint = c.inkSoft, modifier = Modifier.size(18.dp))
        }
      }

      if (showSystemPromptEditorTab) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(Capsule)
            .background(pillTrackBg)
            .padding(4.dp),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          TABS.forEachIndexed { index, tab ->
            val selected = selectedTabIndex == index
            Box(
              modifier = Modifier
                .weight(1f)
                .clip(Capsule)
                .background(if (selected) activePillBg else Color.Transparent)
                .pressable(
                  onClick = { selectedTabIndex = index },
                  shape = Capsule,
                  feel = Feel.Tick,
                  lightweight = true,
                )
                .padding(vertical = 9.dp),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = stringResource(tab.labelResId),
                style = ClearType.Label,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) c.ink else c.inkSoft,
                maxLines = 1,
                softWrap = false,
              )
            }
          }
        }
      }

      AnimatedContent(
        targetState = selectedTabIndex,
        modifier = Modifier.weight(1f, fill = false).clipToBounds(),
        transitionSpec = {
          val forward = targetState > initialState
          (fadeIn(tween(200)) + slideInHorizontally(tween(240)) { if (forward) it / 8 else -it / 8 }) togetherWith
            (fadeOut(tween(140)) + slideOutHorizontally(tween(180)) { if (forward) -it / 8 else it / 8 })
        },
        label = "configTabContent",
      ) { tabIdx ->
        if (tabIdx == 0) {
          Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            if (showKvCompression) {
              KvCompressionCard(
                selected = selectedKvMode,
                onSelect = { selectedKvMode = it },
                cardBg = cardBg,
                pillTrackBg = pillTrackBg,
                activePillBg = activePillBg,
              )
            }
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .clip(Squircle(20.dp))
                .background(cardBg)
                .padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
              ConfigEditorsPanel(configs = configs, values = values)
            }
          }
        } else {
          Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
              modifier = Modifier
                .fillMaxWidth()
                .clip(Squircle(18.dp))
                .background(cardBg)
                .padding(14.dp),
            ) {
              BasicTextField(
                value = systemPrompt,
                onValueChange = { systemPrompt = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 4,
                textStyle = ClearType.Body.copy(color = c.ink),
                cursorBrush = SolidColor(Candy.Sky),
                decorationBox = { inner ->
                  if (systemPrompt.isEmpty()) {
                    Text("Custom system instructions for this chat...", style = ClearType.Body, color = c.inkSoft)
                  }
                  inner()
                },
              )
            }
            Box(
              modifier = Modifier
                .clip(Capsule)
                .background(cardBg)
                .pressable(
                  onClick = { systemPrompt = defaultSystemPrompt },
                  shape = Capsule,
                  feel = Feel.Tick,
                  lightweight = true,
                )
                .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
              Text(stringResource(R.string.restore_default), style = ClearType.Caption, color = c.inkSoft)
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (showCancel) {
          Box(
            modifier = Modifier
              .weight(1f)
              .clip(Capsule)
              .background(cardBg)
              .pressable(onClick = onDismissed, shape = Capsule, feel = Feel.Tap, lightweight = true)
              .padding(vertical = 13.dp),
            contentAlignment = Alignment.Center,
          ) {
            Text("Cancel", style = ClearType.BodyStrong, color = c.inkSoft)
          }
        }
        Box(
          modifier = Modifier
            .weight(1f)
            .clip(Capsule)
            .background(Candy.Sky)
            .pressable(
              onClick = {
                Log.d(TAG, "Values from dialog: $values")
                if (showKvCompression && selectedKvMode != initialKvMode) {
                  AtomicEnginePrefs.setKvCacheCompression(context, selectedKvMode)
                  onKvCompressionChanged(selectedKvMode)
                }
                onOk(values.toMap(), savedSystemPrompt, systemPrompt)
              },
              shape = Capsule,
              feel = Feel.Confirm,
              lightweight = true,
            )
            .padding(vertical = 13.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(okBtnLabel, style = ClearType.BodyStrong, color = Color.White)
        }
      }
    }
  }
}

@Composable
private fun KvCompressionCard(
  selected: KvCacheCompression,
  onSelect: (KvCacheCompression) -> Unit,
  cardBg: Color,
  pillTrackBg: Color,
  activePillBg: Color,
) {
  val c = clear
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(Squircle(20.dp))
      .background(cardBg)
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column {
        Text("KV cache compression", style = ClearType.BodyStrong, color = c.ink)
        Text("TurboQuant Flash Attention · lower RAM, longer context", style = ClearType.Caption, color = c.inkSoft)
      }
    }
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .clip(Capsule)
        .background(pillTrackBg)
        .padding(4.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      KvCacheCompression.entries.forEach { mode ->
        val isSelected = mode == selected
        Box(
          modifier = Modifier
            .weight(1f)
            .clip(Capsule)
            .background(if (isSelected) Candy.Sky.copy(alpha = 0.22f) else Color.Transparent)
            .pressable(
              onClick = { onSelect(mode) },
              shape = Capsule,
              feel = Feel.Tick,
              lightweight = true,
            )
            .padding(vertical = 8.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = mode.label,
            style = ClearType.Caption,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (isSelected) Candy.Sky else c.inkSoft,
            maxLines = 1,
            softWrap = false,
          )
        }
      }
    }
  }
}

@Composable
fun ConfigEditorsPanel(configs: List<Config>, values: SnapshotStateMap<String, Any>) {
  for (config in configs) {
    when (config) {
      is LabelConfig -> LabelRow(config = config, values = values)
      is NumberSliderConfig -> NumberSliderRow(config = config, values = values)
      is BooleanSwitchConfig -> BooleanSwitchRow(config = config, values = values)
      is SegmentedButtonConfig -> SegmentedButtonRow(config = config, values = values)
      is BottomSheetSelectorConfig -> BottomSheetSelectorRow(config = config, values = values)
      else -> {}
    }
  }
}

@Composable
fun LabelRow(config: LabelConfig, values: SnapshotStateMap<String, Any>) {
  val c = clear
  val label = try { values[config.key.label] as String } catch (_: Exception) { "" }
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(config.key.label, style = ClearType.BodyStrong, color = c.ink)
    Box(
      modifier = Modifier
        .clip(Capsule)
        .background(if (c.dark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.05f))
        .padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
      Text(
        text = label,
        style = ClearType.Label.copy(fontFeatureSettings = "tnum, zero"),
        color = c.ink,
      )
    }
  }
}

fun getTextFieldDisplayValue(valueType: ValueType, value: Float): String {
  return try {
    when (valueType) {
      ValueType.FLOAT -> "%.2f".format(value)
      ValueType.INT -> "${value.toInt()}"
      else -> ""
    }
  } catch (_: Exception) {
    ""
  }
}

@Composable
fun NumberSliderRow(config: NumberSliderConfig, values: SnapshotStateMap<String, Any>) {
  val c = clear
  val chipBg = if (c.dark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.05f)
  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
    var isFocused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val rawVal = try {
      (values[config.key.label] as? Number)?.toFloat() ?: config.sliderMin
    } catch (_: Exception) {
      config.sliderMin
    }
    var customValue by remember {
      mutableStateOf(getTextFieldDisplayValue(config.valueType, rawVal))
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(config.key.label, style = ClearType.BodyStrong, color = c.ink)
      Box(
        modifier = Modifier
          .width(74.dp)
          .clip(Squircle(10.dp))
          .background(chipBg)
          .padding(horizontal = 10.dp, vertical = 5.dp),
        contentAlignment = Alignment.CenterEnd,
      ) {
        BasicTextField(
          value = if (isFocused) customValue else getTextFieldDisplayValue(config.valueType, rawVal),
          onValueChange = { str ->
            customValue = str
            val parsed = str.toFloatOrNull()
            if (parsed != null) {
              val clamped = parsed.coerceIn(config.sliderMin, config.sliderMax)
              values[config.key.label] = when (config.valueType) {
                ValueType.INT -> clamped.toInt()
                else -> clamped
              }
            }
          },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
          textStyle = ClearType.Label.copy(
            color = c.ink,
            textAlign = TextAlign.End,
            fontFeatureSettings = "tnum, zero",
          ),
          cursorBrush = SolidColor(Candy.Sky),
          modifier = Modifier
            .fillMaxWidth()
            .focusRequester(focusRequester)
            .onFocusChanged { state ->
              isFocused = state.isFocused
              if (state.isFocused) {
                customValue = getTextFieldDisplayValue(config.valueType, rawVal)
              }
            },
        )
      }
    }

    Slider(
      value = rawVal.coerceIn(config.sliderMin, config.sliderMax),
      onValueChange = { newVal ->
        values[config.key.label] = when (config.valueType) {
          ValueType.INT -> newVal.toInt()
          else -> newVal
        }
        customValue = getTextFieldDisplayValue(config.valueType, newVal)
      },
      valueRange = config.sliderMin..config.sliderMax,
      colors = SliderDefaults.colors(
        thumbColor = Candy.Sky,
        activeTrackColor = Candy.Sky,
        inactiveTrackColor = if (c.dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.10f),
      ),
      modifier = Modifier.fillMaxWidth(),
    )
  }
}

@Composable
fun BooleanSwitchRow(config: BooleanSwitchConfig, values: SnapshotStateMap<String, Any>) {
  val c = clear
  val checked = (values[config.key.label] as? Boolean) ?: false
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(config.key.label, style = ClearType.BodyStrong, color = c.ink)
    GlassToggle(
      checked = checked,
      onChange = { values[config.key.label] = it },
      accent = Candy.Sky,
    )
  }
}

@Composable
fun SegmentedButtonRow(config: SegmentedButtonConfig, values: SnapshotStateMap<String, Any>) {
  val c = clear
  val trackBg = if (c.dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.05f)
  val selectedOptions: List<String> = remember(values[config.key.label]) {
    val raw = values[config.key.label] as? String ?: ""
    if (raw.isEmpty()) emptyList() else raw.split(",").map { it.trim() }
  }

  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(config.key.label, style = ClearType.BodyStrong, color = c.ink)
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .clip(Capsule)
        .background(trackBg)
        .padding(4.dp),
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      config.options.forEach { option ->
        val selected = selectedOptions.contains(option)
        Box(
          modifier = Modifier
            .weight(1f)
            .clip(Capsule)
            .background(if (selected) Candy.Sky.copy(alpha = 0.22f) else Color.Transparent)
            .pressable(
              onClick = {
                if (config.allowMultiple) {
                  val next = selectedOptions.toMutableList()
                  if (selected) next.remove(option) else next.add(option)
                  values[config.key.label] = next.joinToString(",")
                } else {
                  values[config.key.label] = option
                }
              },
              shape = Capsule,
              feel = Feel.Tick,
              lightweight = true,
            )
            .padding(vertical = 8.dp),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = option,
            style = ClearType.Caption,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Candy.Sky else c.inkSoft,
            maxLines = 1,
            softWrap = false,
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheetSelectorRow(
  config: BottomSheetSelectorConfig,
  values: SnapshotStateMap<String, Any>,
) {
  val c = clear
  val chipBg = if (c.dark) Color.White.copy(alpha = 0.07f) else Color.Black.copy(alpha = 0.05f)
  var showBottomSheet by remember { mutableStateOf(false) }
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val scope = rememberCoroutineScope()
  val curLabel = values[config.key.label] as? String ?: ""

  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(config.key.label, style = ClearType.BodyStrong, color = c.ink)
    Row(
      modifier = Modifier
        .clip(Capsule)
        .background(chipBg)
        .pressable(onClick = { showBottomSheet = true }, shape = Capsule, feel = Feel.Tap, lightweight = true)
        .padding(start = 14.dp, end = 10.dp, top = 7.dp, bottom = 7.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(curLabel, style = ClearType.Label, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Icon(Icons.Rounded.ArrowDropDown, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(18.dp))
    }
  }

  if (showBottomSheet) {
    ModalBottomSheet(
      onDismissRequest = { showBottomSheet = false },
      sheetState = sheetState,
      containerColor = if (c.dark) Color(0xFF14161A) else Color(0xFFF6F7F9),
      shape = Squircle(28.dp),
    ) {
      LazyColumn(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 18.dp)
          .padding(bottom = 24.dp)
          .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        items(config.options) { item: BottomSheetSelectorItem ->
          val selected = item.label == curLabel
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(Squircle(16.dp))
              .background(if (selected) Candy.Sky.copy(alpha = 0.16f) else chipBg)
              .pressable(
                onClick = {
                  values[config.key.label] = item.label
                  scope.launch {
                    delay(120)
                    showBottomSheet = false
                  }
                },
                shape = Squircle(16.dp),
                feel = Feel.Tick,
                lightweight = true,
              )
              .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(item.label, style = ClearType.BodyStrong, color = if (selected) Candy.Sky else c.ink)
            if (selected) {
              Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = Candy.Sky, modifier = Modifier.size(20.dp))
            }
          }
        }
      }
    }
  }
}
