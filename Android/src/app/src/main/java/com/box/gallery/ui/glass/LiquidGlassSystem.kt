/*
 * Copyright 2026 Box Contributors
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

package com.box.gallery.ui.glass

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.google.ai.edge.gallery.proto.Theme
import com.google.ai.edge.gallery.ui.theme.ThemeSettings
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight
import com.kyant.backdrop.highlight.HighlightStyle
import com.kyant.backdrop.shadow.Shadow

/**
 * Provides the active scrolling canvas [LayerBackdrop] to floating Liquid Glass chrome
 * (top bars, docks, model pickers, chat composers). Content layers never use glass;
 * only the floating functional layer refracts through this backdrop.
 */
val LocalLiquidBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

enum class GlassStyle {
  /** Floating navigation chrome: crisp lens refraction, moderate blur, specular rim. */
  Chrome,
  /** Compact floating pill or circular button: tighter lens refraction and brighter rim. */
  Control,
  /** Floating dock or chat composer: deeper refraction and stronger surface readability. */
  Dock,
}

@Composable
fun isBoxDarkTheme(): Boolean {
  val themeOverride = ThemeSettings.themeOverride.value
  return (isSystemInDarkTheme() || themeOverride == Theme.THEME_DARK) &&
    themeOverride != Theme.THEME_LIGHT
}

/**
 * Applies real Kyant Liquid Glass (vibrancy + Gaussian blur + RuntimeShader lens refraction
 * with chromatic dispersion + directional specular highlight + soft elevation shadow) when a
 * [LayerBackdrop] is active and reduced transparency is off.
 *
 * Gracefully degrades to a crisp high-contrast frosted surface when reduced transparency is
 * enabled or when no backdrop layer is present.
 */
fun Modifier.liquidGlassSurface(
  shape: CornerBasedShape = RoundedCornerShape(24.dp),
  style: GlassStyle = GlassStyle.Chrome,
  tintColor: Color? = null,
  backdropOverride: LayerBackdrop? = null,
): Modifier = composed {
  val backdrop = backdropOverride ?: LocalLiquidBackdrop.current
  val dark = isBoxDarkTheme()
  val reducedTransparency = ThemeSettings.reducedTransparency.value
  val colorScheme = MaterialTheme.colorScheme

  val resolvedTint = tintColor ?: when (style) {
    GlassStyle.Chrome ->
      if (dark) Color(0xFF161922).copy(alpha = 0.56f)
      else Color(0xFFFFFFFF).copy(alpha = 0.66f)
    GlassStyle.Control ->
      if (dark) Color(0xFF1C202B).copy(alpha = 0.60f)
      else Color(0xFFFFFFFF).copy(alpha = 0.72f)
    GlassStyle.Dock ->
      if (dark) Color(0xFF141720).copy(alpha = 0.66f)
      else Color(0xFFFDFEFF).copy(alpha = 0.76f)
  }

  val borderColor =
    if (dark) Color.White.copy(alpha = if (reducedTransparency) 0.14f else 0.18f)
    else Color.White.copy(alpha = if (reducedTransparency) 0.85f else 0.72f)

  if (backdrop == null || reducedTransparency) {
    val fallbackBg =
      if (reducedTransparency) {
        if (dark) colorScheme.surfaceContainerHigh else colorScheme.surfaceContainerLowest
      } else {
        resolvedTint.copy(alpha = if (dark) 0.88f else 0.92f)
      }
    val fallbackBorder =
      if (reducedTransparency) colorScheme.outlineVariant.copy(alpha = 0.55f)
      else borderColor

    this
      .shadow(
        elevation = if (style == GlassStyle.Dock) 14.dp else 8.dp,
        shape = shape,
        ambientColor = Color.Black.copy(alpha = if (dark) 0.45f else 0.14f),
        spotColor = Color.Black.copy(alpha = if (dark) 0.50f else 0.18f),
      )
      .clip(shape)
      .background(fallbackBg, shape)
      .border(width = 0.75.dp, color = fallbackBorder, shape = shape)
  } else {
    val blurDp = when (style) {
      GlassStyle.Chrome -> 14.dp
      GlassStyle.Control -> 10.dp
      GlassStyle.Dock -> 18.dp
    }
    val refractionHeightDp = when (style) {
      GlassStyle.Chrome -> 14.dp
      GlassStyle.Control -> 10.dp
      GlassStyle.Dock -> 18.dp
    }
    val refractionAmountDp = when (style) {
      GlassStyle.Chrome -> 22.dp
      GlassStyle.Control -> 18.dp
      GlassStyle.Dock -> 28.dp
    }
    val highlightAlpha = if (dark) 0.36f else 0.72f
    val shadowAlpha = if (dark) 0.34f else 0.12f

    this
      .drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        effects = {
          vibrancy()
          blur(blurDp.toPx())
          lens(
            refractionHeight = refractionHeightDp.toPx(),
            refractionAmount = refractionAmountDp.toPx(),
            depthEffect = true,
            chromaticAberration = style != GlassStyle.Control,
          )
        },
        highlight = {
          Highlight(
            width = 0.75.dp,
            blurRadius = 0.5.dp,
            alpha = 1f,
            style = HighlightStyle.Default(
              color = Color.White.copy(alpha = highlightAlpha),
              angle = 45f,
              falloff = 1.1f,
            ),
          )
        },
        shadow = {
          Shadow(
            radius = if (style == GlassStyle.Dock) 22.dp else 14.dp,
            offset = DpOffset(0.dp, if (style == GlassStyle.Dock) 6.dp else 3.dp),
            color = Color.Black.copy(alpha = shadowAlpha),
          )
        },
        onDrawSurface = {
          drawRect(resolvedTint)
        },
      )
      .border(
        width = 0.5.dp,
        color = if (dark) Color.White.copy(alpha = 0.10f) else Color.Black.copy(alpha = 0.05f),
        shape = shape,
      )
  }
}

/**
 * A 44dp circular Liquid Glass icon button with spring press physics and semantic label.
 */
@Composable
fun LiquidGlassIconButton(
  onClick: () -> Unit,
  contentDescription: String,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  size: Dp = 44.dp,
  tintColor: Color? = null,
  contentColor: Color = MaterialTheme.colorScheme.onSurface,
  content: @Composable BoxScope.() -> Unit,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val pressed by interactionSource.collectIsPressedAsState()
  val scale by animateFloatAsState(
    targetValue = if (pressed && enabled) 0.92f else 1f,
    animationSpec = spring(dampingRatio = 0.55f, stiffness = 520f),
    label = "glass_icon_btn_scale",
  )

  Box(
    modifier = modifier
      .size(size)
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
        alpha = if (enabled) 1f else 0.45f
      }
      .liquidGlassSurface(
        shape = CircleShape,
        style = GlassStyle.Control,
        tintColor = tintColor,
      )
      .clip(CircleShape)
      .clickable(
        interactionSource = interactionSource,
        indication = null,
        enabled = enabled,
        role = Role.Button,
        onClick = onClick,
      )
      .semantics { this.contentDescription = contentDescription },
    contentAlignment = Alignment.Center,
  ) {
    CompositionLocalProvider(LocalContentColor provides contentColor) {
      content()
    }
  }
}

/**
 * A floating Liquid Glass capsule button or pill with tactile spring press response.
 */
@Composable
fun LiquidGlassPill(
  modifier: Modifier = Modifier,
  onClick: (() -> Unit)? = null,
  enabled: Boolean = true,
  tintColor: Color? = null,
  contentColor: Color = MaterialTheme.colorScheme.onSurface,
  horizontalPadding: Dp = 14.dp,
  verticalPadding: Dp = 8.dp,
  content: @Composable RowScope.() -> Unit,
) {
  val interactionSource = remember { MutableInteractionSource() }
  val pressed by interactionSource.collectIsPressedAsState()
  val scale by animateFloatAsState(
    targetValue = if (pressed && enabled && onClick != null) 0.95f else 1f,
    animationSpec = spring(dampingRatio = 0.55f, stiffness = 500f),
    label = "glass_pill_scale",
  )

  Row(
    modifier = modifier
      .defaultMinSize(minHeight = 40.dp)
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
        alpha = if (enabled) 1f else 0.5f
      }
      .liquidGlassSurface(
        shape = CircleShape,
        style = GlassStyle.Control,
        tintColor = tintColor,
      )
      .clip(CircleShape)
      .then(
        if (onClick != null) {
          Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            role = Role.Button,
            onClick = onClick,
          )
        } else {
          Modifier
        }
      )
      .padding(horizontal = horizontalPadding, vertical = verticalPadding),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    CompositionLocalProvider(LocalContentColor provides contentColor) {
      content()
    }
  }
}
