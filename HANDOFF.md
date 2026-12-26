# Box — Rust Core Rebuild Handoff

## Base Repository
- Repo: `https://github.com/kernel-tester-x/Box` (fork of `jegly/Box`)
- Base commit: `1760e46` on branch `main`
- App ID / SDKs (unchanged): `applicationId = "com.box.gallery"`, `namespace = "com.google.ai.edge.gallery"`, `minSdk = 35`, `compileSdk = 36`, `targetSdk = 37`, `agp = 9.5.3`, `kotlin = 2.5.0`, `composeBom = 2026.12.00`, `gradle-9.9.4`.
- Native C++ submodules (unchanged): `Android/src/llama.cpp` (`:smollm`), `Android/src/stable-diffusion.cpp` (`:stablediffusion`), `Android/src/whisper.cpp` (`:whisper`) — all pinned to `ndkVersion = "27.2.12479018"` and `cmake 3.22.1`.

## What Changed in This Base Rebuild
1. **Rust core workspace (`engine/`)** — UniFFI `=0.32.2` + `android_logger = "0.15"`, `cdylib` + `lib` producing `libbox_engine.so`, plus `box-engine-bindgen` CLI and committed `engine/Cargo.lock`.
2. **Security & inference ported to Rust** — `security.rs` (including component-safe `is_path_sandboxed` fixing sibling-prefix spoof bug and CR/LF-safe `format_audit_entry`), `inference.rs` (pure-string stop-sequence & tag stripping replacing per-token regex allocations), `stack.rs` (20-entry stack registry).
3. **Kotlin facade & callers** — `com.box.gallery.core.BoxEngineBridge` with pure-Kotlin fallbacks, wired into `SecurityUtils.kt`, `SecurityAuditLog.kt`, and `LlamaCppEngine.kt`.
4. **Artefact / PdfCraft-Android base stack staged (UI unchanged)** — `jna:5.19.1@aar`, `io.github.kyant0:shapes:1.0.0`, `zxing-android-embedded:4.3.0`, `zxing:core:3.5.3`; 28 `com.kyant.backdrop` `.kt` files; `LiquidStretch.kt`; 224 Lucide SVGs + `LICENSE-lucide.txt` (`engine/assets/icons/`); OFL font assets (`engine/assets/fonts/` & `res/font/`, keeping existing `nunito_*.ttf`); 12 license texts (`assets/licences/`). Ubuntu font is documented as external download (`https://design.ubuntu.com/font`).
5. **CI workflow** — `.github/workflows/box-rust-ci.yml` (recursive submodules, SDK 36, NDK `27.2.12479018`, CMake `3.22.1`, `cargo fmt --check`, `cargo test --locked`, 16 KB-aligned `arm64-v8a` `libbox_engine.so` via `cargo-ndk`, `box-engine-bindgen` Kotlin generation, `./gradlew assembleDebug`, APK check, uploads `box-rust-debug-apk`).
6. **Docs & notices** — `NOTICE`, `docs/ARTEFACT_STACK.md`, `HANDOFF.md`.

## Important Current Gaps
- **Git push status:** Remote push to `origin main` failed with HTTP `403` (`Permission to kernel-tester-x/Box.git denied to kernel-tester-x`) in this VM environment. Push the local commit from an authorized session (or attach `kernel-tester-x/Box` to the project with GitHub App Contents + Workflows write access).
- **Android / Gradle build:** Not yet run in CI (no local NDK on this VM). Once pushed, trigger or watch `.github/workflows/box-rust-ci.yml` and verify `lib/arm64-v8a/libbox_engine.so` plus `:smollm`, `:stablediffusion`, and `:whisper` native libs inside the APK.
- **On-device verification:** Pending APK install and test on Moto G45 5G (or target API 35+ device; note Box has `minSdk = 35`).
- **Next phase:** After CI passes and the base app is reviewed, apply the Liquid Glass UI redefine on top of the already-staged `com.kyant.backdrop`, `LiquidStretch`, Lucide icons, and OFL fonts, and optionally add an Open-Source Licences screen backed by `BoxEngineBridge.openSourceStack()`.
