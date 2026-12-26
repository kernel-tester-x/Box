# Box × Artefact / PdfCraft-Android Base Stack

This document maps every requested base-stack dependency and open-source component to its exact location in `kernel-tester-x/Box`. Existing Box UI screens, theme colors, fonts, layout, navigation, `applicationId = "com.box.gallery"`, `minSdk = 35`, `compileSdk = 37` (`compileSdkMinor = 2`), `targetSdk = 37`, SQLCipher Room DB, StrongBox biometric lock, and native inference modules (`:smollm`, `:stablediffusion`, `:whisper`) are **intentionally kept unchanged** so the Liquid Glass UI redefine can be layered cleanly in the next phase.

| Requested Component | URL | Role in Box | Status / Location |
| --- | --- | --- | --- |
| Rust & Cargo crates | https://rust-lang.org/ | Core engine (`box-engine` -> `libbox_engine.so`) | Active: `engine/Cargo.toml`, `engine/mobile/src/{lib,security,inference,audio,tokens,models,stack}.rs` |
| PdfCraft for Android / Artefact | https://github.com/bearcraft-studios/pdfcraft-android | Rust + UniFFI 0.32.2 Android workspace architecture | Mirrored: `engine/`, `engine/mobile/bindgen/`, `Android/src/app/src/main/java/com/box/gallery/core/BoxEngineBridge.kt` |
| Mozilla UniFFI (`=0.32.2`) | https://github.com/mozilla/uniffi-rs | Generates Kotlin bindings from `libbox_engine.so` | Active: `engine/Cargo.toml`, `engine/mobile/uniffi.toml`, `engine/mobile/bindgen/` |
| JNA (`5.19.1@aar`) | https://github.com/java-native-access/jna | JNI runtime required by UniFFI Kotlin bindings | Added: `Android/src/gradle/libs.versions.toml`, `Android/src/app/build.gradle.kts` |
| Jetpack Compose & AndroidX | https://developer.android.com/jetpack | UI toolkit, coroutines, lifecycle, Room, Biometric | Existing (`composeBom = 2026.12.00`, `agp = 9.5.3`, `kotlin = 2.5.0`) |
| AndroidLiquidGlass | https://github.com/Kyant0/AndroidLiquidGlass | GPU blur / AGSL lens backdrop (`com.kyant.backdrop`) + shapes | Staged: 28 `.kt` files under `Android/src/app/src/main/java/com/kyant/` + `io.github.kyant0:shapes:1.0.0` (not wired into UI yet) |
| AndroidLiquidGlassView | https://github.com/QmDeve/AndroidLiquidGlassView | Velocity squash-and-stretch interaction primitive | Staged: `Android/src/app/src/main/java/com/box/gallery/ui/glass/LiquidStretch.kt` (not wired into UI yet) |
| ZXing Android Embedded | https://github.com/journeyapps/zxing-android-embedded | Offline QR capture dependency | Added: `com.journeyapps:zxing-android-embedded:4.3.0` in `build.gradle.kts` |
| ZXing Core | https://github.com/zxing/zxing | Offline barcode / QR decoding | Added: `com.google.zxing:core:3.5.3` in `build.gradle.kts` |
| Lucide Icons | https://lucide.dev/ | Clean vector stroke icon set | Staged: 224 `.svg` icons + `LICENSE-lucide.txt` in `engine/assets/icons/` |
| Inter & JetBrains Mono | https://github.com/rsms/inter | UI sans & code monospace typefaces | Staged: `engine/assets/fonts/` (`Inter-*.ttf`, `JetBrainsMono-Regular.ttf`, `OFL-*.txt`) |
| Adobe Fonts (Source Sans 3 & Source Serif 4) | https://github.com/adobe-fonts | Body sans & editorial serif typefaces | Staged: `engine/assets/fonts/` (`SourceSans3-*.ttf`, `SourceSerif4-*.ttf`, `OFL-*.txt`) |
| Dancing Script | https://github.com/googlefonts/DancingScript | Script display typeface | Staged: `engine/assets/fonts/DancingScript.ttf` + `OFL-DancingScript.txt` |
| Outfit | https://github.com/Outfitio/Outfit-Fonts | UI display / body typeface | Staged: `Android/src/app/src/main/res/font/outfit.ttf` + `OFL-Outfit.txt` |
| Plus Jakarta Sans | https://github.com/tokotype/PlusJakartaSans | UI interface typeface | Staged: `res/font/jakarta.ttf`, `jakarta_italic.ttf` + `OFL-PlusJakartaSans.txt` |
| Bricolage Grotesque | https://github.com/ateliertriay/bricolage | Display grotesque typeface | Staged: `res/font/bricolage.ttf` + `OFL-BricolageGrotesque.txt` |
| Fraunces | https://github.com/undercasetype/Fraunces | Soft display serif typeface | Staged: `res/font/fraunces.ttf` + `OFL-Fraunces.txt` |
| DM Serif Display | https://github.com/googlefonts/dm-fonts | Editorial serif typeface | Staged: `res/font/dm_serif.ttf`, `dm_serif_italic.ttf` + `OFL-DMSerifDisplay.txt` |
| Doto | https://github.com/oliverlalan/Doto | Dot-matrix display typeface | Staged: `res/font/doto.ttf` + `OFL-Doto.txt` |
| Ubuntu Font | https://design.ubuntu.com/font | Display / fallback typeface | Staged: `engine/assets/fonts/Ubuntu-{Regular,Medium,Bold}.ttf` + `UFL-Ubuntu.txt` |

Additional reference repositories registered in `engine/mobile/src/stack.rs` and `NOTICE`:
- `ArtefactApp/Artefact` (design system & liquid glass backdrop architecture reference)
- `bilalgursen/liquid-glass` (optical liquid glass reference)
- `google/material-design-icons` (`material-icons-extended` Compose dependency)
- `dickwu/apple-design-skill` (design guidelines reference for upcoming UI pass)
- `kernel-tester-x/gallery` (token estimator, prompt expander, context compactor planner, SoC helpers ported into Rust)
- `kernel-tester-x/Mobile-Harness` (bounded tail file read & SHA-256 verification patterns ported into Rust)

## License Assets Bundled in APK

`Android/src/app/src/main/assets/licences/` contains 13 license texts:
`LICENSE-lucide.txt`, `OFL-BricolageGrotesque.txt`, `OFL-DancingScript.txt`, `OFL-DMSerifDisplay.txt`, `OFL-Doto.txt`, `OFL-Fraunces.txt`, `OFL-Inter.txt`, `OFL-JetBrainsMono.txt`, `OFL-Outfit.txt`, `OFL-PlusJakartaSans.txt`, `OFL-SourceSans3.txt`, `OFL-SourceSerif4.txt`, `UFL-Ubuntu.txt`.

## Backend Logic Moved into Rust (`box-engine`)

- `engine/mobile/src/security.rs`
  - `sanitize_prompt(input, max_len)` — strips null/control bytes and truncates cleanly.
  - `redact_for_log(content)` — masks sensitive text for safe logs.
  - `is_path_sandboxed(candidate, sandbox_dir)` — component-safe `Path::starts_with` check (fixes sibling-prefix spoofing).
  - `validate_sandbox_path(root, relative)` — rejects absolute paths and `..` escapes.
  - `secure_wipe_file(path)` — 3-pass overwrite (random, zeros, random), `sync_all`, and unlink.
  - `format_audit_entry(timestamp_iso, event)` — strips CR/LF and control characters to prevent log injection.
  - `is_safe_download_url(url)` — HTTPS-only check rejecting userinfo credentials, whitespace, and control chars.
  - `sanitize_filename(name)` — strips directories, traversal tokens (`.`, `..`), and control chars.
  - `read_file_tail_utf8(path, max_bytes)` — bounded tail reader that skips partial UTF-8 lead continuation bytes (inspired by `Mobile-Harness`).
  - `sha256_hex(data)` & `sha256_file_hex(path)` — zero-dependency FIPS 180-4 SHA-256 (streaming 64 KiB buffer for multi-GB models).
- `engine/mobile/src/inference.rs`
  - `find_earliest_stop_sequence(text)` — scans `<|im_end|>`, `<|eot_id|>`, `<|endoftext|>`, `<|im_start|>`.
  - `clean_model_output(raw, is_final)` — strips `<think>...</think>` blocks and chat markers without per-token regex allocations.
  - `safe_visible_end(text)` — UTF-16-safe streaming cutoff before `<tool>` / `<think>` tags.
  - `parse_sse_line(raw_line)` & `parse_tool_call(text)` — SSE delta and `<tool>{...}</tool>` JSON parsers.
  - `clean_mediapipe_error(message)` & `process_llm_response(response)` — mirrors `common/Utils.kt`.
- `engine/mobile/src/audio.rs`
  - `convert_wav_to_mono_pcm(wav_bytes, target_sample_rate, max_seconds)` — walks arbitrary RIFF/WAVE chunks, converts 8-bit unsigned / 16-bit signed PCM, downmixes stereo to mono *before* resampling (fixes the Kotlin bug where stereo < 16 kHz produced silence), resamples linearly, and trims.
  - `calculate_peak_amplitude(pcm16_le)` — computes peak absolute 16-bit PCM amplitude.
- `engine/mobile/src/tokens.rs` (ported from `kernel-tester-x/gallery`)
  - `estimate_text_tokens`, `estimate_message_tokens`, `estimate_audio_tokens`, `tokens_to_max_words`, `tokens_to_max_chars`.
  - `expand_prompt_template(template, replacements)` — ordered system-prompt substitution.
  - `plan_context_truncation(...)` — trailing-window conversation compaction planner.
- `engine/mobile/src/models.rs`
  - `normalize_model_name`, `build_hf_download_url`, `remap_description_for_device`, `remap_accelerators_for_device`.
  - `is_old_mali_gpu`, `is_tensor_g3_or_higher` (ported from `kernel-tester-x/gallery`).
  - `format_bytes_human`, `format_duration_human`, `format_hms`.
  - `compute_value_series(values)` — min/max/avg/median/p25/p75/p95 benchmark statistics.
- `engine/mobile/src/stack.rs`
  - `open_source_stack()` — returns 27 base-stack and reference `StackEntry` records for a future Open-Source Licences screen.

Wired Kotlin callers (UI untouched):
- `SecurityUtils.kt` -> `sanitizePrompt`, `redactForLog`, `secureDelete`, `isPathSandboxed`
- `SecurityAuditLog.kt` -> `formatAuditEntry`, `readFileTailUtf8` (capped at `MAX_LOG_SIZE`)
- `AgentTools.kt` -> fixed `secret.substring(0, 3)` crash/prefix-leak bug using `SecurityUtils.redactForLog(secret)`
- `LlamaCppEngine.kt` -> `findEarliestStopSequence`, `cleanModelOutput`
- `common/Utils.kt` -> `cleanMediapipeError`, `processLlmResponse`, `convertWavToMonoPcm`, `calculatePeakAmplitude`
- `ui/common/Utils.kt` -> `formatBytesHuman`, `formatDurationHuman`, `formatHms`
- `data/Model.kt` -> `normalizeModelName`
- `data/ModelAllowlist.kt` -> `buildHfDownloadUrl`, `remapDescriptionForDevice`, `remapAcceleratorsForDevice`
- `ui/benchmark/BenchmarkViewModel.kt` -> `computeValueSeries`
