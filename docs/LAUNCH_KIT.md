# Box v1.3.0 — Public Launch & Promotion Kit

Ready-to-paste launch announcements for **Box** (`https://kernel-tester-x.github.io/Box/` | `https://github.com/kernel-tester-x/Box`).

---

## 1. Reddit (`r/LocalLLaMA` / `r/androidapps` / `r/rust`)

**Title:**
I built **Box** — a 100% offline Android AI & creative studio with an 85% Rust 16 KB native core, SQLCipher encryption, and 120 Hz Liquid Glass UI (Direct APK, Apache 2.0)

**Body:**
Hey everyone,

I’ve been building **Box** (`v1.3.0`), an open-source, completely offline Android AI workstation designed to run local models and creative tools smoothly even on midrange phones (tested daily on a Moto G45 5G / Snapdragon 6s Gen 3 at 120 Hz).

**What’s inside:**
- **18 local workspaces** across 3 tabs (**Core**, **Image**, **Sound**): local LLM chat (LiteRT-LM & GGUF), Whisper transcription, OCR, background removal, sound synthesis, and more — 10 pure-Rust tools work instantly offline with zero model downloads.
- **85% Rust native engine (`libbox_engine.so`)**: 15 real Rust modules compiled with 16 KB ELF page alignment (`-Wl,-z,max-page-size=16384`) for Android 15+, bridged cleanly via UniFFI.
- **Privacy-first**: Zero telemetry, no cloud account required, SQLCipher AES-256 local encryption.
- **120 Hz Minimal Studio Liquid Glass UI**: Optimized Compose pager pre-warming and `LazyColumn` slot recycling in `v1.3.0` for smooth scrolling.
- **Experimental 100% Pure-Rust UI (`feat/pure-rust-ui`)**: In parallel, I’m building a zero-Compose pure-Rust Liquid Glass renderer (`box-pure-ui`) with 120 Hz spring/scroll physics and an Android `ANativeWindow` C-ABI bridge.

**Links:**
- Website & Direct APK (`v1.3.0`, `arm64-v8a`): https://kernel-tester-x.github.io/Box/
- GitHub Repo (Apache 2.0): https://github.com/kernel-tester-x/Box
- Latest Release: https://github.com/kernel-tester-x/Box/releases/latest
- Pure-Rust UI Branch: https://github.com/kernel-tester-x/Box/tree/feat/pure-rust-ui/engine/pure-ui

Would love feedback on performance on your device!

---

## 2. X / Twitter Thread

**Tweet 1:**
Just shipped **Box v1.3.0** — a 100% offline Android AI & creative studio built with an 85% Rust 16 KB native engine and 120 Hz Minimal Studio Liquid Glass UI.

- 18 offline workspaces (Core, Image, Sound)
- SQLCipher AES-256 encryption, zero telemetry
- Direct arm64-v8a APK, Apache 2.0

Try it: https://kernel-tester-x.github.io/Box/

**Tweet 2:**
Under the hood:
- 15 Rust modules (`libbox_engine.so`) bridged via UniFFI with 16 KB ELF alignment for Android 15+
- 120 Hz scroll optimizations in `v1.3.0`
- Parallel `feat/pure-rust-ui` branch building a zero-Compose pure-Rust Liquid Glass renderer + Android C-ABI bridge

Source: https://github.com/kernel-tester-x/Box

---

## 3. Hacker News (`Show HN`)

**Title:**
Show HN: Box – Offline Android AI Studio with an 85% Rust 16 KB Native Core

**URL:**
https://kernel-tester-x.github.io/Box/

**Comment:**
Hi HN! I built Box, an offline-first Android 15+ AI and creative workstation (Apache 2.0). Most of the logic lives in a 15-module Rust crate (`libbox_engine.so`, 16 KB ELF aligned) bridged to Android via UniFFI, powering 18 workspaces across text, image, and audio with SQLCipher local storage. On a separate branch (`feat/pure-rust-ui`), I’m also experimenting with replacing Jetpack Compose with a pure-Rust Liquid Glass renderer and 120 Hz spring/scroll physics engine. Feedback and PRs welcome: https://github.com/kernel-tester-x/Box
