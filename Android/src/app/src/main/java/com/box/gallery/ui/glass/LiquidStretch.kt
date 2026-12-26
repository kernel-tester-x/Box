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

package com.box.gallery.ui.glass

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Velocity squash-and-stretch primitive staged for Box's upcoming Liquid Glass UI pass.
 * Re-implemented for Jetpack Compose following `LiquidTracker` in AndroidLiquidGlassView
 * by Donny Yale (QmDeve, MIT License).
 *
 * Note: Box's existing screens are intentionally left unchanged in this base Rust rebuild.
 */
@Stable
class LiquidStretchState internal constructor(
  private val scope: CoroutineScope,
  private val stretchFactor: Float,
  private val minScale: Float,
  private val maxScale: Float,
  private val settleDelayMs: Long,
) {
  private val spec = spring<Float>(dampingRatio = 0.35f, stiffness = 180f, visibilityThreshold = 0.0005f)
  private val sx = Animatable(1f, 0.0005f)
  private val sy = Animatable(1f, 0.0005f)
  private var lastX = Float.NaN
  private var lastY = 0f
  private var lastT = 0L
  private var settleJob: Job? = null

  val scaleX: Float get() = sx.value
  val scaleY: Float get() = sy.value

  fun onPositionSample(x: Float, y: Float = 0f) {
    val t = SystemClock.uptimeMillis()
    if (lastX.isNaN() || t - lastT > 100L) {
      lastX = x; lastY = y; lastT = t
      return
    }
    val dt = t - lastT
    if (dt <= 0L) return
    onVelocity((x - lastX) / dt, (y - lastY) / dt)
    lastX = x; lastY = y; lastT = t
  }

  fun onVelocity(vx: Float, vy: Float) {
    val ax = abs(vx)
    val ay = abs(vy)
    val (tx, ty) = if (ax >= ay) {
      (1f + ax * stretchFactor) to (1f - ax * stretchFactor * 0.5f)
    } else {
      (1f - ay * stretchFactor * 0.5f) to (1f + ay * stretchFactor)
    }
    animateTo(tx.coerceIn(minScale, maxScale), ty.coerceIn(minScale, maxScale))
    settleJob?.cancel()
    settleJob = scope.launch {
      delay(settleDelayMs)
      settle()
    }
  }

  fun settle() {
    lastX = Float.NaN
    animateTo(1f, 1f)
  }

  private fun animateTo(x: Float, y: Float) {
    scope.launch { sx.animateTo(x, spec) }
    scope.launch { sy.animateTo(y, spec) }
  }
}

@Composable
fun rememberLiquidStretchState(
  stretchFactor: Float = 0.5f,
  minScale: Float = 0.6f,
  maxScale: Float = 1.4f,
  settleDelayMs: Long = 200L,
): LiquidStretchState {
  val scope = rememberCoroutineScope()
  return remember(scope, stretchFactor, minScale, maxScale, settleDelayMs) {
    LiquidStretchState(scope, stretchFactor, minScale, maxScale, settleDelayMs)
  }
}

fun Modifier.liquidStretch(state: LiquidStretchState): Modifier = graphicsLayer {
  scaleX = state.scaleX
  scaleY = state.scaleY
}
