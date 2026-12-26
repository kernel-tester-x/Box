package com.box.gallery.ui.glass

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class LiquidStretchState internal constructor(
  private val scope: CoroutineScope,
  private val stretchFactor: Float,
  private val minScale: Float,
  private val maxScale: Float,
  private val settleDelayMs: Long,
) {
  private val spec get() = spring<Float>(MotionSettings.damping(0.35f), MotionSettings.stiffness(180f), 0.0005f)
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
    if (lastX.isNaN()) {
      lastX = x; lastY = y; lastT = t
      return
    }
    val dt = t - lastT
    if (dt <= 0L) return
    if (dt > 100L) {
      lastX = x; lastY = y; lastT = t
      return
    }
    onVelocity((x - lastX) / dt, (y - lastY) / dt)
    lastX = x; lastY = y; lastT = t
  }

  fun onVelocity(vx: Float, vy: Float) {
    val ax = abs(vx)
    val ay = abs(vy)
    val k = stretchFactor * MotionSettings.style.stretch
    val (tx, ty) =
      if (ax >= ay) (1f + ax * k) to (1f - ax * k * 0.5f)
      else (1f - ay * k * 0.5f) to (1f + ay * k)
    animateTo(tx.coerceIn(minScale, maxScale), ty.coerceIn(minScale, maxScale))
    settleJob?.cancel()
    settleJob =
      scope.launch {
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

fun Modifier.liquidStretch(state: LiquidStretchState): Modifier =
  graphicsLayer {
    scaleX = state.scaleX
    scaleY = state.scaleY
  }
