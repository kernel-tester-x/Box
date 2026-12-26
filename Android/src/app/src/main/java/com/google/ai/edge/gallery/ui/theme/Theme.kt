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
    appTitleGradientColors = listOf(Color(0xFF5A9BFF), primaryLight),
    tabHeaderBgColor = primaryLight,
    taskCardBgColor = surfaceContainerLowestLight,
    taskBgColors =
      listOf(
        Color(0xFFF3F5FA),
        Color(0xFFEFF4F2),
        Color(0xFFEEF2F9),
        Color(0xFFF6F3EC),
      ),
    taskBgGradientColors =
      listOf(
        listOf(Color(0xFF3E4859), Color(0xFF232934)),
        listOf(Color(0xFF3E4859), Color(0xFF232934)),
        listOf(Color(0xFF3E4859), Color(0xFF232934)),
        listOf(Color(0xFF3E4859), Color(0xFF232934)),
      ),
    taskIconColors =
      listOf(
        Color(0xFF1F6FEB),
        Color(0xFF287A68),
        Color(0xFF3E638B),
        Color(0xFF39465B),
      ),
    taskIconShapeBgColor = Color(0xFFFFFFFF),
    homeBottomGradient = listOf(Color(0x00F4F6FA), Color(0xFFE6ECF7)),
    agentBubbleBgColor = surfaceContainerHighLight,
    userBubbleBgColor = primaryContainerLight,
    linkColor = primaryLight,
    successColor = statusSuccessLight,
    recordButtonBgColor = errorLight,
    waveFormBgColor = outlineLight,
    modelInfoIconColor = outlineLight,
    warningContainerColor = statusWarningContainerLight,
    warningTextColor = statusWarningTextLight,
    errorContainerColor = statusErrorContainerLight,
    errorTextColor = statusErrorTextLight,
    newFeatureContainerColor = primaryContainerLight,
    newFeatureTextColor = onPrimaryContainerLight,
    bgStarColor = primaryLight.copy(alpha = 0.14f),
    promoBannerBgBrush =
      com.box.gallery.ui.glass.easedVerticalGradient(
        start = primaryLight.copy(alpha = 0.18f),
        end = secondaryLight.copy(alpha = 0.08f),
      ),
    promoBannerIconBgBrush =
      com.box.gallery.ui.glass.easedVerticalGradient(
        start = primaryLight.copy(alpha = 0.28f),
        end = primaryLight.copy(alpha = 0.12f),
      ),
  )

val darkCustomColors =
  CustomColors(
    appTitleGradientColors = listOf(Color(0xFF9AC5FF), primaryDark),
    tabHeaderBgColor = primaryDark,
    taskCardBgColor = surfaceContainerDark,
    taskBgColors =
      listOf(
        Color(0xFF161A22),
        Color(0xFF141B1A),
        Color(0xFF141923),
        Color(0xFF1C1A16),
      ),
    taskBgGradientColors =
      listOf(
        listOf(Color(0xFF3A4454), Color(0xFF212731)),
        listOf(Color(0xFF3A4454), Color(0xFF212731)),
        listOf(Color(0xFF3A4454), Color(0xFF212731)),
        listOf(Color(0xFF3A4454), Color(0xFF212731)),
      ),
    taskIconColors =
      listOf(
        Color(0xFF7CB2FF),
        Color(0xFF73C9AC),
        Color(0xFF9FBCE0),
        Color(0xFFA8B3C5),
      ),
    taskIconShapeBgColor = surfaceContainerHighDark,
    homeBottomGradient = listOf(Color(0x000E1116), Color(0x281F6FEB)),
    agentBubbleBgColor = surfaceContainerDark,
    userBubbleBgColor = primaryContainerDark,
    linkColor = primaryDark,
    successColor = statusSuccessDark,
    recordButtonBgColor = errorDark,
    waveFormBgColor = outlineDark,
    modelInfoIconColor = outlineDark,
    warningContainerColor = statusWarningContainerDark,
    warningTextColor = statusWarningTextDark,
    errorContainerColor = statusErrorContainerDark,
    errorTextColor = statusErrorTextDark,
    newFeatureContainerColor = primaryContainerDark,
    newFeatureTextColor = onPrimaryContainerDark,
    bgStarColor = primaryDark.copy(alpha = 0.14f),
    promoBannerBgBrush =
      com.box.gallery.ui.glass.easedVerticalGradient(
        start = primaryDark.copy(alpha = 0.24f),
        end = secondaryDark.copy(alpha = 0.08f),
      ),
    promoBannerIconBgBrush =
      com.box.gallery.ui.glass.easedVerticalGradient(
        start = primaryDark.copy(alpha = 0.32f),
        end = primaryDark.copy(alpha = 0.12f),
      ),
  )

val MaterialTheme.customColors: CustomColors
  @Composable @ReadOnlyComposable get() = LocalCustomColors.current

/**
 * Controls the color of the phone's status bar icons based on whether the app is using a dark
 * theme.
 */
@Composable
fun StatusBarColorController(useDarkTheme: Boolean) {
  val view = LocalView.current
  val currentWindow = (view.context as? Activity)?.window

  if (currentWindow != null) {
    SideEffect {
      WindowCompat.setDecorFitsSystemWindows(currentWindow, false)
      val controller = WindowCompat.getInsetsController(currentWindow, view)
      controller.isAppearanceLightStatusBars = !useDarkTheme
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
  val context = view.context

  LaunchedEffect(context) {
    com.box.gallery.ui.glass.BoxGlassSettings.init(context)
  }

  StatusBarColorController(useDarkTheme = darkTheme)

  // Harmonize dynamic wallpaper accent with single-temperature cool-slate neutral surfaces.
  val baseDynamic = if (darkTheme) {
    androidx.compose.material3.dynamicDarkColorScheme(context)
  } else {
    androidx.compose.material3.dynamicLightColorScheme(context)
  }
  val colorScheme = if (darkTheme) {
    darkScheme.copy(
      primary = baseDynamic.primary,
      onPrimary = baseDynamic.onPrimary,
      primaryContainer = baseDynamic.primaryContainer,
      onPrimaryContainer = baseDynamic.onPrimaryContainer,
      secondary = baseDynamic.secondary,
    )
  } else {
    lightScheme.copy(
      primary = baseDynamic.primary,
      onPrimary = baseDynamic.onPrimary,
      primaryContainer = baseDynamic.primaryContainer,
      onPrimaryContainer = baseDynamic.onPrimaryContainer,
      secondary = baseDynamic.secondary,
    )
  }

  val customColorsPalette = if (darkTheme) {
    darkCustomColors.copy(
      userBubbleBgColor = colorScheme.primaryContainer,
      agentBubbleBgColor = colorScheme.surfaceContainerHigh,
      linkColor = colorScheme.primary,
      tabHeaderBgColor = colorScheme.primary,
      taskCardBgColor = colorScheme.surfaceContainer,
    )
  } else {
    lightCustomColors.copy(
      userBubbleBgColor = colorScheme.primaryContainer,
      agentBubbleBgColor = colorScheme.surfaceContainerHigh,
      linkColor = colorScheme.primary,
      tabHeaderBgColor = colorScheme.primary,
      taskCardBgColor = colorScheme.surfaceContainerLowest,
    )
  }

  CompositionLocalProvider(LocalCustomColors provides customColorsPalette) {
    MaterialTheme(colorScheme = colorScheme, typography = AppTypography, content = content)
  }

  // Keep the navigation bar transparent on manual theme changes.
  LaunchedEffect(darkTheme) {
    val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      window.isNavigationBarContrastEnforced = false
    }
  }
}
