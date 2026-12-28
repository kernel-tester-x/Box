package com.box.gallery.ui.glass

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.box.gallery.ui.theme.Candy
import com.box.gallery.ui.theme.ClearType
import com.box.gallery.ui.theme.clear
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The ink drawn on a glass control: white on a candy tint, else the theme's ink. */
val LocalGlassInk = compositionLocalOf { Color.Unspecified }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Modifier.glassControl(
  shape: Shape,
  onClick: () -> Unit,
  onLongClick: (() -> Unit)?,
  tint: Color,
  surface: Color,
  blur: Dp,
  label: String?,
  fill: (() -> Color)? = null,
  tap: Feel? = Feel.Tap,
  bloom: Boolean = true,
  tintAt: (() -> Color)? = null,
  candyBase: Boolean = true,
  adaptWash: Boolean = true,
  edge: () -> Color = { Color.Unspecified },
  lift: () -> Float = { 0f },
): Modifier {
  val backdrop = LocalBackdrop.current
  if (solidGlass) {
    val panel = clear.solidPanel
    return clip(shape).drawBehind {
      val accent = tintAt?.invoke() ?: tint
      drawRect(if (accent.isSpecified) accent.compositeOver(panel) else panel)
      if (surface.isSpecified) drawRect(surface)
      fill?.invoke()?.let { drawRect(it) }
    }.pressable(onClick, onLongClick, feel = tap, shape = shape)
      .then(if (label == null) Modifier else Modifier.semantics { contentDescription = label })
  }
  val around = rememberSurroundLuminance()
  val scope = rememberCoroutineScope()
  val haptics = LocalHaptics.current
  val currentHaptics by rememberUpdatedState(haptics)
  val hasLongClick by rememberUpdatedState(onLongClick != null)
  val highlight = remember(scope, bloom, shape) {
    InteractiveHighlight(
      scope,
      longPressExpand = bloom,
      onLongPressExpand = { if (!hasLongClick) currentHaptics?.play(Feel.Bloom) },
      shape = shape,
    )
  }
  val overlays = LocalGlassOverlayHost.current
  if (overlays != null) {
    LaunchedEffect(overlays, highlight) {
      snapshotFlow { overlays.entries.isNotEmpty() }.collect { if (it) highlight.settle() }
    }
  }
  val source = remember { MutableInteractionSource() }
  val armed = remember { booleanArrayOf(false) }
  val currentLongClick by rememberUpdatedState(onLongClick)
  LaunchedEffect(source) {
    source.interactions.collect { i ->
      when (i) {
        is PressInteraction.Release -> if (armed[0]) { armed[0] = false; currentLongClick?.invoke() }
        is PressInteraction.Cancel -> armed[0] = false
      }
    }
  }
  val style = if (around != null) GlassSettings.style.adaptiveBase else GlassSettings.style
  return this
    .then(around?.modifier ?: Modifier)
    .drawBackdrop(
      backdrop = backdrop,
      shape = { shape },
      shadow = null,
      effects = {
        if (around != null) adaptiveGlassEffects(style, around.value, blur.toPx(), 12f.dp.toPx(), 24f.dp.toPx())
        else glassEffects(style, blur.toPx(), 12f.dp.toPx(), 24f.dp.toPx())
        lift().let { if (it > 0.01f) { blur(6.dp.toPx() * it); pageLift(it) } }
      },
      highlight = { glassHighlight(style) },
      layerBlock = { liquidPressTransform(highlight) },
      onDrawSurface = {
        val t = tintAt?.invoke() ?: tint
        if (t.isSpecified) {
          if (candyBase) drawRect(Color.White.copy(alpha = 0.42f))
          drawRect(t, blendMode = BlendMode.Hue)
          drawRect(t.copy(alpha = if (candyBase) 0.8f else 0.75f))
        } else if (around != null && adaptWash) {
          drawRect(adaptiveWash(around.value).let { it.copy(alpha = it.alpha * 0.7f) })
        }
        if (surface.isSpecified) drawRect(surface.glassTint(style))
        val f = fill?.invoke()
        if (f != null && f.alpha > 0f) drawRect(f)
        drawGlassEdge(shape, edge())
      },
    )
    .focusRing(source, corner = 100.dp)
    .combinedClickable(
      interactionSource = source,
      indication = null,
      role = Role.Button,
      onClick = { if (tap != null && highlight.expandProgress < 0.5f) haptics?.play(tap); onClick() },
      onLongClick = if (onLongClick != null) ({ armed[0] = true; haptics?.play(Feel.Bloom) }) else null,
    )
    .then(highlight.modifier)
    .then(highlight.gestureModifier)
    .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
}

const val BackBeatMillis = 300L

@Composable
fun rememberBeat(action: () -> Unit, millis: Long = BackBeatMillis): () -> Unit {
  val scope = rememberCoroutineScope()
  val latest by rememberUpdatedState(action)
  val going = remember { booleanArrayOf(false) }
  return remember(scope, millis) {
    {
      if (!going[0]) {
        going[0] = true
        scope.launch {
          delay(millis)
          going[0] = false
          latest()
        }
      }
    }
  }
}

fun Modifier.typingLayer(): Modifier = graphicsLayer {}

@Composable
fun Modifier.glassBar(
  shape: Shape = ChromeCapsule,
  surface: Color = Color.Unspecified,
  blur: Dp = 2.dp,
  edge: Color = Color.Unspecified,
  lift: Float = 0f,
): Modifier {
  if (solidGlass) {
    val panel = clear.solidPanel
    return clip(shape).background(if (surface.isSpecified) surface.compositeOver(panel) else panel)
  }
  val backdrop = LocalBackdrop.current
  val scope = rememberCoroutineScope()
  val highlight = remember(scope, shape) { InteractiveHighlight(scope, shape = shape) }
  val around = rememberSurroundLuminance()
  val style = if (around != null) GlassSettings.style.adaptiveBase else GlassSettings.style
  val currentEdge by rememberUpdatedState(edge)
  val currentLift by rememberUpdatedState(lift)
  return this
    .then(around?.modifier ?: Modifier)
    .drawBackdrop(
      backdrop = backdrop,
      shape = { shape },
      shadow = null,
      effects = {
        if (around != null) adaptiveGlassEffects(style, around.value, blur.toPx(), 12f.dp.toPx(), 24f.dp.toPx())
        else glassEffects(style, blur.toPx(), 12f.dp.toPx(), 24f.dp.toPx())
        currentLift.let { if (it > 0.01f) { blur(6.dp.toPx() * it); pageLift(it) } }
      },
      highlight = { glassHighlight(style) },
      layerBlock = { liquidPressTransform(highlight) },
      onDrawSurface = {
        if (around != null) drawRect(adaptiveWash(around.value).let { it.copy(alpha = it.alpha * 0.7f) })
        if (surface.isSpecified) drawRect(surface.glassTint(style))
        drawGlassEdge(shape, currentEdge)
      },
    )
    .then(highlight.modifier)
    .then(highlight.gestureModifier)
}

@Composable
fun GlassPill(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  tint: Color = Color.Unspecified,
  surface: Color = Color.Unspecified,
  height: Dp = 48.dp,
  blur: Dp = 2.dp,
  horizontalPadding: Dp = 16.dp,
  onLongClick: (() -> Unit)? = null,
  label: String? = null,
  tintAt: (() -> Color)? = null,
  tap: Feel? = Feel.Tap,
  content: @Composable RowScope.() -> Unit,
) {
  val candy = tint.isSpecified || tintAt != null
  val probe = if (candy) InkProbe(Modifier, Color.White) else rememberGlassInk(clear.ink)
  CompositionLocalProvider(LocalGlassInk provides probe.color) {
    Row(
      modifier
        .then(probe.modifier)
        .glassControl(
          ChromeCapsule,
          onClick,
          onLongClick,
          tint,
          if (tintAt != null) Color.Unspecified else surface,
          blur,
          label,
          tap = tap,
          bloom = true,
          tintAt = tintAt,
          edge = { probe.edge },
          lift = { probe.lift },
        )
        .height(height)
        .padding(horizontal = horizontalPadding),
      horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
      verticalAlignment = Alignment.CenterVertically,
      content = content,
    )
  }
}

@Composable
fun GlassChip(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  height: Dp = 40.dp,
  surface: Color = Color.Unspecified,
  fill: (() -> Color)? = null,
  blur: Dp = 2.dp,
  contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp),
  horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
  tap: Feel? = Feel.Tap,
  bloom: Boolean = true,
  onLongClick: (() -> Unit)? = null,
  label: String? = null,
  ink: Color = clear.ink,
  content: @Composable RowScope.() -> Unit,
) {
  CompositionLocalProvider(LocalGlassInk provides ink) {
    Row(
      modifier
        .glassControl(Capsule, onClick, onLongClick, Color.Unspecified, surface, blur, label, fill, tap, bloom, adaptWash = false)
        .height(height)
        .padding(contentPadding),
      horizontalArrangement = horizontalArrangement,
      verticalAlignment = Alignment.CenterVertically,
      content = content,
    )
  }
}

val MinTouch = 48.dp
val HeaderButtonSize = 40.dp

@Composable
fun HeaderGlassButton(
  onClick: () -> Unit,
  label: String,
  modifier: Modifier = Modifier,
  size: Dp = HeaderButtonSize,
  content: @Composable () -> Unit,
) {
  GlassCircle(onClick = onClick, modifier = modifier, size = size, label = label, ink = clear.ink) { content() }
}

val BackArrow: ImageVector by lazy {
  ImageVector.Builder("BackArrow", 24.dp, 24.dp, 24f, 24f, autoMirror = true).addPath(
    PathParser().parsePathString(
      "M16.62,2.99c-0.49,-0.49 -1.28,-0.49 -1.77,0L6.54,11.3c-0.39,0.39 -0.39,1.02 0,1.41l8.31,8.31c0.49,0.49 1.28,0.49 1.77,0 0.49,-0.49 0.49,-1.28 0,-1.77L9.38,12l7.25,-7.25c0.48,-0.48 0.48,-1.28 -0.01,-1.76z",
    ).toNodes(),
    fill = SolidColor(Color.Black),
  ).build()
}

@Composable
fun GlassBackButton(
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  label: String = "Back",
  immediate: Boolean = false,
) {
  val beat = rememberBeat(onBack)
  GlassCircle(
    onClick = if (immediate) onBack else beat,
    modifier = modifier,
    size = HeaderButtonSize,
    label = label,
  ) {
    GlassIcon(BackArrow, null, Modifier.size(16.dp))
  }
}

@Composable
fun BarGlyphButton(
  onClick: () -> Unit,
  label: String,
  modifier: Modifier = Modifier,
  size: Dp = 40.dp,
  enabled: Boolean = true,
  content: @Composable () -> Unit,
) {
  Box(
    modifier.size(size).clip(CircleShape).pressable(onClick, enabled = enabled, pressedScale = 0.88f, shape = CircleShape).semantics { contentDescription = label },
    contentAlignment = Alignment.Center,
  ) { content() }
}

@Composable
fun GlassCircle(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  size: Dp = HeaderButtonSize,
  tint: Color = Color.Unspecified,
  surface: Color = Color.Unspecified,
  onLongClick: (() -> Unit)? = null,
  label: String? = null,
  ink: Color = Color.Unspecified,
  tap: Feel? = Feel.Tap,
  solid: Boolean = false,
  content: @Composable () -> Unit,
) {
  val probe = if (tint.isSpecified) InkProbe(Modifier, Color.White) else rememberGlassInk(if (ink.isSpecified) ink else clear.ink)
  CompositionLocalProvider(LocalGlassInk provides probe.color) {
    Box(
      modifier
        .then(probe.modifier)
        .size(size)
        .glassControl(
          CircleShape,
          onClick,
          onLongClick,
          tint,
          surface,
          2.dp,
          label,
          fill = if (solid && tint.isSpecified) ({ tint }) else null,
          tap = tap,
          bloom = true,
          candyBase = false,
          edge = { probe.edge },
          lift = { probe.lift },
        ),
      contentAlignment = Alignment.Center,
    ) { content() }
  }
}

/**
 * Artefact's signature Desk filter chip: 46dp natural glass capsule that fills with pastel lemon
 * ([Candy.Chip]) when selected.
 */
@Composable
fun DeskChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val c = clear
  val selectedFill = if (c.dark) Color(0xFFF4F3EE) else Color(0xFF191816)
  val selectedInk = if (c.dark) Color(0xFF141413) else Color(0xFFF8F6F2)
  val fill by animateColorAsState(
    targetValue = if (selected) selectedFill else Color.Transparent,
    animationSpec = tween(220),
    label = "desk_chip_fill",
  )
  val ink by animateColorAsState(
    targetValue = if (selected) selectedInk else c.inkSoft,
    animationSpec = tween(220),
    label = "desk_chip_ink",
  )
  GlassChip(
    onClick = onClick,
    modifier = modifier,
    height = 46.dp,
    fill = { fill },
    contentPadding = PaddingValues(horizontal = 20.dp),
    bloom = false,
    ink = ink,
  ) {
    Text(
      text = label,
      style = if (selected) ClearType.BodyStrong else ClearType.Body,
      color = ink,
      maxLines = 1,
      softWrap = false,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

/** Artefact's 2x2 rounded-dot grid glyph used on the Desk header menu circle. */
@Composable
fun FourDots(color: Color = LocalGlassInk.current, modifier: Modifier = Modifier) {
  val ink = if (color.isSpecified) color else clear.ink
  Canvas(modifier.size(16.dp)) {
    val dot = size.width * 0.34f
    val gap = size.width - dot * 2f
    val r = CornerRadius(dot * 0.42f, dot * 0.42f)
    val s = Size(dot, dot)
    drawRoundRect(ink, Offset(0f, 0f), s, r)
    drawRoundRect(ink, Offset(dot + gap, 0f), s, r)
    drawRoundRect(ink, Offset(0f, dot + gap), s, r)
    drawRoundRect(ink, Offset(dot + gap, dot + gap), s, r)
  }
}
