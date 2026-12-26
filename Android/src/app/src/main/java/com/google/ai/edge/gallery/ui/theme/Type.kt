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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.google.ai.edge.gallery.R

/** Primary geometric UI typeface (Plus Jakarta Sans, SIL OFL). */
val appFontFamily =
  FontFamily(
    Font(R.font.jakarta, FontWeight.Light),
    Font(R.font.jakarta, FontWeight.Normal),
    Font(R.font.jakarta, FontWeight.Medium),
    Font(R.font.jakarta, FontWeight.SemiBold),
    Font(R.font.jakarta, FontWeight.Bold),
    Font(R.font.jakarta, FontWeight.ExtraBold),
    Font(R.font.jakarta_italic, FontWeight.Normal, FontStyle.Italic),
    Font(R.font.jakarta_italic, FontWeight.Medium, FontStyle.Italic),
  )

/** Expressive editorial display typeface (Bricolage Grotesque, SIL OFL). */
val displayFontFamily =
  FontFamily(
    Font(R.font.bricolage, FontWeight.Normal),
    Font(R.font.bricolage, FontWeight.Medium),
    Font(R.font.bricolage, FontWeight.SemiBold),
    Font(R.font.bricolage, FontWeight.Bold),
    Font(R.font.bricolage, FontWeight.ExtraBold),
  )

/** Subtle dot-matrix telemetry typeface (Doto, SIL OFL) for hardware/engine status pills. */
val telemetryFontFamily =
  FontFamily(
    Font(R.font.doto, FontWeight.Medium),
    Font(R.font.doto, FontWeight.Bold),
  )

val baseline = Typography()

val AppTypography =
  Typography(
    displayLarge = baseline.displayLarge.copy(
      fontFamily = displayFontFamily,
      fontWeight = FontWeight.SemiBold,
      letterSpacing = (-1.0).sp,
    ),
    displayMedium = baseline.displayMedium.copy(
      fontFamily = displayFontFamily,
      fontWeight = FontWeight.SemiBold,
      letterSpacing = (-0.8).sp,
    ),
    displaySmall = baseline.displaySmall.copy(
      fontFamily = displayFontFamily,
      fontWeight = FontWeight.SemiBold,
      letterSpacing = (-0.5).sp,
    ),
    headlineLarge = baseline.headlineLarge.copy(
      fontFamily = displayFontFamily,
      fontWeight = FontWeight.SemiBold,
      letterSpacing = (-0.4).sp,
    ),
    headlineMedium = baseline.headlineMedium.copy(
      fontFamily = displayFontFamily,
      fontWeight = FontWeight.SemiBold,
      letterSpacing = (-0.25).sp,
    ),
    headlineSmall = baseline.headlineSmall.copy(
      fontFamily = displayFontFamily,
      fontWeight = FontWeight.SemiBold,
    ),
    titleLarge = baseline.titleLarge.copy(
      fontFamily = displayFontFamily,
      fontWeight = FontWeight.SemiBold,
      letterSpacing = (-0.2).sp,
    ),
    titleMedium = baseline.titleMedium.copy(
      fontFamily = appFontFamily,
      fontWeight = FontWeight.SemiBold,
      letterSpacing = (-0.1).sp,
    ),
    titleSmall = baseline.titleSmall.copy(
      fontFamily = appFontFamily,
      fontWeight = FontWeight.SemiBold,
    ),
    bodyLarge = baseline.bodyLarge.copy(
      fontFamily = appFontFamily,
      lineHeight = 24.sp,
    ),
    bodyMedium = baseline.bodyMedium.copy(
      fontFamily = appFontFamily,
      lineHeight = 20.sp,
    ),
    bodySmall = baseline.bodySmall.copy(
      fontFamily = appFontFamily,
      lineHeight = 16.sp,
    ),
    labelLarge = baseline.labelLarge.copy(
      fontFamily = appFontFamily,
      fontWeight = FontWeight.SemiBold,
    ),
    labelMedium = baseline.labelMedium.copy(
      fontFamily = appFontFamily,
      fontWeight = FontWeight.Medium,
    ),
    labelSmall = baseline.labelSmall.copy(
      fontFamily = appFontFamily,
      fontWeight = FontWeight.Medium,
      fontFeatureSettings = "tnum",
    ),
  )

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
    fontFeatureSettings = "tnum",
  )

val labelSmallNarrowMedium =
  baseline.labelSmall.copy(
    fontFamily = appFontFamily,
    fontWeight = FontWeight.Medium,
    letterSpacing = 0.0.sp,
    fontFeatureSettings = "tnum",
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
    fontSize = 40.sp,
    lineHeight = 44.sp,
    letterSpacing = (-1.2).sp,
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
    fontFeatureSettings = "tnum",
  )
