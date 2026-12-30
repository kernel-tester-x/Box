package com.box.gallery.ui.atomic

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
import com.box.gallery.ui.glass.GlassBackButton
import com.box.gallery.ui.glass.GlassCircle
import com.box.gallery.ui.glass.Squircle
import com.box.gallery.ui.glass.flatWash
import com.box.gallery.ui.glass.glass
import com.box.gallery.ui.glass.pressable
import com.box.gallery.ui.theme.Candy
import com.box.gallery.ui.theme.ClearType
import com.box.gallery.ui.theme.clear
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.ModelDownloadStatusType
import com.google.ai.edge.gallery.data.Task
import com.google.ai.edge.gallery.security.OfflineMode
import com.google.ai.edge.gallery.ui.modelmanager.ModelManagerViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 1-to-1 recreation of Atomic Chat's Models screen (Catalog & Installed tabs, no Remote tab)
 * styled in Box's Artefact Liquid Glass.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AtomicModelsScreen(
  task: Task,
  viewModel: ModelManagerViewModel,
  navigateUp: () -> Unit,
  onModelClicked: (Model) -> Unit,
  initialFilter: String = "",
  startImport: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val c = clear
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val uiState by viewModel.uiState.collectAsState()
  val isOffline by OfflineMode.isEnabled.collectAsState()
  val totalRamBytes = remember { AtomicCatalogRepository.getDeviceTotalRamBytes(context) }

  var selectedTab by remember { mutableIntStateOf(0) } // 0 = Catalog, 1 = Installed
  var searchQuery by remember { mutableStateOf(initialFilter) }
  var showImportSheet by remember { mutableStateOf(startImport) }
  var showDeleteAllConfirm by remember { mutableStateOf(false) }
  var modelToDelete by remember { mutableStateOf<Model?>(null) }

  var popularModels by remember { mutableStateOf<List<AtomicCatalogModel>>(emptyList()) }
  var hfModels by remember { mutableStateOf<List<AtomicCatalogModel>>(emptyList()) }
  var isLoadingPopular by remember { mutableStateOf(true) }
  var isLoadingHf by remember { mutableStateOf(true) }

  // Per-catalog-model chosen quantization override
  val selectedQuantMap = remember { mutableStateMapOf<String, AtomicQuantOption>() }
  var quantPickerModel by remember { mutableStateOf<AtomicCatalogModel?>(null) }
  var quantPickerOptions by remember { mutableStateOf<List<AtomicQuantOption>>(emptyList()) }
  var isLoadingQuants by remember { mutableStateOf(false) }

  // Fetch Atomic popular mobile models once
  LaunchedEffect(Unit) {
    isLoadingPopular = true
    popularModels = AtomicCatalogRepository.fetchPopularModels(context)
    isLoadingPopular = false
  }

  // Debounced live Hugging Face search
  LaunchedEffect(searchQuery, isOffline) {
    if (isOffline) {
      hfModels = emptyList()
      isLoadingHf = false
      return@LaunchedEffect
    }
    isLoadingHf = true
    delay(320)
    hfModels = AtomicCatalogRepository.searchHuggingFaceGguf(searchQuery)
    isLoadingHf = false
  }

  val installedModels by remember(uiState.modelDownloadStatus, uiState.modelImportingUpdateTrigger, task.updateTrigger.value, searchQuery) {
    derivedStateOf {
      val q = searchQuery.trim().lowercase()
      task.models.filter { model ->
        val status = uiState.modelDownloadStatus[model.name]?.status
        val isInstalled = model.imported || status == ModelDownloadStatusType.SUCCEEDED
        if (!isInstalled) return@filter false
        if (q.isEmpty()) true
        else model.name.lowercase().contains(q) ||
          model.displayName.lowercase().contains(q) ||
          model.downloadFileName.lowercase().contains(q)
      }
    }
  }

  val filteredPopular by remember(popularModels, searchQuery) {
    derivedStateOf {
      val q = searchQuery.trim().lowercase()
      if (q.isEmpty()) popularModels
      else popularModels.filter { m ->
        m.name.lowercase().contains(q) ||
          m.description.lowercase().contains(q) ||
          m.quant.lowercase().contains(q) ||
          m.format.lowercase().contains(q) ||
          m.badges.any { it.label.lowercase().contains(q) }
      }
    }
  }

  val totalInstalledBytes = remember(installedModels) {
    installedModels.sumOf { it.sizeInBytes.coerceAtLeast(0L) }
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    containerColor = Color.Transparent,
  ) { _ ->
    Box(modifier = Modifier.fillMaxSize()) {
      Column(
        modifier = Modifier
          .fillMaxSize()
          .statusBarsPadding()
          .navigationBarsPadding(),
      ) {
        // Top Header: <- Models   +
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            GlassBackButton(onBack = navigateUp, label = "Back", immediate = true)
            Text(
              text = "Models",
              style = ClearType.Headline,
              color = c.hero,
              fontWeight = FontWeight.Bold,
            )
          }
          GlassCircle(
            onClick = { showImportSheet = true },
            size = 42.dp,
            label = "Import local model",
          ) {
            Icon(Icons.Rounded.Add, contentDescription = null, tint = c.ink, modifier = Modifier.size(22.dp))
          }
        }

        // 2-Tab Segmented Control: Catalog | Installed (No Remote tab)
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .glass(shape = Squircle(18.dp), wash = c.glass, blur = 14.dp)
            .clip(Squircle(18.dp))
            .border(0.75.dp, c.rim, Squircle(18.dp))
            .padding(4.dp),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          listOf("Catalog", "Installed").forEachIndexed { idx, label ->
            val selected = selectedTab == idx
            val pillShape = Squircle(14.dp)
            Box(
              modifier = Modifier
                .weight(1f)
                .height(38.dp)
                .pressable(
                  onClick = { selectedTab = idx },
                  shape = pillShape,
                  feel = Feel.Tick,
                  lightweight = true,
                )
                .clip(pillShape)
                .background(
                  if (selected) {
                    if (c.dark) Color(0xFF2D2D2B) else Color.White
                  } else Color.Transparent
                ),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = label,
                style = ClearType.BodyStrong,
                color = if (selected) c.ink else c.inkSoft,
                maxLines = 1,
                softWrap = false,
              )
            }
          }
        }

        // Search bar: "Model, format or quant"
        OutlinedTextField(
          value = searchQuery,
          onValueChange = { searchQuery = it },
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
          placeholder = { Text("Model, format or quant", style = ClearType.Body, color = c.inkFaint) },
          leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = c.inkSoft, modifier = Modifier.size(20.dp)) },
          trailingIcon = {
            if (searchQuery.isNotEmpty()) {
              IconButton(onClick = { searchQuery = "" }) {
                Icon(Icons.Rounded.Close, contentDescription = "Clear", tint = c.inkSoft, modifier = Modifier.size(18.dp))
              }
            }
          },
          singleLine = true,
          shape = Squircle(16.dp),
          colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = c.ink,
            unfocusedTextColor = c.ink,
            focusedContainerColor = if (c.dark) Color(0xFF1A1A18).copy(alpha = 0.85f) else Color.White.copy(alpha = 0.88f),
            unfocusedContainerColor = if (c.dark) Color(0xFF1A1A18).copy(alpha = 0.72f) else Color.White.copy(alpha = 0.75f),
            focusedBorderColor = c.ink.copy(alpha = 0.35f),
            unfocusedBorderColor = c.line,
            cursorColor = Candy.Terracotta,
          ),
        )

        if (selectedTab == 0) {
          // CATALOG TAB
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            item(key = "popular_header") {
              Text(
                text = "Popular Models",
                style = ClearType.Label,
                color = c.inkSoft,
                modifier = Modifier.padding(start = 2.dp, top = 4.dp, bottom = 2.dp),
              )
            }

            if (isLoadingPopular) {
              items(3) { ModelCardSkeleton() }
            } else {
              items(filteredPopular, key = { it.id }) { catalogModel ->
                val chosenQuant = selectedQuantMap[catalogModel.id]
                val boxModel = remember(catalogModel.id, chosenQuant?.fileName) {
                  AtomicCatalogRepository.toBoxModel(catalogModel, chosenQuant)
                }
                val downloadStatus = uiState.modelDownloadStatus[boxModel.name]
                val isDownloaded = downloadStatus?.status == ModelDownloadStatusType.SUCCEEDED ||
                  task.models.any { it.name == boxModel.name && (it.imported || uiState.modelDownloadStatus[it.name]?.status == ModelDownloadStatusType.SUCCEEDED) }
                val isDownloading = downloadStatus?.status == ModelDownloadStatusType.IN_PROGRESS

                AtomicCatalogModelCard(
                  model = catalogModel,
                  chosenQuant = chosenQuant,
                  totalRamBytes = totalRamBytes,
                  isDownloaded = isDownloaded,
                  isDownloading = isDownloading,
                  downloadProgress = if (isDownloading && (downloadStatus?.totalBytes ?: 0L) > 0L) {
                    (downloadStatus!!.receivedBytes.toFloat() / downloadStatus.totalBytes.toFloat()).coerceIn(0f, 1f)
                  } else 0f,
                  onQuantClick = {
                    quantPickerModel = catalogModel
                    isLoadingQuants = true
                    quantPickerOptions = emptyList()
                    scope.launch {
                      quantPickerOptions = AtomicCatalogRepository.fetchRepoGgufQuants(catalogModel.repoId)
                      isLoadingQuants = false
                    }
                  },
                  onPrimaryAction = {
                    val registered = viewModel.registerCatalogModel(task, boxModel)
                    if (isDownloaded) {
                      onModelClicked(registered)
                    } else if (isDownloading) {
                      viewModel.cancelDownloadModel(registered)
                    } else {
                      viewModel.downloadModel(task, registered)
                    }
                  },
                )
              }
            }

            item(key = "hf_header") {
              Text(
                text = if (isOffline) "Hugging Face (Offline Mode ON)" else "Hugging Face",
                style = ClearType.Label,
                color = c.inkSoft,
                modifier = Modifier.padding(start = 2.dp, top = 12.dp, bottom = 2.dp),
              )
            }

            if (isLoadingHf) {
              items(3) { ModelCardSkeleton() }
            } else if (!isOffline) {
              items(hfModels, key = { "hf_${it.id}" }) { hfModel ->
                val chosenQuant = selectedQuantMap[hfModel.id]
                val boxModel = remember(hfModel.id, chosenQuant?.fileName) {
                  AtomicCatalogRepository.toBoxModel(hfModel, chosenQuant)
                }
                val downloadStatus = uiState.modelDownloadStatus[boxModel.name]
                val isDownloaded = downloadStatus?.status == ModelDownloadStatusType.SUCCEEDED
                val isDownloading = downloadStatus?.status == ModelDownloadStatusType.IN_PROGRESS

                AtomicCatalogModelCard(
                  model = hfModel,
                  chosenQuant = chosenQuant,
                  totalRamBytes = totalRamBytes,
                  isDownloaded = isDownloaded,
                  isDownloading = isDownloading,
                  downloadProgress = if (isDownloading && (downloadStatus?.totalBytes ?: 0L) > 0L) {
                    (downloadStatus!!.receivedBytes.toFloat() / downloadStatus.totalBytes.toFloat()).coerceIn(0f, 1f)
                  } else 0f,
                  onQuantClick = {
                    quantPickerModel = hfModel
                    isLoadingQuants = true
                    quantPickerOptions = emptyList()
                    scope.launch {
                      quantPickerOptions = AtomicCatalogRepository.fetchRepoGgufQuants(hfModel.repoId)
                      isLoadingQuants = false
                    }
                  },
                  onPrimaryAction = {
                    if (chosenQuant == null && hfModel.isHuggingFace) {
                      // Fetch real GGUF file list first so download URL is guaranteed valid
                      quantPickerModel = hfModel
                      isLoadingQuants = true
                      quantPickerOptions = emptyList()
                      scope.launch {
                        quantPickerOptions = AtomicCatalogRepository.fetchRepoGgufQuants(hfModel.repoId)
                        isLoadingQuants = false
                      }
                    } else {
                      val registered = viewModel.registerCatalogModel(task, boxModel)
                      if (isDownloaded) onModelClicked(registered)
                      else if (isDownloading) viewModel.cancelDownloadModel(registered)
                      else viewModel.downloadModel(task, registered)
                    }
                  },
                )
              }
            }
          }
        } else {
          // INSTALLED TAB (1-to-1 match of screenshot 69485.png)
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            if (installedModels.isEmpty()) {
              item(key = "empty_installed") {
                Box(
                  modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                  contentAlignment = Alignment.Center,
                ) {
                  Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    Text("No installed models", style = ClearType.Title, color = c.ink)
                    Text(
                      "Download from Catalog or tap + to import a .gguf file",
                      style = ClearType.Caption,
                      color = c.inkSoft,
                    )
                  }
                }
              }
            } else {
              items(installedModels, key = { it.name }) { model ->
                AtomicInstalledModelCard(
                  model = model,
                  totalRamBytes = totalRamBytes,
                  onStartChat = { onModelClicked(model) },
                  onDelete = { modelToDelete = model },
                )
              }

              // Storage used summary row
              item(key = "storage_used") {
                val cardShape = Squircle(20.dp)
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .flatWash(
                      shape = cardShape,
                      tint = if (c.dark) Color(0xFF1E1E1C).copy(alpha = 0.88f) else Color.White.copy(alpha = 0.90f),
                    )
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text("Storage used", style = ClearType.BodyStrong, color = c.ink)
                  Text(
                    AtomicCatalogRepository.formatBytes(totalInstalledBytes),
                    style = ClearType.Label,
                    color = c.inkSoft,
                  )
                }
              }

              // Delete all models button
              item(key = "delete_all") {
                val btnShape = Capsule
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .pressable(
                      onClick = { showDeleteAllConfirm = true },
                      shape = btnShape,
                      feel = Feel.Reject,
                      lightweight = true,
                    )
                    .flatWash(
                      shape = btnShape,
                      tint = if (c.dark) Color(0xFF1E1E1C).copy(alpha = 0.88f) else Color.White.copy(alpha = 0.90f),
                    ),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    "Delete all models",
                    style = ClearType.BodyStrong,
                    color = Candy.Tomato,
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

  // Import Local Model Sheet
  if (showImportSheet) {
    AtomicImportModelSheet(
      onDismiss = { showImportSheet = false },
      onImported = { imported ->
        viewModel.addImportedLlmModel(imported)
        showImportSheet = false
        selectedTab = 1 // Jump straight to Installed tab to show the new model
      },
    )
  }

  // Quantization Picker Sheet
  quantPickerModel?.let { target ->
    ModalBottomSheet(
      onDismissRequest = { quantPickerModel = null },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = if (c.dark) Color(0xFF161614) else Color(0xFFF9F7F3),
      shape = Squircle(28.dp),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 18.dp)
          .padding(bottom = 24.dp)
          .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text("Choose quantization", style = ClearType.Title, color = c.ink)
        Text(target.repoId, style = ClearType.Caption, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        if (isLoadingQuants) {
          LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Candy.Sky)
        } else if (quantPickerOptions.isEmpty()) {
          Text("No extra GGUF quantizations found.", style = ClearType.Body, color = c.inkSoft)
        } else {
          LazyColumn(
            modifier = Modifier.fillMaxWidth().height(300.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            items(quantPickerOptions, key = { it.fileName }) { opt ->
              val fit = AtomicCatalogRepository.evaluateRamFit(opt.sizeBytes, totalRamBytes)
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .pressable(
                    onClick = {
                      selectedQuantMap[target.id] = opt
                      quantPickerModel = null
                    },
                    shape = Squircle(14.dp),
                    feel = Feel.Tick,
                    lightweight = true,
                  )
                  .flatWash(shape = Squircle(14.dp), tint = if (c.dark) Color(0xFF222220) else Color.White)
                  .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(opt.quant, style = ClearType.BodyStrong, color = c.ink)
                  Text(opt.fileName, style = ClearType.Caption, color = c.inkSoft, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
                }
                Column(horizontalAlignment = Alignment.End) {
                  Text(AtomicCatalogRepository.formatBytes(opt.sizeBytes), style = ClearType.Label, color = c.ink)
                  RamFitPill(fit)
                }
              }
            }
          }
        }
      }
    }
  }

  // Delete Single Model Confirmation
  modelToDelete?.let { m ->
    AlertDialog(
      onDismissRequest = { modelToDelete = null },
      title = { Text("Delete model?") },
      text = { Text("Remove ${m.displayName.ifEmpty { m.name }} from device storage?") },
      confirmButton = {
        TextButton(onClick = {
          viewModel.deleteModel(m)
          modelToDelete = null
        }) { Text("Delete", color = Candy.Tomato) }
      },
      dismissButton = {
        TextButton(onClick = { modelToDelete = null }) { Text("Cancel") }
      },
    )
  }

  // Delete All Models Confirmation
  if (showDeleteAllConfirm) {
    AlertDialog(
      onDismissRequest = { showDeleteAllConfirm = false },
      title = { Text("Delete all models?") },
      text = { Text("This will delete all ${installedModels.size} installed local models (${AtomicCatalogRepository.formatBytes(totalInstalledBytes)}).") },
      confirmButton = {
        TextButton(onClick = {
          installedModels.toList().forEach { viewModel.deleteModel(it) }
          showDeleteAllConfirm = false
        }) { Text("Delete all", color = Candy.Tomato) }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteAllConfirm = false }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun AtomicCatalogModelCard(
  model: AtomicCatalogModel,
  chosenQuant: AtomicQuantOption?,
  totalRamBytes: Long,
  isDownloaded: Boolean,
  isDownloading: Boolean,
  downloadProgress: Float,
  onQuantClick: () -> Unit,
  onPrimaryAction: () -> Unit,
) {
  val c = clear
  val cardShape = Squircle(22.dp)
  val displaySize = chosenQuant?.sizeBytes?.takeIf { it > 0L } ?: model.sizeBytes
  val displayQuant = chosenQuant?.quant ?: model.quant
  val fit = AtomicCatalogRepository.evaluateRamFit(displaySize, totalRamBytes)

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .flatWash(
        shape = cardShape,
        tint = if (c.dark) Color(0xFF1A1A18).copy(alpha = 0.90f) else Color.White.copy(alpha = 0.92f),
      )
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // Top Row: Provider icon + Name + Size
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      ProviderGlyph(model.iconKey)
      Text(
        text = model.name,
        style = ClearType.BodyStrong,
        color = c.ink,
        modifier = Modifier.weight(1f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (displaySize > 0L) {
        Text(
          text = "• ${AtomicCatalogRepository.formatBytes(displaySize)}",
          style = ClearType.Label,
          color = c.inkSoft,
          maxLines = 1,
          softWrap = false,
        )
      }
    }

    // Format + Quant selector row
    Row(
      modifier = Modifier
        .pressable(onClick = onQuantClick, feel = Feel.Tick, lightweight = true),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Box(
        modifier = Modifier
          .clip(Squircle(8.dp))
          .border(1.dp, c.inkSoft.copy(alpha = 0.35f), Squircle(8.dp))
          .padding(horizontal = 8.dp, vertical = 3.dp),
      ) {
        Text(model.format, style = ClearType.Caption, color = c.ink, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
      }
      Text(displayQuant, style = ClearType.Label, color = c.inkSoft, maxLines = 1, softWrap = false)
      Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Choose quant", tint = c.inkSoft, modifier = Modifier.size(16.dp))
    }

    // Description
    if (model.description.isNotBlank()) {
      Text(
        text = model.description,
        style = ClearType.Body,
        color = c.inkSoft,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }

    HorizontalDivider(color = c.line)

    // Badges left + RAM fit badge right
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        model.badges.take(3).forEach { badge ->
          TaskBadgePill(badge.label, badge.tone)
        }
      }
      if (displaySize > 0L) {
        RamFitPill(fit)
      }
    }

    // Download progress bar if downloading
    if (isDownloading) {
      LinearProgressIndicator(
        progress = { downloadProgress },
        modifier = Modifier.fillMaxWidth().height(5.dp).clip(Capsule),
        color = Candy.Sky,
        trackColor = c.line,
      )
    }

    // Full-width Download / Cancel / Start chat button
    val btnBg = if (c.dark) Color(0xFF282826) else Color(0xFFECE9E2)
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(44.dp)
        .pressable(
          onClick = onPrimaryAction,
          shape = Capsule,
          feel = Feel.Tap,
          lightweight = true,
        )
        .clip(Capsule)
        .background(btnBg),
      contentAlignment = Alignment.Center,
    ) {
      val label = when {
        isDownloaded -> "Start chat"
        isDownloading -> "Cancel (${(downloadProgress * 100).toInt()}%)"
        else -> "Download"
      }
      Text(
        text = label,
        style = ClearType.BodyStrong,
        color = if (isDownloading) Candy.Tomato else c.ink,
        maxLines = 1,
        softWrap = false,
      )
    }
  }
}

@Composable
private fun AtomicInstalledModelCard(
  model: Model,
  totalRamBytes: Long,
  onStartChat: () -> Unit,
  onDelete: () -> Unit,
) {
  val c = clear
  val cardShape = Squircle(22.dp)
  val fileName = model.downloadFileName.ifEmpty { model.name }
  val format = AtomicCatalogRepository.extractFormatFromFileName(fileName)
  val quant = AtomicCatalogRepository.extractQuantFromFileName(fileName)
  val fit = AtomicCatalogRepository.evaluateRamFit(model.sizeInBytes, totalRamBytes)

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .flatWash(
        shape = cardShape,
        tint = if (c.dark) Color(0xFF1A1A18).copy(alpha = 0.90f) else Color.White.copy(alpha = 0.92f),
      )
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // Top row: icon + filename + size
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = c.ink, modifier = Modifier.size(22.dp))
      Text(
        text = model.displayName.ifEmpty { model.name },
        style = ClearType.BodyStrong,
        color = c.ink,
        modifier = Modifier.weight(1f),
        maxLines = 1,
        overflow = TextOverflow.MiddleEllipsis,
      )
      Text(
        text = "• ${AtomicCatalogRepository.formatBytes(model.sizeInBytes)}",
        style = ClearType.Label,
        color = c.inkSoft,
        maxLines = 1,
        softWrap = false,
      )
    }

    // Format + Quant row
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Box(
        modifier = Modifier
          .clip(Squircle(8.dp))
          .border(1.dp, c.inkSoft.copy(alpha = 0.35f), Squircle(8.dp))
          .padding(horizontal = 8.dp, vertical = 3.dp),
      ) {
        Text(format, style = ClearType.Caption, color = c.ink, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
      }
      Text(quant, style = ClearType.Label, color = c.inkSoft, maxLines = 1, softWrap = false)
    }

    HorizontalDivider(color = c.line)

    // Local pill left + Likely to run pill right
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      TaskBadgePill("Local", "blue")
      RamFitPill(fit)
    }

    // Start chat button + red circular trash button
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Box(
        modifier = Modifier
          .weight(1f)
          .height(44.dp)
          .pressable(
            onClick = onStartChat,
            shape = Capsule,
            feel = Feel.Confirm,
            lightweight = true,
          )
          .clip(Capsule)
          .background(if (c.dark) Color(0xFF282826) else Color(0xFFECE9E2)),
        contentAlignment = Alignment.Center,
      ) {
        Text("Start chat", style = ClearType.BodyStrong, color = c.ink, maxLines = 1, softWrap = false)
      }

      Box(
        modifier = Modifier
          .size(44.dp)
          .pressable(
            onClick = onDelete,
            shape = CircleShape,
            feel = Feel.Reject,
            lightweight = true,
          )
          .clip(CircleShape)
          .border(1.dp, c.line, CircleShape)
          .background(if (c.dark) Color(0xFF241B1B) else Color(0xFFFFEFEF)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete model", tint = Candy.Tomato, modifier = Modifier.size(20.dp))
      }
    }
  }
}

@Composable
private fun ProviderGlyph(iconKey: String) {
  val accent = when (iconKey.lowercase()) {
    "qwen" -> Color(0xFF4C6FFF)
    "google", "gemma" -> Color(0xFF34A853)
    "liquid" -> Color(0xFFE2E8F0)
    "deepseek" -> Color(0xFF5E5CE6)
    "meta" -> Color(0xFF0A84FF)
    else -> Candy.Terracotta
  }
  val letter = when (iconKey.lowercase()) {
    "qwen" -> "Q"
    "google", "gemma" -> "G"
    "liquid" -> "L"
    "deepseek" -> "D"
    "meta" -> "M"
    else -> "✦"
  }
  Box(
    modifier = Modifier
      .size(26.dp)
      .clip(Squircle(8.dp))
      .background(accent.copy(alpha = 0.18f)),
    contentAlignment = Alignment.Center,
  ) {
    Text(letter, style = ClearType.Caption, fontWeight = FontWeight.Bold, color = accent)
  }
}

@Composable
private fun TaskBadgePill(label: String, tone: String) {
  val color = when (tone.lowercase()) {
    "purple" -> Candy.Grape
    "orange" -> Candy.Tangerine
    "green" -> Candy.Lime
    "blue" -> Candy.Sky
    else -> Candy.Mint
  }
  Box(
    modifier = Modifier
      .clip(Squircle(8.dp))
      .background(color.copy(alpha = 0.16f))
      .padding(horizontal = 9.dp, vertical = 4.dp),
  ) {
    Text(label, style = ClearType.Caption, color = color, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
  }
}

@Composable
private fun RamFitPill(fit: RamFitLevel) {
  val color = when (fit) {
    RamFitLevel.LIKELY -> Candy.Lime
    RamFitLevel.TIGHT -> Candy.Tangerine
    RamFitLevel.HEAVY -> Candy.Tomato
  }
  Box(
    modifier = Modifier
      .clip(Squircle(8.dp))
      .background(color.copy(alpha = 0.16f))
      .padding(horizontal = 9.dp, vertical = 4.dp),
  ) {
    Text(fit.label, style = ClearType.Caption, color = color, fontWeight = FontWeight.Medium, maxLines = 1, softWrap = false)
  }
}

@Composable
private fun ModelCardSkeleton() {
  val c = clear
  val transition = rememberInfiniteTransition(label = "skeleton")
  val alpha by transition.animateFloat(
    initialValue = 0.35f,
    targetValue = 0.72f,
    animationSpec = infiniteRepeatable(tween(850), RepeatMode.Reverse),
    label = "skeleton_alpha",
  )
  val bar = (if (c.dark) Color.White else Color.Black).copy(alpha = 0.08f * alpha / 0.5f)
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .flatWash(shape = Squircle(22.dp), tint = if (c.dark) Color(0xFF1A1A18).copy(alpha = 0.8f) else Color.White.copy(alpha = 0.85f))
      .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
      Box(Modifier.size(26.dp).clip(Squircle(8.dp)).background(bar))
      Box(Modifier.weight(1f).height(14.dp).clip(Capsule).background(bar))
      Box(Modifier.width(56.dp).height(14.dp).clip(Capsule).background(bar))
    }
    Box(Modifier.width(120.dp).height(20.dp).clip(Squircle(8.dp)).background(bar))
    Box(Modifier.fillMaxWidth(0.85f).height(12.dp).clip(Capsule).background(bar))
    Box(Modifier.fillMaxWidth().height(42.dp).clip(Capsule).background(bar))
  }
}
