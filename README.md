<div align="center">

<br />

# Box

**Private, on-device AI studio for Android — rebuilt with a 16 KB Rust core and Minimal Studio Liquid Glass.**

[![Latest Release](https://img.shields.io/github/v/release/kernel-tester-x/Box?label=Download%20APK&color=C48A6A&style=for-the-badge)](https://github.com/kernel-tester-x/Box/releases/latest)
[![Build Status](https://img.shields.io/github/actions/workflow/status/kernel-tester-x/Box/box-rust-ci.yml?branch=main&label=Rust%20%2B%20Android%20CI&style=for-the-badge)](https://github.com/kernel-tester-x/Box/actions/workflows/box-rust-ci.yml)
[![Website](https://img.shields.io/badge/Website-Live-1A1715?style=for-the-badge)](https://kernel-tester-x.github.io/Box/)
[![Architecture](https://img.shields.io/badge/ABI-arm64--v8a%20%7C%2016KB-25201D?style=for-the-badge)](#architecture)

<br />

[**Download v1.2.0 APK (Direct)**](https://github.com/kernel-tester-x/Box/releases/latest) · [**Visit Website**](https://kernel-tester-x.github.io/Box/) · [**Architecture**](#architecture) · [**Performance Tuning**](#performance-tuning)

</div>

---

## Why Box?

Box turns your Android phone into a completely local AI & creative workstation. Every prompt, image, audio clip, and encrypted chat stays on your device — powered by **LiteRT-LM**, **llama.cpp (GGUF)**, **Whisper**, **Stable Diffusion**, and a native **Rust + UniFFI** core (`libbox_engine.so`).

- **Direct APK Releases**: Every build on `main` attaches `Box-v1.2.0-arm64-v8a.apk` straight to [GitHub Releases](https://github.com/kernel-tester-x/Box/releases/latest) — tap and install, no ZIP extraction required.
- **100% On-Device & Encrypted**: Local chat history is encrypted at rest with **SQLCipher** and optional **Biometric App Lock** (`FLAG_SECURE` supported).
- **Minimal Studio Liquid Glass**: Warm obsidian palette (`#100E0D` / `#1A1715` / `#E5D8D3`), tactile glass surfaces, and 120 Hz display lock.

---

## 3-Tab Studio — 18 Workspaces

Box organizes 18 local workspaces across three focused tabs: **Core**, **Image**, and **Sound**. Ten workspaces run instantaneously through the native Rust core with zero model download required, while eight unlock full on-device neural models.

| Tab | AI Model Workspaces | Instant Offline Rust Workspaces |
| :--- | :--- | :--- |
| **Core** | **AI Chat** (LiteRT-LM & GGUF), **Prompt Lab**, **Agent Skills**, **Mobile Actions**, **Tiny Garden** | **Document Q&A** (Local BM25 RAG) |
| **Image** | **Ask Image** (Vision VLM), **Image Generation** (Stable Diffusion) | **BG Removal**, **Erase**, **Flatten**, **Restore**, **Sketch**, **Upscale** |
| **Sound** | **Audio Scribe** (Whisper), **Live Voice** | **Text to Speech**, **SoundGen**, **Live Translator** |

---

## Performance Tuning (`v1.2.0`)

Tuned specifically for mid-range 8 GB RAM Android 15/16 phones (verified on **Moto G45 5G** — Snapdragon 6s Gen 3, 2× Cortex-A78 + 6× Cortex-A55, Adreno 619 GPU, 120 Hz display):

- **~500 ms Faster Time-To-First-Token**: Removed the legacy `500 ms` pre-inference stall and lowered model-ready polling from `100 ms` to `25 ms`.
- **120 Hz Token-Stream Coalescing**: Batches high-frequency LLM tokens at a `28 ms` UI commit cadence (flushing immediately on first token and completion) so Compose Markdown recomposition never drops frames while scrolling.
- **Native 120 Hz Display Mode**: `MainActivity` requests the highest refresh rate mode matching the display's native resolution on startup.
- **big.LITTLE GGUF Threading (`llama.cpp`)**: Uses **4 optimal threads** on 8-core Snapdragon chips (preventing Cortex-A55 barrier contention), with `useMmap = true`, `useMlock = false` (LMK-safe on 8 GB RAM), and configurable context caps (`1024–8192`).
- **Persistent GPU Shader Caching**: Enables `codeCacheDir/litert_lm_cache` for LiteRT-LM so compiled OpenCL/Adreno kernels persist across app launches.
- **Clean Install / Uninstall**: Disabled `hasFragileUserData` so uninstalling Box never leaves an orphan package stub.

---

## Architecture

```text
kernel-tester-x/Box
├── engine/                       # Rust Workspace (Cargo)
│   ├── mobile/                   # libbox_engine.so (UniFFI, 16 KB ELF page-aligned)
│   └── bindgen/                  # UniFFI Kotlin binding generator
├── Android/src/
│   ├── app/                      # Jetpack Compose UI, Artefact Liquid Glass, LiteRT-LM, SQLCipher
│   └── smollm/                   # Native llama.cpp / GGUF runtime bridge
├── docs/                         # Anti-slop Minimal Studio landing page (GitHub Pages)
└── .github/workflows/
    └── box-rust-ci.yml           # Builds Rust + APK and publishes to GitHub Releases
```

- **Rust Core (`engine/mobile/src/` — 15 modules, 37 unit tests, ~85% Rust)**: `catalog.rs` (3-tab / 18-workspace registry & RAM-aware curated presets), `settings.rs` (validated app settings, JSON persistence & Minimal Studio Liquid Glass tokens), `hardware.rs` (Snapdragon/Moto G45 thermal & thread tuner), `prompts.rs` (Gemma/Llama-3/Qwen/Phi-3/Mistral templates & token budget pruner), `markdown.rs` (streaming Markdown & code extractor), `models.rs` (GGUF v2/v3 header validator, RAM advisor & FIPS 180-4 SHA-256), `sessions.rs` (local BM25 chat search & Markdown/JSON export), `telemetry.rs` (zero-network p50/p95 benchmarks), plus `imaging.rs`, `audio.rs`, `rag.rs`, `inference.rs`, `security.rs`, `stack.rs`, and UniFFI `lib.rs`.
- **Experimental Pure-Rust UI Branch**: See [`feat/pure-rust-ui`](https://github.com/kernel-tester-x/Box/tree/feat/pure-rust-ui) for our parallel `engine/pure-ui/` crate recreating Box's Minimal Studio Liquid Glass UI in pure Rust.
- **Contributing**: See [CONTRIBUTING.md](CONTRIBUTING.md) for local Rust verification (`cargo fmt --check`, `cargo test`) and PR guidelines.
- **Android 15+ 16 KB Page-Size Ready**: Compiled with `-C link-arg=-Wl,-z,max-page-size=16384` and verified via `llvm-readelf` in CI.
- **Minimum SDK**: Android 15 (API 35) · **Target ABI**: `arm64-v8a`.

---

## Build From Source

```bash
# 1. Build 16 KB Rust core & generate UniFFI Kotlin bindings
cd engine
CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384" \
  cargo ndk -t arm64-v8a --platform 35 -o ../Android/src/app/src/main/jniLibs build --release --locked -p box-engine --lib

cargo run --locked -p box-engine-bindgen -- generate \
  --library ../Android/src/app/src/main/jniLibs/arm64-v8a/libbox_engine.so \
  --language kotlin --no-format --out-dir ../Android/src/app/src/main/java

# 2. Build Android APK
cd ../Android/src
./gradlew assembleDebug
```

---

## Credits & License

Built on top of [Google AI Edge Gallery](https://github.com/google-ai-edge/gallery) and [jegly/Box](https://github.com/jegly/Box), re-architected with a native Rust core and Minimal Studio Liquid Glass UI. Licensed under the [Apache 2.0 License](LICENSE).
