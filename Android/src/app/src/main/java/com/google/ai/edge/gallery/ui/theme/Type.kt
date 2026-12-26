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

// Plus Jakarta Sans for clean UI hierarchy (anti-slop #12: 5 core sizes, #16: no thin small weights).
val appFontFamily =
  FontFamily(
    Font(R.font.jakarta, FontWeight.Normal),
    Font(R.font.jakarta, FontWeight.Medium),
    Font(R.font.jakarta, FontWeight.SemiBold),
    Font(R.font.jakarta, FontWeight.Bold),
    Font(R.font.jakarta_italic, FontWeight.Normal, FontStyle.Italic),
  )

// JetBrains Mono for codes, hashes, token counts, speeds, and latencies (slashed zero + tabular nums).
val boxMonoFontFamily =
  FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
  )

// Optional expressive display font staged for hero/editorial moments.
val boxDisplayFontFamily =
  FontFamily(
    Font(R.font.fraunces, FontWeight.Normal),
    Font(R.font.fraunces, FontWeight.SemiBold),
  )

// 5-step type scale: 32sp (Display), 20sp (Title), 15sp (Body), 13sp (Label), 11sp (Caption).
private val scaleDisplay =
  TextStyle(
    fontFamily = appFontFamily,
    fontSize = 32.sp,
    lineHeight = 36.sp,
    letterSpacing = (-0.6).sp,
    fontWeight = FontWeight.SemiBold,
  )

private val scaleTitle =
  TextStyle(
    fontFamily = appFontFamily,
    fontSize = 20.sp,
    lineHeight = 26.sp,
    letterSpacing = (-0.2).sp,
    fontWeight = FontWeight.SemiBold,
  )

private val scaleBody =
  TextStyle(
    fontFamily = appFontFamily,
    fontSize = 15.sp,
    lineHeight = 22.sp,
    letterSpacing = 0.sp,
    fontWeight = FontWeight.Normal,
  )

private val scaleLabel =
  TextStyle(
    fontFamily = appFontFamily,
    fontSize = 13.sp,
    lineHeight = 18.sp,
    letterSpacing = 0.sp,
    fontWeight = FontWeight.Medium,
  )

private val scaleCaption =
  TextStyle(
    fontFamily = appFontFamily,
    fontSize = 11.sp,
    lineHeight = 15.sp,
    letterSpacing = 0.1.sp,
    fontWeight = FontWeight.Normal,
  )

val baseline = Typography()

val AppTypography =
  Typography(
    displayLarge = scaleDisplay,
    displayMedium = scaleDisplay,
    displaySmall = scaleDisplay,
    headlineLarge = scaleDisplay,
    headlineMedium = scaleTitle,
    headlineSmall = scaleTitle,
    titleLarge = scaleTitle,
    titleMedium = scaleBody.copy(fontWeight = FontWeight.SemiBold),
    titleSmall = scaleLabel.copy(fontWeight = FontWeight.SemiBold),
    bodyLarge = scaleBody,
    bodyMedium = scaleBody,
    bodySmall = scaleLabel,
    labelLarge = scaleLabel,
    labelMedium = scaleLabel,
    labelSmall = scaleCaption,
  )

/** Slashed-zero tabular monospace style for codes, hashes, keys, and live metrics (anti-slop #8). */
val BoxCodeStyle =
  TextStyle(
    fontFamily = boxMonoFontFamily,
    fontSize = 11.sp,
    lineHeight = 16.sp,
    letterSpacing = 0.sp,
    fontWeight = FontWeight.Normal,
    fontFeatureSettings = "zero, tnum",
  )

/** Tabular-numeral helper for animated counts, download sizes, and latencies. */
val BoxTabularStyle =
  scaleCaption.copy(
    fontWeight = FontWeight.Medium,
    fontFeatureSettings = "zero, tnum",
  )

// Backward-compatible named styles mapped cleanly onto the 5-step Plus Jakarta Sans scale.
val titleMediumNarrow = scaleBody.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp)

val titleSmaller = scaleCaption.copy(fontWeight = FontWeight.Bold)

val labelSmallNarrow = scaleCaption.copy(letterSpacing = 0.sp)

val labelSmallNarrowMedium = scaleCaption.copy(fontWeight = FontWeight.Medium, letterSpacing = 0.sp)

val bodySmallNarrow = scaleCaption.copy(letterSpacing = 0.sp)

val bodySmallMediumNarrow = scaleLabel.copy(fontWeight = FontWeight.Normal, letterSpacing = 0.sp)

val bodySmallMediumNarrowBold = scaleLabel.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.sp)

val homePageTitleStyle = scaleDisplay

val bodyLargeNarrow = scaleBody.copy(letterSpacing = 0.1.sp)

val headlineLargeMedium = scaleDisplay.copy(fontWeight = FontWeight.Medium)

val emptyStateTitle = scaleTitle.copy(fontFamily = boxDisplayFontFamily)
val emptyStateContent = scaleBody
