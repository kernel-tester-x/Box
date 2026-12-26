package com.box.gallery.ui.glass

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.proto.Theme
import com.google.ai.edge.gallery.ui.theme.ThemeSettings
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.Shadow

@Composable
fun isBoxDarkTheme(): Boolean {
  val override = ThemeSettings.themeOverride.value
  return (isSystemInDarkTheme() || override == Theme.THEME_DARK) && override != Theme.THEME_LIGHT
}

/**
 * Ambient single-temperature eased background that captures itself into a [LayerBackdrop] so
 * floating glass bars, capsules, and cards genuinely blur and refract what sits behind them.
 */
@Composable
fun BoxAmbientCanvas(
  modifier: Modifier = Modifier,
  content: @Composable BoxScope.() -> Unit,
) {
  val isDark = isBoxDarkTheme()
  val backdrop = rememberLayerBackdrop()
  val primary = MaterialTheme.colorScheme.primary
  val surface = MaterialTheme.colorScheme.background
  val secondary = MaterialTheme.colorScheme.secondary

  val glowCenter = if (isDark) primary.copy(alpha = 0.16f) else primary.copy(alpha = 0.10f)
  val glowAccent = if (isDark) secondary.copy(alpha = 0.10f) else secondary.copy(alpha = 0.08f)

  Box(modifier = modifier.fillMaxSize()) {
    // Captured background layer ONLY — avoids recursive feedback when glass draws over it.
    Box(
      modifier = Modifier
        .fillMaxSize()
        .layerBackdrop(backdrop)
        .background(surface)
        .background(
          easedRadialGradient(
            center = glowCenter,
            edge = Color.Transparent,
            radius = 1250f,
            centerOffset = Offset(220f, 160f),
          )
        )
        .background(
          easedRadialGradient(
            center = glowAccent,
            edge = Color.Transparent,
            radius = 1100f,
            centerOffset = Offset(920f, 1400f),
          )
        )
    )
    CompositionLocalProvider(LocalBoxBackdrop provides backdrop) {
      content()
    }
  }
}

/**
 * Base GPU-backed Liquid Glass surface using Kyant0's `drawBackdrop` (`blur` + AGSL `lens` +
 * specular `Highlight` + surface-tinted `Shadow`). Falls back cleanly to a crisp rimmed surface
 * when `GlassPreset.LITE` is active or no live backdrop is provided.
 */
@Composable
fun BoxGlassSurface(
  shape: Shape,
  modifier: Modifier = Modifier,
  tint: Color? = null,
  elevationDp: Dp? = null,
  content: @Composable BoxScope.() -> Unit,
) {
  val preset = BoxGlassSettings.preset.value
  val isDark = isBoxDarkTheme()
  val backdrop = LocalBoxBackdrop.current
  val density = LocalDensity.current

  val baseFill = tint ?: if (isDark) Color(0xFF171C24) else Color(0xFFF6F8FC)
  val fillAlpha = if (isDark) preset.surfaceAlphaDark else preset.surfaceAlphaLight
  val rimAlpha = if (isDark) preset.rimAlphaDark else preset.rimAlphaLight
  val rimColor = if (isDark) Color.White.copy(alpha = rimAlpha) else Color.White.copy(alpha = rimAlpha)
  val shadowBase = tint ?: if (isDark) Color(0xFF04070D) else Color(0xFF1E2B44)
  val shadowRadius = elevationDp ?: preset.shadowRadiusDp.dp

  val glassModifier = if (backdrop != null && preset != GlassPreset.LITE) {
    val blurPx = with(density) { preset.blurRadiusDp.dp.toPx() }
    val refractH = with(density) { preset.refractionHeightDp.dp.toPx() }
    val refractA = with(density) { preset.refractionAmountDp.dp.toPx() }
    modifier.drawBackdrop(
      backdrop = backdrop,
      shape = { shape },
      effects = {
        vibrancy()
        blur(blurPx)
        lens(
          refractionHeight = refractH,
          refractionAmount = refractA,
          depthEffect = true,
          chromaticAberration = preset.chromaticAberration,
        )
      },
      highlight = {
        Highlight(
          width = 0.75.dp,
          alpha = 1f,
          style = HighlightStyle.Default(color = rimColor, angle = 45f, falloff = 1.2f),
        )
      },
      shadow = {
        Shadow(
          radius = shadowRadius,
          offset = DpOffset(0.dp, shadowRadius / 5f),
          color = shadowBase.copy(alpha = if (isDark) 0.34f else 0.14f),
        )
      },
      onDrawSurface = {
        drawRect(baseFill.copy(alpha = fillAlpha))
      },
    )
  } else {
    modifier
      .tintedGlassShadow(
        tint = shadowBase,
        elevation = if (shadowRadius > 10.dp) 6.dp else 2.dp,
        shape = shape,
        ambientAlpha = if (isDark) 0.28f else 0.10f,
        spotAlpha = if (isDark) 0.36f else 0.14f,
      )
      .clip(shape)
      .background(baseFill.copy(alpha = fillAlpha))
      .border(width = 0.75.dp, color = rimColor.copy(alpha = 0.55f), shape = shape)
  }

  Box(modifier = glassModifier, content = content)
}

/** Round Liquid Glass icon button (Back, Menu, Settings). */
@Composable
fun BoxGlassCircle(
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  size: Dp = 44.dp,
  tint: Color? = null,
  enabled: Boolean = true,
  content: @Composable BoxScope.() -> Unit,
) {
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val motion = BoxGlassSettings.motionEnabled.value
  val scale by animateFloatAsState(
    targetValue = if (pressed && motion) 0.92f else 1f,
    animationSpec = BoxMotion.Press,
    label = "glass_circle_scale",
  )
  val focusColor = MaterialTheme.colorScheme.primary
  val iconInk = if (tint != null) Color.White else MaterialTheme.colorScheme.onSurface

  BoxGlassSurface(
    shape = CircleShape,
    tint = tint,
    elevationDp = 12.dp,
    modifier = modifier
      .size(size)
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
        alpha = if (enabled) 1f else 0.45f
      }
      .boxFocusRing(shape = CircleShape, ringColor = focusColor)
      .clip(CircleShape)
      .clickable(
        enabled = enabled,
        interactionSource = interaction,
        indication = ripple(bounded = true),
        onClick = onClick,
      ),
  ) {
    CompositionLocalProvider(LocalContentColor provides iconInk) {
      Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center, content = content)
    }
  }
}

/**
 * Capsule Liquid Glass action button with non-wrapping text (`maxLines = 1, softWrap = false`),
 * optical padding (2.dp tighter on the icon edge), focus ring, and spring press feedback.
 */
@Composable
fun BoxGlassPill(
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  subtitle: String? = null,
  tint: Color? = null,
  leadingIcon: (@Composable () -> Unit)? = null,
  enabled: Boolean = true,
) {
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val stretch = rememberLiquidStretchState(stretchFactor = 0.08f, minScale = 0.92f, maxScale = 1.06f)
  val motion = BoxGlassSettings.motionEnabled.value
  val scale by animateFloatAsState(
    targetValue = if (pressed && motion) 0.95f else 1f,
    animationSpec = BoxMotion.Press,
    label = "glass_pill_scale",
  )
  val focusColor = MaterialTheme.colorScheme.primary
  val contentColor = if (tint != null) Color.White else MaterialTheme.colorScheme.onSurface
  val subColor = if (tint != null) Color.White.copy(alpha = 0.80f) else MaterialTheme.colorScheme.onSurfaceVariant
  val padding = if (leadingIcon != null) {
    PaddingValues(start = 12.dp, end = 14.dp, top = 8.dp, bottom = 8.dp)
  } else {
    PaddingValues(horizontal = 14.dp, vertical = 8.dp)
  }

  BoxGlassSurface(
    shape = CircleShape,
    tint = tint,
    elevationDp = 12.dp,
    modifier = modifier
      .liquidStretch(stretch)
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
        alpha = if (enabled) 1f else 0.45f
      }
      .boxFocusRing(shape = CircleShape, ringColor = focusColor)
      .clip(CircleShape)
      .clickable(
        enabled = enabled,
        interactionSource = interaction,
        indication = ripple(bounded = true),
        onClick = {
          if (motion) stretch.onVelocity(0.4f, 0f)
          onClick()
        },
      ),
  ) {
    CompositionLocalProvider(LocalContentColor provides contentColor) {
      Row(
        modifier = Modifier.align(Alignment.Center).padding(padding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (leadingIcon != null) {
          leadingIcon()
        }
        Column(horizontalAlignment = if (leadingIcon != null) Alignment.Start else Alignment.CenterHorizontally) {
          Text(
            text = label,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
            color = contentColor,
          )
          if (!subtitle.isNullOrEmpty()) {
            Text(
              text = subtitle,
              maxLines = 1,
              softWrap = false,
              overflow = TextOverflow.Ellipsis,
              style = MaterialTheme.typography.labelSmall,
              color = subColor,
            )
          }
        }
      }
    }
  }
}

/**
 * Frosted Liquid Glass category chip / tab. Keeps constant `FontWeight.Medium` so selection
 * never reflows neighboring chips (charles-polish detail rule).
 */
@Composable
fun BoxGlassChip(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val interaction = remember { MutableInteractionSource() }
  val pressed by interaction.collectIsPressedAsState()
  val motion = BoxGlassSettings.motionEnabled.value
  val scale by animateFloatAsState(
    targetValue = if (pressed && motion) 0.94f else 1f,
    animationSpec = BoxMotion.Tab,
    label = "glass_chip_scale",
  )
  val focusColor = MaterialTheme.colorScheme.primary
  val tint = if (selected) MaterialTheme.colorScheme.primary else null
  val ink = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant

  BoxGlassSurface(
    shape = CircleShape,
    tint = tint,
    elevationDp = if (selected) 14.dp else 4.dp,
    modifier = modifier
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
      }
      .boxFocusRing(shape = CircleShape, ringColor = focusColor)
      .clip(CircleShape)
      .clickable(
        interactionSource = interaction,
        indication = ripple(bounded = true),
        onClick = onClick,
      ),
  ) {
    Text(
      text = label,
      maxLines = 1,
      softWrap = false,
      overflow = TextOverflow.Ellipsis,
      style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
      color = ink,
      modifier = Modifier.align(Alignment.Center).padding(horizontal = 16.dp, vertical = 9.dp),
    )
  }
}

/** Frosted Liquid Glass card container with concentric radius support. */
@Composable
fun BoxGlassCard(
  modifier: Modifier = Modifier,
  cornerRadius: Dp = 24.dp,
  tint: Color? = null,
  content: @Composable BoxScope.() -> Unit,
) {
  val shape = RoundedCornerShape(cornerRadius)
  BoxGlassSurface(
    shape = shape,
    tint = tint,
    modifier = modifier.boxFocusRing(shape = shape, ringColor = MaterialTheme.colorScheme.primary),
    content = content,
  )
}
