<div align="center">

<br />

# Box

**Private, on-device AI studio for Android — powered by a 16 KB Rust core, llama.cpp, LiteRT-LM, and Liquid Glass.**

[![Latest Release](https://img.shields.io/github/v/release/kernel-tester-x/Box?label=Download%20v1.6.0&color=D97757&style=for-the-badge)](https://github.com/kernel-tester-x/Box/releases/latest)
[![Build Status](https://img.shields.io/github/actions/workflow/status/kernel-tester-x/Box/box-rust-ci.yml?branch=main&label=Rust%20%2B%20Android%20CI&style=for-the-badge)](https://github.com/kernel-tester-x/Box/actions/workflows/box-rust-ci.yml)
[![Website](https://img.shields.io/badge/Website-Live-1A1A18?style=for-the-badge)](https://kernel-tester-x.github.io/Box/)
[![Architecture](https://img.shields.io/badge/ABI-arm64--v8a%20%7C%2016KB-22221F?style=for-the-badge)](#architecture)

<br />

[**Download v1.6.0 APK**](https://github.com/kernel-tester-x/Box/releases/latest) · [**Visit Website**](https://kernel-tester-x.github.io/Box/) · [**Architecture**](#architecture) · [**Performance Tuning**](#performance-tuning)

</div>

---

## Why Box?

Box turns your Android phone into a completely local AI & creative workstation. Every prompt, image, audio clip, and encrypted chat stays on your device — powered by **LiteRT-LM**, **llama.cpp (GGUF)**, **Whisper**, **Stable Diffusion**, and a native **Rust + UniFFI** core (`libbox_engine.so`).

- **Direct Release APK + Zero-Root Smart Patches**: Install `Box-v1.6.0-arm64-v8a.apk` straight from [GitHub Releases](https://github.com/kernel-tester-x/Box/releases/latest). Future updates download tiny SHA-256 verified `.boxpatch` deltas right inside **Settings → App Updates**.
- **100% On-Device & Encrypted**: Local chat history is encrypted at rest with **SQLCipher**, with optional **Biometric App Lock**, **Offline Mode**, and screenshot protection (`FLAG_SECURE`).
- **Claude-Inspired Near-Black Liquid Glass**: Warm `#0E0E0D` / `#1A1A18` / `#F4F3EE` / `#D97757` palette, tactile spring motion, and native 120 Hz display lock.

---

## 3-Tab Studio — 18 Workspaces

Box organizes 18 local workspaces across three focused tabs: **Core**, **Image**, and **Sound**. Ten workspaces run instantaneously through the native Rust core with zero model download required, while eight unlock full on-device neural models.

| Tab | AI Model Workspaces | Instant Offline Rust Workspaces |
| :--- | :--- | :--- |
| **Core** | **AI Chat** (LiteRT-LM & GGUF with live `<think>` streaming & instant Stop), **Prompt Lab**, **Agent Skills**, **Mobile Actions**, **Tiny Garden** | **Document Q&A** (Local BM25 RAG) |
| **Image** | **Ask Image** (Vision VLM), **Image Generation** (Stable Diffusion) | **BG Removal**, **Erase**, **Flatten**, **Restore**, **Sketch**, **Upscale** |
| **Sound** | **Audio Scribe** (Whisper), **Live Voice** | **Text to Speech**, **SoundGen**, **Live Translator** |

---

## Performance Tuning (`v1.6.0`)

Tuned for 8 GB RAM Android 15+ devices (verified on **Moto G45 5G** — Snapdragon 6s Gen 3, Adreno 619 GPU, 120 Hz display):

- **Hardened `llama.cpp` GGUF Engine**: Live `<think>...</think>` token streaming (Qwen3/3.5), automatic ChatML fallback, KV-cache clearing between turns, 2048–8192 context window, and immediate Stop cancellation during prompt prefill.
- **120 Hz Token-Stream Coalescing**: Batches LLM tokens at a `28 ms` UI commit cadence (flushing immediately on first token and completion) so Compose Markdown scrolling stays locked at 120 Hz.
- **big.LITTLE Threading**: Uses **4 optimal threads** on 8-core Snapdragon chips with `useMmap = true` and `useMlock = false` (LMK-safe on 8 GB RAM).
- **Persistent GPU Shader Caching**: Caches compiled OpenCL/Adreno kernels across launches for LiteRT-LM.

---

## Architecture

```text
kernel-tester-x/Box
├── engine/                       # Rust Workspace (Cargo)
│   ├── mobile/                   # libbox_engine.so (UniFFI, 16 KB ELF page-aligned)
│   └── bindgen/                  # UniFFI Kotlin binding generator
├── Android/src/
│   ├── app/                      # Jetpack Compose UI, Liquid Glass, LiteRT-LM, SQLCipher, BoxAppUpdater
│   ├── smollm/                   # Native llama.cpp / GGUF runtime bridge
│   ├── stablediffusion/          # Native stable-diffusion.cpp bridge
│   └── whisper/                  # Native whisper.cpp bridge
├── docs/                         # Mobile-first landing page (GitHub Pages)
├── scripts/                      # BOXP1 binary delta patch builder
└── .github/workflows/
    └── box-rust-ci.yml           # Builds Rust + signed Release APK + .boxpatch deltas
```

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

# 2. Build Release APK
cd ../Android/src
./gradlew assembleRelease
```

---

## Credits & License

Built on top of [Google AI Edge Gallery](https://github.com/google-ai-edge/gallery) and [jegly/Box](https://github.com/jegly/Box), re-architected with a native Rust core, Liquid Glass UI, and zero-root delta updates. Licensed under the [Apache 2.0 License](LICENSE).
