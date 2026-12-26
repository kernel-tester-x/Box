# Box — Rust Core Rebuild Handoff

## Base Repository
- Repo: `https://github.com/kernel-tester-x/Box` (fork of `jegly/Box`)
- Branch: `feat/liquid-glass-ui` (branched from `feat/rust-core-expanded` / `90488e0`, leaving `main` untouched)
- App ID / SDKs: `applicationId = "com.box.gallery"`, `namespace = "com.google.ai.edge.gallery"`, `minSdk = 35`, `compileSdk = 37` (`compileSdkMinor = 2`), `targetSdk = 37`, `agp = 9.5.3`, `kotlin = 2.5.0`, `composeBom = 2026.12.00`, `gradle-9.9.4`.
- Native C++ submodules (unchanged): `Android/src/llama.cpp` (`:smollm`), `Android/src/stable-diffusion.cpp` (`:stablediffusion`), `Android/src/whisper.cpp` (`:whisper`) — all pinned to `ndkVersion = "27.2.12479018"` and `cmake 3.22.1`.

## Liquid Glass & Anti-Slop Polish Layer (`feat/liquid-glass-ui`)
- **`docs/DESIGN_POLISH.md`** — `charles-polish` loop, 10 motion reference sites, and the 20-point anti-AI-slop checklist mapped to Jetpack Compose.
- **Liquid Glass design system (`com.box.gallery.ui.glass`):**
  - `GlassStyle.kt` — `GlassPreset` (`Liquid`, `Crystal`, `Frosted`, `Lite`), persisted `BoxGlassSettings`, `LocalBoxBackdrop`, `BoxMotion` springs, `easedVerticalGradient` / `easedRadialGradient`, `concentricRadius`, `groupAlpha` (`CompositingStrategy.Offscreen`), `tintedGlassShadow`, `boxFocusRing`.
  - `GlassComponents.kt` — `BoxAmbientCanvas` (separated capture layer preventing recursive `RenderEffect` feedback), `BoxGlassSurface` (Kyant0 `drawBackdrop` with `vibrancy`, `blur`, AGSL `lens` dispersion, `Highlight`, `Shadow`, plus clean `Lite` fallback), `BoxGlassCircle`, `BoxGlassPill` (`LiquidStretch` spring press, non-wrapping text, optical icon padding), `BoxGlassChip` (constant weight), `BoxGlassCard`.
  - `OpenSourceStackDialog.kt` — frosted modal backed live by Rust `BoxEngineBridge.openSourceStack()` (27 entries, slashed-zero mono badges, middle-ellipsized URLs).
- **Theme & polish upgrades:**
  - `Color.kt` — fixed dark-on-dark `backgroundLight` bug, unified single-temperature cool-slate neutral ramp, palette-matched status hues.
  - `Type.kt` — 5-step Plus Jakarta Sans (`R.font.jakarta`) scale (no thin small weights) + `BoxCodeStyle` (`R.font.jetbrains_mono`, `"zero, tnum"`) and `BoxTabularStyle`.
  - `Theme.kt` — initializes `BoxGlassSettings`, harmonizes dynamic accent onto cool-slate neutrals, eased promo gradient brushes.
  - `HomeScreen.kt`, `GalleryAppTopBar.kt`, `ModelPageAppBar.kt`, `ModelItem.kt`, `ModelNameAndStatus.kt`, `MessageLatency.kt`, `SettingsDialog.kt` — real Liquid Glass chrome, live **Liquid glass & motion** settings section, redacted HF token (`SecurityUtils.redactForLog` in `BoxCodeStyle`), `OpenSourceStackDialog` entry point, palette-matched star tint, and zero-jitter tabular numerals.
  - Staged `jetbrains_mono.ttf` and `inter_{regular,medium,semibold}.ttf` into `res/font/`.

## What Changed in the Underlying Rust Base Rebuild (`feat/rust-core-expanded`)
1. **Rust core workspace (`engine/`)** — UniFFI `=0.32.2` + `android_logger = "0.15"`, zero extra crates added (`engine/Cargo.lock` untouched), producing 16 KB-aligned `libbox_engine.so` + `box-engine-bindgen` CLI.
2. **Expanded Rust modules (6 core modules, 36 UniFFI exports, 15 passing unit tests):**
   - `security.rs` — prompt sanitization, log redaction, component-safe `is_path_sandboxed`, `validate_sandbox_path`, 3-pass `secure_wipe_file`, CR/LF-safe `format_audit_entry`, `is_safe_download_url`, `sanitize_filename`, bounded UTF-8-safe `read_file_tail_utf8` (from `Mobile-Harness`), zero-dep FIPS 180-4 `sha256_hex` & streaming `sha256_file_hex`.
   - `inference.rs` — stop-sequence scanning, regex-free output cleaning, UTF-16-safe `safe_visible_end`, SSE & `<tool>` JSON parsers, `clean_mediapipe_error`, `process_llm_response`.
   - `audio.rs` — RIFF/WAVE chunk walker, 8-bit/16-bit PCM normalization, stereo-to-mono downmix *before* resampling (fixes silent stereo < 16 kHz bug), linear resampler, `calculate_peak_amplitude`.
   - `tokens.rs` — `DefaultTokenEstimator`, `PromptExpander`, and `TruncationContextCompactor` planner ported from `kernel-tester-x/gallery`.
   - `models.rs` — `normalize_model_name`, `build_hf_download_url`, Pixel 10 `NPU`->`TPU` remapping, `is_old_mali_gpu` & `is_tensor_g3_or_higher` (from `kernel-tester-x/gallery`), `format_bytes_human`, `format_duration_human`, `format_hms` (preserving Box's exact `"sec"` label), `compute_value_series` (min/max/avg/median/p25/p75/p95).
   - `stack.rs` — 27-entry open-source & reference registry covering every requested dependency and reference repo.
3. **Bug & security fixes (UI untouched):**
   - Fixed Material 3 1.5.0 compile error in `AddOrEditSkillBottomSheet.kt` (`import androidx.compose.material3.ExposedDropdownMenu`).
   - Fixed `AgentTools.kt` crash/secret-prefix leak (`secret.substring(0, 3)` -> `SecurityUtils.redactForLog(secret)`).
   - Wired `SecurityAuditLog.readLog` to bounded tail reads (`MAX_LOG_SIZE`).
   - Wired `common/Utils.kt`, `ui/common/Utils.kt`, `data/Model.kt`, `data/ModelAllowlist.kt`, and `ui/benchmark/BenchmarkViewModel.kt` through `BoxEngineBridge` with pure-Kotlin fallbacks.
4. **Complete asset staging (UI unchanged):**
   - Bundled Ubuntu fonts (`engine/assets/fonts/Ubuntu-{Regular,Medium,Bold}.ttf`) + `UFL-Ubuntu.txt` in `engine/assets/fonts/` and `Android/src/app/src/main/assets/licences/` (13 license texts total).
   - Preserved all staged `com.kyant.backdrop` files, `LiquidStretch.kt`, `jna:5.19.1@aar`, `io.github.kyant0:shapes:1.0.0`, `zxing`, 224 Lucide SVGs, and OFL fonts.
5. **CI workflow** — `.github/workflows/box-rust-ci.yml` enabled for both `main` and `feat/rust-core-expanded`.

## Next Phase
- After reviewing CI results and the downloaded `box-rust-debug-apk`, merge `feat/rust-core-expanded` into `main` (or rebase if `main` moves further), test on API 35+ hardware, and layer the Liquid Glass UI redefine on top of the staged `com.kyant.backdrop`, `LiquidStretch`, Lucide icons, Ubuntu/OFL fonts, and `BoxEngineBridge.openSourceStack()`.
