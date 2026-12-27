package com.box.gallery.ui.theme

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.box.gallery.ui.glass.SystemAccessibility
import com.google.ai.edge.gallery.R

/**
 * Artefact's system candy accents: identical in Light and Dark themes.
 * Surfaces use the softer [CardTone]s instead.
 */
object Candy {
  val Tomato = Color(0xFFFF5B4F)
  val Tangerine = Color(0xFFFF9F0A)
  val Lemon = Color(0xFFFFC21A)
  val Lime = Color(0xFF34C759)
  val Mint = Color(0xFF00BFB3)
  val Sky = Color(0xFF0A84FF)
  val Grape = Color(0xFF5E5CE6)
  val Bubblegum = Color(0xFFFF4F8B)
  val Terracotta = Color(0xFFD97757)
  val Bone = Color(0xFFF4F3EE)

  /** The chosen filter chip's pastel lemon. */
  val Chip = Color(0xFFEEF27E)

  /** A note/card's title blue. */
  val InkBlue = Color(0xFF2C6DB5)

  val All = listOf(Tomato, Tangerine, Lemon, Lime, Mint, Sky, Grape, Bubblegum)
}

/** A pastel card's paint: a soft vertical gradient, the ink on it, and its own accent. */
@Immutable
data class CardTone(val top: Color, val bottom: Color, val ink: Color, val accent: Color)

/** The card colours, by role. */
enum class Tone {
  Sage,
  Paper,
  Lavender,
  Butter,
  Orchid,
  Blush,
  Sky,
  Peach,
}

@Immutable
data class ClearColors(
  val dark: Boolean,
  /** Behind everything: the wallpaper's gradient, top to bottom. */
  val wall: List<Color>,
  /** Soft light pooled on the wallpaper: colour and strength. */
  val blooms: List<Pair<Color, Float>>,
  /** Big titles straight on the wallpaper. */
  val hero: Color,
  /** The glow behind [hero] titles. */
  val heroGlow: Color,
  val ink: Color,
  val inkSoft: Color,
  /** Glyphs, rings, handles and disabled states only. */
  val inkFaint: Color,
  val line: Color,
  /** The wash on chrome glass (dock, bars, buttons, chips). */
  val glass: Color,
  /** The rim of an outlined glass chip. */
  val rim: Color,
  /** The heavier frost menus, sheets and dialogs use so their text stays legible. */
  val frost: Color,
  /** Behind document/chat pages. */
  val desk: Color,
  /** The dark glass of the floating create capsule. */
  val capsule: Color,
  val tones: Map<Tone, CardTone>,
  val clean: Boolean = false,
) {
  /** The canvas colour (the wallpaper's middle), for places that need one flat colour. */
  val canvas: Color
    get() = wall[wall.size / 2]

  /** Opaque counterpart of the theme's frosted panels. */
  val solidPanel: Color
    get() = frost.copy(alpha = 1f)

  fun tone(t: Tone): CardTone = tones.getValue(t)
}

private val InkLight = Color(0xFF191816)
private val InkDark = Color(0xFFF4F3EE)

/**
 * Cohesive warm-parchment studio cards (Claude Light editorial aesthetic, single warm temperature).
 */
private val LightTones =
  mapOf(
    Tone.Sage to CardTone(Color(0xFFFFFFFF).copy(alpha = 0.94f), Color(0xFFF6F3ED).copy(alpha = 0.90f), InkLight, Color(0xFFC96442)),
    Tone.Paper to CardTone(Color(0xFFFFFFFF).copy(alpha = 0.95f), Color(0xFFF5F2EC).copy(alpha = 0.91f), InkLight, Color(0xFF8C5339)),
    Tone.Lavender to CardTone(Color(0xFFFCFBF9).copy(alpha = 0.94f), Color(0xFFF4F0E9).copy(alpha = 0.90f), InkLight, Color(0xFFC96442)),
    Tone.Butter to CardTone(Color(0xFFFDFCF9).copy(alpha = 0.94f), Color(0xFFF6F2EA).copy(alpha = 0.90f), InkLight, Color(0xFFB56E3B)),
    Tone.Orchid to CardTone(Color(0xFFFCFBF9).copy(alpha = 0.94f), Color(0xFFF4F1EB).copy(alpha = 0.90f), InkLight, Color(0xFFA65E46)),
    Tone.Blush to CardTone(Color(0xFFFDFBF9).copy(alpha = 0.94f), Color(0xFFF5F1EB).copy(alpha = 0.90f), InkLight, Color(0xFFC96442)),
    Tone.Sky to CardTone(Color(0xFFFCFBF8).copy(alpha = 0.94f), Color(0xFFF3EFE8).copy(alpha = 0.90f), InkLight, Color(0xFF7D5A44)),
    Tone.Peach to CardTone(Color(0xFFFDFBF8).copy(alpha = 0.94f), Color(0xFFF6F1E9).copy(alpha = 0.90f), InkLight, Color(0xFFC96442)),
  )

/**
 * Cohesive Claude warm-obsidian studio cards: unified warm charcoal with crisp bone-white ink & terracotta accent.
 */
private val DarkTones =
  mapOf(
    Tone.Sage to CardTone(Color(0xFF232220), Color(0xFF1B1A18), InkDark, Color(0xFFD97757)),
    Tone.Paper to CardTone(Color(0xFF242321), Color(0xFF1C1B19), InkDark, Color(0xFFE09172)),
    Tone.Lavender to CardTone(Color(0xFF22211F), Color(0xFF1A1917), InkDark, Color(0xFFD97757)),
    Tone.Butter to CardTone(Color(0xFF23221F), Color(0xFF1B1A18), InkDark, Color(0xFFD4976C)),
    Tone.Orchid to CardTone(Color(0xFF232120), Color(0xFF1B1A18), InkDark, Color(0xFFD97757)),
    Tone.Blush to CardTone(Color(0xFF242220), Color(0xFF1C1A18), InkDark, Color(0xFFE08A68)),
    Tone.Sky to CardTone(Color(0xFF222120), Color(0xFF1A1918), InkDark, Color(0xFFD97757)),
    Tone.Peach to CardTone(Color(0xFF24221F), Color(0xFF1C1B18), InkDark, Color(0xFFE09172)),
  )

val LightClear =
  ClearColors(
    dark = false,
    wall = listOf(Color(0xFFF8F6F2), Color(0xFFF2EFE9), Color(0xFFF6F4EE)),
    blooms =
      listOf(
        Color(0xFFFFFFFF) to 0.44f,
        Color(0xFFF2DFD3) to 0.24f,
        Color(0xFFEAE3D8) to 0.20f,
        Color(0xFFE2D8C8) to 0.14f,
        Color(0xFFFFFFFF) to 0.18f,
      ),
    hero = InkLight,
    heroGlow = Color.Transparent,
    ink = InkLight,
    inkSoft = Color(0xFF6B6860),
    inkFaint = Color(0xFF9C988E),
    line = InkLight.copy(alpha = 0.08f),
    glass = Color(0xFFFFFDF9).copy(alpha = 0.60f),
    rim = InkLight.copy(alpha = 0.10f),
    frost = Color(0xFFF9F7F3).copy(alpha = 0.92f),
    desk = Color(0xFFF5F2EC),
    capsule = Color(0xFF191816).copy(alpha = 0.08f),
    tones = LightTones,
  )

val DarkClear =
  ClearColors(
    dark = true,
    // Claude Warm Obsidian: deep editorial charcoal with whisper-soft warm terracotta ambient light
    wall = listOf(Color(0xFF141413), Color(0xFF181715), Color(0xFF141413)),
    blooms =
      listOf(
        Color(0xFF3A2820) to 0.16f,
        Color(0xFF2C241E) to 0.14f,
        Color(0xFF332924) to 0.10f,
        Color(0xFF241F1C) to 0.12f,
        Color(0xFFF4F3EE) to 0.03f,
      ),
    hero = InkDark,
    heroGlow = Color(0xFF000000).copy(alpha = 0.28f),
    ink = InkDark,
    inkSoft = Color(0xFF9E9D96),
    inkFaint = Color(0xFF6E6D67),
    line = Color(0xFFF4F3EE).copy(alpha = 0.09f),
    glass = Color(0xFFF4F3EE).copy(alpha = 0.07f),
    rim = Color(0xFFF4F3EE).copy(alpha = 0.13f),
    frost = Color(0xFF1E1D1B).copy(alpha = 0.94f),
    desk = Color(0xFF141413),
    capsule = Color(0xFF22211F).copy(alpha = 0.80f),
    tones = DarkTones,
  )

val LocalClearColors = staticCompositionLocalOf { LightClear }

/** The Artefact colours currently in effect. */
val clear: ClearColors
  @Composable get() = LocalClearColors.current

/**
 * The interface's face: Outfit (Artefact default), or the phone's own system font.
 * Read live by [ClearType], so switching it in Settings restyles everything at once.
 */
object AppFont {
  var system by mutableStateOf(false)

  fun load(context: Context) {
    system = context.getSharedPreferences("artefact_app", Context.MODE_PRIVATE).getBoolean("systemFont", false)
  }

  fun update(context: Context, useSystem: Boolean) {
    system = useSystem
    context.getSharedPreferences("artefact_app", Context.MODE_PRIVATE).edit().putBoolean("systemFont", useSystem).apply()
  }
}

/**
 * Appearance mode: Liquid Glass (default) vs Clean (solid calm surfaces).
 */
object ClearAppearance {
  var clean by mutableStateOf(false)

  fun load(context: Context) {
    val prefs = context.getSharedPreferences("artefact_app", Context.MODE_PRIVATE)
    clean = prefs.getBoolean("cleanAppearance", SystemAccessibility.highContrast(context))
  }

  fun update(context: Context, isClean: Boolean) {
    clean = isClean
    context.getSharedPreferences("artefact_app", Context.MODE_PRIVATE).edit().putBoolean("cleanAppearance", isClean).apply()
  }
}

private class Faced(val outfit: TextStyle, val system: TextStyle) {
  val now: TextStyle
    get() = if (AppFont.system) system else outfit
}

private fun faced(style: TextStyle, weight: Int) =
  Faced(style, style.copy(fontFamily = FontFamily.Default, fontWeight = FontWeight(weight)))

private fun jakarta(weight: Int, italic: Boolean = false) =
  FontFamily(
    Font(
      if (italic) R.font.jakarta_italic else R.font.jakarta,
      FontWeight(weight),
      if (italic) FontStyle.Italic else FontStyle.Normal,
      variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
    ),
  )

private fun outfit(weight: Int) =
  FontFamily(
    Font(
      R.font.outfit,
      FontWeight(weight),
      FontStyle.Normal,
      variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
    ),
  )

val Outfit: FontFamily =
  FontFamily(
    listOf(300, 400, 500, 600, 700, 800).map { w ->
      Font(
        R.font.outfit,
        FontWeight(w),
        FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(w)),
      )
    },
  )

val Jakarta: FontFamily =
  FontFamily(
    listOf(300, 400, 500, 600, 700, 800).flatMap { w ->
      listOf(
        Font(
          R.font.jakarta,
          FontWeight(w),
          FontStyle.Normal,
          variationSettings = FontVariation.Settings(FontVariation.weight(w)),
        ),
        Font(
          R.font.jakarta_italic,
          FontWeight(w),
          FontStyle.Italic,
          variationSettings = FontVariation.Settings(FontVariation.weight(w)),
        ),
      )
    },
  )

val Doto: FontFamily =
  FontFamily(
    Font(
      R.font.doto,
      FontWeight.Bold,
      variationSettings = FontVariation.Settings(FontVariation.weight(800), FontVariation.Setting("ROND", 60f)),
    ),
  )

val Serif: FontFamily =
  FontFamily(
    Font(R.font.dm_serif, FontWeight.Normal),
    Font(R.font.dm_serif_italic, FontWeight.Normal, FontStyle.Italic),
  )

private fun fraunces(weight: Int, soft: Float, size: TextUnit, wonk: Float = 0f) =
  FontFamily(
    Font(
      R.font.fraunces,
      FontWeight(weight),
      variationSettings =
        FontVariation.Settings(
          FontVariation.weight(weight),
          FontVariation.opticalSizing(size),
          FontVariation.Setting("SOFT", soft),
          FontVariation.Setting("WONK", wonk),
        ),
    ),
  )

private fun bricolage(weight: Int, width: Float, size: TextUnit) =
  FontFamily(
    Font(
      R.font.bricolage,
      FontWeight(weight),
      variationSettings =
        FontVariation.Settings(
          FontVariation.weight(weight),
          FontVariation.width(width),
          FontVariation.opticalSizing(size),
        ),
    ),
  )

private val Trim = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)

private fun display(family: FontFamily, size: TextUnit, line: TextUnit, tracking: TextUnit) =
  TextStyle(fontFamily = family, fontSize = size, lineHeight = line, letterSpacing = tracking, lineHeightStyle = Trim)

/**
 * Artefact's type scale, all Outfit (with Serif, Fraunces, Doto, Bricolage, and Jakarta accents on cards/desk titles).
 */
object ClearType {
  private val heroF = faced(display(outfit(700), 54.sp, 56.sp, (-1.4).sp), 700)
  val Hero: TextStyle
    get() = heroF.now
  private val displayF = faced(display(outfit(600), 42.sp, 46.sp, (-1.0).sp), 600)
  val Display: TextStyle
    get() = displayF.now
  private val headlineF = faced(display(outfit(700), 26.sp, 30.sp, (-0.5).sp), 700)
  val Headline: TextStyle
    get() = headlineF.now
  private val titleF = faced(display(outfit(700), 18.sp, 22.sp, (-0.2).sp), 700)
  val Title: TextStyle
    get() = titleF.now
  private val tileF = faced(display(outfit(700), 17.sp, 20.sp, (-0.2).sp), 700)
  val Tile: TextStyle
    get() = tileF.now
  private val numberF = faced(display(outfit(700), 22.sp, 24.sp, 0.sp).copy(fontFeatureSettings = "tnum, zero"), 700)
  val Number: TextStyle
    get() = numberF.now

  private val cardtitleF = faced(display(outfit(800), 27.sp, 29.sp, (-0.6).sp), 800)
  val CardTitle: TextStyle
    get() = cardtitleF.now
  val SerifWord = display(Serif, 52.sp, 52.sp, (-1.2).sp)
  val DotTitle = display(Doto, 30.sp, 32.sp, 0.sp)

  val DeskTitleSize = 44.sp
  val DeskTitleLine = 50.sp
  private val deskallF = faced(display(outfit(500), DeskTitleSize, DeskTitleLine, (-1.0).sp), 500)
  val DeskAll: TextStyle
    get() = deskallF.now
  val DeskNotes = display(fraunces(600, 50f, 72.sp), DeskTitleSize, DeskTitleLine, (-0.8).sp)
  val DeskTodo = display(Doto, DeskTitleSize, DeskTitleLine, 0.sp)
  val DeskPdfs = display(Serif, DeskTitleSize, DeskTitleLine, (-0.8).sp)
  val DeskImages = display(jakarta(400, italic = true), DeskTitleSize, DeskTitleLine, (-1.4).sp).copy(fontStyle = FontStyle.Italic)
  val DeskAudio = display(bricolage(400, 100f, 72.sp), DeskTitleSize, DeskTitleLine, (-1.0).sp)

  val ToolsTitle = display(fraunces(700, 100f, 72.sp, wonk = 1f), DeskTitleSize, DeskTitleLine, (-0.8).sp)
  val ToolWord = display(Serif, 31.sp, 33.sp, (-0.6).sp)

  private val eyebrowF = faced(TextStyle(fontFamily = Outfit, fontWeight = FontWeight.SemiBold, fontSize = 11.5.sp, lineHeight = 14.sp, letterSpacing = 1.4.sp), 600)
  val Eyebrow: TextStyle
    get() = eyebrowF.now
  private val bodyF = faced(TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp), 400)
  val Body: TextStyle
    get() = bodyF.now
  private val bodyStrongF = faced(bodyF.outfit.copy(fontWeight = FontWeight.SemiBold), 600)
  val BodyStrong: TextStyle
    get() = bodyStrongF.now
  private val labelF = faced(TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp, fontFeatureSettings = "tnum, zero"), 500)
  val Label: TextStyle
    get() = labelF.now
  private val captionF = faced(TextStyle(fontFamily = Outfit, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp), 400)
  val Caption: TextStyle
    get() = captionF.now

  val RecentTitle = display(jakarta(700), 17.sp, 22.sp, (-0.2).sp)
  val RecentWhen = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp)
  val RecentChip = TextStyle(fontFamily = Jakarta, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, lineHeight = 18.sp)
}

/** A hero title's soft glow, so white type reads on the pale sky. */
fun TextStyle.glowing(c: ClearColors): TextStyle = copy(shadow = Shadow(c.heroGlow, Offset(0f, 2f), 22f))

@Composable
fun ClearTheme(
  dark: Boolean,
  cleanAppearance: Boolean = ClearAppearance.clean,
  content: @Composable () -> Unit,
) {
  val base = if (dark) DarkClear else LightClear
  val colors =
    remember(base, cleanAppearance) {
      if (cleanAppearance) {
        val paper = if (dark) Color(0xFF22211F) else Color.White
        val canvas = if (dark) Color(0xFF141413) else Color(0xFFF5F2EC)
        val neutral = CardTone(paper, paper, base.ink, base.tone(Tone.Paper).accent)
        base.copy(
          clean = true,
          hero = base.ink,
          heroGlow = Color.Transparent,
          desk = canvas,
          wall = listOf(canvas, canvas),
          glass = paper,
          frost = paper,
          tones = Tone.entries.associateWith { neutral },
        )
      } else {
        base
      }
    }
  CompositionLocalProvider(LocalClearColors provides colors, content = content)
}

/** Truncates long filenames and model identifiers in the middle so prefixes and suffixes stay distinguishable. */
fun middleTruncate(text: String, maxChars: Int = 26): String {
  if (text.length <= maxChars || maxChars < 7) return text
  val keep = maxChars - 1
  val head = (keep * 3) / 5
  val tail = keep - head
  return text.take(head) + "…" + text.takeLast(tail)
}
