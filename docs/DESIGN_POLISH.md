# Box — Liquid Glass & Anti-Slop Polish Guide

This guide codifies the design rules used on `feat/liquid-glass-ui`, adapted from:
- **`charles-polish`** & **`charles-design-principles`** (`https://github.com/LemonFace0309/charles-skills/tree/main/skills/design/charles-polish`)
- **`ArtefactApp/Artefact`** (`DESIGN.md` — real Kyant GPU `backdrop` glass primitives, `GlassSettings`, adaptive ink)
- **`QmDeve/AndroidLiquidGlassView`** (`LiquidStretch` velocity squash-and-stretch)
- **`bilalgursen/liquid-glass`** (optical refraction/edge dispersion reference)
- **`dickwu/apple-design-skill`** (craft & HIG clarity reference)

## Motion Reference Library (10 Effects That Don't Feel Like AI Slop)
1. Liquid cursor / touch reveal — `landonorris.com` (OFF+BRAND)
2. 3D page flythrough — `shopify.com/editions/fall2026` (Shopify)
3. Object click momentum — `lusion.co` (Lusion)
4. Particle disintegration — `igloo.inc` (Abeto & Bureaux)
5. Genie scroll — `synchronized.studio` (Synchronized Studio)
6. 3D product flip — `manayerbamate.com` (MANA)
7. Hyperspace tunnel — `joshpuckett.me` (Josh Puckett)
8. Clip-path reveal — `metalab.com` (MetaLab)
9. Cylinder carousel — `outpacestudios.com` (Outpace Studios)
10. Agentic build — `saai.pro` (Sahir Veerancheri / Dhvanil Patel / Joel Califa's Swarm)

## `charles-polish` Loop & Score Anchors
1. Render at real device size and smallest supported width.
2. Score against anchors (3: works, looks default · 5: designed at rest, default unhappy states/motion · 7: all states designed, motion right · 8: screenshot-worthy, zero visible defects · 9: holds across every state & input path) and name the weakest element in one sentence.
3. Fix structure & containers before micro-details.
4. Design unhappy states (empty, loading >300ms / skeleton >1s, error beside cause, peak success).
5. Run the 20-point anti-slop checklist below.
6. Keep motion redirectable, spring-based, and >= 60 fps (never below 24 fps).
7. Verify frame by frame on API 35+ hardware.

## 20-Point Anti-Slop Checklist (Mapped to Jetpack Compose / Android)

| # | Rule | Why | Box / Compose Implementation |
| --- | --- | --- | --- |
| 1 | Fewer alignment lines | "Off" is usually one stray line | 2–3 dominant vertical spines (`20.dp` outer margin, icon spine, text spine). |
| 2 | Meta tags & preview image | Real rich link previews | Web/docs only (apply to any hosted HTML/README page). |
| 3 | Smooth frame rate (>= 24 fps floor, 60–120 fps target) | Avoid jank/stutter | GPU `RenderEffect` glass via `com.kyant.backdrop` + `Motion` springs; `Lite` preset removes blur/lens overhead on low-end GPUs. |
| 4 | Single-temperature grays | One cool gray in a warm page feels wrong | Unified cool-slate neutral ramp in `Color.kt` (`BoxNeutrals`) for both light & dark modes. Fixed dark-on-dark `backgroundLight`. |
| 5 | Never let button text wrap | Prevents two-line wraps on small phones | `maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis` in `BoxGlassPill` / `BoxGlassChip`. |
| 6 | Eased gradients, not linear 2-stop fades | Eliminates hard fade edges | `easedVerticalGradient` & `easedRadialGradient` (7 eased stops with quadratic falloff). |
| 7 | Truncate filenames in the middle | Keeps version & extension (`.gguf`, `.task`) visible | `TextOverflow.MiddleEllipsis` on model names in `ModelNameAndStatus`. |
| 8 | Slashed zeros in codes | Never misread `0` vs `O` | `BoxCodeStyle` (`R.font.jetbrains_mono`, `fontFeatureSettings = "zero, tnum"`) for tokens, hashes, sizes, speeds, and latencies. |
| 9 | Fade overlapping things as one group | Stops stacked items bleeding through mid-fade | `Modifier.groupAlpha(alpha)` using `CompositingStrategy.Offscreen`. |
| 10 | Highlights protrude past text | Keeps selected row's icon/text aligned with neighbors | Negative/outer container padding around the text spine in tabs & selection pills. |
| 11 | Palette-matched status colors | Stops template green/red feeling borrowed | `BoxPalette` semantic success/warning/error hues shifted toward the slate-sky glass palette. |
| 12 | Five font sizes at most | Calmer hierarchy | `Type.kt` core scale: `Display (32sp)`, `Title (20sp)`, `Body (15sp)`, `Label (13sp)`, `Caption (11sp)` using Plus Jakarta Sans (`R.font.jakarta`). |
| 13 | Never remove the focus ring | Keyboard/D-pad users keep their place | `Modifier.boxFocusRing(shape)` draws a crisp ring when `onFocusChanged` is focused. |
| 14 | Zero horizontal overflow | Long links/filenames can't push layout sideways | `fillMaxWidth()`, `MiddleEllipsis`, constrained horizontal padding. |
| 15 | Prevent flashing image swaps | Stops background flash mid-swap | `AnimatedContent` / `Crossfade` wrapper for dynamic artwork. |
| 16 | No thin fonts on small text | Keeps small UI readable | Removed `ExtraLight` / `Light` weights from small UI styles; floor is `FontWeight.Normal` (`400`) on small text. |
| 17 | Show urgency in words, not red alone | Never miss critical state | Combine status words (`Failed`, `Resuming`, `Protected by StrongBox`, `Offline`) with icons and semantic color. |
| 18 | Stable viewport sizing (`svh` on web) | Prevents jump on scroll/chrome hide | Android edge-to-edge `WindowInsets` (`statusBars`, `navigationBars`, `imePadding()`) rather than hardcoded heights. |
| 19 | Tinted shadows on colored surfaces | Stops gray smudges on color | `Modifier.tintedGlassShadow(color, elevation, shape)` uses ambient/spot color tinted from the surface accent. |
| 20 | Hang quote marks outside text | Shared clean edge across lines | `Modifier.hangingQuoteText` helper for quoted blocks / callouts. |

## Extra Craft Rules (from `charles-polish` & `Artefact`)
- **Concentric radii:** `inner = max(outer - padding, outer * 0.5)` (`24.dp` outer cards -> `14.dp` icon chips).
- **No weight jumps on selection:** Keep `fontWeight` constant on tabs/chips; signal active state via glass fill, rim highlight, and ink color.
- **No fake glass:** Floating surfaces use `com.kyant.backdrop` `drawBackdrop` (GPU blur + AGSL refraction + specular rim highlight) with `GlassSettings` presets (`Default`, `Crystal`, `Frosted`, `Lite`), not plain translucent rectangles.
- **No raw secret prefixes in UI/logs:** Redact tokens via `SecurityUtils.redactForLog(...)` and render with `BoxCodeStyle`.
