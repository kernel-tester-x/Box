package com.box.gallery.ui.glass

import android.content.Context
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop

enum class GlassPreset(
  val label: String,
  val summary: String,
  val blurRadiusDp: Float,
  val refractionHeightDp: Float,
  val refractionAmountDp: Float,
  val chromaticAberration: Boolean,
  val surfaceAlphaLight: Float,
  val surfaceAlphaDark: Float,
  val rimAlphaLight: Float,
  val rimAlphaDark: Float,
  val shadowRadiusDp: Float,
) {
  DEFAULT(
    label = "Liquid",
    summary = "Balanced blur, lens refraction, and rim light",
    blurRadiusDp = 18f,
    refractionHeightDp = 12f,
    refractionAmountDp = 18f,
    chromaticAberration = false,
    surfaceAlphaLight = 0.62f,
    surfaceAlphaDark = 0.44f,
    rimAlphaLight = 0.68f,
    rimAlphaDark = 0.28f,
    shadowRadiusDp = 18f,
  ),
  CRYSTAL(
    label = "Crystal",
    summary = "Clearer glass with stronger lens dispersion",
    blurRadiusDp = 10f,
    refractionHeightDp = 18f,
    refractionAmountDp = 28f,
    chromaticAberration = true,
    surfaceAlphaLight = 0.38f,
    surfaceAlphaDark = 0.26f,
    rimAlphaLight = 0.85f,
    rimAlphaDark = 0.42f,
    shadowRadiusDp = 22f,
  ),
  FROSTED(
    label = "Frosted",
    summary = "Soft matte diffusion for maximum legibility",
    blurRadiusDp = 28f,
    refractionHeightDp = 6f,
    refractionAmountDp = 8f,
    chromaticAberration = false,
    surfaceAlphaLight = 0.78f,
    surfaceAlphaDark = 0.64f,
    rimAlphaLight = 0.56f,
    rimAlphaDark = 0.22f,
    shadowRadiusDp = 14f,
  ),
  LITE(
    label = "Lite",
    summary = "Zero GPU blur for max battery and older GPUs",
    blurRadiusDp = 0f,
    refractionHeightDp = 0f,
    refractionAmountDp = 0f,
    chromaticAberration = false,
    surfaceAlphaLight = 0.90f,
    surfaceAlphaDark = 0.86f,
    rimAlphaLight = 0.42f,
    rimAlphaDark = 0.18f,
    shadowRadiusDp = 10f,
  ),
}

/**
 * Shared Liquid Glass & motion settings backed by SharedPreferences.
 * Screens read these values via glass components so user changes apply live everywhere.
 */
object BoxGlassSettings {
  private const val PREFS = "box_glass_settings"
  private const val KEY_PRESET = "glass_preset"
  private const val KEY_MOTION = "motion_enabled"

  val preset = mutableStateOf(GlassPreset.DEFAULT)
  val motionEnabled = mutableStateOf(true)

  fun init(context: Context) {
    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val savedName = prefs.getString(KEY_PRESET, GlassPreset.DEFAULT.name)
    preset.value = GlassPreset.entries.firstOrNull { it.name == savedName } ?: GlassPreset.DEFAULT
    motionEnabled.value = prefs.getBoolean(KEY_MOTION, true)
  }

  fun setPreset(context: Context, value: GlassPreset) {
    preset.value = value
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      .edit()
      .putString(KEY_PRESET, value.name)
      .apply()
  }

  fun setMotionEnabled(context: Context, enabled: Boolean) {
    motionEnabled.value = enabled
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      .edit()
      .putBoolean(KEY_MOTION, enabled)
      .apply()
  }
}

/** Active backdrop layer captured behind floating Liquid Glass chrome. */
val LocalBoxBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** Redirectable spring motion curves shared across Box's Liquid Glass controls. */
@Immutable
object BoxMotion {
  val Press = spring<Float>(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)
  val Quick = spring<Float>(dampingRatio = 0.84f, stiffness = Spring.StiffnessMedium)
  val Tab = spring<Float>(dampingRatio = 0.82f, stiffness = 420f)
}

/** Concentric corner radius helper (`inner = max(outer - padding, outer / 2)`). */
fun concentricRadius(outer: Dp, padding: Dp): Dp {
  val inner = outer - padding
  val floor = outer * 0.5f
  return if (inner >= floor) inner else floor
}

fun concentricShape(outer: Dp, padding: Dp): RoundedCornerShape =
  RoundedCornerShape(concentricRadius(outer, padding))

/**
 * Multi-stop eased vertical gradient (quadratic easing) so fades never show a harsh stop edge.
 */
fun easedVerticalGradient(
  start: Color,
  end: Color,
  steps: Int = 7,
  startY: Float = 0f,
  endY: Float = Float.POSITIVE_INFINITY,
): Brush {
  val safeSteps = steps.coerceAtLeast(3)
  val stops = Array(safeSteps) { idx ->
    val t = idx.toFloat() / (safeSteps - 1).toFloat()
    val eased = t * t * (3f - 2f * t)
    t to lerp(start, end, eased)
  }
  return Brush.verticalGradient(colorStops = stops, startY = startY, endY = endY)
}

/**
 * Multi-stop eased radial gradient (smoothstep falloff) eliminating banding on hero backdrops.
 */
fun easedRadialGradient(
  center: Color,
  edge: Color,
  radius: Float,
  steps: Int = 7,
  centerOffset: Offset = Offset.Unspecified,
): Brush {
  val safeSteps = steps.coerceAtLeast(3)
  val stops = Array(safeSteps) { idx ->
    val t = idx.toFloat() / (safeSteps - 1).toFloat()
    val eased = t * t * (3f - 2f * t)
    t to lerp(center, edge, eased)
  }
  return Brush.radialGradient(colorStops = stops, center = centerOffset, radius = radius)
}

/**
 * Fades overlapping children as a single composited group so inner cards/avatars never show
 * through one another mid-fade (anti-slop checklist #9).
 */
fun Modifier.groupAlpha(alpha: Float): Modifier = graphicsLayer {
  this.alpha = alpha
  compositingStrategy = if (alpha < 0.999f) CompositingStrategy.Offscreen else CompositingStrategy.Auto
}

/**
 * Casts a surface-tinted shadow so colored/accented elements never produce muddy gray smudges
 * (anti-slop checklist #19).
 */
fun Modifier.tintedGlassShadow(
  tint: Color,
  elevation: Dp,
  shape: Shape,
  ambientAlpha: Float = 0.22f,
  spotAlpha: Float = 0.30f,
): Modifier = shadow(
  elevation = elevation,
  shape = shape,
  clip = false,
  ambientColor = tint.copy(alpha = ambientAlpha),
  spotColor = tint.copy(alpha = spotAlpha),
)

/**
 * Draws an explicit keyboard/D-pad focus ring (anti-slop checklist #13: never remove focus rings).
 */
fun Modifier.boxFocusRing(
  shape: Shape,
  ringColor: Color,
  width: Dp = 2.dp,
): Modifier = composed {
  var isFocused by remember { mutableStateOf(false) }
  onFocusChanged { isFocused = it.isFocused }.then(
    if (isFocused) Modifier.border(width = width, color = ringColor, shape = shape) else Modifier
  )
}
