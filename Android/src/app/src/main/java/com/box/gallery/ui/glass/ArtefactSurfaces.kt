package com.box.gallery.ui.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.box.gallery.ui.theme.Candy
import com.box.gallery.ui.theme.CardTone
import com.box.gallery.ui.theme.clear
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop

val solidGlass: Boolean
  @Composable get() = clear.clean || GlassSettings.reduceTransparency

@Composable
fun Modifier.glass(
  shape: Shape,
  wash: Color = clear.glass,
  blur: Dp = 8.dp,
  lensHeight: Dp = 16.dp,
  lensAmount: Dp = 24.dp,
  styleOverride: ArtefactGlassStyle? = null,
  dim: Color = Color.Unspecified,
): Modifier {
  if (solidGlass) return clip(shape).background(clear.solidPanel)
  val backdrop = LocalBackdrop.current
  val style = styleOverride ?: GlassSettings.style
  val around = rememberSurroundLuminance()
  if (around != null && styleOverride == null) {
    val base = style.adaptiveBase
    return then(around.modifier).drawBackdrop(
      backdrop = backdrop,
      shape = { shape },
      shadow = null,
      effects = { adaptiveGlassEffects(base, around.value, blur.toPx(), lensHeight.toPx(), lensAmount.toPx()) },
      highlight = { glassHighlight(base) },
      onDrawSurface = {
        if (wash.isSpecified) drawRect(wash)
        if (dim.isSpecified) drawRect(dim)
      },
    )
  }
  return drawBackdrop(
    backdrop = backdrop,
    shape = { shape },
    shadow = null,
    effects = { glassEffects(style, blur.toPx(), lensHeight.toPx(), lensAmount.toPx()) },
    highlight = { glassHighlight(style) },
    onDrawSurface = {
      if (wash.isSpecified) drawRect(wash.glassTint(style))
      if (dim.isSpecified) drawRect(dim)
    },
  )
}

@Composable
fun glassDim(heavy: Boolean = false): Color {
  val k = 0.4f * GlassSettings.style.tint.coerceIn(0.5f, 1.8f)
  return if (clear.dark) Color(0xFF141413).copy(alpha = (if (heavy) 0.50f else 0.36f) * k)
  else Color.White.copy(alpha = (if (heavy) 0.56f else 0.40f) * k)
}

@Composable
fun GlassCard(
  modifier: Modifier = Modifier,
  shape: Shape = RoundedRectangle(28.dp),
  wash: Color = clear.glass,
  blur: Dp = 8.dp,
  styleOverride: ArtefactGlassStyle? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  val below = LocalBackdrop.current
  val layer = rememberLayerBackdrop()
  val combined = rememberCombinedBackdrop(below, layer)
  Box(modifier) {
    Box(Modifier.matchParentSize().layerBackdrop(layer).glass(shape, wash, blur, styleOverride = styleOverride))
    CompositionLocalProvider(LocalBackdrop provides combined) { Column(content = content) }
  }
}

@Composable
fun GlassHost(
  modifier: Modifier = Modifier,
  paint: @Composable BoxScope.() -> Unit,
  opaque: Boolean = false,
  content: @Composable BoxScope.() -> Unit,
) {
  val below = LocalBackdrop.current
  val layer = rememberLayerBackdrop()
  val combined = if (opaque) layer else rememberCombinedBackdrop(below, layer)
  Box(modifier) {
    Box(Modifier.matchParentSize().layerBackdrop(layer), content = paint)
    CompositionLocalProvider(LocalBackdrop provides combined) { content() }
  }
}

@Composable
fun Modifier.wash(shape: Shape = RoundedRectangle(28.dp), tint: Color = clear.glass): Modifier =
  glass(shape, wash = tint, blur = 20.dp, lensHeight = 14.dp, lensAmount = 20.dp, dim = glassDim(heavy = true)).clip(shape)

@Composable
fun Modifier.flatWash(shape: Shape = RoundedRectangle(20.dp), tint: Color = clear.glass): Modifier {
  if (solidGlass) return clip(shape).background(clear.solidPanel)
  val dark = clear.dark
  val rimTop = Color.White.copy(alpha = if (dark) 0.16f else 0.70f)
  val rimBottom = Color.White.copy(alpha = if (dark) 0.03f else 0.18f)
  return clip(shape)
    .background(tint.glassTint(GlassSettings.style))
    .border(1.dp, Brush.verticalGradient(listOf(rimTop, rimBottom)), shape)
}

@Composable
fun WashPanel(
  modifier: Modifier = Modifier,
  shape: Shape = RoundedRectangle(28.dp),
  content: @Composable ColumnScope.() -> Unit,
) {
  Column(modifier.wash(shape), content = content)
}

@Composable
fun GlassPanel(
  modifier: Modifier = Modifier,
  shape: Shape = RoundedRectangle(28.dp),
  wash: Color = clear.glass,
  content: @Composable ColumnScope.() -> Unit,
) {
  Column(modifier.glass(shape, wash), content = content)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun Modifier.pressable(
  onClick: () -> Unit,
  onLongClick: (() -> Unit)? = null,
  pressedScale: Float = Fluid.PressedScale,
  role: Role = Role.Button,
  enabled: Boolean = true,
  feel: Feel? = Feel.Tap,
  shape: Shape? = null,
  lightweight: Boolean = false,
): Modifier {
  val source = remember { MutableInteractionSource() }
  val haptics = LocalHaptics.current
  if (solidGlass || !enabled || lightweight) {
    val jelly = rememberJellyPress(source, pressedScale)
    return graphicsLayer {
      scaleX = jelly.scale
      scaleY = jelly.scale
    }.focusRing(source).combinedClickable(
      interactionSource = source,
      indication = null,
      enabled = enabled,
      role = role,
      onClick = {
        if (feel != null) haptics?.play(feel)
        onClick()
      },
      onLongClick =
        onLongClick?.let { l ->
          {
            haptics?.play(Feel.Bloom)
            jelly.rest()
            l()
          }
        },
    )
  }
  val scope = rememberCoroutineScope()
  val highlight = remember(scope, shape) { InteractiveHighlight(scope, longPressExpand = false, shape = shape) }
  return graphicsLayer {
    liquidPressTransform(highlight)
  }.focusRing(source).combinedClickable(
    interactionSource = source,
    indication = null,
    enabled = enabled,
    role = role,
    onClick = {
      if (feel != null) haptics?.play(feel)
      onClick()
    },
    onLongClick =
      onLongClick?.let { l ->
        {
          haptics?.play(Feel.Bloom)
          highlight.settle()
          l()
        }
      },
  ).then(highlight.modifier).then(highlight.gestureModifier)
}

@Composable
fun Modifier.focusRing(source: MutableInteractionSource, corner: Dp = 12.dp): Modifier {
  val focused by source.collectIsFocusedAsState()
  if (!focused) return this
  val ring = Candy.Sky
  return drawWithContent {
    drawContent()
    val w = 2.dp.toPx()
    drawRoundRect(
      ring,
      topLeft = Offset(w / 2, w / 2),
      size = Size(size.width - w, size.height - w),
      cornerRadius = CornerRadius(minOf(corner.toPx(), size.minDimension / 2)),
      style = Stroke(w),
    )
  }
}

@Composable
fun GlassIcon(
  icon: ImageVector,
  contentDescription: String?,
  modifier: Modifier = Modifier,
  tint: Color = Color.Unspecified,
) {
  val ink =
    when {
      tint.isSpecified -> tint
      LocalGlassInk.current.isSpecified -> LocalGlassInk.current
      else -> clear.ink
    }
  Icon(icon, contentDescription, modifier, tint = ink)
}

/** Artefact's 30dp continuous desk card corner shape. */
val CardShape = RoundedRectangle(30.dp)

/**
 * Artefact's signature pastel/jewel desk card paint: vertical gradient, soft corner radial glow,
 * and 1dp specular white-to-transparent rim border.
 */
@Composable
fun Modifier.cardPaint(
  tone: CardTone,
  glow: Offset = Offset(0.85f, 0.05f),
  tint: Color = Color.Transparent,
): Modifier {
  if (clear.clean) return clip(CardShape).background(clear.solidPanel)
  val dark = clear.dark
  val glowPeak = if (dark) 0.11f else 0.32f
  val borderBrush = remember(dark) {
    Brush.verticalGradient(
      listOf(
        Color.White.copy(alpha = if (dark) 0.18f else 0.6f),
        Color.White.copy(alpha = 0.05f),
      )
    )
  }
  return shadow(
    elevation = 8.dp,
    shape = CardShape,
    ambientColor = tone.accent.copy(alpha = if (dark) 0.36f else 0.24f),
    spotColor = tone.accent.copy(alpha = if (dark) 0.44f else 0.30f),
  )
    .clip(CardShape)
    .drawWithCache {
      val verticalBrush = Brush.verticalGradient(
        colorStops = arrayOf(
          0.00f to tone.top,
          0.25f to lerp(tone.top, tone.bottom, 0.16f),
          0.50f to lerp(tone.top, tone.bottom, 0.50f),
          0.75f to lerp(tone.top, tone.bottom, 0.84f),
          1.00f to tone.bottom,
        )
      )
      val center = Offset(glow.x * size.width, glow.y * size.height)
      val rad = size.maxDimension * 0.75f
      val radialBrush = Brush.radialGradient(
        colorStops = arrayOf(
          0.00f to Color.White.copy(alpha = glowPeak),
          0.28f to Color.White.copy(alpha = glowPeak * 0.70f),
          0.58f to Color.White.copy(alpha = glowPeak * 0.30f),
          0.84f to Color.White.copy(alpha = glowPeak * 0.08f),
          1.00f to Color.Transparent,
        ),
        center = center,
        radius = rad,
      )
      onDrawBehind {
        drawRect(verticalBrush)
        drawCircle(radialBrush, radius = rad, center = center)
        if (tint.alpha > 0f) drawRect(tint)
      }
    }
    .border(1.dp, borderBrush, CardShape)
}

/** Staggered spring card entrance tuned for 120 Hz without offscreen buffer churn. */
@Composable
fun Modifier.riseIn(index: Int, active: Boolean = true): Modifier {
  val p = remember { Animatable(if (active) 0f else 1f) }
  LaunchedEffect(Unit) {
    if (p.value >= 1f) return@LaunchedEffect
    kotlinx.coroutines.delay(28L * index.coerceAtMost(6))
    p.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 460f, visibilityThreshold = 0.001f))
  }
  return graphicsLayer {
    val v = p.value
    val clamped = v.coerceIn(0f, 1f)
    val scale = 0.96f + 0.04f * clamped
    translationY = (1f - v) * 22.dp.toPx()
    scaleX = scale
    scaleY = scale
    alpha = clamped
  }
}

/** Artefact's eased horizontal edge fade for chip rows. */
fun Modifier.chipRowFade(): Modifier =
  this
    .layout { m, c ->
      val r = 14.dp.roundToPx()
      val p = m.measure(c.copy(minHeight = c.minHeight + 2 * r, maxHeight = if (c.hasBoundedHeight) c.maxHeight + 2 * r else c.maxHeight))
      layout(p.width, (p.height - 2 * r).coerceAtLeast(0)) { p.place(0, -r) }
    }
    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    .drawWithContent {
      drawContent()
      val f = (44.dp.toPx() / size.width.coerceAtLeast(1f)).coerceIn(0f, 0.45f)
      drawRect(
        Brush.horizontalGradient(
          0f to Color.Transparent,
          f * 0.25f to Color.Black.copy(alpha = 0.16f),
          f * 0.50f to Color.Black.copy(alpha = 0.50f),
          f * 0.75f to Color.Black.copy(alpha = 0.84f),
          f to Color.Black,
          1f - f to Color.Black,
          1f - f * 0.75f to Color.Black.copy(alpha = 0.84f),
          1f - f * 0.50f to Color.Black.copy(alpha = 0.50f),
          1f - f * 0.25f to Color.Black.copy(alpha = 0.16f),
          1f to Color.Transparent,
        ),
        blendMode = BlendMode.DstIn,
      )
    }
