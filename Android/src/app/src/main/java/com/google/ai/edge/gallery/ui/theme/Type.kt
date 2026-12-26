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

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.google.ai.edge.gallery.R

/** Primary UI typeface matching Artefact's ClearType (Outfit, SIL OFL). */
val appFontFamily =
  FontFamily(
    Font(R.font.outfit, FontWeight.Light),
    Font(R.font.outfit, FontWeight.Normal),
    Font(R.font.outfit, FontWeight.Medium),
    Font(R.font.outfit, FontWeight.SemiBold),
    Font(R.font.outfit, FontWeight.Bold),
    Font(R.font.outfit, FontWeight.ExtraBold),
  )

/** Editorial display typeface matching Artefact's bento card headlines (DM Serif Display, SIL OFL). */
val displayFontFamily =
  FontFamily(
    Font(R.font.outfit, FontWeight.Normal),
    Font(R.font.outfit, FontWeight.Medium),
    Font(R.font.outfit, FontWeight.SemiBold),
    Font(R.font.outfit, FontWeight.Bold),
    Font(R.font.outfit, FontWeight.ExtraBold),
  )

/** Subtle dot-matrix telemetry typeface (Doto, SIL OFL) for hardware/engine status pills. */
val telemetryFontFamily =
  FontFamily(
    Font(R.font.doto, FontWeight.Medium),
    Font(R.font.doto, FontWeight.Bold),
  )

val baseline = Typography()

fun buildAppTypography(useSystem: Boolean): Typography {
  val ui = if (useSystem) FontFamily.Default else appFontFamily
  val disp = if (useSystem) FontFamily.Default else displayFontFamily
  return Typography(
    displayLarge = baseline.displayLarge.copy(
      fontFamily = disp,
      fontWeight = FontWeight.SemiBold,
      letterSpacing = (-1.0).sp,
    ),
    displayMedium = baseline.displayMedium.copy(
      fontFamily = disp,
      fontWeight = FontWeight.SemiBold,
      letterSpacing = (-0.8).sp,
    ),
    displaySmall = baseline.displaySmall.copy(
      fontFamily = disp,
      fontWeight = FontWeight.SemiBold,
      letterSpacing = (-0.5).sp,
    ),
    headlineLarge = baseline.headlineLarge.copy(
      fontFamily = disp,
      fontWeight = FontWeight.SemiBold,
      letterSpacing = (-0.4).sp,
    ),
    headlineMedium = baseline.headlineMedium.copy(
      fontFamily = disp,
      fontWeight = FontWeight.SemiBold,
      letterSpacing = (-0.25).sp,
    ),
    headlineSmall = baseline.headlineSmall.copy(
      fontFamily = disp,
      fontWeight = FontWeight.SemiBold,
    ),
    titleLarge = baseline.titleLarge.copy(
      fontFamily = disp,
      fontWeight = FontWeight.SemiBold,
      letterSpacing = (-0.2).sp,
    ),
    titleMedium = baseline.titleMedium.copy(
      fontFamily = ui,
      fontWeight = FontWeight.SemiBold,
      letterSpacing = (-0.1).sp,
    ),
    titleSmall = baseline.titleSmall.copy(
      fontFamily = ui,
      fontWeight = FontWeight.SemiBold,
    ),
    bodyLarge = baseline.bodyLarge.copy(
      fontFamily = ui,
      lineHeight = 24.sp,
    ),
    bodyMedium = baseline.bodyMedium.copy(
      fontFamily = ui,
      lineHeight = 20.sp,
    ),
    bodySmall = baseline.bodySmall.copy(
      fontFamily = ui,
      lineHeight = 16.sp,
    ),
    labelLarge = baseline.labelLarge.copy(
      fontFamily = ui,
      fontWeight = FontWeight.SemiBold,
    ),
    labelMedium = baseline.labelMedium.copy(
      fontFamily = ui,
      fontWeight = FontWeight.Medium,
    ),
    labelSmall = baseline.labelSmall.copy(
      fontFamily = ui,
      fontWeight = FontWeight.Medium,
      fontFeatureSettings = "tnum, zero",
    ),
  )
}

val AppTypography = buildAppTypography(useSystem = false)

val titleMediumNarrow =
  baseline.titleMedium.copy(
    fontFamily = appFontFamily,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = 0.0.sp,
  )

val titleSmaller =
  baseline.titleSmall.copy(
    fontFamily = appFontFamily,
    fontSize = 12.sp,
    fontWeight = FontWeight.Bold,
  )

val labelSmallNarrow =
  baseline.labelSmall.copy(
    fontFamily = appFontFamily,
    letterSpacing = 0.0.sp,
    fontFeatureSettings = "tnum, zero",
  )

val labelSmallNarrowMedium =
  baseline.labelSmall.copy(
    fontFamily = appFontFamily,
    fontWeight = FontWeight.Medium,
    letterSpacing = 0.0.sp,
    fontFeatureSettings = "tnum, zero",
  )

val bodySmallNarrow =
  baseline.bodySmall.copy(
    fontFamily = appFontFamily,
    letterSpacing = 0.0.sp,
  )

val bodySmallMediumNarrow =
  baseline.bodySmall.copy(
    fontFamily = appFontFamily,
    letterSpacing = 0.0.sp,
    fontSize = 14.sp,
  )

val bodySmallMediumNarrowBold =
  baseline.bodySmall.copy(
    fontFamily = appFontFamily,
    letterSpacing = 0.0.sp,
    fontSize = 14.sp,
    fontWeight = FontWeight.Bold,
  )

val homePageTitleStyle =
  baseline.displayMedium.copy(
    fontFamily = displayFontFamily,
    fontSize = 44.sp,
    lineHeight = 46.sp,
    letterSpacing = (-1.6).sp,
    fontWeight = FontWeight.Bold,
  )

val bodyLargeNarrow =
  baseline.bodyLarge.copy(
    fontFamily = appFontFamily,
    letterSpacing = 0.0.sp,
  )

val headlineLargeMedium =
  baseline.headlineLarge.copy(
    fontFamily = displayFontFamily,
    fontWeight = FontWeight.SemiBold,
  )

val emptyStateTitle =
  baseline.headlineSmall.copy(
    fontFamily = displayFontFamily,
    fontSize = 32.sp,
    lineHeight = 40.sp,
    fontWeight = FontWeight.SemiBold,
  )

val emptyStateContent =
  baseline.bodyLarge.copy(
    fontFamily = appFontFamily,
    fontSize = 16.sp,
    lineHeight = 23.sp,
  )

val telemetryPillStyle =
  TextStyle(
    fontFamily = telemetryFontFamily,
    fontSize = 10.sp,
    lineHeight = 12.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.6.sp,
    fontFeatureSettings = "tnum, zero",
  )
