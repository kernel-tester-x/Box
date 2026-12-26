package com.box.gallery.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.box.gallery.ui.theme.clear
import com.google.ai.edge.gallery.proto.Theme
import com.google.ai.edge.gallery.ui.theme.ThemeSettings
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.drawBackdrop

val LocalLiquidBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

enum class GlassStyle {
  Chrome,
  Control,
  Dock,
}

@Composable
fun isBoxDarkTheme(): Boolean {
  val themeOverride = ThemeSettings.themeOverride.value
  return (isSystemInDarkTheme() || themeOverride == Theme.THEME_DARK) &&
    themeOverride != Theme.THEME_LIGHT
}

fun Modifier.liquidGlassSurface(
  shape: CornerBasedShape = RoundedCornerShape(24.dp),
  style: GlassStyle = GlassStyle.Chrome,
  tintColor: Color? = null,
  backdropOverride: LayerBackdrop? = null,
): Modifier = composed {
  val reducedTransparency = ThemeSettings.reducedTransparency.value || solidGlass
  val c = clear
  val tint = tintColor ?: when (style) {
    GlassStyle.Chrome -> Color.Unspecified
    GlassStyle.Control -> Color.Unspecified
    GlassStyle.Dock -> c.capsule
  }

  if (reducedTransparency) {
    val panel = c.solidPanel
    val bg = if (tint.isSpecified) tint.compositeOver(panel) else panel
    this
      .clip(shape)
      .background(bg, shape)
      .border(width = 0.75.dp, color = c.line, shape = shape)
  } else {
    val backdrop = backdropOverride ?: LocalLiquidBackdrop.current ?: LocalBackdrop.current
    val artefactStyle = GlassSettings.style
    val baseBlur = when (style) {
      GlassStyle.Chrome -> 4.dp
      GlassStyle.Control -> 2.dp
      GlassStyle.Dock -> 6.dp
    }
    val refractionH = when (style) {
      GlassStyle.Chrome -> 12.dp
      GlassStyle.Control -> 10.dp
      GlassStyle.Dock -> 14.dp
    }
    val refractionA = when (style) {
      GlassStyle.Chrome -> 22.dp
      GlassStyle.Control -> 18.dp
      GlassStyle.Dock -> 26.dp
    }
    this.drawBackdrop(
      backdrop = backdrop,
      shape = { shape },
      shadow = null,
      effects = {
        glassEffects(artefactStyle, baseBlur.toPx(), refractionH.toPx(), refractionA.toPx())
      },
      highlight = { glassHighlight(artefactStyle) },
      onDrawSurface = {
        if (tint.isSpecified) drawRect(tint.glassTint(artefactStyle))
      },
    )
  }
}

@Composable
fun LiquidGlassIconButton(
  onClick: () -> Unit,
  contentDescription: String,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
  size: Dp = HeaderButtonSize,
  tintColor: Color? = null,
  contentColor: Color = MaterialTheme.colorScheme.onSurface,
  content: @Composable BoxScope.() -> Unit,
) {
  val surfaceTint = tintColor ?: Color.Unspecified
  GlassCircle(
    onClick = { if (enabled) onClick() },
    modifier = modifier,
    size = size,
    surface = surfaceTint,
    label = contentDescription,
    ink = contentColor,
  ) {
    Box(contentAlignment = Alignment.Center) {
      CompositionLocalProvider(LocalContentColor provides LocalGlassInk.current) {
        content()
      }
    }
  }
}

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
  val surfaceTint = tintColor ?: Color.Unspecified
  if (onClick != null) {
    GlassPill(
      onClick = { if (enabled) onClick() },
      modifier = modifier,
      surface = surfaceTint,
      height = 42.dp,
      horizontalPadding = horizontalPadding,
    ) {
      CompositionLocalProvider(LocalContentColor provides contentColor) {
        content()
      }
    }
  } else {
    Row(
      modifier = modifier
        .defaultMinSize(minHeight = 40.dp)
        .glassBar(shape = ChromeCapsule, surface = surfaceTint)
        .padding(horizontal = horizontalPadding, vertical = verticalPadding),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      CompositionLocalProvider(LocalContentColor provides contentColor) {
        content()
      }
    }
  }
}
