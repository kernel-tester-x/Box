package com.box.gallery.features.image

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.box.gallery.core.BoxEngineBridge
import com.box.gallery.ui.glass.DeskChip
import com.box.gallery.ui.glass.Feel
import com.box.gallery.ui.glass.GlassCard
import com.box.gallery.ui.glass.GlassPill
import com.box.gallery.ui.glass.RoundedRectangle
import com.box.gallery.ui.glass.rememberFeel
import com.box.gallery.ui.theme.ClearType
import com.box.gallery.ui.theme.clear
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import java.nio.ByteBuffer
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

enum class RustImageTool(
  val title: String,
  val subtitle: String,
  val paramLabel: String,
  val defaultParam: Float,
  val actionLabel: String,
) {
  BACKGROUND_REMOVAL(
    title = "Background Removal",
    subtitle = "On-device AI subject cutout (ML Kit) with transparent PNG export",
    paramLabel = "Edge Tolerance",
    defaultParam = 0.36f,
    actionLabel = "Remove BG",
  ),
  ERASE(
    title = "Erase",
    subtitle = "Paint over unwanted objects for Rust harmonic inpainting",
    paramLabel = "Brush Radius",
    defaultParam = 0.42f,
    actionLabel = "Erase Area",
  ),
  FLATTEN(
    title = "Flatten",
    subtitle = "Removes shadows & uneven lighting from photographed notes — safe on dark screenshots",
    paramLabel = "Flatten Strength",
    defaultParam = 0.62f,
    actionLabel = "Flatten Doc",
  ),
  RESTORE(
    title = "Restore",
    subtitle = "Edge-preserving bilateral denoise & unsharp deblur",
    paramLabel = "Restore Strength",
    defaultParam = 0.58f,
    actionLabel = "Restore",
  ),
  SKETCH(
    title = "Sketch",
    subtitle = "Gaussian color-dodge pencil sketch renderer",
    paramLabel = "Pencil Depth",
    defaultParam = 0.72f,
    actionLabel = "Render Sketch",
  ),
  UPSCALE(
    title = "Upscale",
    subtitle = "Full-resolution 2×–4× Lanczos-3 super-resolution + adaptive sharpening in Rust",
    paramLabel = "Scale Factor",
    defaultParam = 0.5f,
    actionLabel = "Upscale",
  ),
}

private data class BrushStroke(val points: List<Offset>, val radiusRatio: Float)

@Composable
fun RustImageStudioScreen(
  tool: RustImageTool,
  modifier: Modifier = Modifier,
) {
  val c = clear
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val feel = rememberFeel()

  var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var resultBitmap by remember { mutableStateOf<Bitmap?>(null) }
  var showOriginal by remember { mutableStateOf(false) }
  var processing by remember { mutableStateOf(false) }
  var elapsedMs by remember { mutableLongStateOf(0L) }
  var engineBadge by remember(tool) {
    mutableStateOf(
      if (tool == RustImageTool.BACKGROUND_REMOVAL) "AI · Offline" else "Rust · Offline",
    )
  }
  var param by remember(tool) { mutableFloatStateOf(tool.defaultParam) }
  var upscaleFactor by remember { mutableIntStateOf(2) }
  var canvasSize by remember { mutableStateOf(IntSize.Zero) }

  val strokes = remember { mutableStateListOf<BrushStroke>() }
  var activeStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }

  val decodeMaxDim = when (tool) {
    RustImageTool.BACKGROUND_REMOVAL -> 1600
    RustImageTool.UPSCALE -> 1440
    else -> 1280
  }

  val photoPicker = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri: Uri? ->
    if (uri != null) {
      scope.launch {
        val loaded = withContext(Dispatchers.IO) { decodeScaledBitmap(context, uri, maxDim = decodeMaxDim) }
        if (loaded != null) {
          sourceBitmap = loaded
          resultBitmap = null
          showOriginal = false
          elapsedMs = 0L
          strokes.clear()
          activeStroke = emptyList()
          feel(Feel.Tap)
        }
      }
    }
  }

  fun runKernel() {
    val src = sourceBitmap ?: return
    if (processing) return
    processing = true
    feel(Feel.Confirm)
    scope.launch {
      val started = System.nanoTime()
      var usedEngine = if (tool == RustImageTool.BACKGROUND_REMOVAL) "ML Kit AI" else "Rust"
      val out = runCatching {
        when (tool) {
          RustImageTool.BACKGROUND_REMOVAL -> {
            val aiCutout = runCatching {
              withTimeout(15_000L) {
                runMlKitSubjectSegmentation(src)
              }
            }.getOrNull()
            if (aiCutout != null) {
              usedEngine = "ML Kit AI"
              aiCutout
            } else {
              usedEngine = "Rust Fallback"
              withContext(Dispatchers.Default) {
                runRgbaTransform(src) { buf, w, h ->
                  BoxEngineBridge.imageRemoveBgRgba(buf, w, h, param)
                }
              }
            }
          }
          RustImageTool.ERASE -> withContext(Dispatchers.Default) {
            val mask = rasterizeMask(src.width, src.height, strokes)
            runRgbaTransform(src) { buf, w, h ->
              BoxEngineBridge.imageEraseRgba(buf, mask, w, h, iterations = 48)
            }
          }
          RustImageTool.FLATTEN -> withContext(Dispatchers.Default) {
            runRgbaTransform(src) { buf, w, h ->
              BoxEngineBridge.imageFlattenDocRgba(buf, w, h, param.coerceIn(0.15f, 1.0f))
            }
          }
          RustImageTool.RESTORE -> withContext(Dispatchers.Default) {
            runRgbaTransform(src) { buf, w, h ->
              BoxEngineBridge.imageRestoreRgba(buf, w, h, param)
            }
          }
          RustImageTool.SKETCH -> withContext(Dispatchers.Default) {
            runRgbaTransform(src) { buf, w, h ->
              BoxEngineBridge.imageSketchRgba(buf, w, h, param)
            }
          }
          RustImageTool.UPSCALE -> withContext(Dispatchers.Default) {
            val maxInputDim = (2880 / upscaleFactor.coerceIn(2, 4)).coerceAtLeast(720)
            val input = capBitmap(src, maxDim = maxInputDim)
            val rgba = bitmapToRgba(input)
            val scaled = BoxEngineBridge.imageUpscaleRgba(rgba, input.width, input.height, upscaleFactor)
            rgbaToBitmap(scaled, input.width * upscaleFactor, input.height * upscaleFactor)
          }
        }
      }.getOrElse { err ->
        Toast.makeText(
          context,
          "Processing failed: ${err.message ?: "unknown error"}",
          Toast.LENGTH_SHORT,
        ).show()
        null
      }
      elapsedMs = ((System.nanoTime() - started) / 1_000_000L).coerceAtLeast(1L)
      if (out != null) {
        resultBitmap = out
        showOriginal = false
        engineBadge = "$elapsedMs ms · $usedEngine"
      }
      processing = false
    }
  }

  Column(
    modifier = modifier
      .fillMaxSize()
      .verticalScroll(rememberScrollState())
      .padding(horizontal = 16.dp, vertical = 12.dp)
      .navigationBarsPadding(),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Studio header card
    GlassCard(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedRectangle(24.dp),
    ) {
      Column(
        modifier = Modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = tool.title,
            style = ClearType.CardTitle,
            color = c.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Box(
            modifier = Modifier
              .clip(CircleShape)
              .background(c.ink.copy(alpha = 0.08f))
              .padding(horizontal = 10.dp, vertical = 4.dp),
          ) {
            Text(
              text = engineBadge,
              style = ClearType.Label,
              color = c.inkSoft,
              maxLines = 1,
              softWrap = false,
            )
          }
        }
        Text(
          text = tool.subtitle,
          style = ClearType.Caption,
          color = c.inkSoft,
        )
      }
    }

    // Preview / Canvas card
    GlassCard(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedRectangle(26.dp),
    ) {
      val displayBitmap = when {
        showOriginal -> sourceBitmap
        resultBitmap != null -> resultBitmap
        else -> sourceBitmap
      }

      if (displayBitmap == null) {
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .height(280.dp)
            .padding(24.dp),
          contentAlignment = Alignment.Center,
        ) {
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Image,
              contentDescription = null,
              tint = c.inkSoft,
              modifier = Modifier.size(44.dp),
            )
            Text(
              text = "Choose a photo to process privately on-device",
              style = ClearType.Body,
              color = c.inkSoft,
            )
            GlassPill(
              onClick = {
                photoPicker.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
              },
            ) {
              Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(Modifier.width(8.dp))
              Text(
                text = "Pick Photo",
                style = ClearType.Label,
                maxLines = 1,
                softWrap = false,
              )
            }
          }
        }
      } else {
        val ratio = (displayBitmap.width.toFloat() / displayBitmap.height.coerceAtLeast(1))
          .coerceIn(0.65f, 1.85f)
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(ratio)
            .clip(RoundedRectangle(24.dp))
            .background(if (c.dark) Color(0xFF141821) else Color(0xFFE9EDF4))
            .onSizeChanged { canvasSize = it },
        ) {
          if (tool == RustImageTool.BACKGROUND_REMOVAL && resultBitmap != null && !showOriginal) {
            CheckerboardBackground(modifier = Modifier.fillMaxSize())
          }

          Image(
            bitmap = displayBitmap.asImageBitmap(),
            contentDescription = tool.title,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
          )

          // Interactive mask painting for Erase tool
          if (tool == RustImageTool.ERASE && resultBitmap == null && !processing) {
            val radiusRatio = 0.025f + param * 0.06f
            Canvas(
              modifier = Modifier
                .fillMaxSize()
                .pointerInput(param, canvasSize) {
                  detectDragGestures(
                    onDragStart = { pos ->
                      if (canvasSize.width > 0 && canvasSize.height > 0) {
                        val norm = Offset(
                          (pos.x / canvasSize.width).coerceIn(0f, 1f),
                          (pos.y / canvasSize.height).coerceIn(0f, 1f),
                        )
                        activeStroke = listOf(norm)
                      }
                    },
                    onDrag = { change, _ ->
                      change.consume()
                      if (canvasSize.width > 0 && canvasSize.height > 0) {
                        val norm = Offset(
                          (change.position.x / canvasSize.width).coerceIn(0f, 1f),
                          (change.position.y / canvasSize.height).coerceIn(0f, 1f),
                        )
                        activeStroke = activeStroke + norm
                      }
                    },
                    onDragEnd = {
                      if (activeStroke.isNotEmpty()) {
                        strokes.add(BrushStroke(activeStroke, radiusRatio))
                        activeStroke = emptyList()
                      }
                    },
                  )
                },
            ) {
              val paintColor = Color(0x99F43F5E)
              fun drawNormalizedStroke(pts: List<Offset>, rRatio: Float) {
                if (pts.isEmpty()) return
                val strokePx = rRatio * size.minDimension * 2f
                if (pts.size == 1) {
                  drawCircle(
                    color = paintColor,
                    radius = strokePx / 2f,
                    center = Offset(pts[0].x * size.width, pts[0].y * size.height),
                  )
                } else {
                  val path = Path().apply {
                    moveTo(pts[0].x * size.width, pts[0].y * size.height)
                    for (i in 1 until pts.size) {
                      lineTo(pts[i].x * size.width, pts[i].y * size.height)
                    }
                  }
                  drawPath(
                    path = path,
                    color = paintColor,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round),
                  )
                }
              }
              strokes.forEach { drawNormalizedStroke(it.points, it.radiusRatio) }
              drawNormalizedStroke(activeStroke, radiusRatio)
            }
          }

          if (processing) {
            Box(
              modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.42f)),
              contentAlignment = Alignment.Center,
            ) {
              CircularProgressIndicator(color = Color.White, strokeWidth = 2.5.dp)
            }
          }

          // Resolution badge
          val resLabel = if (tool == RustImageTool.UPSCALE && resultBitmap != null && !showOriginal && sourceBitmap != null) {
            "${sourceBitmap!!.width}×${sourceBitmap!!.height} → ${displayBitmap.width}×${displayBitmap.height}"
          } else {
            "${displayBitmap.width}×${displayBitmap.height}"
          }
          Box(
            modifier = Modifier
              .align(Alignment.BottomEnd)
              .padding(10.dp)
              .clip(CircleShape)
              .background(Color.Black.copy(alpha = 0.58f))
              .padding(horizontal = 10.dp, vertical = 4.dp),
          ) {
            Text(
              text = resLabel,
              style = ClearType.Label,
              color = Color.White,
              maxLines = 1,
              softWrap = false,
            )
          }
        }
      }
    }

    // Parameter controls
    if (sourceBitmap != null) {
      GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedRectangle(24.dp),
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          when (tool) {
            RustImageTool.UPSCALE -> {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(text = "Super-Resolution Factor", style = ClearType.BodyStrong, color = c.ink)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                  listOf(2, 3, 4).forEach { factor ->
                    DeskChip(
                      label = "${factor}×",
                      selected = upscaleFactor == factor,
                      onClick = { upscaleFactor = factor; feel(Feel.Tick) },
                    )
                  }
                }
              }
            }
            RustImageTool.BACKGROUND_REMOVAL -> {
              Text(
                text = "Tap Remove BG for automatic AI foreground segmentation (hair, portraits, products).",
                style = ClearType.Caption,
                color = c.inkSoft,
              )
            }
            else -> {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(text = tool.paramLabel, style = ClearType.BodyStrong, color = c.ink)
                Text(
                  text = "${(param * 100).toInt()}%",
                  style = ClearType.Label,
                  color = c.inkSoft,
                  maxLines = 1,
                  softWrap = false,
                )
              }
              Slider(
                value = param,
                onValueChange = { param = it },
                valueRange = 0.15f..1.0f,
                colors = SliderDefaults.colors(
                  thumbColor = c.ink,
                  activeTrackColor = c.ink,
                  inactiveTrackColor = c.ink.copy(alpha = 0.18f),
                ),
              )
            }
          }

          // Primary action row
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            GlassPill(
              onClick = {
                photoPicker.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
              },
              modifier = Modifier.weight(1f),
            ) {
              Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(17.dp))
              Spacer(Modifier.width(6.dp))
              Text("Photo", style = ClearType.Label, maxLines = 1, softWrap = false)
            }

            GlassPill(
              onClick = { runKernel() },
              tint = if (c.dark) Color(0xFFD97757) else Color(0xFF1A1A18),
              modifier = Modifier.weight(1.35f),
            ) {
              Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(17.dp))
              Spacer(Modifier.width(6.dp))
              Text(tool.actionLabel, style = ClearType.Label, maxLines = 1, softWrap = false)
            }
          }

          // Secondary row: Before/After, Clear Mask, Save
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (tool == RustImageTool.ERASE && strokes.isNotEmpty()) {
              GlassPill(
                onClick = {
                  strokes.clear()
                  resultBitmap = null
                  feel(Feel.Tick)
                },
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("Clear Mask", style = ClearType.Label, maxLines = 1, softWrap = false)
              }
            }
            if (resultBitmap != null) {
              GlassPill(
                onClick = {
                  showOriginal = !showOriginal
                  feel(Feel.Tick)
                },
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Rounded.Compare, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                  text = if (showOriginal) "Show After" else "Show Before",
                  style = ClearType.Label,
                  maxLines = 1,
                  softWrap = false,
                )
              }
              GlassPill(
                onClick = {
                  val bmp = resultBitmap ?: return@GlassPill
                  scope.launch {
                    val saved = withContext(Dispatchers.IO) {
                      saveBitmapToGallery(context, bmp, "box_${tool.name.lowercase()}")
                    }
                    Toast.makeText(
                      context,
                      if (saved) "Saved to Pictures/Box Studio" else "Could not save image",
                      Toast.LENGTH_SHORT,
                    ).show()
                  }
                },
                modifier = Modifier.weight(1f),
              ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text("Save PNG", style = ClearType.Label, maxLines = 1, softWrap = false)
              }
            }
          }
        }
      }
    }
  }
}

private suspend fun runMlKitSubjectSegmentation(src: Bitmap): Bitmap? {
  val options = SubjectSegmenterOptions.Builder()
    .enableForegroundBitmap()
    .build()
  val segmenter = SubjectSegmentation.getClient(options)
  return try {
    val inputImage = InputImage.fromBitmap(src, 0)
    val result = segmenter.process(inputImage).awaitTask()
    result.foregroundBitmap
  } finally {
    runCatching { segmenter.close() }
  }
}

private suspend fun <T> Task<T>.awaitTask(): T = suspendCancellableCoroutine { cont ->
  addOnSuccessListener { result ->
    if (cont.isActive) cont.resume(result)
  }
  addOnFailureListener { exc ->
    if (cont.isActive) cont.resumeWithException(exc)
  }
  addOnCanceledListener {
    if (cont.isActive) cont.cancel()
  }
}

@Composable
private fun CheckerboardBackground(modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val cell = 14.dp.toPx()
    val cols = (size.width / cell).toInt() + 1
    val rows = (size.height / cell).toInt() + 1
    for (r in 0 until rows) {
      for (col in 0 until cols) {
        val light = (r + col) % 2 == 0
        drawRect(
          color = if (light) Color(0xFFD8DEE9) else Color(0xFF94A3B8),
          topLeft = Offset(col * cell, r * cell),
          size = androidx.compose.ui.geometry.Size(cell, cell),
        )
      }
    }
  }
}

private fun decodeScaledBitmap(context: Context, uri: Uri, maxDim: Int): Bitmap? {
  return runCatching {
    val raw = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
      ?: return null
    capBitmap(raw, maxDim)
  }.getOrNull()
}

private fun capBitmap(src: Bitmap, maxDim: Int): Bitmap {
  val maxSide = maxOf(src.width, src.height)
  val scaled = if (maxSide > maxDim) {
    val ratio = maxDim.toFloat() / maxSide
    Bitmap.createScaledBitmap(
      src,
      (src.width * ratio).toInt().coerceAtLeast(1),
      (src.height * ratio).toInt().coerceAtLeast(1),
      true,
    )
  } else {
    src
  }
  return if (scaled.config == Bitmap.Config.ARGB_8888) scaled
  else scaled.copy(Bitmap.Config.ARGB_8888, false)
}

private fun bitmapToRgba(bitmap: Bitmap): ByteArray {
  val buf = ByteBuffer.allocate(bitmap.width * bitmap.height * 4)
  bitmap.copyPixelsToBuffer(buf)
  return buf.array()
}

private fun rgbaToBitmap(rgba: ByteArray, width: Int, height: Int): Bitmap {
  val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
  bmp.copyPixelsFromBuffer(ByteBuffer.wrap(rgba))
  return bmp
}

private inline fun runRgbaTransform(
  src: Bitmap,
  transform: (ByteArray, Int, Int) -> ByteArray,
): Bitmap {
  val rgba = bitmapToRgba(src)
  val out = transform(rgba, src.width, src.height)
  return rgbaToBitmap(out, src.width, src.height)
}

private fun rasterizeMask(width: Int, height: Int, strokes: List<BrushStroke>): ByteArray {
  val mask = ByteArray(width * height)
  val minDim = minOf(width, height).toFloat()
  for (stroke in strokes) {
    val radius = (stroke.radiusRatio * minDim).coerceAtLeast(4f)
    val rInt = radius.toInt() + 1
    for (pt in stroke.points) {
      val cx = (pt.x * width).toInt()
      val cy = (pt.y * height).toInt()
      val y0 = (cy - rInt).coerceAtLeast(0)
      val y1 = (cy + rInt).coerceAtMost(height - 1)
      val x0 = (cx - rInt).coerceAtLeast(0)
      val x1 = (cx + rInt).coerceAtMost(width - 1)
      for (y in y0..y1) {
        for (x in x0..x1) {
          if (hypot((x - cx).toDouble(), (y - cy).toDouble()) <= radius) {
            mask[y * width + x] = 255.toByte()
          }
        }
      }
    }
  }
  return mask
}

private fun saveBitmapToGallery(context: Context, bitmap: Bitmap, prefix: String): Boolean {
  return runCatching {
    val name = "${prefix}_${System.currentTimeMillis()}.png"
    val values = ContentValues().apply {
      put(MediaStore.Images.Media.DISPLAY_NAME, name)
      put(MediaStore.Images.Media.MIME_TYPE, "image/png")
      put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Box Studio")
    }
    val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
      ?: return false
    context.contentResolver.openOutputStream(uri)?.use { out ->
      bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
    } ?: return false
    true
  }.getOrDefault(false)
}
