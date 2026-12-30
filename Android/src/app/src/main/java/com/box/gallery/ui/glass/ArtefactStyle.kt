package com.box.gallery.ui.glass

import android.content.Context
import android.os.Build
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.kyant.backdrop.BackdropEffectScope
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.colorControls
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.highlight.Highlight

/**
 * Artefact's glass tuning. Each value multiplies a component's designed value.
 */
@Immutable
data class ArtefactGlassStyle(
  val blur: Float = 1f,
  val refractionHeight: Float = 1f,
  val refractionAmount: Float = 1f,
  val depthEffect: Boolean = false,
  val chromaticAberration: Boolean = false,
  val saturation: Float = 1.5f,
  val brightness: Float = 0f,
  val tint: Float = 1f,
  val highlight: Float = 1f,
) {
  companion object {
    val Default = ArtefactGlassStyle()
    val Frosted = ArtefactGlassStyle(blur = 2.4f, tint = 1.8f, refractionAmount = 0.7f, saturation = 1.3f)
    val MenuFrost = ArtefactGlassStyle(blur = 1.5f, refractionHeight = 0f, refractionAmount = 0f, tint = 1f, saturation = 1.2f, brightness = 0.08f)
    val MenuFrostDark = MenuFrost.copy(brightness = -0.3f)
    val Crystal = ArtefactGlassStyle(blur = 0.3f, refractionHeight = 1.5f, refractionAmount = 1.6f, depthEffect = true, chromaticAberration = true, tint = 0.6f, saturation = 1.7f)
    val Lite = ArtefactGlassStyle(blur = 0f, refractionHeight = 0f, refractionAmount = 0f, tint = 1.4f)
    val Presets = listOf(Default, Frosted, Crystal, Lite)
    val PresetNames = listOf("Clear", "Frosted", "Crystal", "Lite")
  }
}

enum class Wallpaper {
  Minimal,
  Aurora,
  Liquid,
}

object GlassSettings {
  private const val PREFS = "artefact_glass"

  var wallpaper: Wallpaper by mutableStateOf(Wallpaper.Minimal)
  var style: ArtefactGlassStyle by mutableStateOf(ArtefactGlassStyle.Crystal)
  var haptics: Boolean by mutableStateOf(true)
  var adaptive: Boolean by mutableStateOf(false)
    private set
  var reduceTransparency: Boolean by mutableStateOf(false)
    private set

  fun updateWallpaper(context: Context, w: Wallpaper) {
    wallpaper = w
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("wallpaper", w.name).apply()
  }

  fun updateReduceTransparency(context: Context, on: Boolean) {
    reduceTransparency = on
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("reduceTransparency", on).apply()
  }

  fun updateAdaptive(context: Context, on: Boolean) {
    adaptive = on
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("adaptive", on).apply()
  }

  fun load(context: Context) {
    val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val d = ArtefactGlassStyle.Crystal
    style =
      ArtefactGlassStyle(
        blur = p.getFloat("blur", d.blur),
        refractionHeight = p.getFloat("refractionHeight", d.refractionHeight),
        refractionAmount = p.getFloat("refractionAmount", d.refractionAmount),
        depthEffect = p.getBoolean("depthEffect", d.depthEffect),
        chromaticAberration = p.getBoolean("chromaticAberration", d.chromaticAberration),
        saturation = p.getFloat("saturation", d.saturation),
        brightness = p.getFloat("brightness", d.brightness),
        tint = p.getFloat("tint", d.tint),
        highlight = p.getFloat("highlight", d.highlight),
      )
    haptics = p.getBoolean("haptics", true)
    adaptive = p.getBoolean("adaptive", false)
    reduceTransparency = p.getBoolean("reduceTransparency", SystemAccessibility.highContrast(context))
    wallpaper = runCatching { Wallpaper.valueOf(p.getString("wallpaper", null) ?: "Minimal") }.getOrDefault(Wallpaper.Minimal)
    MotionSettings.load(context)
  }

  fun update(context: Context, s: ArtefactGlassStyle) {
    style = s
    context
      .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      .edit()
      .putFloat("blur", s.blur)
      .putFloat("refractionHeight", s.refractionHeight)
      .putFloat("refractionAmount", s.refractionAmount)
      .putBoolean("depthEffect", s.depthEffect)
      .putBoolean("chromaticAberration", s.chromaticAberration)
      .putFloat("saturation", s.saturation)
      .putFloat("brightness", s.brightness)
      .putFloat("tint", s.tint)
      .putFloat("highlight", s.highlight)
      .apply()
  }

  fun updateHaptics(context: Context, on: Boolean) {
    haptics = on
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("haptics", on).apply()
  }
}

fun BackdropEffectScope.glassEffects(
  style: ArtefactGlassStyle,
  blurPx: Float,
  refractionHeightPx: Float,
  refractionAmountPx: Float,
  depthEffect: Boolean = false,
) {
  if (style.saturation == 1.5f && style.brightness == 0f) {
    vibrancy()
  } else {
    colorControls(brightness = style.brightness, saturation = style.saturation)
  }
  blur(blurPx * style.blur)
  lens(
    refractionHeightPx * style.refractionHeight,
    refractionAmountPx * style.refractionAmount,
    depthEffect = depthEffect || style.depthEffect,
    chromaticAberration = style.chromaticAberration,
  )
}

fun Color.glassTint(style: ArtefactGlassStyle): Color {
  val frost = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) 1f + 0.45f * style.blur.coerceIn(0f, 3f) else 1f
  val k = style.tint * frost
  return if (k == 1f) this else copy(alpha = (alpha * k).coerceIn(0f, 1f))
}

fun glassHighlight(style: ArtefactGlassStyle, base: Highlight = Highlight.Default): Highlight? =
  if (style.highlight <= 0f) null else base.copy(alpha = (style.highlight * 0.14f).coerceIn(0f, 0.22f))
