# Contributing to Box

Thank you for helping make **Box** the fastest, cleanest 100% offline AI studio for Android.

## Architecture at a Glance

- **`engine/` (Rust + UniFFI 0.32.2)**: First-party core logic — hardware/SoC tuning (`hardware.rs`), multi-family chat templates (`prompts.rs`), streaming Markdown parser (`markdown.rs`), local BM25 session search & export (`sessions.rs`), GGUF header validator & FIPS 180-4 SHA-256 (`models.rs`), local benchmarks (`telemetry.rs`), pure-Rust image studio (`imaging.rs`), audio/TTS (`audio.rs`), document BM25 RAG (`rag.rs`), and security/sanitization (`security.rs`).
- **`Android/src/app/src/main/java/com/box/`**: Thin Android host, 120 Hz display lock, UniFFI bridge (`BoxEngineBridge.kt`), and Minimal Studio Artefact Liquid Glass UI.

## Local Rust Development & Verification

Before opening a pull request, verify formatting and unit tests in `engine/`:

```bash
cd engine
cargo fmt --check
cargo test -p box-engine --lib --locked
```

### Android 16 KB Page-Size Requirement

All native `arm64-v8a` builds must preserve 16 KB ELF segment alignment for Android 15+ devices:

```bash
CARGO_TARGET_AARCH64_LINUX_ANDROID_RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384" \
  cargo ndk -t arm64-v8a --platform 35 -o ../Android/src/app/src/main/jniLibs \
  build --release --locked -p box-engine --lib
```

## Pull Request Guidelines

1. Keep core logic in **Rust (`engine/mobile/src/`)** and expose minimal UniFFI bindings to Kotlin.
2. Add unit tests for every new Rust function or bug fix.
3. Never introduce network telemetry, analytics SDKs, or cloud-only dependencies.
4. Keep UI changes aligned with the Minimal Studio Liquid Glass design language.

> Current first-party core breakdown: 13 Rust modules (134 KB, 32 unit tests) + thin Android/UniFFI host bridge (27 KB).
