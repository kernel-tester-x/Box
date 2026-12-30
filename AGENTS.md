# AGENTS.md — Box (`com.box.gallery`)

## Project Overview
Box is a privacy-first, offline-first Android AI studio (`arm64-v8a`, `minSdk = 35`, `compileSdk = 37`, Kotlin `2.5.0`, Jetpack Compose, Hilt DI, Room + SQLCipher, Rust + UniFFI core, `llama.cpp` GGUF + LiteRT-LM + `whisper.cpp` + `stable-diffusion.cpp`).

## Branch & Release Guardrails
- **`main` (`v1.7.0`, `versionCode = 175`)**: Stable public release. Never force-push or merge untested changes directly to `main`.
- **`test/atomic-chat-ui`**: Active test branch for Atomic Chat UI/engine integrations (`v1.8.0-test.x`).
- Always bump both `versionCode` and `versionName` in `Android/src/app/build.gradle.kts` before triggering a release CI run.
- CI workflow: `.github/workflows/box-rust-ci.yml` builds the 16 KB aligned Rust `.so`, compiles the signed Release APK, generates `.boxpatch` delta patches against the previous 5 releases via `scripts/make_boxpatch.py`, and publishes directly to GitHub Releases.

## Design System — Artefact Liquid Glass
- Follow the Artefact Liquid Glass language (`com.box.gallery.ui.glass.*`).
- Never fake Liquid Glass with flat white borders around cards/pills. Use `Backdrop` optical refraction (`kyant0/AndroidLiquidGlass`), soft specular highlights, or clean frameless dark/light studio surfaces.
- Keep Home screen layout and Box's core visual identity intact.

## Native & Security Rules
- Every Rust `.so` must be linked with `-Wl,-z,max-page-size=16384` (16 KB Android page alignment).
- Strictly respect `OfflineMode.isEnabled` before any network call (Web Search, Hugging Face catalog, update checks).
- Never commit API keys, tokens, or secrets. Avoid unsafe `!!` non-null assertions in Compose UI and ViewModels.

## Kotzilla Performance Monitoring (Optional)
- `Box` uses Hilt (no Koin) + KSP `2.3.16` + Kotlin `2.5.0`, compatible with Kotzilla SDK `3.0.1` via `KotzillaInitProvider`.
- Do not enable `io.kotzilla.kotzilla-plugin` in Gradle unless `Android/src/app/kotzilla.json` is present.
