package com.box.gallery.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector4D
import androidx.compose.animation.core.TwoWayConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntSize
import com.box.gallery.ui.theme.clear
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.emptyBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.launch

val LocalBackdrop = staticCompositionLocalOf<Backdrop> { emptyBackdrop() }

@Composable
fun GlassLayer(
  modifier: Modifier = Modifier,
  content: @Composable BoxScope.() -> Unit,
  above: @Composable BoxScope.() -> Unit,
) {
  val below = LocalBackdrop.current
  val layer = rememberLayerBackdrop()
  val combined = rememberCombinedBackdrop(below, layer)
  Box(modifier) {
    Box(Modifier.matchParentSize().layerBackdrop(layer), content = content)
    CompositionLocalProvider(LocalBackdrop provides combined) {
      Box(Modifier.matchParentSize(), content = above)
    }
  }
}

data class AuroraMood(val blobs: List<Offset>, val radius: Float = 0.62f)

object AuroraMoods {
  val Desk =
    AuroraMood(
      listOf(Offset(0.0f, 0.58f), Offset(0.98f, 0.44f), Offset(1.0f, 0.1f), Offset(0.5f, 1.08f), Offset(0.2f, -0.05f)),
    )
  val Thoughts =
    AuroraMood(
      listOf(Offset(0.05f, 0.85f), Offset(0.6f, 0.35f), Offset(0.95f, 0.2f), Offset(0.4f, 1.1f), Offset(0.1f, 0.0f)),
      0.68f,
    )
  val Today =
    AuroraMood(
      listOf(Offset(0.0f, 0.35f), Offset(0.9f, 0.6f), Offset(0.95f, 0.15f), Offset(0.3f, 1.05f), Offset(0.5f, 0.0f)),
      0.7f,
    )
  val Tools = AuroraMood(listOf(Offset(0.9f, 0.25f), Offset(0.1f, 0.65f), Offset(0.0f, 0.05f), Offset(0.8f, 1.05f), Offset(0.45f, -0.08f)))
  val Settings = AuroraMood(listOf(Offset(0.15f, 0.15f), Offset(0.95f, 0.85f), Offset(1.0f, 0.3f), Offset(0.1f, 1.0f), Offset(0.6f, 0.0f)), 0.55f)
}

private val OffsetPairConverter =
  TwoWayConverter<Pair<Offset, Offset>, AnimationVector4D>(
    { (a, b) -> AnimationVector4D(a.x, a.y, b.x, b.y) },
    { v -> Offset(v.v1, v.v2) to Offset(v.v3, v.v4) },
  )

@Composable
fun Aurora(mood: AuroraMood, modifier: Modifier = Modifier) {
  if (clear.clean) {
    Spacer(modifier.fillMaxSize().background(clear.desk))
    return
  }
  if (GlassSettings.wallpaper == Wallpaper.Minimal) {
    val colors = clear
    Box(
      modifier.fillMaxSize().drawWithCache {
        val bg = Brush.verticalGradient(colors.wall)
        val topCenter = Offset(size.width * 0.5f, -size.height * 0.08f)
        val glowColor = if (colors.dark) Color(0xFFD97757) else Color(0xFFFFFFFF)
        val glowAlpha = if (colors.dark) 0.06f else 0.48f
        val rad = (size.maxDimension * 0.72f).coerceAtLeast(1f)
        val ambient = Brush.radialGradient(
          listOf(
            glowColor.copy(alpha = glowAlpha),
            glowColor.copy(alpha = glowAlpha * 0.62f),
            glowColor.copy(alpha = glowAlpha * 0.24f),
            glowColor.copy(alpha = glowAlpha * 0.06f),
            Color.Transparent,
          ),
          center = topCenter,
          radius = rad,
        )
        onDrawBehind {
          drawRect(bg)
          drawRect(ambient)
        }
      },
    )
    return
  }
  if (GlassSettings.wallpaper == Wallpaper.Liquid) {
    val dark = clear.dark
    val bitmap = remember { arrayOfNulls<ImageBitmap>(1) }
    Box(
      modifier.fillMaxSize().drawWithCache {
        val w = (size.width / 4f).toInt().coerceAtLeast(1)
        val h = (size.height / 4f).toInt().coerceAtLeast(1)
        val image = bitmap[0]?.takeIf { it.width == w && it.height == h } ?: ImageBitmap(w, h).also { bitmap[0] = it }
        val small = Size(w.toFloat(), h.toFloat())
        val baseStops = if (dark) {
          listOf(Color(0xFF070A18), Color(0xFF13193A), Color(0xFF0A0D1F))
        } else {
          listOf(Color(0xFFDCEBFF), Color(0xFFEBDFF9), Color(0xFFD4ECF7))
        }
        val orbs = if (dark) {
          listOf(
            Triple(Offset(0.18f, 0.22f), 0.55f, Color(0xFF2563EB) to 0.88f),
            Triple(Offset(0.84f, 0.32f), 0.52f, Color(0xFF9333EA) to 0.82f),
            Triple(Offset(0.28f, 0.78f), 0.58f, Color(0xFF06B6D4) to 0.76f),
            Triple(Offset(0.82f, 0.82f), 0.50f, Color(0xFFEC4899) to 0.72f),
            Triple(Offset(0.50f, 0.50f), 0.38f, Color(0xFF818CF8) to 0.55f),
          )
        } else {
          listOf(
            Triple(Offset(0.18f, 0.20f), 0.52f, Color(0xFF60A5FA) to 0.72f),
            Triple(Offset(0.86f, 0.30f), 0.50f, Color(0xFFC084FC) to 0.68f),
            Triple(Offset(0.24f, 0.78f), 0.56f, Color(0xFF2DD4BF) to 0.66f),
            Triple(Offset(0.82f, 0.80f), 0.48f, Color(0xFFF472B6) to 0.62f),
            Triple(Offset(0.52f, 0.46f), 0.34f, Color(0xFFFFFFFF) to 0.82f),
          )
        }
        CanvasDrawScope().draw(this, layoutDirection, Canvas(image), small) {
          drawRect(Brush.verticalGradient(baseStops))
          val r = small.maxDimension
          orbs.forEach { (pos, radFrac, colorAlpha) ->
            val (c, alpha) = colorAlpha
            val center = Offset(pos.x * small.width, pos.y * small.height)
            val rad = (r * radFrac).coerceAtLeast(1f)
            drawCircle(
              Brush.radialGradient(
                listOf(c.copy(alpha = alpha), c.copy(alpha = alpha * 0.72f), c.copy(alpha = alpha * 0.34f), c.copy(alpha = alpha * 0.09f), Color.Transparent),
                center,
                rad,
              ),
              radius = rad,
              center = center,
            )
          }
        }
        onDrawBehind {
          drawImage(image, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium)
        }
      },
    )
    return
  }
  val colors = clear
  val anims = remember { List(5) { i -> Animatable(mood.blobs[i % mood.blobs.size] to Offset(mood.radius, 0f), OffsetPairConverter) } }
  LaunchedEffect(mood) {
    mood.blobs.forEachIndexed { i, p ->
      val target = p to Offset(mood.radius, 0f)
      if (anims[i].targetValue != target) launch { anims[i].animateTo(target, tween(900, easing = Fluid.Ease)) }
    }
  }
  val bitmap = remember { arrayOfNulls<ImageBitmap>(1) }
  Box(
    modifier.fillMaxSize().drawWithCache {
      val w = (size.width / 8f).toInt().coerceAtLeast(1)
      val h = (size.height / 8f).toInt().coerceAtLeast(1)
      val image = bitmap[0]?.takeIf { it.width == w && it.height == h } ?: ImageBitmap(w, h).also { bitmap[0] = it }
      val small = Size(w.toFloat(), h.toFloat())
      val blooms = anims.map { it.value }
      CanvasDrawScope().draw(this, layoutDirection, Canvas(image), small) {
        drawRect(Brush.verticalGradient(colors.wall))
        val r = small.maxDimension
        colors.blooms.forEachIndexed { i, (c, strength) ->
          val (p, rad) = blooms.getOrNull(i) ?: return@forEachIndexed
          if (!(r * rad.x > 1f)) return@forEachIndexed
          val center = Offset(p.x * small.width, p.y * small.height)
          drawCircle(
            Brush.radialGradient(
              listOf(c.copy(alpha = strength), c.copy(alpha = strength * 0.70f), c.copy(alpha = strength * 0.34f), c.copy(alpha = strength * 0.09f), Color.Transparent),
              center,
              r * rad.x,
            ),
            radius = r * rad.x,
            center = center,
          )
        }
      }
      onDrawBehind {
        drawImage(image, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Low)
      }
    },
  )
}

@Stable
class GlassOverlayHost {
  internal val entries = mutableStateListOf<OverlayEntry>()
  internal var originInWindow by mutableStateOf(Offset.Zero)
  var size by mutableStateOf(IntSize.Zero)
    internal set
  var stillHolds by mutableStateOf(0)

  internal fun register(entry: OverlayEntry) {
    entries.removeAll { it.key === entry.key }
    entries.add(entry)
  }

  internal fun unregister(key: Any) {
    val e = entries.firstOrNull { it.key === key } ?: return
    if (e.animatesOut) e.leaving = true else entries.remove(e)
  }

  internal fun remove(key: Any) {
    entries.removeAll { it.key === key }
  }

  fun windowToLocal(point: Offset): Offset = point - originInWindow
}

internal class OverlayEntry(val key: Any, val animatesOut: Boolean, val content: @Composable BoxScope.() -> Unit) {
  var leaving by mutableStateOf(false)
}

@Stable
class OverlayPresence internal constructor(private val host: GlassOverlayHost, private val entry: OverlayEntry) {
  val leaving: Boolean get() = entry.leaving
  fun done() = host.remove(entry.key)
}

val LocalOverlayPresence = staticCompositionLocalOf<OverlayPresence?> { null }
val LocalGlassOverlayHost = staticCompositionLocalOf<GlassOverlayHost?> { null }

@Composable
fun GlassOverlayLayer(host: GlassOverlayHost, modifier: Modifier = Modifier) {
  Box(
    modifier.fillMaxSize().onGloballyPositioned {
      host.originInWindow = it.positionInWindow()
      host.size = it.size
    },
  ) {
    host.entries.forEach { entry ->
      key(entry.key) {
        val presence = remember(entry) { OverlayPresence(host, entry) }
        CompositionLocalProvider(LocalOverlayPresence provides presence) { entry.content(this) }
        if (entry.leaving) {
          Box(
            Modifier.matchParentSize().pointerInput(Unit) {
              awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } }
            },
          )
        }
      }
    }
  }
}

@Composable
fun GlassOverlay(animatesOut: Boolean = false, content: @Composable BoxScope.() -> Unit) {
  val host = LocalGlassOverlayHost.current ?: return
  val latest by rememberUpdatedState(content)
  val key = remember { Any() }
  DisposableEffect(host, key) {
    host.register(OverlayEntry(key, animatesOut) { latest() })
    onDispose { host.unregister(key) }
  }
}

@Composable
fun GlassStage(
  wallpaper: @Composable BoxScope.() -> Unit,
  screens: @Composable BoxScope.() -> Unit,
  chrome: @Composable BoxScope.() -> Unit = {},
) {
  val provided = LocalGlassOverlayHost.current
  val host = provided ?: remember { GlassOverlayHost() }
  val wall = rememberLayerBackdrop()
  val screensLayer = rememberLayerBackdrop()
  val chromeLayer = rememberLayerBackdrop()
  val underChrome = rememberCombinedBackdrop(wall, screensLayer)
  val underOverlay = rememberCombinedBackdrop(underChrome, chromeLayer)
  CompositionLocalProvider(LocalGlassOverlayHost provides host) {
    Box(Modifier.fillMaxSize()) {
      Box(
        Modifier.fillMaxSize().graphicsLayer {
          compositingStrategy = if (host.entries.isEmpty() && host.stillHolds == 0) CompositingStrategy.Auto else CompositingStrategy.Offscreen
        },
      ) {
        Box(Modifier.fillMaxSize().layerBackdrop(wall), content = wallpaper)
        CompositionLocalProvider(LocalBackdrop provides wall) {
          Box(Modifier.fillMaxSize().layerBackdrop(screensLayer), content = screens)
        }
      }
      Box(
        Modifier.fillMaxSize().graphicsLayer {
          compositingStrategy = if (host.entries.isEmpty()) CompositingStrategy.Auto else CompositingStrategy.Offscreen
        },
      ) {
        CompositionLocalProvider(LocalBackdrop provides underChrome) {
          Box(Modifier.fillMaxSize().layerBackdrop(chromeLayer), content = chrome)
        }
      }
      CompositionLocalProvider(LocalBackdrop provides underOverlay) { GlassOverlayLayer(host) }
    }
  }
}
