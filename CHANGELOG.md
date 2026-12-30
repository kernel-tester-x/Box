# Box Changelog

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
