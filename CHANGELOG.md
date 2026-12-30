## v1.8.0-test.16 (2026-12-30)
- **GGUF Web Search & Long Prompt Fix (`LLMInference.cpp`)**: Chunked initial `llama_decode()` prompt prefill into `llama_n_batch(_ctx)` (512-token) slices instead of submitting all new tokens in one batch. Fixes `decode: n_tokens exceeds n_batch = 512` crashes and forced session re-initialization when Web Search injects 5 results or when sending long prompts (> 512 tokens) on Qwen3.5 and other GGUF models.

## v1.8.0-test.15 (2026-12-30)
- **Gemma 4 Mid-Chat Thinking Toggle Fix**: LiteRT-LM evaluates `enable_thinking` at conversation preface time, so toggling Thinking ON/OFF after Turn 1 previously stayed locked to Turn 1's state. `LlmChatModelHelper` now tracks `lastEnableThinking` + conversation `history` and transparently rebuilds the `Conversation` with `initialMessages` replay whenever Thinking is toggled mid-chat—preserving full context while activating Gemma 4's collapsible Thinking panel.
- **LiteRT-LM Thought Diagnostics**: Added compact `AGLlmChatModelHelper` telemetry logging `enable_thinking` transitions, history replay count, and thought-channel activation.

## v1.8.0-test.14 (2026-12-30)
- **Web Search & Idle Chat Engine Stability**: Stopped `GalleryApplication.onTrimMemory` from unloading active GGUF engines during foreground memory pressure (`TRIM_MEMORY_RUNNING_CRITICAL`), and added transparent auto-reinitialization in `LlamaCppModelHelper.runInference` so `"llama.cpp engine not initialized"` never interrupts Web Search or multi-turn chat.
- **Qwen3.5 Thinking Panel Routing**: `LLMInference` now emits a synthetic `<think>\n` marker whenever the chat template prefills `<think>` (and opens `<think>\n` on Turn 2+ append-only deltas when Thinking is ON), so Qwen3.5 reasoning routes 100% into the dedicated collapsible Thinking box instead of leaking into the normal answer bubble.
- **Gemma & Qwen Thinking OFF Fix**: Converted `enable_thinking` to a real Kotlin `Boolean` (`Map<String, Any>`) for LiteRT-LM Jinja templates (fixing `"false"` string truthiness on Gemma 4), defaulted Thinking to OFF until explicitly toggled ON, and suppressed stray thought blocks when Thinking is OFF.

# Box Changelog

## v1.8.0-test.13 (2026-12-30)
- **Zero-Rollback Append-Only Hybrid KV/DeltaNet Prefix Cache (Major Multi-Turn Speedup)**: Eliminates full conversation re-prefill wipes on Qwen3.5 (Gated DeltaNet hybrid) and ChatML models by appending only the new turn delta onto the live KV/recurrent state (`commonPrefix == _cachedTokens.size()`, zero `llama_memory_seq_rm` rollbacks), keeping Turn 2+ TTFT near-instant with 100% identical quality.
- **Hybrid-Safe Speculative Decoding & Faster Prompt Prefill**: Automatically detects hybrid/recurrent architectures (`qwen35`, `mamba`, `rwkv`, `lfm2`, etc.) to prevent unsafe speculative rollback, increases `n_ubatch` to 256 for 2x KleidiAI GEMM tile utilization, scales prompt prefill up to 6 CPU threads, adds a Q8_0 KV fallback before F16, and cuts sampler penalty window to 64 (`penalty_last_n = 64`) with greedy fast-path.
- **O(1) Token Streaming Pipeline & Foreground P-Core Scheduling**: Replaced per-token O(N²) string copies and double Rust JNI crossings in `LlamaCppEngine` with an O(1) incremental `<think>`/`<thought>` parser + 0ms first-token UI flush (16ms steady-state), raised active decode thread priority to normal foreground so Android EAS schedules decode on big P-cores, and eliminated redundant GGUF double-open / `GGUFReader` native context leak in `SmolLM`.
- **Fixed `<` Answer Truncation Bug in Rust & Kotlin Output Cleaner**: `clean_model_output` no longer truncates valid math (`x < 5`), HTML, or code generics (`List<T>`) at the end of a response; only trailing incomplete control tags are stripped.
- **Live Per-Turn TTFT & Decode Telemetry**: Logs exact `KV append-only hit`, `Prompt eval (TTFT)`, and `decode t/s` per turn in `logcat` (`[offlineLLM-Cpp]`).

## v1.8.0-test.12 (2026-12-30)
- **Fix `Unsupported device` model load failure on Adreno 619 / non-FP16 Vulkan GPUs**: When running on CPU (`gpu=false`), explicitly pin `llama_model_params.devices` to the CPU backend so `llama_model_load_from_file` never probes `Vulkan0` (which failed on GPUs lacking `VK_KHR_16bit_storage` even with `n_gpu_layers=0`), while keeping full Vulkan GPU acceleration available on supported GPUs.

## v1.8.0-test.11
- Fixed `llama_model_load_from_file failed (gpu=0)` on Qwen3.5-4B: restored `GGML_CPU_REPACK=ON` alongside Arm KleidiAI (matching working v1.8.0-test.7), added `llama_backend_init()`, and added automatic `useMmap=false` fallback retry when mmap fails on Android 15/16/17.
- Built-in `llama.cpp` Error Diagnostics + Copy button: hooks `llama_log_set(...)` directly into Box's Error dialog (scrollable, with free/total RAM, model size, and a one-tap Copy button) so any native error shows its exact root cause on screen with zero laptop/ADB needed.
- First release built with automatic GitHub Releases changelog publishing and Cloud Android 15 Emulator smoke testing in CI.
- Keeps all v1.8.0-test.10/9/8 upgrades: Gemma 4 LiteRT ANR fix, FP16 Flash Attention AUTO + 3-step fallback, Silent KV Pre-Warming, <1ms chat reset, halved scratch RAM (512/128), and onTrimMemory idle auto-unload.

## v1.8.0-test.10
- Fixed `loadModel() failed` on Qwen3.5-4B and FP16 models: changed FP16 Flash Attention from forced ENABLED to AUTO with a guaranteed 3-step fallback (ending in F16 KV + Flash Attention DISABLED) and detailed error reporting.
- Fixed 'Box isn't responding' (ANR) freeze/crash while loading or switching Gemma 4 / LiteRT-LM models: offloaded blocking model cleanup off the Main UI thread and lowered LiteRT-LM initialization thread priority.
- Fixed update changelog showing `• null` before updating: BoxAppUpdater now safely ignores JSON null release bodies and automatically fetches the full changelog from CHANGELOG.md before updating.
- Includes all v1.8.0-test.9 & test.8 upgrades: silent background KV pre-warming (~30-50% faster first "hi"), instant <1ms chat reset without reloading, clean mmap (GGML_CPU_REPACK=OFF) for zero OS lag, serialized background native thread, and onTrimMemory auto-unload.

## v1.8.0-test.9
- Silent KV Pre-Warming: automatically pre-evaluates the exact chat-template & system-prompt prefix in the background right after load so your first "hi" gets an instant KV prefix cache hit (~30-50% faster TTFT with 100% identical output).
- Instant <1ms New Chat / Reset: clears the KV cache in place instead of closing and reloading the entire 2.6GB model from disk.
- Eliminated per-token O(N^2) string/regex overhead in C++ and Kotlin (48-byte tail stop scan, pre-compiled Regex, StringBuilder).
- Added Android onTrimMemory() auto-unload for idle GGUF models so the rest of your phone never lags when you switch apps.
- Includes all v1.8.0-test.8 fixes (GGML_CPU_REPACK=OFF clean mmap, Flash Attention for FP16, serialized background native thread, Vulkan GPU).

## v1.8.0-test.8
- Fixed app unresponsiveness & native SIGSEGV crash during model loading/switching by strictly serializing all llama.cpp native calls (load, generate, reset, close) on a dedicated background thread with low OS priority during load.
- Fixed whole-Android-system lag when a model is loaded: disabled GGML_CPU_REPACK (which was copying ~2.5GB+ out of mmap into un-evictable anonymous RAM), halved compute scratch buffers (n_batch=512, n_ubatch=128), added RAM-aware FP16 context caps, and enabled android:largeHeap.
- Faster "hi" / first-token latency: enabled Flash Attention for FP16 (1x) KV cache and increased prompt prefill threads (n_threads_batch up to 6).
- Includes Vulkan GPU offload (SPIRV-Headers fix), Arm KleidiAI, and in-app changelogs.

## v1.8.0-test.7
- In-app update changelog: see what changed in every update right inside Settings -> App Updates (plus a What's new view for your installed version).
- Fixed Vulkan GPU CI build by auto-providing SPIRV-Headers so GGML_VULKAN=ON compiles cleanly for Adreno GPU offload.
- Includes Arm KleidiAI + online weight repacking + ARMv8.2-A FP16/DotProd kernels on ggml-cpu and lossless draft-less N-gram speculative decoding.

## v1.8.0-test.5
- Enabled Arm KleidiAI, GGML_CPU_REPACK, and ARMv8.2-A +fp16+dotprod flags directly on ggml-cpu for faster CPU prefill and decode.
- Added mathematically lossless draft-less N-gram speculative decoding in LLMInference.cpp with exact KV-cache rollback (zero extra RAM).

## v1.8.0-test.4
- Fixed Thinking OFF on Qwen3.5 / Qwen3 / DeepSeek-R1 by prefilling a closed empty <think></think> block so answers start immediately.
- Wired real Thinking ON (/think + <think>/<thought> parsing).
- Upgraded Web Search to a 4-tier no-key fallback chain (DuckDuckGo HTML, DuckDuckGo Lite, Google News RSS, Wikipedia API) with grounded [1]/[2] citations.
