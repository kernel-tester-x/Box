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

package com.google.ai.edge.gallery.ui.navigation

import android.os.Bundle
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseOutExpo
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.google.ai.edge.gallery.GalleryEvent
import com.google.ai.edge.gallery.customtasks.common.CustomTaskData
import com.google.ai.edge.gallery.customtasks.common.CustomTaskDataForBuiltinTask
import com.google.ai.edge.gallery.data.BuiltInTaskId
import com.google.ai.edge.gallery.data.ModelDownloadStatusType
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.data.isLegacyTasks
import com.google.ai.edge.gallery.firebaseAnalytics
import com.google.ai.edge.gallery.ui.benchmark.BenchmarkScreen
import com.google.ai.edge.gallery.ui.common.ErrorDialog
import com.google.ai.edge.gallery.ui.common.ModelPageAppBar
import com.google.ai.edge.gallery.ui.common.chat.ModelDownloadStatusInfoPanel
import com.google.ai.edge.gallery.ui.home.HomeScreen
import com.google.ai.edge.gallery.ui.home.PromoScreenGm4
import com.google.ai.edge.gallery.ui.modelmanager.GlobalModelManager
import com.google.ai.edge.gallery.ui.modelmanager.ModelInitializationStatusType
import com.google.ai.edge.gallery.ui.modelmanager.ModelManager
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val TAG = "AGGalleryNavGraph"
private const val ROUTE_HOMESCREEN = "homepage"
private const val ROUTE_MODEL_LIST = "model_list"
private const val ROUTE_MODEL = "route_model"
private const val ROUTE_BENCHMARK = "benchmark"
private const val ROUTE_MODEL_MANAGER = "model_manager"
private const val ROUTE_CHAT_HISTORY = "chat_history"
private const val ENTER_ANIMATION_DURATION_MS = 420
private val SILKY_EASING = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
private const val EXIT_ANIMATION_DURATION_MS = 380

private fun enterTween(): FiniteAnimationSpec<IntOffset> {
  return tween(ENTER_ANIMATION_DURATION_MS, easing = SILKY_EASING)
}

private fun exitTween(): FiniteAnimationSpec<IntOffset> {
  return tween(EXIT_ANIMATION_DURATION_MS, easing = SILKY_EASING)
}

private fun AnimatedContentTransitionScope<*>.slideEnter(): EnterTransition {
  return slideIntoContainer(
    animationSpec = enterTween(),
    towards = AnimatedContentTransitionScope.SlideDirection.Left,
    initialOffset = { it },
  ) + fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing))
}

private fun AnimatedContentTransitionScope<*>.slideExit(): ExitTransition {
  return slideOutOfContainer(
    animationSpec = exitTween(),
    towards = AnimatedContentTransitionScope.SlideDirection.Right,
    targetOffset = { it },
  ) + fadeOut(animationSpec = tween(240, easing = FastOutSlowInEasing))
}

private fun AnimatedContentTransitionScope<*>.depthExit(): ExitTransition {
  return slideOutOfContainer(
    animationSpec = enterTween(),
    towards = AnimatedContentTransitionScope.SlideDirection.Left,
    targetOffset = { (it * 0.28f).toInt() },
  ) + fadeOut(animationSpec = tween(300, easing = FastOutSlowInEasing)) +
    scaleOut(targetScale = 0.94f, animationSpec = tween(ENTER_ANIMATION_DURATION_MS, easing = SILKY_EASING))
}

private fun AnimatedContentTransitionScope<*>.depthPopEnter(): EnterTransition {
  return slideIntoContainer(
    animationSpec = exitTween(),
    towards = AnimatedContentTransitionScope.SlideDirection.Right,
    initialOffset = { (it * 0.28f).toInt() },
  ) + fadeIn(animationSpec = tween(260, easing = FastOutSlowInEasing)) +
    scaleIn(initialScale = 0.94f, animationSpec = tween(EXIT_ANIMATION_DURATION_MS, easing = SILKY_EASING))
}

private fun AnimatedContentTransitionScope<*>.sheetBackdropExit(): ExitTransition {
  return scaleOut(targetScale = 0.94f, animationSpec = tween(380, easing = SILKY_EASING))
}

private fun AnimatedContentTransitionScope<*>.sheetBackdropPopEnter(): EnterTransition {
  return scaleIn(initialScale = 0.94f, animationSpec = tween(360, easing = SILKY_EASING)) +
    fadeIn(animationSpec = tween(180, easing = FastOutSlowInEasing))
}

private fun AnimatedContentTransitionScope<*>.sheetEnter(): EnterTransition {
  return slideIntoContainer(
    animationSpec = tween(400, easing = SILKY_EASING),
    towards = AnimatedContentTransitionScope.SlideDirection.Up,
    initialOffset = { it },
  )
}

private fun AnimatedContentTransitionScope<*>.sheetExit(): ExitTransition {
  return slideOutOfContainer(
    animationSpec = tween(360, easing = SILKY_EASING),
    towards = AnimatedContentTransitionScope.SlideDirection.Down,
    targetOffset = { it },
  )
}

private fun isSheetRoute(route: String?): Boolean {
  return route == ROUTE_CHAT_HISTORY || route?.startsWith(ROUTE_MODEL_MANAGER) == true
}

/** Navigation routes. */
@Composable
fun GalleryNavHost(
  navController: NavHostController,
  modifier: Modifier = Modifier,
  modelManagerViewModel: ModelManagerViewModel,
) {
  val lifecycleOwner = LocalLifecycleOwner.current
  var showModelManager by remember { mutableStateOf(false) }
  var pickedTask by remember { mutableStateOf<Task?>(null) }
  var enableHomeScreenAnimation by remember { mutableStateOf(false) }
  var enableModelListAnimation by remember { mutableStateOf(true) }
  var lastNavigatedModelName = remember { "" }
  var modelListInitialFilter by remember { mutableStateOf("") }

  // Track whether app is in foreground.
  DisposableEffect(lifecycleOwner) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_START,
        Lifecycle.Event.ON_RESUME -> {
          modelManagerViewModel.setAppInForeground(foreground = true)
        }
        Lifecycle.Event.ON_STOP,
        Lifecycle.Event.ON_PAUSE -> {
          modelManagerViewModel.setAppInForeground(foreground = false)
        }
        else -> {
          /* Do nothing for other events */
        }
      }
    }

    lifecycleOwner.lifecycle.addObserver(observer)

    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  NavHost(
    navController = navController,
    startDestination = ROUTE_HOMESCREEN,
    enterTransition = { EnterTransition.None },
    exitTransition = { ExitTransition.None },
  ) {
    // Home screen.
    composable(
      route = ROUTE_HOMESCREEN,
      exitTransition = {
        if (isSheetRoute(targetState.destination.route)) sheetBackdropExit() else depthExit()
      },
      popEnterTransition = {
        if (isSheetRoute(initialState.destination.route)) sheetBackdropPopEnter() else depthPopEnter()
      },
    ) {
      Box(modifier = modifier.fillMaxSize()) {
        HomeScreen(
          modelManagerViewModel = modelManagerViewModel,
          tosViewModel = hiltViewModel(),
          enableAnimation = enableHomeScreenAnimation,
          navigateToTaskScreen = { task ->
            pickedTask = task
            modelListInitialFilter = ""
            enableModelListAnimation = true
            val isBuiltIn = task.models.size == 1 && task.models.first().url.isEmpty()
            if (isBuiltIn) {
              lastNavigatedModelName = ""
              navController.navigate("$ROUTE_MODEL/${task.id}/${task.models.first().name}")
            } else {
              navController.navigate(ROUTE_MODEL_LIST)
            }
            firebaseAnalytics?.logEvent(
              GalleryEvent.CAPABILITY_SELECT.id,
              Bundle().apply { putString("capability_name", task.id) },
            )
          },
          onModelsClicked = { navController.navigate(ROUTE_MODEL_MANAGER) },
          navigateToChatHistory = { navController.navigate(ROUTE_CHAT_HISTORY) },
          onNewChatClicked = {
            val llmChatTask = modelManagerViewModel.getTaskById(BuiltInTaskId.LLM_CHAT)
            val downloadStatuses = modelManagerViewModel.uiState.value.modelDownloadStatus
            val firstModel =
              llmChatTask?.models?.firstOrNull {
                it.imported || downloadStatuses[it.name]?.status == ModelDownloadStatusType.SUCCEEDED
              } ?: llmChatTask?.models?.firstOrNull()
            if (firstModel != null) {
              lastNavigatedModelName = ""
              navController.navigate("$ROUTE_MODEL/${BuiltInTaskId.LLM_CHAT}/${firstModel.name}?autoResume=false")
            } else {
              pickedTask = llmChatTask
              navController.navigate(ROUTE_MODEL_LIST)
            }
          },
          onImportModelClicked = {
            navController.navigate("$ROUTE_MODEL_MANAGER?startImport=true")
          },
          gm4 = true,
        )
      }
    }

    // Model list.
    composable(
      route = ROUTE_MODEL_LIST,
      enterTransition = { slideEnter() },
      exitTransition = { depthExit() },
      popEnterTransition = { depthPopEnter() },
      popExitTransition = { slideExit() },
    ) {
      pickedTask?.let {
        ModelManager(
          viewModel = modelManagerViewModel,
          task = it,
          enableAnimation = enableModelListAnimation,
          initialFilter = modelListInitialFilter,
          onModelClicked = { model ->
            navController.navigate("$ROUTE_MODEL/${it.id}/${model.name}")
          },
          navigateUp = {
            enableHomeScreenAnimation = false
            modelListInitialFilter = ""
            navController.navigateUp()
          },
        )
      }
    }

    // Model page.
    composable(
      route = "$ROUTE_MODEL/{taskId}/{modelName}?conversationId={conversationId}&autoResume={autoResume}",
      arguments =
        listOf(
          navArgument("taskId") { type = NavType.StringType },
          navArgument("modelName") { type = NavType.StringType },
          navArgument("conversationId") {
            type = NavType.StringType
            nullable = true
            defaultValue = null
          },
          navArgument("autoResume") {
            type = NavType.BoolType
            defaultValue = true
          },
        ),
      enterTransition = { slideEnter() },
      exitTransition = { depthExit() },
      popEnterTransition = { depthPopEnter() },
      popExitTransition = { slideExit() },
    ) { backStackEntry ->
      val modelName = backStackEntry.arguments?.getString("modelName") ?: ""
      val taskId = backStackEntry.arguments?.getString("taskId") ?: ""
      val conversationId = backStackEntry.arguments?.getString("conversationId")
      val autoResume = backStackEntry.arguments?.getBoolean("autoResume") ?: true
      val scope = rememberCoroutineScope()
      val context = LocalContext.current

      modelManagerViewModel.getModelByName(name = modelName)?.let { initialModel ->
        if (lastNavigatedModelName != modelName) {
          modelManagerViewModel.selectModel(initialModel)
          lastNavigatedModelName = modelName
        }

        val customTask = modelManagerViewModel.getCustomTaskByTaskId(id = taskId)
        if (customTask != null) {
          if (isLegacyTasks(customTask.task.id)) {
            customTask.MainScreen(
              data =
                CustomTaskDataForBuiltinTask(
                  modelManagerViewModel = modelManagerViewModel,
                  onNavUp = {
                    enableModelListAnimation = false
                    lastNavigatedModelName = ""
                    navController.navigateUp()
                  },
                  conversationId = conversationId,
                  autoResumeConversation = autoResume,
                  onBrowseModels = { filter ->
                    pickedTask = modelManagerViewModel.getTaskById(BuiltInTaskId.LLM_CHAT)
                    modelListInitialFilter = filter
                    navController.navigate(ROUTE_MODEL_LIST)
                  },
                  onOpenConversation = { targetModelName, targetConvId ->
                    val resolvedModel = modelManagerViewModel.getModelByName(targetModelName)
                      ?: modelManagerViewModel.getSelectedModel()
                    if (resolvedModel != null) {
                      lastNavigatedModelName = ""
                      navController.navigate("$ROUTE_MODEL/${BuiltInTaskId.LLM_CHAT}/${resolvedModel.name}?conversationId=$targetConvId&autoResume=false") {
                        popUpTo("$ROUTE_MODEL/{taskId}/{modelName}?conversationId={conversationId}&autoResume={autoResume}") {
                          inclusive = true
                        }
                      }
                    }
                  },
                  onOpenImagesWorkspace = {
                    val imgTask = modelManagerViewModel.getTaskById(BuiltInTaskId.LLM_ASK_IMAGE)
                      ?: modelManagerViewModel.uiState.value.tasks.firstOrNull { it.label.contains("Image", ignoreCase = true) }
                    if (imgTask != null) {
                      pickedTask = imgTask
                      modelListInitialFilter = ""
                      navController.navigate(ROUTE_MODEL_LIST)
                    }
                  },
                )
            )
          } else {
            var disableAppBarControls by remember { mutableStateOf(false) }
            var hideTopBar by remember { mutableStateOf(false) }
            var customNavigateUpCallback by remember { mutableStateOf<(() -> Unit)?>(null) }
            CustomTaskScreen(
              task = customTask.task,
              modelManagerViewModel = modelManagerViewModel,
              onNavigateUp = {
                if (customNavigateUpCallback != null) {
                  customNavigateUpCallback?.invoke()
                } else {
                  enableModelListAnimation = false
                  lastNavigatedModelName = ""
                  navController.navigateUp()

                  // clean up all models.
                  for (curModel in customTask.task.models) {
                    val instanceToCleanUp = curModel.instance
                    scope.launch(Dispatchers.Default) {
                      modelManagerViewModel.cleanupModel(
                        context = context,
                        task = customTask.task,
                        model = curModel,
                        instanceToCleanUp = instanceToCleanUp,
                      )
                    }
                  }
                }
              },
              disableAppBarControls = disableAppBarControls,
              hideTopBar = hideTopBar,
              useThemeColor = customTask.task.useThemeColor,
            ) { bottomPadding ->
              customTask.MainScreen(
                data =
                  CustomTaskData(
                    modelManagerViewModel = modelManagerViewModel,
                    bottomPadding = bottomPadding,
                    setAppBarControlsDisabled = { disableAppBarControls = it },
                    setTopBarVisible = { hideTopBar = !it },
                    conversationId = conversationId,
                    setCustomNavigateUpCallback = { customNavigateUpCallback = it },
                  )
              )
            }
          }
        }
      }
    }

    // Global model manager page.
    composable(
      route = "$ROUTE_MODEL_MANAGER?startImport={startImport}",
      arguments = listOf(
        navArgument("startImport") { type = NavType.BoolType; defaultValue = false }
      ),
      enterTransition = { sheetEnter() },
      exitTransition = {
        if (
          targetState.destination.route?.startsWith(ROUTE_BENCHMARK) == true ||
            targetState.destination.route?.startsWith(ROUTE_MODEL) == true
        ) {
          depthExit()
        } else {
          sheetExit()
        }
      },
      popEnterTransition = { depthPopEnter() },
      popExitTransition = { sheetExit() },
    ) { backStackEntry ->
      val startImport = backStackEntry.arguments?.getBoolean("startImport") ?: false
      val llmChatTask = modelManagerViewModel.getTaskById(BuiltInTaskId.LLM_CHAT)
      if (llmChatTask != null) {
        com.box.gallery.ui.atomic.AtomicModelsScreen(
          task = llmChatTask,
          viewModel = modelManagerViewModel,
          navigateUp = {
            enableHomeScreenAnimation = false
            navController.navigateUp()
          },
          onModelClicked = { model ->
            navController.navigate("$ROUTE_MODEL/${llmChatTask.id}/${model.name}")
          },
          startImport = startImport,
        )
      } else {
        GlobalModelManager(
          viewModel = modelManagerViewModel,
          navigateUp = {
            enableHomeScreenAnimation = false
            navController.navigateUp()
          },
          onModelSelected = { task, model ->
            navController.navigate("$ROUTE_MODEL/${task.id}/${model.name}")
          },
          onBenchmarkClicked = { model ->
            firebaseAnalytics?.logEvent(
              GalleryEvent.CAPABILITY_SELECT.id,
              Bundle().apply { putString("capability_name", "benchmark_${model.name}") },
            )
            navController.navigate("$ROUTE_BENCHMARK/${model.name}")
          },
          startImport = startImport,
        )
      }
    }

    // Box: Chat history page.
    composable(
      route = ROUTE_CHAT_HISTORY,
      enterTransition = { sheetEnter() },
      exitTransition = {
        if (targetState.destination.route?.startsWith(ROUTE_MODEL) == true) {
          depthExit()
        } else {
          sheetExit()
        }
      },
      popEnterTransition = { depthPopEnter() },
      popExitTransition = { sheetExit() },
    ) {
      com.google.ai.edge.gallery.ui.home.ChatHistoryScreen(
        navigateUp = {
          enableHomeScreenAnimation = false
          navController.navigateUp()
        },
        navController = navController,
        modelManagerViewModel = modelManagerViewModel,
      )
    }

    // Benchmark creation page.
    composable(
      route = "$ROUTE_BENCHMARK/{modelName}",
      arguments = listOf(navArgument("modelName") { type = NavType.StringType }),
      enterTransition = { slideEnter() },
      exitTransition = { depthExit() },
      popEnterTransition = { depthPopEnter() },
      popExitTransition = { slideExit() },
    ) { backStackEntry ->
      val modelName = backStackEntry.arguments?.getString("modelName") ?: ""

      modelManagerViewModel.getModelByName(name = modelName)?.let { model ->
        BenchmarkScreen(
          initialModel = model,
          modelManagerViewModel = modelManagerViewModel,
          onBackClicked = {
            enableModelListAnimation = false
            navController.navigateUp()
          },
        )
      }
    }
  }

  // Handle incoming intents for deep links
  val intent = androidx.activity.compose.LocalActivity.current?.intent
  val data = intent?.data
  if (data != null) {
    intent.data = null
    Log.d(TAG, "navigation link clicked: $data")
    if (data.toString().startsWith("com.google.ai.edge.gallery://model/")) {
      if (data.pathSegments.size >= 2) {
        val taskId = data.pathSegments.get(data.pathSegments.size - 2)
        val modelName = data.pathSegments.last()
        modelManagerViewModel.getModelByName(name = modelName)?.let { model ->
          navController.navigate("$ROUTE_MODEL/${taskId}/${model.name}")
        }
      } else {
        Log.e(TAG, "Malformed deep link URI received: $data")
      }
    } else if (data.toString() == "com.google.ai.edge.gallery://global_model_manager") {
      navController.navigate(ROUTE_MODEL_MANAGER)
    }
  }
}

@Composable
private fun CustomTaskScreen(
  task: Task,
  modelManagerViewModel: ModelManagerViewModel,
  disableAppBarControls: Boolean,
  hideTopBar: Boolean,
  useThemeColor: Boolean,
  onNavigateUp: () -> Unit,
  content: @Composable (bottomPadding: Dp) -> Unit,
) {
  val modelManagerUiState by modelManagerViewModel.uiState.collectAsState()
  val selectedModel = modelManagerUiState.selectedModel
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  var navigatingUp by remember { mutableStateOf(false) }
  var showErrorDialog by remember { mutableStateOf(false) }
  var appBarHeight by remember { mutableIntStateOf(0) }

  val handleNavigateUp = {
    navigatingUp = true
    onNavigateUp()
  }

  // Handle system's edge swipe.
  BackHandler { handleNavigateUp() }

  // Initialize model when model/download state changes.
  val curDownloadStatus = modelManagerUiState.modelDownloadStatus[selectedModel.name]
  LaunchedEffect(curDownloadStatus, selectedModel.name) {
    if (!navigatingUp) {
      if (selectedModel.url.isEmpty() || curDownloadStatus?.status == ModelDownloadStatusType.SUCCEEDED) {
        Log.d(
          TAG,
          "Initializing model '${selectedModel.name}' from CustomTaskScreen launched effect",
        )
        modelManagerViewModel.initializeModel(context, task = task, model = selectedModel)
      }
    }
  }

  val modelInitializationStatus = modelManagerUiState.modelInitializationStatus[selectedModel.name]
  LaunchedEffect(modelInitializationStatus) {
    showErrorDialog = modelInitializationStatus?.status == ModelInitializationStatusType.ERROR
  }

  Scaffold(
    topBar = {
      AnimatedVisibility(
        !hideTopBar,
        enter = slideInVertically { -it },
        exit = slideOutVertically { -it },
      ) {
        ModelPageAppBar(
          task = task,
          model = selectedModel,
          modelManagerViewModel = modelManagerViewModel,
          inProgress = disableAppBarControls,
          modelPreparing = disableAppBarControls,
          canShowResetSessionButton = false,
          useThemeColor = useThemeColor,
          modifier =
            Modifier.onGloballyPositioned { coordinates -> appBarHeight = coordinates.size.height },
          hideModelSelector = task.models.size <= 1,
          onConfigChanged = { _, _ -> },
          onBackClicked = { handleNavigateUp() },
          onModelSelected = { prevModel, newSelectedModel ->
            val instanceToCleanUp = prevModel.instance
            scope.launch(Dispatchers.Default) {
              // Clean up prev model.
              if (prevModel.name != newSelectedModel.name) {
                modelManagerViewModel.cleanupModel(
                  context = context,
                  task = task,
                  model = prevModel,
                  instanceToCleanUp = instanceToCleanUp,
                )
              }

              // Update selected model.
              Log.d(TAG, "from model picker. new: ${newSelectedModel.name}")
              modelManagerViewModel.selectModel(model = newSelectedModel)
            }
          },
        )
      }
    }
  ) { innerPadding ->
    // Calculate the target height in Dp for the content's top padding.
    val targetPaddingDp =
      if (!hideTopBar && appBarHeight > 0) {
        // Convert measured pixel height to Dp
        with(LocalDensity.current) { appBarHeight.toDp() }
      } else {
        WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
      }

    // Animate the actual top padding value.
    val animatedTopPadding by
      animateDpAsState(
        targetValue = targetPaddingDp,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "TopPaddingAnimation",
      )

    Box(
      modifier =
        Modifier.padding(
          top = if (!hideTopBar) innerPadding.calculateTopPadding() else animatedTopPadding,
          start = innerPadding.calculateStartPadding(LocalLayoutDirection.current),
          end = innerPadding.calculateStartPadding(LocalLayoutDirection.current),
        )
    ) {
      val curModelDownloadStatus = modelManagerUiState.modelDownloadStatus[selectedModel.name]
      AnimatedContent(
        targetState = selectedModel.url.isEmpty() || curModelDownloadStatus?.status == ModelDownloadStatusType.SUCCEEDED
      ) { targetState ->
        when (targetState) {
          // Main UI when model is downloaded.
          true -> content(innerPadding.calculateBottomPadding())
          // Model download
          false ->
            ModelDownloadStatusInfoPanel(
              model = selectedModel,
              task = task,
              modelManagerViewModel = modelManagerViewModel,
            )
        }
      }
    }
  }

  if (showErrorDialog) {
    ErrorDialog(
      error = modelInitializationStatus?.error ?: "",
      onDismiss = {
        showErrorDialog = false
        onNavigateUp()
      },
    )
  }
}
