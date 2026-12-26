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

@file:OptIn(ExperimentalMaterial3Api::class)

package com.google.ai.edge.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.box.gallery.ui.glass.LiquidGlassIconButton
import com.box.gallery.ui.glass.LiquidGlassPill
import com.google.ai.edge.gallery.data.AppBarAction
import com.google.ai.edge.gallery.data.AppBarActionType

/** Floating Liquid Glass top app bar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryTopAppBar(
  title: String,
  modifier: Modifier = Modifier,
  leftAction: AppBarAction? = null,
  rightAction: AppBarAction? = null,
  scrollBehavior: TopAppBarScrollBehavior? = null,
  subtitle: String = "",
) {
  val titleColor = MaterialTheme.colorScheme.onSurface
  CenterAlignedTopAppBar(
    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
      containerColor = Color.Transparent,
      scrolledContainerColor = Color.Transparent,
    ),
    title = {
      if (title.isNotEmpty() || subtitle.isNotEmpty()) {
        LiquidGlassPill(
          horizontalPadding = 16.dp,
          verticalPadding = 6.dp,
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              if (title == stringResource(R.string.app_name)) {
                Icon(
                  painterResource(R.drawable.logo),
                  modifier = Modifier.size(18.dp),
                  contentDescription = null,
                  tint = Color.Unspecified,
                )
              }
              BasicText(
                text = title,
                maxLines = 1,
                color = { titleColor },
                style = MaterialTheme.typography.titleMedium,
                autoSize =
                  TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 16.sp, stepSize = 1.sp),
              )
            }
            if (subtitle.isNotEmpty()) {
              Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }
    },
    modifier = modifier.padding(horizontal = 8.dp),
    scrollBehavior = scrollBehavior,
    navigationIcon = {
      when (leftAction?.actionType) {
        AppBarActionType.NAVIGATE_UP -> {
          LiquidGlassIconButton(
            onClick = leftAction.actionFn,
            contentDescription = stringResource(R.string.cd_navigate_back_icon),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = null,
              modifier = Modifier.size(20.dp),
            )
          }
        }
        AppBarActionType.MENU -> {
          LiquidGlassIconButton(
            onClick = leftAction.actionFn,
            contentDescription = stringResource(R.string.cd_menu),
          ) {
            Icon(
              imageVector = Icons.Rounded.Menu,
              contentDescription = null,
              modifier = Modifier.size(20.dp),
            )
          }
        }
        else -> {}
      }
    },
    actions = {
      when (rightAction?.actionType) {
        AppBarActionType.APP_SETTING -> {
          LiquidGlassIconButton(
            onClick = rightAction.actionFn,
            contentDescription = stringResource(R.string.cd_app_settings_icon),
          ) {
            Icon(
              imageVector = Icons.Rounded.Settings,
              contentDescription = null,
              modifier = Modifier.size(20.dp),
            )
          }
        }
        AppBarActionType.NAVIGATE_UP -> {
          LiquidGlassPill(
            onClick = rightAction.actionFn,
            horizontalPadding = 16.dp,
            verticalPadding = 8.dp,
          ) {
            Text("Done", style = MaterialTheme.typography.labelLarge)
          }
        }
        else -> {}
      }
    },
  )
}
