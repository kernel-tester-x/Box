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

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ListAlt
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.box.gallery.ui.glass.BarGlyphButton
import com.box.gallery.ui.glass.ChromeCapsule
import com.box.gallery.ui.glass.DeskChip
import com.box.gallery.ui.glass.Feel
import com.box.gallery.ui.glass.FourDots
import com.box.gallery.ui.glass.HeaderGlassButton
import com.box.gallery.ui.glass.RoundedRectangle
import com.box.gallery.ui.glass.cardPaint
import com.box.gallery.ui.glass.chipRowFade
import com.box.gallery.ui.glass.glassBar
import com.box.gallery.ui.glass.pressable
import com.box.gallery.ui.glass.riseIn
import com.box.gallery.ui.theme.Tone
import com.box.gallery.ui.theme.ClearType
import com.box.gallery.ui.theme.clear
import com.box.gallery.ui.theme.glowing
import com.google.ai.edge.gallery.R
import com.google.ai.edge.gallery.data.Category
import com.google.ai.edge.gallery.data.CategoryInfo
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.ui.common.tos.AppTosDialog
import com.google.ai.edge.gallery.ui.common.tos.TosViewModel
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import com.google.ai.edge.gallery.ui.theme.telemetryPillStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val PREDEFINED_CATEGORY_ORDER = listOf(Category.LLM.id, Category.IMAGE_GEN.id, Category.VOICE.id, Category.EXPERIMENTAL.id)

private val ARTEFACT_CARD_TONES = listOf(
  Tone.Sage,
  Tone.Sky,
  Tone.Lavender,
  Tone.Peach,
  Tone.Butter,
  Tone.Orchid,
  Tone.Blush,
  Tone.Paper,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
  modelManagerViewModel: ModelManagerViewModel,
  tosViewModel: TosViewModel,
  navigateToTaskScreen: (Task) -> Unit,
  onModelsClicked: () -> Unit,
  navigateToChatHistory: () -> Unit = {},
  onNewChatClicked: () -> Unit = {},
  onImportModelClicked: () -> Unit = {},
  enableAnimation: Boolean,
  modifier: Modifier = Modifier,
  gm4: Boolean = false,
) {
  val uiState by modelManagerViewModel.uiState.collectAsState()
  var showSettingsDialog by remember { mutableStateOf(false) }
  var showTosDialog by remember { mutableStateOf(!tosViewModel.getIsTosAccepted()) }
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  val c = clear

  val tasks = uiState.tasks

  val categoryMap: Map<String, CategoryInfo> =
    remember(tasks) { tasks.associateBy { it.category.id }.mapValues { it.value.category } }
  val sortedCategories =
    remember(categoryMap) {
      categoryMap.keys
        .toList()
        .sortedWith { a, b ->
          val indexA = PREDEFINED_CATEGORY_ORDER.indexOf(a)
          val indexB = PREDEFINED_CATEGORY_ORDER.indexOf(b)
          if (indexA != -1 && indexB != -1) {
            indexA.compareTo(indexB)
          } else if (indexA != -1) {
            -1
          } else if (indexB != -1) {
            1
          } else {
            val ca = categoryMap[a]!!
            val cb = categoryMap[b]!!
            getCategoryLabel(context, ca).compareTo(getCategoryLabel(context, cb))
          }
        }
        .map { categoryMap[it]!! }
    }

  if (!showTosDialog) {
    var loadingModelAllowlistDelayed by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.loadingModelAllowlist) {
      if (uiState.loadingModelAllowlist) {
        delay(200)
        if (uiState.loadingModelAllowlist) {
          loadingModelAllowlistDelayed = true
        }
      } else {
        loadingModelAllowlistDelayed = false
      }
    }

    if (loadingModelAllowlistDelayed) {
      Row(
        modifier = Modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
      ) {
        CircularProgressIndicator(
          color = c.hero,
          trackColor = c.hero.copy(alpha = 0.2f),
          strokeWidth = 3.dp,
          modifier = Modifier.padding(end = 10.dp).size(20.dp),
        )
        Text(
          stringResource(R.string.loading_model_list),
          style = ClearType.Body,
          color = c.hero,
        )
      }
    }

    if (!loadingModelAllowlistDelayed && !uiState.loadingModelAllowlist) {
      val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)

      val requestPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ -> }

      LaunchedEffect(Unit) {
        delay(2000)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
          if (
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
              PackageManager.PERMISSION_GRANTED
          ) {
            requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
          }
        }
      }

      BackHandler(drawerState.isOpen) { scope.launch { drawerState.close() } }

      ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
          ModalDrawerSheet(
            drawerContainerColor = if (c.dark) Color(0xFF1A1917) else Color(0xFFF6F4EE),
          ) {
            Column(
              modifier = Modifier.padding(20.dp),
              verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
              Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                  text = "Box",
                  style = ClearType.Headline,
                  color = c.ink,
                )
                Text(
                  text = "Private on-device AI studio",
                  style = ClearType.Caption,
                  color = c.inkSoft,
                )
              }
              Row(modifier = Modifier.fillMaxWidth()) {
                SquareDrawerItem(
                  label = "History",
                  description = "Saved local chats",
                  icon = Icons.Rounded.Forum,
                  onClick = {
                    scope.launch { drawerState.close() }
                    scope.launch {
                      delay(50)
                      navigateToChatHistory()
                    }
                  },
                  modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(12.dp))
                SquareDrawerItem(
                  label = stringResource(R.string.drawer_models_label),
                  description = stringResource(R.string.drawer_models_description),
                  icon = Icons.AutoMirrored.Rounded.ListAlt,
                  onClick = {
                    scope.launch { drawerState.close() }
                    scope.launch {
                      delay(50)
                      onModelsClicked()
                    }
                  },
                  modifier = Modifier.weight(1f),
                )
              }
            }
          }
        },
        gesturesEnabled = drawerState.isOpen,
      ) {
        // Transparent Desk stage floating directly over Artefact's Aurora / Liquid sky.
        Box(modifier = modifier.fillMaxSize()) {
          Column(
            modifier = Modifier
              .fillMaxSize()
              .verticalScroll(rememberScrollState())
              .statusBarsPadding(),
          ) {
            // 1. Artefact Desk Header (FourDots menu circle + Rust pill + Settings circle)
            ArtefactDeskHeader(
              onMenuClick = { scope.launch { drawerState.apply { if (isClosed) open() else close() } } },
              onSettingsClick = { showSettingsDialog = true },
            )

            var selectedCategoryIndex by remember { mutableIntStateOf(0) }
            val pagerState = rememberPagerState(pageCount = { sortedCategories.size.coerceAtLeast(1) })
            LaunchedEffect(pagerState.settledPage) {
              selectedCategoryIndex = pagerState.settledPage
            }

            // 2. Artefact Glowing 44sp Desk Title (switches typeface per category)
            val deskTitleStyle = when (selectedCategoryIndex % 6) {
              0 -> ClearType.DeskAll
              1 -> ClearType.DeskNotes
              2 -> ClearType.DeskTodo
              3 -> ClearType.DeskPdfs
              4 -> ClearType.DeskImages
              else -> ClearType.DeskAudio
            }
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 6.dp, bottom = 14.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Text(
                text = "Box",
                style = deskTitleStyle.glowing(c),
                color = c.hero,
              )
              Text(
                text = "Private on-device AI · ${tasks.size} workspaces",
                style = ClearType.Caption,
                color = c.hero.copy(alpha = 0.84f),
              )
            }

            // 3. Artefact Filter Chips (DeskChip with Candy.Chip lemon fill & edge fade)
            if (sortedCategories.size > 1) {
              CategoryFilterChips(
                sortedCategories = sortedCategories,
                selectedIndex = selectedCategoryIndex,
                onCategorySelected = { index ->
                  selectedCategoryIndex = index
                  scope.launch { pagerState.animateScrollToPage(page = index) }
                },
              )
            }

            // 4. Artefact 2-Column Pastel / Jewel Bento Grid
            if (sortedCategories.isNotEmpty()) {
              TaskBentoPager(
                pagerState = pagerState,
                sortedCategories = sortedCategories,
                tasksByCategories = uiState.tasksByCategory,
                navigateToTaskScreen = navigateToTaskScreen,
              )
            }

            // Clear breathing space so the last bento cards scroll cleanly above the CreateDock.
            Spacer(modifier = Modifier.navigationBarsPadding().height(112.dp))
          }

          // 5. Artefact Floating Bottom CreateDock Capsule
          ArtefactCreateDock(
            onNewChatClicked = onNewChatClicked,
            navigateToChatHistory = navigateToChatHistory,
            onImportModelClicked = onImportModelClicked,
            onModelsClicked = onModelsClicked,
            modifier = Modifier
              .align(Alignment.BottomCenter)
              .navigationBarsPadding()
              .padding(bottom = 14.dp),
          )
        }
      }
    }
  }

  if (showTosDialog) {
    AppTosDialog(
      onTosAccepted = {
        showTosDialog = false
        tosViewModel.acceptTos()
      },
    )
  }

  if (showSettingsDialog) {
    SettingsDialog(
      curThemeOverride = modelManagerViewModel.readThemeOverride(),
      modelManagerViewModel = modelManagerViewModel,
      onDismissed = { showSettingsDialog = false },
    )
  }

  if (uiState.loadingModelAllowlistError.isNotEmpty()) {
    AlertDialog(
      icon = {
        Icon(
          Icons.Rounded.Error,
          contentDescription = stringResource(R.string.cd_error),
          tint = MaterialTheme.colorScheme.error,
        )
      },
      title = { Text(uiState.loadingModelAllowlistError) },
      text = { Text("Please check your internet connection and try again later.") },
      onDismissRequest = { modelManagerViewModel.loadModelAllowlist() },
      confirmButton = {
        TextButton(onClick = { modelManagerViewModel.loadModelAllowlist() }) { Text("Retry") }
      },
      dismissButton = {
        TextButton(onClick = { modelManagerViewModel.clearLoadModelAllowlistError() }) {
          Text("Cancel")
        }
      },
    )
  }
}

@Composable
private fun ArtefactDeskHeader(
  onMenuClick: () -> Unit,
  onSettingsClick: () -> Unit,
) {
  val c = clear
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 20.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    HeaderGlassButton(onClick = onMenuClick, label = "Menu") {
      FourDots()
    }
    Row(
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier = Modifier
          .glassBar(shape = ChromeCapsule, surface = c.capsule)
          .padding(horizontal = 12.dp, vertical = 7.dp),
      ) {
        Text(
          text = "RUST · UNIFFI",
          style = telemetryPillStyle,
          color = c.ink,
        )
      }
      HeaderGlassButton(onClick = onSettingsClick, label = "Settings") {
        Icon(
          imageVector = Icons.Rounded.Settings,
          contentDescription = null,
          tint = c.ink,
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}

@Composable
private fun CategoryFilterChips(
  sortedCategories: List<CategoryInfo>,
  selectedIndex: Int,
  onCategorySelected: (Int) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val listState = rememberLazyListState()

  LazyRow(
    state = listState,
    modifier = Modifier
      .fillMaxWidth()
      .padding(bottom = 16.dp)
      .chipRowFade(),
    contentPadding = PaddingValues(horizontal = 20.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    itemsIndexed(items = sortedCategories) { index, category ->
      DeskChip(
        label = getCategoryLabel(context = context, category = category),
        selected = selectedIndex == index,
        onClick = {
          onCategorySelected(index)
          scope.launch {
            val visible = listState.layoutInfo.visibleItemsInfo
            val target = visible.find { it.index == index }
            if (
              target == null ||
                target.offset < 0 ||
                target.offset + target.size > listState.layoutInfo.viewportSize.width
            ) {
              listState.animateScrollToItem(index = index)
            }
          }
        },
      )
    }
  }
}

@Composable
private fun TaskBentoPager(
  pagerState: PagerState,
  sortedCategories: List<CategoryInfo>,
  tasksByCategories: Map<String, List<Task>>,
  navigateToTaskScreen: (Task) -> Unit,
) {
  HorizontalPager(
    state = pagerState,
    beyondViewportPageCount = 1,
    verticalAlignment = Alignment.Top,
    contentPadding = PaddingValues(horizontal = 20.dp),
    pageSpacing = 12.dp,
  ) { pageIndex ->
    val category = sortedCategories.getOrNull(pageIndex) ?: return@HorizontalPager
    val tasks = tasksByCategories[category.id] ?: emptyList()

    // Artefact 2-column staggered bento layout with uneven heights (188dp / 168dp rhythm)
    val leftTasks = remember(tasks) { tasks.filterIndexed { i, _ -> i % 2 == 0 } }
    val rightTasks = remember(tasks) { tasks.filterIndexed { i, _ -> i % 2 == 1 } }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        leftTasks.forEachIndexed { colIdx, task ->
          val globalIdx = colIdx * 2
          key(task.id) {
            ArtefactTaskBentoCard(
              task = task,
              index = globalIdx,
              tall = colIdx % 2 == 0,
              onClick = { navigateToTaskScreen(task) },
            )
          }
        }
      }
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        rightTasks.forEachIndexed { colIdx, task ->
          val globalIdx = colIdx * 2 + 1
          key(task.id) {
            ArtefactTaskBentoCard(
              task = task,
              index = globalIdx,
              tall = colIdx % 2 == 1,
              onClick = { navigateToTaskScreen(task) },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ArtefactTaskBentoCard(
  task: Task,
  index: Int,
  tall: Boolean,
  onClick: () -> Unit,
) {
  val c = clear
  val tone = c.tone(ARTEFACT_CARD_TONES[index % ARTEFACT_CARD_TONES.size])
  val modelCount by remember(task) {
    derivedStateOf {
      val trigger = task.updateTrigger.value
      if (trigger >= 0) task.models.size else 0
    }
  }
  val isBuiltInRust = task.models.size == 1 && task.models.first().url.isEmpty()
  val countLabel = when {
    isBuiltInRust -> "Rust · Built-in"
    modelCount == 1 -> "1 model"
    else -> "$modelCount models"
  }
  val cbTask = stringResource(R.string.cd_task_card, task.label, task.models.size)

  Box(
    modifier = Modifier
      .fillMaxWidth()
      .height(if (tall) 186.dp else 168.dp)
      .riseIn(index)
      .pressable(onClick = onClick, pressedScale = 0.96f)
      .cardPaint(tone)
      .clipToBounds()
      .semantics { contentDescription = cbTask },
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(16.dp),
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      // Top row: concentric squircle icon badge + model count pill
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        val iconShape = RoundedRectangle(14.dp)
        Box(
          modifier = Modifier
            .size(40.dp)
            .clip(iconShape)
            .background(tone.accent.copy(alpha = if (c.dark) 0.16f else 0.12f))
            .border(1.dp, tone.accent.copy(alpha = if (c.dark) 0.28f else 0.20f), iconShape),
          contentAlignment = Alignment.Center,
        ) {
          val vec = task.icon
          val resId = task.iconVectorResourceId
          when {
            vec != null -> Icon(
              imageVector = vec,
              contentDescription = null,
              tint = tone.accent,
              modifier = Modifier.size(20.dp),
            )
            resId != null -> Icon(
              painter = painterResource(resId),
              contentDescription = null,
              tint = tone.accent,
              modifier = Modifier.size(20.dp),
            )
            else -> Icon(
              imageVector = Icons.Rounded.AutoAwesome,
              contentDescription = null,
              tint = tone.accent,
              modifier = Modifier.size(20.dp),
            )
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          if (task.experimental) {
            Icon(
              painter = painterResource(R.drawable.ic_experiment),
              contentDescription = "Experimental",
              tint = tone.accent,
              modifier = Modifier.size(14.dp),
            )
          }
          Box(
            modifier = Modifier
              .clip(CircleShape)
              .background(if (c.dark) Color(0xFFF4F3EE).copy(alpha = 0.08f) else Color(0xFF191816).copy(alpha = 0.06f))
              .padding(horizontal = 9.dp, vertical = 4.dp),
          ) {
            Text(
              text = countLabel,
              style = ClearType.Caption,
              color = c.inkSoft,
              maxLines = 1,
              softWrap = false,
              modifier = Modifier.clearAndSetSemantics {},
            )
          }
        }
      }

      // Bottom editorial DM Serif title + Outfit caption
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = task.label,
          style = ClearType.ToolWord.copy(fontSize = 23.sp, lineHeight = 26.sp),
          color = tone.ink,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        if (task.shortDescription.isNotBlank()) {
          Text(
            text = task.shortDescription,
            style = ClearType.Caption,
            color = c.inkSoft,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics {},
          )
        }
      }
    }
  }
}

/**
 * Artefact's floating CreateDock capsule: translucent glass pill with a crisp white primary
 * action circle on the left and clean glyph buttons inside (never glass on glass).
 */
@Composable
private fun ArtefactCreateDock(
  onNewChatClicked: () -> Unit,
  navigateToChatHistory: () -> Unit,
  onImportModelClicked: () -> Unit,
  onModelsClicked: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val c = clear
  Row(
    modifier = modifier
      .glassBar(shape = ChromeCapsule, surface = c.capsule)
      .padding(horizontal = 8.dp, vertical = 7.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    // Signature crisp white circular primary button
    Box(
      modifier = Modifier
        .size(46.dp)
        .clip(CircleShape)
        .background(if (c.dark) Color(0xFFF4F3EE) else Color(0xFF191816))
        .pressable(onClick = onNewChatClicked, pressedScale = 0.90f, feel = Feel.Confirm)
        .semantics { contentDescription = "New chat" },
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Rounded.Add,
        contentDescription = null,
        tint = if (c.dark) Color(0xFF141413) else Color(0xFFF8F6F2),
        modifier = Modifier.size(22.dp),
      )
    }

    BarGlyphButton(
      onClick = navigateToChatHistory,
      label = "Chat history",
      size = 44.dp,
    ) {
      Icon(
        imageVector = Icons.Rounded.Forum,
        contentDescription = null,
        tint = c.ink,
        modifier = Modifier.size(20.dp),
      )
    }

    BarGlyphButton(
      onClick = onImportModelClicked,
      label = "Import model",
      size = 44.dp,
    ) {
      Icon(
        imageVector = Icons.Rounded.FolderOpen,
        contentDescription = null,
        tint = c.ink,
        modifier = Modifier.size(20.dp),
      )
    }

    BarGlyphButton(
      onClick = onModelsClicked,
      label = "Models",
      size = 44.dp,
    ) {
      Icon(
        imageVector = Icons.AutoMirrored.Rounded.ListAlt,
        contentDescription = null,
        tint = c.ink,
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

@Composable
fun AppTitleGm4(enableAnimation: Boolean) {
  // Kept for source compatibility with PromoScreenGm4.
}

private fun getCategoryLabel(context: Context, category: CategoryInfo): String {
  val stringRes = category.labelStringRes
  val label = category.label
  if (stringRes != null) {
    return context.getString(stringRes)
  } else if (label != null) {
    return label
  }
  return context.getString(R.string.category_unlabeled)
}
