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

package com.google.ai.edge.gallery.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.box.gallery.ui.glass.GlassSettings
import com.box.gallery.ui.glass.ProvideGlassHaptics
import com.box.gallery.ui.glass.ProvideScreenInk
import com.box.gallery.ui.theme.AppFont
import com.box.gallery.ui.theme.ClearTheme
import com.google.ai.edge.gallery.proto.Theme

private val lightScheme =
  lightColorScheme(
    primary = primaryLight,
    onPrimary = onPrimaryLight,
    primaryContainer = primaryContainerLight,
    onPrimaryContainer = onPrimaryContainerLight,
    secondary = secondaryLight,
    onSecondary = onSecondaryLight,
    secondaryContainer = secondaryContainerLight,
    onSecondaryContainer = onSecondaryContainerLight,
    tertiary = tertiaryLight,
    onTertiary = onTertiaryLight,
    tertiaryContainer = tertiaryContainerLight,
    onTertiaryContainer = onTertiaryContainerLight,
    error = errorLight,
    onError = onErrorLight,
    errorContainer = errorContainerLight,
    onErrorContainer = onErrorContainerLight,
    background = backgroundLight,
    onBackground = onBackgroundLight,
    surface = surfaceLight,
    onSurface = onSurfaceLight,
    surfaceVariant = surfaceVariantLight,
    onSurfaceVariant = onSurfaceVariantLight,
    outline = outlineLight,
    outlineVariant = outlineVariantLight,
    scrim = scrimLight,
    inverseSurface = inverseSurfaceLight,
    inverseOnSurface = inverseOnSurfaceLight,
    inversePrimary = inversePrimaryLight,
    surfaceDim = surfaceDimLight,
    surfaceBright = surfaceBrightLight,
    surfaceContainerLowest = surfaceContainerLowestLight,
    surfaceContainerLow = surfaceContainerLowLight,
    surfaceContainer = surfaceContainerLight,
    surfaceContainerHigh = surfaceContainerHighLight,
    surfaceContainerHighest = surfaceContainerHighestLight,
  )

private val darkScheme =
  darkColorScheme(
    primary = primaryDark,
    onPrimary = onPrimaryDark,
    primaryContainer = primaryContainerDark,
    onPrimaryContainer = onPrimaryContainerDark,
    secondary = secondaryDark,
    onSecondary = onSecondaryDark,
    secondaryContainer = secondaryContainerDark,
    onSecondaryContainer = onSecondaryContainerDark,
    tertiary = tertiaryDark,
    onTertiary = onTertiaryDark,
    tertiaryContainer = tertiaryContainerDark,
    onTertiaryContainer = onTertiaryContainerDark,
    error = errorDark,
    onError = onErrorDark,
    errorContainer = errorContainerDark,
    onErrorContainer = onErrorContainerDark,
    background = backgroundDark,
    onBackground = onBackgroundDark,
    surface = surfaceDark,
    onSurface = onSurfaceDark,
    surfaceVariant = surfaceVariantDark,
    onSurfaceVariant = onSurfaceVariantDark,
    outline = outlineDark,
    outlineVariant = outlineVariantDark,
    scrim = scrimDark,
    inverseSurface = inverseSurfaceDark,
    inverseOnSurface = inverseOnSurfaceDark,
    inversePrimary = inversePrimaryDark,
    surfaceDim = surfaceDimDark,
    surfaceBright = surfaceBrightDark,
    surfaceContainerLowest = surfaceContainerLowestDark,
    surfaceContainerLow = surfaceContainerLowDark,
    surfaceContainer = surfaceContainerDark,
    surfaceContainerHigh = surfaceContainerHighDark,
    surfaceContainerHighest = surfaceContainerHighestDark,
  )

@Immutable
data class CustomColors(
  val appTitleGradientColors: List<Color> = listOf(),
  val tabHeaderBgColor: Color = Color.Transparent,
  val taskCardBgColor: Color = Color.Transparent,
  val taskBgColors: List<Color> = listOf(),
  val taskBgGradientColors: List<List<Color>> = listOf(),
  val taskIconColors: List<Color> = listOf(),
  val taskIconShapeBgColor: Color = Color.Transparent,
  val homeBottomGradient: List<Color> = listOf(),
  val userBubbleBgColor: Color = Color.Transparent,
  val agentBubbleBgColor: Color = Color.Transparent,
  val linkColor: Color = Color.Transparent,
  val successColor: Color = Color.Transparent,
  val recordButtonBgColor: Color = Color.Transparent,
  val waveFormBgColor: Color = Color.Transparent,
  val modelInfoIconColor: Color = Color.Transparent,
  val warningContainerColor: Color = Color.Transparent,
  val warningTextColor: Color = Color.Transparent,
  val errorContainerColor: Color = Color.Transparent,
  val errorTextColor: Color = Color.Transparent,
  val newFeatureContainerColor: Color = Color.Transparent,
  val newFeatureTextColor: Color = Color.Transparent,
  val bgStarColor: Color = Color.Transparent,
  val promoBannerBgBrush: Brush = Brush.verticalGradient(listOf(Color.Transparent)),
  val promoBannerIconBgBrush: Brush = Brush.verticalGradient(listOf(Color.Transparent)),
)

val LocalCustomColors = staticCompositionLocalOf { CustomColors() }

val lightCustomColors =
  CustomColors(
    appTitleGradientColors = listOf(Color(0xFF0A58CA), Color(0xFF3E7BFA)),
    tabHeaderBgColor = Color(0xFF0A58CA),
    taskCardBgColor = surfaceContainerLowestLight,
    taskBgColors =
      listOf(
        Color(0xFFF3F6FC),
        Color(0xFFF1F8F5),
        Color(0xFFF4F3FB),
        Color(0xFFFAF6EE),
      ),
    taskBgGradientColors =
      listOf(
        listOf(Color(0xFF1F3A68), Color(0xFF0F2242)),
        listOf(Color(0xFF174A34), Color(0xFF0D2E20)),
        listOf(Color(0xFF28354A), Color(0xFF151C28)),
        listOf(Color(0xFF4A3722), Color(0xFF2A1F12)),
      ),
    taskIconColors =
      listOf(
        Color(0xFF0A58CA),
        Color(0xFF136F3A),
        Color(0xFF3E5C76),
        Color(0xFF8C5319),
      ),
    taskIconShapeBgColor = Color(0xFFEEF2F8),
    homeBottomGradient = listOf(Color(0x00F4F6FA), Color(0xCCF4F6FA)),
    agentBubbleBgColor = Color(0xFFFFFFFF),
    userBubbleBgColor = Color(0xFF0A58CA),
    linkColor = Color(0xFF0A58CA),
    successColor = Color(0xFF136F3A),
    recordButtonBgColor = Color(0xFFD93025),
    waveFormBgColor = Color(0xFF8E96A4),
    modelInfoIconColor = Color(0xFF8E96A4),
    warningContainerColor = Color(0xFFFEF7E0),
    warningTextColor = Color(0xFFB45309),
    errorContainerColor = Color(0xFFFCE8E6),
    errorTextColor = Color(0xFFC5221F),
    newFeatureContainerColor = Color(0xFFE5EEFF),
    newFeatureTextColor = Color(0xFF0A4399),
    bgStarColor = Color(0x220A58CA),
    promoBannerBgBrush =
      Brush.linearGradient(
        colorStops =
          arrayOf(
            0.0f to Color(0x2A3E7BFA),
            0.6f to Color(0x1E0A58CA),
            1.0f to Color(0x143E5C76),
          ),
        start = Offset(0f, 0f),
        end = Offset(0f, Float.POSITIVE_INFINITY),
      ),
    promoBannerIconBgBrush =
      Brush.linearGradient(
        colorStops =
          arrayOf(
            0.2f to Color(0x330A58CA),
            0.6f to Color(0x333E7BFA),
            1.0f to Color(0x3393C5FD),
          ),
        start = Offset(0f, 1f),
        end = Offset(1f, 0f),
      ),
  )

val darkCustomColors =
  CustomColors(
    appTitleGradientColors = listOf(Color(0xFFA8C7FA), Color(0xFF669DF6)),
    tabHeaderBgColor = Color(0xFF8AB4F8),
    taskCardBgColor = surfaceContainerLowDark,
    taskBgColors =
      listOf(
        Color(0xFF141821),
        Color(0xFF121A17),
        Color(0xFF161822),
        Color(0xFF1B1813),
      ),
    taskBgGradientColors =
      listOf(
        listOf(Color(0xFF2B3548), Color(0xFF171C28)),
        listOf(Color(0xFF1E3A2F), Color(0xFF12211B)),
        listOf(Color(0xFF282E3D), Color(0xFF151822)),
        listOf(Color(0xFF3A3122), Color(0xFF1F1A12)),
      ),
    taskIconColors =
      listOf(
        Color(0xFF8AB4F8),
        Color(0xFF6DD58C),
        Color(0xFF9AC5E8),
        Color(0xFFF2C97D),
      ),
    taskIconShapeBgColor = Color(0xFF1C202A),
    homeBottomGradient = listOf(Color(0x000A0B0E), Color(0xCC0A0B0E)),
    agentBubbleBgColor = Color(0xFF161921),
    userBubbleBgColor = Color(0xFF1A3A6E),
    linkColor = Color(0xFF8AB4F8),
    successColor = Color(0xFF6DD58C),
    recordButtonBgColor = Color(0xFFEE675C),
    waveFormBgColor = Color(0xFF8C94A6),
    modelInfoIconColor = Color(0xFF8C94A6),
    warningContainerColor = Color(0xFF3A301A),
    warningTextColor = Color(0xFFFCC934),
    errorContainerColor = Color(0xFF3D2224),
    errorTextColor = Color(0xFFF28B82),
    newFeatureContainerColor = Color(0xFF1C2C4A),
    newFeatureTextColor = Color(0xFFA8C7FA),
    bgStarColor = Color(0x198AB4F8),
    promoBannerBgBrush =
      Brush.linearGradient(
        colorStops = arrayOf(0.0f to Color(0x66183570), 0.85f to Color(0x660A122D)),
        start = Offset(0f, 0f),
        end = Offset(0f, Float.POSITIVE_INFINITY),
      ),
    promoBannerIconBgBrush =
      Brush.linearGradient(
        colorStops =
          arrayOf(
            0.24f to Color(0x550F41F8),
            0.5f to Color(0x551685F8),
            0.8f to Color(0x55809EF3),
          ),
        start = Offset(0f, 1f),
        end = Offset(1f, 0f),
      ),
  )

val MaterialTheme.customColors: CustomColors
  @Composable @ReadOnlyComposable get() = LocalCustomColors.current

@Composable
fun StatusBarColorController(useDarkTheme: Boolean) {
  val view = LocalView.current
  val currentWindow = (view.context as? Activity)?.window

  if (currentWindow != null) {
    SideEffect {
      WindowCompat.setDecorFitsSystemWindows(currentWindow, false)
      val controller = WindowCompat.getInsetsController(currentWindow, view)
      controller.isAppearanceLightStatusBars = !useDarkTheme
      controller.isAppearanceLightNavigationBars = !useDarkTheme
    }
  }
}

@Composable
fun GalleryTheme(content: @Composable () -> Unit) {
  val themeOverride = ThemeSettings.themeOverride
  val darkTheme: Boolean =
    (isSystemInDarkTheme() || themeOverride.value == Theme.THEME_DARK) &&
      themeOverride.value != Theme.THEME_LIGHT
  val view = LocalView.current

  StatusBarColorController(useDarkTheme = darkTheme)

  val context = view.context
  val dynamicScheme = if (darkTheme) {
    androidx.compose.material3.dynamicDarkColorScheme(context)
  } else {
    androidx.compose.material3.dynamicLightColorScheme(context)
  }
  val colorScheme = if (darkTheme) {
    dynamicScheme.copy(
      background = backgroundDark,
      onBackground = onBackgroundDark,
      surface = surfaceDark,
      onSurface = onSurfaceDark,
      surfaceVariant = surfaceVariantDark,
      onSurfaceVariant = onSurfaceVariantDark,
      surfaceContainerLowest = surfaceContainerLowestDark,
      surfaceContainerLow = surfaceContainerLowDark,
      surfaceContainer = surfaceContainerDark,
      surfaceContainerHigh = surfaceContainerHighDark,
      surfaceContainerHighest = surfaceContainerHighestDark,
      outlineVariant = outlineVariantDark,
    )
  } else {
    dynamicScheme.copy(
      background = backgroundLight,
      onBackground = onBackgroundLight,
      surface = surfaceLight,
      onSurface = onSurfaceLight,
      surfaceVariant = surfaceVariantLight,
      onSurfaceVariant = onSurfaceVariantLight,
      surfaceContainerLowest = surfaceContainerLowestLight,
      surfaceContainerLow = surfaceContainerLowLight,
      surfaceContainer = surfaceContainerLight,
      surfaceContainerHigh = surfaceContainerHighLight,
      surfaceContainerHighest = surfaceContainerHighestLight,
      outlineVariant = outlineVariantLight,
    )
  }

  val customColorsPalette = if (darkTheme) {
    darkCustomColors.copy(
      userBubbleBgColor = colorScheme.primaryContainer,
      agentBubbleBgColor = colorScheme.surfaceContainer,
      linkColor = colorScheme.primary,
      tabHeaderBgColor = colorScheme.primary,
      taskCardBgColor = colorScheme.surfaceContainerLow,
    )
  } else {
    lightCustomColors.copy(
      userBubbleBgColor = colorScheme.primaryContainer,
      agentBubbleBgColor = colorScheme.surfaceContainerLowest,
      linkColor = colorScheme.primary,
      tabHeaderBgColor = colorScheme.primary,
      taskCardBgColor = colorScheme.surfaceContainerLowest,
    )
  }

  val typography = buildAppTypography(useSystem = AppFont.system)

  ClearTheme(dark = darkTheme) {
    ProvideGlassHaptics {
      ProvideScreenInk(enabled = GlassSettings.adaptive) {
        CompositionLocalProvider(LocalCustomColors provides customColorsPalette) {
          MaterialTheme(colorScheme = colorScheme, typography = typography, content = content)
        }
      }
    }
  }

  LaunchedEffect(darkTheme) {
    val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      window.isNavigationBarContrastEnforced = false
    }
  }
}
