# Box — Rust Core Rebuild Handoff

## Base Repository
- Repo: `https://github.com/kernel-tester-x/Box` (fork of `jegly/Box`)
- Branch: `feat/rust-core-expanded` (branched from `ee932a7` to avoid clobbering concurrent commits on `main`)
- App ID / SDKs (unchanged from `ee932a7`): `applicationId = "com.box.gallery"`, `namespace = "com.google.ai.edge.gallery"`, `minSdk = 35`, `compileSdk = 37` (`compileSdkMinor = 2`), `targetSdk = 37`, `agp = 9.5.3`, `kotlin = 2.5.0`, `composeBom = 2026.12.00`, `gradle-9.9.4`.
- Native C++ submodules (unchanged): `Android/src/llama.cpp` (`:smollm`), `Android/src/stable-diffusion.cpp` (`:stablediffusion`), `Android/src/whisper.cpp` (`:whisper`) — all pinned to `ndkVersion = "27.2.12479018"` and `cmake 3.22.1`.

## What Changed in This Expanded Rust Base Rebuild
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
