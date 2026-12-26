package com.box.gallery.features.image

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Brush
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.HighQuality
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.google.ai.edge.gallery.customtasks.common.CustomTask
import com.google.ai.edge.gallery.data.Category
import com.google.ai.edge.gallery.data.Model
import com.google.ai.edge.gallery.data.Task
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import kotlinx.coroutines.CoroutineScope

private fun builtInRustModel(name: String, info: String): Model = Model(
  name = name,
  info = info,
  url = "",
  sizeInBytes = 0L,
  downloadFileName = "",
  showBenchmarkButton = false,
  showRunAgainButton = false,
)

private abstract class BaseRustImageTask(
  id: String,
  label: String,
  icon: ImageVector,
  description: String,
  shortDescription: String,
  modelName: String,
  private val tool: RustImageTool,
) : CustomTask {
  override val task: Task = Task(
    id = id,
    label = label,
    category = Category.IMAGE_GEN,
    icon = icon,
    description = description,
    shortDescription = shortDescription,
    models = mutableListOf(builtInRustModel(modelName, description)),
  )

  override fun initializeModelFn(
    context: Context,
    coroutineScope: CoroutineScope,
    model: Model,
    onDone: (String) -> Unit,
  ) {
    onDone("")
  }

  override fun cleanUpModelFn(
    context: Context,
    coroutineScope: CoroutineScope,
    model: Model,
    onDone: () -> Unit,
  ) {
    onDone()
  }

  @Composable
  override fun MainScreen(data: Any) {
    RustImageStudioScreen(tool = tool)
  }
}

private class BackgroundRemovalTask : BaseRustImageTask(
  id = "box_bg_removal",
  label = "Background Removal",
  icon = Icons.Outlined.CropFree,
  description = "Remove image backgrounds offline using Box's native Rust alpha matting kernel.",
  shortDescription = "Remove image backgrounds",
  modelName = "Rust Alpha Cutout",
  tool = RustImageTool.BACKGROUND_REMOVAL,
)

private class EraseTask : BaseRustImageTask(
  id = "box_erase",
  label = "Erase",
  icon = Icons.Outlined.CleaningServices,
  description = "Brush over unwanted objects and erase them offline with Rust harmonic inpainting.",
  shortDescription = "On-device object removal",
  modelName = "Rust Harmonic Inpaint",
  tool = RustImageTool.ERASE,
)

private class FlattenTask : BaseRustImageTask(
  id = "box_flatten",
  label = "Flatten",
  icon = Icons.Outlined.DocumentScanner,
  description = "Flatten photographed documents by removing uneven shadows and lighting in Rust.",
  shortDescription = "Flatten photographed documents",
  modelName = "Rust Doc Flatten",
  tool = RustImageTool.FLATTEN,
)

private class RestoreTask : BaseRustImageTask(
  id = "box_restore",
  label = "Restore",
  icon = Icons.Outlined.AutoFixHigh,
  description = "Deblur and denoise photos offline using Rust bilateral filtering and unsharp sharpening.",
  shortDescription = "Deblur and denoise photos",
  modelName = "Rust Bilateral Restore",
  tool = RustImageTool.RESTORE,
)

private class SketchTask : BaseRustImageTask(
  id = "box_sketch",
  label = "Sketch",
  icon = Icons.Outlined.Brush,
  description = "Convert portraits and photos into pencil sketches using Rust color-dodge rendering.",
  shortDescription = "Photo to pencil sketch",
  modelName = "Rust Pencil Sketch",
  tool = RustImageTool.SKETCH,
)

private class UpscaleTask : BaseRustImageTask(
  id = "box_upscale",
  label = "Upscale",
  icon = Icons.Outlined.HighQuality,
  description = "2× and 3× offline image upscaling powered by Box's native Rust Lanczos-3 kernel.",
  shortDescription = "2× / 3× Rust super-resolution",
  modelName = "Rust Lanczos-3 Upscale",
  tool = RustImageTool.UPSCALE,
)

@Module
@InstallIn(SingletonComponent::class)
internal object RustImageTasksModule {
  @Provides @IntoSet fun provideBgRemoval(): CustomTask = BackgroundRemovalTask()
  @Provides @IntoSet fun provideErase(): CustomTask = EraseTask()
  @Provides @IntoSet fun provideFlatten(): CustomTask = FlattenTask()
  @Provides @IntoSet fun provideRestore(): CustomTask = RestoreTask()
  @Provides @IntoSet fun provideSketch(): CustomTask = SketchTask()
  @Provides @IntoSet fun provideUpscale(): CustomTask = UpscaleTask()
}
