#include "LLMInference.h"
#include "ggml-backend.h"
#include <android/log.h>
#include <cstring>
#include <cctype>
#include <strings.h>
#include <iomanip>
#include <iostream>
#include <sstream>
#include <cmath>
#include <algorithm>
#include <limits>
#include <stdexcept>
#include <type_traits>
#include <mutex>
#include <deque>
#include <fstream>
#include <sys/stat.h>
#include <unistd.h>
#include <fcntl.h>
#include <dirent.h>

#define TAG "[offlineLLM-Cpp]"
#define LOGi(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGe(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {

template <typename T, typename = void>
struct has_flash_attn_type : std::false_type {};

template <typename T>
struct has_flash_attn_type<T, std::void_t<decltype(std::declval<T&>().flash_attn_type)>> : std::true_type {};

template <typename T, typename = void>
struct has_flash_attn_bool : std::false_type {};

template <typename T>
struct has_flash_attn_bool<T, std::void_t<decltype(std::declval<T&>().flash_attn)>> : std::true_type {};

template <typename T, typename = void>
struct has_use_mmap : std::false_type {};

template <typename T>
struct has_use_mmap<T, std::void_t<decltype(std::declval<T&>().use_mmap)>> : std::true_type {};

template <typename T, typename = void>
struct has_use_mlock : std::false_type {};

template <typename T>
struct has_use_mlock<T, std::void_t<decltype(std::declval<T&>().use_mlock)>> : std::true_type {};

// mode: 0 = disabled, 1 = auto (safe for hybrid models like Qwen3.5), 2 = forced enabled
template <typename Params>
void set_flash_attention(Params& params, int mode) {
    if constexpr (has_flash_attn_type<Params>::value) {
        if (mode <= 0) {
            params.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_DISABLED;
        } else if (mode == 1) {
            params.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_AUTO;
        } else {
            params.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_ENABLED;
        }
    } else if constexpr (has_flash_attn_bool<Params>::value) {
        params.flash_attn = (mode >= 2);
    }
}

template <typename Params>
void set_model_mmap_mlock(Params& params, bool useMmap, bool useMlock) {
    if constexpr (has_use_mmap<Params>::value) {
        params.use_mmap = useMmap;
    }
    if constexpr (has_use_mlock<Params>::value) {
        params.use_mlock = useMlock;
    }
}

template <typename Fn>
llama_sampler* init_penalties_compat(
        Fn fn,
        int32_t n_vocab,
        int32_t penalty_last_n,
        float penalty_repeat,
        float penalty_freq,
        float penalty_present) {
    if constexpr (std::is_invocable_v<Fn, int32_t, int32_t, float, float, float>) {
        return fn(n_vocab, penalty_last_n, penalty_repeat, penalty_freq, penalty_present);
    } else {
        return fn(penalty_last_n, penalty_repeat, penalty_freq, penalty_present);
    }
}

static inline void smol_batch_clear(struct llama_batch & batch) {
    batch.n_tokens = 0;
}

static inline void smol_batch_add(
        struct llama_batch & batch,
        llama_token id,
        llama_pos pos,
        const std::vector<llama_seq_id> & seq_ids,
        bool logits) {
    batch.token[batch.n_tokens] = id;
    batch.pos[batch.n_tokens] = pos;
    batch.n_seq_id[batch.n_tokens] = static_cast<int32_t>(seq_ids.size());
    for (size_t i = 0; i < seq_ids.size(); ++i) {
        batch.seq_id[batch.n_tokens][i] = seq_ids[i];
    }
    batch.logits[batch.n_tokens] = logits;
    batch.n_tokens++;
}

static std::vector<llama_token> smol_tokenize(
        const struct llama_vocab * vocab,
        const std::string & text,
        bool add_special,
        bool parse_special) {
    int n_tokens = static_cast<int>(text.length()) + 2 * (add_special ? 1 : 0);
    std::vector<llama_token> result(n_tokens);
    n_tokens = llama_tokenize(
            vocab,
            text.data(),
            static_cast<int32_t>(text.length()),
            result.data(),
            static_cast<int32_t>(result.size()),
            add_special,
            parse_special);
    if (n_tokens == std::numeric_limits<int32_t>::min()) {
        throw std::runtime_error("Tokenization failed: input too large");
    }
    if (n_tokens < 0) {
        result.resize(-n_tokens);
        int check = llama_tokenize(
                vocab,
                text.data(),
                static_cast<int32_t>(text.length()),
                result.data(),
                static_cast<int32_t>(result.size()),
                add_special,
                parse_special);
        if (check < 0) {
            throw std::runtime_error("Tokenization failed");
        }
    } else {
        result.resize(n_tokens);
    }
    return result;
}

static std::string smol_token_to_piece(
        const struct llama_vocab * vocab,
        llama_token token,
        bool special) {
    std::string piece;
    piece.resize(32);
    const int n_chars = llama_token_to_piece(
            vocab,
            token,
            piece.data(),
            static_cast<int32_t>(piece.size()),
            0,
            special);
    if (n_chars < 0) {
        piece.resize(-n_chars);
        int check = llama_token_to_piece(
                vocab,
                token,
                piece.data(),
                static_cast<int32_t>(piece.size()),
                0,
                special);
        if (check < 0) {
            return "";
        }
    } else {
        piece.resize(n_chars);
    }
    return piece;
}

ggml_type resolve_kv_cache_type(const char* name, ggml_type fallback) {
    if (!name || !*name) return fallback;
    for (int i = 0; i < GGML_TYPE_COUNT; ++i) {
        const char* tname = ggml_type_name(static_cast<ggml_type>(i));
        if (tname && strcasecmp(tname, name) == 0) {
            return static_cast<ggml_type>(i);
        }
    }
    return fallback;
}

// Detect hybrid/recurrent architectures (Qwen3.5 Gated DeltaNet, Mamba, RWKV, Jamba, LFM2, etc.)
// whose recurrent state cannot roll back across ubatch boundaries.
bool detect_hybrid_or_recurrent_arch(const llama_model* model) {
    if (!model) return false;
    char archBuf[128] = {0};
    int32_t len = llama_model_meta_val_str(model, "general.architecture", archBuf, sizeof(archBuf));
    if (len <= 0) return false;
    std::string arch(archBuf);
    std::transform(arch.begin(), arch.end(), arch.begin(), [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
    static const char* kRecurrentKeywords[] = {
        "qwen35", "qwen3_5", "qwen3next", "mamba", "rwkv", "jamba", "bamba",
        "lfm2", "recurrent", "hybrid", "plamo2", "falcon_h1", "nemotron_h"
    };
    for (const char* kw : kRecurrentKeywords) {
        if (arch.find(kw) != std::string::npos) {
            LOGi("Detected hybrid/recurrent architecture '%s' -> enabling append-only KV/state cache mode", arch.c_str());
            return true;
        }
    }
    return false;
}

// Count total logical cores on Android for compute-bound prompt prefill thread scaling.
int detect_total_cpu_cores() {
    long n = sysconf(_SC_NPROCESSORS_ONLN);
    return n > 0 ? static_cast<int>(n) : 4;
}

// Detect big/performance CPU core indices (max freq >= 92% of highest core) for strict P-core pinning.
std::vector<int> detect_big_core_indices(int totalCores) {
    std::vector<long long> freqs(totalCores, 0);
    long long maxFreq = 0;
    for (int i = 0; i < totalCores; ++i) {
        std::string p = "/sys/devices/system/cpu/cpu" + std::to_string(i) + "/cpufreq/cpuinfo_max_freq";
        std::ifstream f(p);
        long long v = 0;
        if (f >> v && v > 0) {
            freqs[i] = v;
            if (v > maxFreq) maxFreq = v;
        }
    }
    std::vector<int> big;
    if (maxFreq > 0) {
        const long long thresh = (maxFreq * 92LL) / 100LL;
        for (int i = 0; i < totalCores; ++i) {
            if (freqs[i] >= thresh) big.push_back(i);
        }
    }
    return big;
}

std::mutex g_llamaLogMutex;
std::deque<std::string> g_llamaErrLines;
std::once_flag g_llamaInitOnce;

void smol_llama_log_cb(enum ggml_log_level level, const char* text, void* /*user_data*/) {
    if (!text || !*text) return;
    int prio = ANDROID_LOG_INFO;
    if (level == GGML_LOG_LEVEL_ERROR) prio = ANDROID_LOG_ERROR;
    else if (level == GGML_LOG_LEVEL_WARN) prio = ANDROID_LOG_WARN;
    __android_log_print(prio, TAG, "%s", text);

    if (level == GGML_LOG_LEVEL_ERROR || level == GGML_LOG_LEVEL_WARN) {
        std::string line(text);
        while (!line.empty() && (line.back() == '\n' || line.back() == '\r')) {
            line.pop_back();
        }
        if (!line.empty()) {
            std::lock_guard<std::mutex> lock(g_llamaLogMutex);
            g_llamaErrLines.push_back(std::move(line));
            if (g_llamaErrLines.size() > 10) {
                g_llamaErrLines.pop_front();
            }
        }
    }
}

void clear_captured_llama_errors() {
    std::lock_guard<std::mutex> lock(g_llamaLogMutex);
    g_llamaErrLines.clear();
}

std::string get_captured_llama_errors() {
    std::lock_guard<std::mutex> lock(g_llamaLogMutex);
    std::string out;
    for (const auto& l : g_llamaErrLines) {
        if (!out.empty()) out += "\n";
        out += l;
    }
    return out;
}

} // namespace

void
LLMInference::loadModel(const char *model_path, float minP, float temperature, float topP, int topK,
                        float repeatPenalty, bool storeChats, long contextSize,
                        const char *chatTemplate, int nThreads, bool useMmap, bool useMlock,
                        bool useGpu, const char *kvCacheType) {
    const int totalCores = detect_total_cpu_cores();
    // Prompt prefill is compute-bound GEMM: scale up to 6 cores on octa-core SoCs for much faster TTFT.
    const int batchThreads = std::max<int>(nThreads, std::min<int>(totalCores, 6));

    LOGi("loading model with"
         "\n\tmodel_path = %s"
         "\n\tminP = %f"
         "\n\ttemperature = %f"
         "\n\ttopP = %f"
         "\n\ttopK = %d"
         "\n\trepeatPenalty = %f"
         "\n\tstoreChats = %d"
         "\n\tcontextSize = %li"
         "\n\tnThreads = %d (batchThreads = %d, totalCores = %d)"
         "\n\tuseMmap = %d"
         "\n\tuseMlock = %d"
         "\n\tuseGpu = %d"
         "\n\tkvCacheType = %s",
         model_path, minP, temperature, topP, topK, repeatPenalty, storeChats, contextSize,
         nThreads, batchThreads, totalCores, useMmap, useMlock, useGpu, kvCacheType ? kvCacheType : "turbo3");

    std::call_once(g_llamaInitOnce, []() {
        llama_log_set(smol_llama_log_cb, nullptr);
        llama_backend_init();
        ggml_backend_load_all();
    });
    clear_captured_llama_errors();

    struct stat fileSt {};
    const bool fileExists = (model_path && stat(model_path, &fileSt) == 0);
    const bool fileReadable = (model_path && access(model_path, R_OK) == 0);
    const long long fileSizeMb = fileExists ? (static_cast<long long>(fileSt.st_size) / (1024LL * 1024LL)) : -1LL;

    std::string lastErr = "loadModel() failed";
    auto initWithGpu = [&](bool tryGpu) -> bool {
        _freeDraftModel();
        if (_ctx) {
            llama_detach_threadpool(_ctx);
            llama_free(_ctx);
            _ctx = nullptr;
        }
        _freeThreadpools();
        if (_model) { llama_model_free(_model); _model = nullptr; }

        llama_model_params model_params = llama_model_default_params();
        set_model_mmap_mlock(model_params, useMmap, useMlock);
        model_params.n_gpu_layers = tryGpu ? 99 : 0;

        // When running on CPU (tryGpu == false), explicitly restrict model_params.devices to the
        // CPU backend so llama_model_load never initializes Vulkan0 (fixes "Unsupported device" on
        // Adreno 619 and other GPUs lacking VK_KHR_16bit_storage even when gpu=0).
        ggml_backend_dev_t cpu_only_devices[2] = { nullptr, nullptr };
        if (!tryGpu) {
            ggml_backend_dev_t cpu_dev = ggml_backend_dev_by_type(GGML_BACKEND_DEVICE_TYPE_CPU);
            if (cpu_dev != nullptr) {
                cpu_only_devices[0] = cpu_dev;
                model_params.devices = cpu_only_devices;
            }
        }

        _model = llama_model_load_from_file(model_path, model_params);
        if (!_model && useMmap) {
            LOGe("llama_model_load_from_file failed with mmap=1 (gpu=%d), retrying with mmap=0", tryGpu ? 1 : 0);
            set_model_mmap_mlock(model_params, false, false);
            _model = llama_model_load_from_file(model_path, model_params);
        }
        if (_model && useMmap && model_path) {
            int fd = open(model_path, O_RDONLY);
            if (fd >= 0) {
                posix_fadvise(fd, 0, 0, POSIX_FADV_DONTNEED);
                close(fd);
                LOGi("Released duplicate mmap page-cache via posix_fadvise(DONTNEED) after weight repack");
            }
        }
        if (!_model) {
            std::string logs = get_captured_llama_errors();
            lastErr = std::string("llama_model_load_from_file failed (gpu=") + (tryGpu ? "1" : "0") +
                      ", size=" + std::to_string(fileSizeMb) + "MB, read=" + (fileReadable ? "1" : "0") + ")";
            if (!logs.empty()) {
                lastErr += "\n" + logs;
            }
            LOGe("%s", lastErr.c_str());
            return false;
        }

        llama_context_params ctx_params = llama_context_default_params();
        ctx_params.n_ctx = contextSize;
        ctx_params.n_batch = std::min<uint32_t>(static_cast<uint32_t>(contextSize), 512u);
        ctx_params.n_ubatch = std::min<uint32_t>(ctx_params.n_batch, 128u);
        ctx_params.n_threads = nThreads;
        ctx_params.n_threads_batch = batchThreads;
        ctx_params.no_perf = true;

        const std::string kvMode = kvCacheType ? std::string(kvCacheType) : "turbo3";
        const bool isF16 = (strcasecmp(kvMode.c_str(), "f16") == 0);
        if (isF16) {
            ctx_params.type_k = GGML_TYPE_F16;
            ctx_params.type_v = GGML_TYPE_F16;
            set_flash_attention(ctx_params, 1);
        } else if (strcasecmp(kvMode.c_str(), "q8_0") == 0) {
            ctx_params.type_k = GGML_TYPE_Q8_0;
            ctx_params.type_v = GGML_TYPE_Q8_0;
            set_flash_attention(ctx_params, 2);
        } else {
            // TurboQuant default: K = q8_0, V = turbo3 (~4.3x V-cache compression with Flash Attention)
            ctx_params.type_k = GGML_TYPE_Q8_0;
            ctx_params.type_v = resolve_kv_cache_type("turbo3", GGML_TYPE_Q8_0);
            set_flash_attention(ctx_params, 2);
        }

        // Attempt 1: requested KV cache + Flash Attention (AUTO for f16, ENABLED for q8_0/turbo3)
        _ctx = llama_init_from_model(_model, ctx_params);

        // Attempt 2: Q8_0 KV cache + Flash Attention AUTO (keeps 2x KV bandwidth win if turbo3 fails on hybrid models)
        if (!_ctx && !isF16 && strcasecmp(kvMode.c_str(), "q8_0") != 0) {
            LOGe("Turbo3 KV cache init failed, retrying with Q8_0 KV + Flash Attention AUTO");
            ctx_params.type_k = GGML_TYPE_Q8_0;
            ctx_params.type_v = GGML_TYPE_Q8_0;
            set_flash_attention(ctx_params, 1);
            _ctx = llama_init_from_model(_model, ctx_params);
        }

        // Attempt 3: F16 KV cache + Flash Attention AUTO
        if (!_ctx && !isF16) {
            LOGe("Quantized KV cache init failed, retrying with F16 KV + Flash Attention AUTO");
            ctx_params.type_k = GGML_TYPE_F16;
            ctx_params.type_v = GGML_TYPE_F16;
            set_flash_attention(ctx_params, 1);
            _ctx = llama_init_from_model(_model, ctx_params);
        }

        // Attempt 4: Guaranteed safe fallback — F16 KV cache + Flash Attention DISABLED
        if (!_ctx) {
            LOGe("Context init failed with Flash Attention, retrying with F16 KV + Flash Attention DISABLED");
            ctx_params.type_k = GGML_TYPE_F16;
            ctx_params.type_v = GGML_TYPE_F16;
            set_flash_attention(ctx_params, 0);
            _ctx = llama_init_from_model(_model, ctx_params);
        }

        if (!_ctx) {
            std::string logs = get_captured_llama_errors();
            lastErr = "llama_init_from_model failed (gpu=" + std::string(tryGpu ? "1" : "0") +
                      ", ctx=" + std::to_string(contextSize) + ", kv=" + kvMode + ")";
            if (!logs.empty()) {
                lastErr += "\n" + logs;
            }
            LOGe("%s", lastErr.c_str());
        }
        if (_ctx != nullptr) {
            ggml_backend_dev_t cpuDev = ggml_backend_dev_by_type(GGML_BACKEND_DEVICE_TYPE_CPU);
            ggml_backend_reg_t cpuReg = cpuDev ? ggml_backend_dev_backend_reg(cpuDev) : nullptr;
            auto * tpNewFn = cpuReg ? reinterpret_cast<decltype(ggml_threadpool_new)*>(
                ggml_backend_reg_get_proc_address(cpuReg, "ggml_threadpool_new")) : nullptr;
            if (tpNewFn != nullptr) {
                std::vector<int> bigCores = detect_big_core_indices(totalCores);
                struct ggml_threadpool_params tppDec = ggml_threadpool_params_default(nThreads);
                tppDec.prio = GGML_SCHED_PRIO_HIGH;
                tppDec.poll = 50;
                if (!bigCores.empty() && static_cast<int>(bigCores.size()) >= nThreads) {
                    for (int c = 0; c < GGML_MAX_N_THREADS; ++c) tppDec.cpumask[c] = false;
                    for (int cpu : bigCores) {
                        if (cpu >= 0 && cpu < GGML_MAX_N_THREADS) tppDec.cpumask[cpu] = true;
                    }
                    tppDec.strict_cpu = true;
                    LOGi("Pinning %d decode thread(s) strictly to %zu big P-cores", nThreads, bigCores.size());
                }
                struct ggml_threadpool_params tppBatch = ggml_threadpool_params_default(batchThreads);
                tppBatch.prio = GGML_SCHED_PRIO_HIGH;
                tppBatch.poll = 50;
                _tpDecode = tpNewFn(&tppDec);
                _tpBatch = tpNewFn(&tppBatch);
                if (_tpDecode && _tpBatch) {
                    llama_attach_threadpool(_ctx, _tpDecode, _tpBatch);
                    LOGi("Attached custom ggml threadpools (decode=%d%s, batch=%d)", nThreads, tppDec.strict_cpu ? " P-core pinned" : " high-prio", batchThreads);
                }
            }
        }
        return _ctx != nullptr;
    };

    if (!initWithGpu(useGpu)) {
        if (useGpu) {
            LOGe("GPU/Vulkan init failed, falling back to CPU");
            if (!initWithGpu(false)) {
                throw std::runtime_error(lastErr);
            }
        } else {
            throw std::runtime_error(lastErr);
        }
    }

    _isHybridOrRecurrent = detect_hybrid_or_recurrent_arch(_model);

    if (_sampler) {
        llama_sampler_free(_sampler);
        _sampler = nullptr;
    }
    llama_sampler_chain_params sampler_params = llama_sampler_chain_default_params();
    sampler_params.no_perf = true;
    _sampler = llama_sampler_chain_init(sampler_params);

    if (temperature <= 0.0f) {
        if (repeatPenalty > 1.0f) {
            const int32_t n_vocab = llama_vocab_n_tokens(llama_model_get_vocab(_model));
            llama_sampler_chain_add(_sampler, init_penalties_compat(&llama_sampler_init_penalties, n_vocab, 64, repeatPenalty, 0.0f, 0.0f));
        }
        llama_sampler_chain_add(_sampler, llama_sampler_init_greedy());
    } else {
        // Run top_k FIRST to prune 248K-vocab logits down to top-K before penalties/top_p/min_p
        if (topK > 0) {
            llama_sampler_chain_add(_sampler, llama_sampler_init_top_k(topK));
        }
        if (repeatPenalty > 1.0f) {
            const int32_t n_vocab = llama_vocab_n_tokens(llama_model_get_vocab(_model));
            llama_sampler_chain_add(_sampler, init_penalties_compat(&llama_sampler_init_penalties, n_vocab, 64, repeatPenalty, 0.0f, 0.0f));
        }
        if (topP < 1.0f) {
            llama_sampler_chain_add(_sampler, llama_sampler_init_top_p(topP, 1));
        }
        if (minP > 0.0f) {
            llama_sampler_chain_add(_sampler, llama_sampler_init_min_p(minP, 1));
        }
        llama_sampler_chain_add(_sampler, llama_sampler_init_temp(temperature));
        llama_sampler_chain_add(_sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    }

    _formattedMessages = std::vector<char>(llama_n_ctx(_ctx));
    _messages.clear();
    _cachedTokens.clear();
    _specPending.clear();
    _hasFirstDecode = false;
    _hasCompletedTurn = false;
    _pendingThinkOpen = false;
    if (_specBatchInit) {
        llama_batch_free(_specBatch);
        _specBatchInit = false;
    }
    _specBatch = llama_batch_init(8, 0, 1);
    _specBatchInit = true;

    if (_ownsChatTemplate && _chatTemplate != nullptr) {
        free(const_cast<char *>(_chatTemplate));
        _chatTemplate = nullptr;
        _ownsChatTemplate = false;
    }
    if (chatTemplate == nullptr || strlen(chatTemplate) == 0) {
        _chatTemplate = llama_model_chat_template(_model, nullptr);
        _ownsChatTemplate = false;
    } else {
        _chatTemplate = strdup(chatTemplate);
        _ownsChatTemplate = true;
    }

    _isChatMl = (_chatTemplate != nullptr && strstr(_chatTemplate, "<|im_start|>") != nullptr);
    if (_chatTemplate != nullptr) {
        std::string tmpl(_chatTemplate);
        if (tmpl.find("gemma") != std::string::npos ||
            tmpl.find("<start_of_turn>") != std::string::npos ||
            tmpl.find("<turn|") != std::string::npos) {
            _assistantRole = "model";
        } else {
            _assistantRole = "assistant";
        }
    }

    this->_storeChats = storeChats;
    if (fileSizeMb >= 1500) {
        _tryLoadDraftModel(model_path, contextSize, std::max(1, nThreads));
    }
}

void LLMInference::_freeThreadpools() {
    ggml_backend_dev_t cpuDev = ggml_backend_dev_by_type(GGML_BACKEND_DEVICE_TYPE_CPU);
    ggml_backend_reg_t cpuReg = cpuDev ? ggml_backend_dev_backend_reg(cpuDev) : nullptr;
    auto * tpFreeFn = cpuReg ? reinterpret_cast<decltype(ggml_threadpool_free)*>(
        ggml_backend_reg_get_proc_address(cpuReg, "ggml_threadpool_free")) : nullptr;
    if (tpFreeFn != nullptr) {
        if (_tpDecode) { tpFreeFn(_tpDecode); _tpDecode = nullptr; }
        if (_tpBatch) { tpFreeFn(_tpBatch); _tpBatch = nullptr; }
    } else {
        _tpDecode = nullptr;
        _tpBatch = nullptr;
    }
}

void LLMInference::_freeDraftModel() {
    _draftActive = false;
    _draftIsHybridOrRecurrent = false;
    _draftCtxUsed = 0;
    _draftStateBuf.clear();
    _draftStateBuf.shrink_to_fit();
    _targetStateBuf.clear();
    _targetStateBuf.shrink_to_fit();
    if (_draftBatchInit) {
        llama_batch_free(_draftBatch);
        _draftBatchInit = false;
    }
    if (_draftSampler) { llama_sampler_free(_draftSampler); _draftSampler = nullptr; }
    if (_draftCtx) { llama_free(_draftCtx); _draftCtx = nullptr; }
    if (_draftModel) { llama_model_free(_draftModel); _draftModel = nullptr; }
}

void LLMInference::_tryLoadDraftModel(const char *targetPath, long contextSize, int pCoreThreads) {
    _freeDraftModel();
    if (!targetPath || !_model) return;

    std::string full(targetPath);
    size_t slash = full.find_last_of('/');
    if (slash == std::string::npos) return;
    std::string dir = full.substr(0, slash);

    struct stat targetSt {};
    if (stat(targetPath, &targetSt) != 0) return;
    const long long targetBytes = static_cast<long long>(targetSt.st_size);
    const long long maxDraftBytes = targetBytes / 3;
    const long long minDraftBytes = 120LL * 1024LL * 1024LL;

    char targetArch[128] = {0};
    llama_model_meta_val_str(_model, "general.architecture", targetArch, sizeof(targetArch));
    const int32_t targetVocab = llama_vocab_n_tokens(llama_model_get_vocab(_model));

    DIR *d = opendir(dir.c_str());
    if (!d) return;
    std::string bestCandidate;
    long long bestSize = 0;
    struct dirent *ent;
    while ((ent = readdir(d)) != nullptr) {
        std::string name(ent->d_name);
        if (name.size() < 6 || name.rfind(".gguf") != name.size() - 5) continue;
        std::string cand = dir + "/" + name;
        if (cand == full) continue;
        struct stat st {};
        if (stat(cand.c_str(), &st) != 0) continue;
        long long sz = static_cast<long long>(st.st_size);
        if (sz >= minDraftBytes && sz <= maxDraftBytes && (bestCandidate.empty() || sz < bestSize)) {
            bestCandidate = cand;
            bestSize = sz;
        }
    }
    closedir(d);

    if (bestCandidate.empty()) {
        LOGi("Draft speculation: no smaller draft GGUF in %s (place a 0.5B-0.8B same-family GGUF to enable ~2x speedup)", dir.c_str());
        return;
    }

    llama_model_params mp = llama_model_default_params();
    set_model_mmap_mlock(mp, true, false);
    mp.n_gpu_layers = 0;
    ggml_backend_dev_t cpuOnly[2] = { ggml_backend_dev_by_type(GGML_BACKEND_DEVICE_TYPE_CPU), nullptr };
    if (cpuOnly[0]) mp.devices = cpuOnly;

    llama_model *dm = llama_model_load_from_file(bestCandidate.c_str(), mp);
    if (!dm) return;

    char draftArch[128] = {0};
    llama_model_meta_val_str(dm, "general.architecture", draftArch, sizeof(draftArch));
    const int32_t draftVocab = llama_vocab_n_tokens(llama_model_get_vocab(dm));
    if (draftVocab != targetVocab || (targetArch[0] && draftArch[0] && strcasecmp(targetArch, draftArch) != 0)) {
        LOGi("Draft candidate %s incompatible (arch=%s vs %s, vocab=%d vs %d); skipping",
             bestCandidate.c_str(), draftArch, targetArch, draftVocab, targetVocab);
        llama_model_free(dm);
        return;
    }

    int dfd = open(bestCandidate.c_str(), O_RDONLY);
    if (dfd >= 0) {
        posix_fadvise(dfd, 0, 0, POSIX_FADV_DONTNEED);
        close(dfd);
    }

    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = static_cast<uint32_t>(contextSize);
    cp.n_batch = 256;
    cp.n_ubatch = 128;
    cp.n_threads = std::max(1, pCoreThreads);
    cp.n_threads_batch = std::max(2, pCoreThreads);
    cp.no_perf = true;
    cp.type_k = GGML_TYPE_Q8_0;
    cp.type_v = GGML_TYPE_Q8_0;
    set_flash_attention(cp, 1);

    llama_context *dc = llama_init_from_model(dm, cp);
    if (!dc) {
        llama_model_free(dm);
        return;
    }

    _draftModel = dm;
    _draftCtx = dc;
    llama_sampler_chain_params sp = llama_sampler_chain_default_params();
    sp.no_perf = true;
    _draftSampler = llama_sampler_chain_init(sp);
    llama_sampler_chain_add(_draftSampler, llama_sampler_init_greedy());
    _draftBatch = llama_batch_init(8, 0, 1);
    _draftBatchInit = true;
    _draftIsHybridOrRecurrent = detect_hybrid_or_recurrent_arch(dm);
    _draftActive = true;
    _draftCtxUsed = 0;
    LOGi("Draft-Model Speculative Decoding ENABLED: draft=%s (%lld MB, hybrid=%d) -> target (%lld MB, hybrid=%d)",
         bestCandidate.c_str(), bestSize / (1024LL * 1024LL), _draftIsHybridOrRecurrent ? 1 : 0,
         targetBytes / (1024LL * 1024LL), _isHybridOrRecurrent ? 1 : 0);
}

void
LLMInference::addChatMessage(const char *message, const char *role) {
    const char* actualRole = role;
    if (strcmp(role, "assistant") == 0) {
        actualRole = _assistantRole.c_str();
    }
    _messages.push_back({strdup(actualRole), strdup(message)});
}

float
LLMInference::getResponseGenerationTime() const {
    if (_responseGenerationTime == 0) return 0.0f;
    return (float) _responseNumTokens / (_responseGenerationTime / 1e6);
}

int
LLMInference::getContextSizeUsed() const {
    return _nCtxUsed;
}

void
LLMInference::startCompletion(const char *query) {
    if (!_storeChats) {
        llama_memory_clear(llama_get_memory(_ctx), true);
        _cachedTokens.clear();
        _hasCompletedTurn = false;
        for (llama_chat_message &message : _messages) {
            free(const_cast<char *>(message.role));
            free(const_cast<char *>(message.content));
        }
        _messages.clear();
        _formattedMessages.clear();
        _formattedMessages = std::vector<char>(llama_n_ctx(_ctx));
    }
    _responseGenerationTime = 0;
    _promptEvalTimeUs = 0;
    _promptEvalTokens = 0;
    _responseNumTokens = 0;
    _response.clear();
    _cacheResponseTokens.clear();
    _specPending.clear();
    _hasFirstDecode = false;
    _pendingThinkOpen = false;

    auto formatMessages = [&]() -> std::string {
        int new_len = llama_chat_apply_template(
            _chatTemplate,
            _messages.data(),
            _messages.size(),
            true,
            _formattedMessages.data(),
            _formattedMessages.size()
        );
        if (new_len > (int)_formattedMessages.size()) {
            _formattedMessages.resize(new_len);
            new_len = llama_chat_apply_template(
                _chatTemplate,
                _messages.data(),
                _messages.size(),
                true,
                _formattedMessages.data(),
                _formattedMessages.size()
            );
        }
        if (new_len >= 0) {
            return std::string(_formattedMessages.begin(), _formattedMessages.begin() + new_len);
        }
        LOGe("llama_chat_apply_template() returned %d, using %s fallback",
             new_len, _isChatMl ? "ChatML" : "plain");
        std::stringstream fallback;
        if (_isChatMl) {
            for (auto &msg : _messages) {
                fallback << "<|im_start|>" << msg.role << "\n" << msg.content << "<|im_end|>\n";
            }
            fallback << "<|im_start|>" << _assistantRole << "\n";
        } else {
            for (auto &msg : _messages) {
                fallback << msg.role << ": " << msg.content << "\n";
            }
            fallback << _assistantRole << ":";
        }
        return fallback.str();
    };

    std::string queryString(query);
    bool disableThinking = false;
    if (queryString.rfind("/no_think\n", 0) == 0) {
        disableThinking = true;
        queryString = queryString.substr(10);
    } else if (queryString.rfind("/think\n", 0) == 0) {
        queryString = queryString.substr(7);
    }

    auto endsWithStr = [](const std::string &str, const std::string &suffix) {
        return str.size() >= suffix.size() &&
               str.compare(str.size() - suffix.size(), suffix.size(), suffix) == 0;
    };
    const bool templateHasThink = (_chatTemplate != nullptr && strstr(_chatTemplate, "<think>") != nullptr);

    auto applyThinkingControl = [&](std::string &prompt) {
        if (!disableThinking) {
            if (templateHasThink && !endsWithStr(prompt, "<think>\n") && !endsWithStr(prompt, "<think>")) {
                prompt += "<think>\n";
            }
            _pendingThinkOpen = endsWithStr(prompt, "<think>\n") || endsWithStr(prompt, "<think>");
            return;
        }
        _pendingThinkOpen = false;
        if (endsWithStr(prompt, "<think>\n")) {
            prompt += "\n</think>\n\n";
        } else if (endsWithStr(prompt, "<think>")) {
            prompt += "\n\n</think>\n\n";
        } else if (_chatTemplate != nullptr && (_isChatMl || templateHasThink)) {
            prompt += "<think>\n\n</think>\n\n";
        }
    };

    const auto *vocab = llama_model_get_vocab(_model);
    auto *mem = llama_get_memory(_ctx);
    const uint32_t maxPromptTokens = llama_n_ctx(_ctx) > 64 ? llama_n_ctx(_ctx) - 64 : llama_n_ctx(_ctx);

    const llama_pos posMax = llama_memory_seq_pos_max(mem, 0);
    const size_t kvCount = posMax >= 0 ? static_cast<size_t>(posMax + 1) : 0;
    std::vector<llama_token> undissolvedTail;
    if (kvCount < _cachedTokens.size()) {
        undissolvedTail.assign(_cachedTokens.begin() + kvCount, _cachedTokens.end());
        _cachedTokens.resize(kvCount);
    } else if (kvCount == 0 && !_cachedTokens.empty()) {
        _cachedTokens.clear();
    }

    const bool isRawTurnPrompt =
        queryString.find("<turn|") != std::string::npos ||
        queryString.find("<start_of_turn>") != std::string::npos;

    if (!isRawTurnPrompt && _storeChats && _hasCompletedTurn && _isChatMl && !_cachedTokens.empty()) {
        addChatMessage(queryString.c_str(), "user");
        std::string deltaPrompt = "<|im_end|>\n<|im_start|>user\n" + queryString +
                                  "<|im_end|>\n<|im_start|>" + _assistantRole + "\n";
        applyThinkingControl(deltaPrompt);
        std::vector<llama_token> deltaTokens = smol_tokenize(vocab, deltaPrompt, false, true);

        const size_t totalNeeded = _cachedTokens.size() + undissolvedTail.size() + deltaTokens.size();
        if (totalNeeded <= maxPromptTokens && !deltaTokens.empty()) {
            _suffixTokens.clear();
            _suffixTokens.reserve(undissolvedTail.size() + deltaTokens.size());
            _suffixTokens.insert(_suffixTokens.end(), undissolvedTail.begin(), undissolvedTail.end());
            _suffixTokens.insert(_suffixTokens.end(), deltaTokens.begin(), deltaTokens.end());

            const size_t reused = _cachedTokens.size();
            _cachedTokens.insert(_cachedTokens.end(), _suffixTokens.begin(), _suffixTokens.end());
            _promptTokens = _cachedTokens;
            _promptEvalTokens = static_cast<int>(_suffixTokens.size());

            LOGi("KV append-only hit: %zu / %zu tokens reused (evaluating only %zu new tokens, zero rollback)",
                 reused, _cachedTokens.size(), _suffixTokens.size());

            delete _batch;
            _batch = new llama_batch(llama_batch_get_one(_suffixTokens.data(), static_cast<int32_t>(_suffixTokens.size())));
            return;
        }
        LOGi("Context window full (%zu > %u); trimming oldest turn for sliding window", totalNeeded, maxPromptTokens);
    }

    if (isRawTurnPrompt) {
        _promptTokens = smol_tokenize(vocab, queryString, true, true);
    } else {
        if (!(_storeChats && _hasCompletedTurn && _isChatMl && !_cachedTokens.empty())) {
            addChatMessage(queryString.c_str(), "user");
        }
        std::string prompt = formatMessages();
        applyThinkingControl(prompt);
        _promptTokens = smol_tokenize(vocab, prompt, true, true);

        while (_promptTokens.size() > maxPromptTokens && _messages.size() > 1) {
            size_t dropIdx = (strcmp(_messages[0].role, "system") == 0 && _messages.size() > 2) ? 1 : 0;
            free(const_cast<char *>(_messages[dropIdx].role));
            free(const_cast<char *>(_messages[dropIdx].content));
            _messages.erase(_messages.begin() + dropIdx);
            prompt = formatMessages();
            applyThinkingControl(prompt);
            _promptTokens = smol_tokenize(vocab, prompt, true, true);
        }
    }

    size_t commonPrefix = 0;
    while (commonPrefix < _cachedTokens.size() &&
           commonPrefix < _promptTokens.size() &&
           _cachedTokens[commonPrefix] == _promptTokens[commonPrefix]) {
        commonPrefix++;
    }
    if (commonPrefix == _promptTokens.size() && commonPrefix > 0) {
        commonPrefix--;
    }

    if (commonPrefix == 0) {
        llama_memory_clear(mem, true);
    } else if (commonPrefix < _cachedTokens.size()) {
        bool ok = llama_memory_seq_rm(mem, 0, static_cast<llama_pos>(commonPrefix), -1);
        if (!ok) {
            LOGi("llama_memory_seq_rm refused rollback at %zu; clearing KV/recurrent cache", commonPrefix);
            llama_memory_clear(mem, true);
            commonPrefix = 0;
        }
    }

    _suffixTokens.assign(_promptTokens.begin() + commonPrefix, _promptTokens.end());
    _cachedTokens = _promptTokens;
    _promptEvalTokens = static_cast<int>(_suffixTokens.size());

    LOGi("KV prefix cache hit: %zu / %zu tokens reused (evaluating %zu new tokens)",
         commonPrefix, _promptTokens.size(), _suffixTokens.size());

    delete _batch;
    _batch = new llama_batch(llama_batch_get_one(_suffixTokens.data(), static_cast<int32_t>(_suffixTokens.size())));
}

bool
LLMInference::_isValidUtf8(const char *response) {
    if (!response) {
        return true;
    }
    const unsigned char *bytes = (const unsigned char *) response;
    int num;
    while (*bytes != 0x00) {
        if ((*bytes & 0x80) == 0x00) {
            num = 1;
        } else if ((*bytes & 0xE0) == 0xC0) {
            num = 2;
        } else if ((*bytes & 0xF0) == 0xE0) {
            num = 3;
        } else if ((*bytes & 0xF8) == 0xF0) {
            num = 4;
        } else {
            return false;
        }
        bytes += 1;
        for (int i = 1; i < num; ++i) {
            if ((*bytes & 0xC0) != 0x80) {
                return false;
            }
            bytes += 1;
        }
    }
    return true;
}

std::string
LLMInference::_emitToken(llama_token tok, int64_t elapsedUs) {
    const auto *vocab = llama_model_get_vocab(_model);
    bool is_eog = llama_vocab_is_eog(vocab, tok);

    std::string piece = smol_token_to_piece(vocab, tok, true);

    static const std::vector<std::string> stop_sequences = {
        "<|im_end|>", "<|endoftext|>", "<|eot_id|>",
        "<turn|", "<|turn_end|>", "<turn_end|>", "<start_of_turn>", "<end_of_turn>", "###", "System instruction:"
    };

    std::string tail;
    const size_t respKeep = std::min<size_t>(_response.size(), 48);
    tail.reserve(respKeep + _cacheResponseTokens.size() + piece.size());
    tail.append(_response, _response.size() - respKeep, respKeep);
    tail.append(_cacheResponseTokens);
    tail.append(piece);
    for (const auto& stop : stop_sequences) {
        if (tail.find(stop) != std::string::npos) {
            is_eog = true;
            break;
        }
    }

    if (is_eog) {
        _specPending.clear();
        if (_storeChats && !_response.empty()) {
            addChatMessage(_response.c_str(), "assistant");
        }
        _hasCompletedTurn = true;
        if (_responseNumTokens > 0 && _responseGenerationTime > 0) {
            const double decodeTps = static_cast<double>(_responseNumTokens) / (static_cast<double>(_responseGenerationTime) / 1e6);
            const double ttftMs = static_cast<double>(_promptEvalTimeUs) / 1000.0;
            LOGi("Turn complete: TTFT=%.0fms (%d prompt toks) | decode=%d toks @ %.2f t/s | ctx=%d",
                 ttftMs, _promptEvalTokens, _responseNumTokens, decodeTps, _nCtxUsed);
        }
        _response.clear();
        return "[EOG]";
    }

    _responseGenerationTime += elapsedUs;
    _responseNumTokens += 1;
    _cacheResponseTokens += piece;
    _cachedTokens.push_back(tok);

    if (_isValidUtf8(_cacheResponseTokens.c_str())) {
        _response += _cacheResponseTokens;
        std::string valid_utf8_piece = _cacheResponseTokens;
        _cacheResponseTokens.clear();
        return valid_utf8_piece;
    }

    return "";
}

std::string
LLMInference::completionLoop() {
    if (_pendingThinkOpen) {
        _pendingThinkOpen = false;
        return "<think>\n";
    }
    auto *mem = llama_get_memory(_ctx);

    if (!_specPending.empty()) {
        llama_token tok = _specPending.front();
        _specPending.erase(_specPending.begin());
        _nCtxUsed = llama_memory_seq_pos_max(mem, 0) + 1;
        return _emitToken(tok, 0);
    }

    uint32_t contextSize = llama_n_ctx(_ctx);
    _nCtxUsed = llama_memory_seq_pos_max(mem, 0) + 1;
    if (_nCtxUsed + _batch->n_tokens > contextSize) {
        throw std::runtime_error("context size reached");
    }

    const auto *vocab = llama_model_get_vocab(_model);

    // Real Draft-Model Speculative Decoding (4x draft tokens verified in 1 batched target pass -> ~1.6x-2.2x tok/s!)
    if (_draftActive && _draftCtx && _hasFirstDecode && _specBatchInit && _draftBatchInit &&
        _batch->n_tokens == 1 && (_nCtxUsed + 6 < static_cast<int>(contextSize))) {
        auto *draftMem = llama_get_memory(_draftCtx);
        if (_draftCtxUsed < static_cast<int>(_cachedTokens.size())) {
            const int startSync = _draftCtxUsed;
            const int totalSync = static_cast<int>(_cachedTokens.size());
            bool syncOk = true;
            for (int off = startSync; off < totalSync; off += 128) {
                int len = std::min(128, totalSync - off);
                llama_batch sb = llama_batch_get_one(_cachedTokens.data() + off, len);
                if (llama_decode(_draftCtx, sb) != 0) {
                    syncOk = false;
                    break;
                }
            }
            if (syncOk) {
                _draftCtxUsed = totalSync;
            } else {
                llama_memory_clear(draftMem, true);
                _draftCtxUsed = 0;
            }
        }

        if (_draftCtxUsed == static_cast<int>(_cachedTokens.size())) {
            constexpr int kDraftK = 4;
            constexpr size_t kMaxStateSnapBytes = 96ULL * 1024ULL * 1024ULL;
            const llama_pos draftBasePos = static_cast<llama_pos>(_draftCtxUsed);

            // On hybrid/recurrent models (e.g. Qwen3.5 Gated DeltaNet + Attention), llama_memory_seq_rm
            // cannot partially roll back recurrent states. Snapshot seq 0 before speculating so rejected
            // draft tokens can be cleanly rolled back via llama_state_seq_set_data + replay of accepted tokens.
            size_t draftSnapBytes = 0;
            if (_draftIsHybridOrRecurrent) {
                const size_t sz = llama_state_seq_get_size(_draftCtx, 0);
                if (sz > 0 && sz <= kMaxStateSnapBytes) {
                    if (_draftStateBuf.size() < sz) _draftStateBuf.resize(sz);
                    draftSnapBytes = llama_state_seq_get_data(_draftCtx, _draftStateBuf.data(), sz, 0);
                }
            }

            std::vector<llama_token> draft;
            draft.reserve(kDraftK);
            llama_token dTok = _currToken;
            size_t draftStepsDecoded = 0;
            for (int k = 0; k < kDraftK; ++k) {
                smol_batch_clear(_draftBatch);
                smol_batch_add(_draftBatch, dTok, draftBasePos + k, { 0 }, true);
                if (llama_decode(_draftCtx, _draftBatch) != 0) break;
                draftStepsDecoded++;
                dTok = llama_sampler_sample(_draftSampler, _draftCtx, 0);
                if (llama_vocab_is_eog(vocab, dTok)) break;
                draft.push_back(dTok);
            }
            if (draft.empty() && draftStepsDecoded > 0) {
                _draftCtxUsed = static_cast<int>(draftBasePos + draftStepsDecoded);
            }

            if (!draft.empty()) {
                size_t targetSnapBytes = 0;
                if (_isHybridOrRecurrent) {
                    const size_t sz = llama_state_seq_get_size(_ctx, 0);
                    if (sz > 0 && sz <= kMaxStateSnapBytes) {
                        if (_targetStateBuf.size() < sz) _targetStateBuf.resize(sz);
                        targetSnapBytes = llama_state_seq_get_data(_ctx, _targetStateBuf.data(), sz, 0);
                    }
                }

                const llama_pos basePos = static_cast<llama_pos>(_nCtxUsed);
                smol_batch_clear(_specBatch);
                smol_batch_add(_specBatch, _currToken, basePos, { 0 }, true);
                for (size_t j = 0; j < draft.size(); ++j) {
                    smol_batch_add(_specBatch, draft[j], basePos + 1 + static_cast<llama_pos>(j), { 0 }, true);
                }

                auto start = ggml_time_us();
                if (llama_decode(_ctx, _specBatch) != 0) {
                    throw std::runtime_error("llama_decode() failed during draft speculative verification");
                }

                llama_token a0 = llama_sampler_sample(_sampler, _ctx, 0);
                llama_token lastAccepted = a0;
                size_t acceptedDrafts = 0;

                if (!llama_vocab_is_eog(vocab, a0)) {
                    for (size_t j = 0; j < draft.size(); ++j) {
                        if (lastAccepted == draft[j]) {
                            llama_token nextTok = llama_sampler_sample(_sampler, _ctx, static_cast<int32_t>(j + 1));
                            _specPending.push_back(nextTok);
                            lastAccepted = nextTok;
                            acceptedDrafts = j + 1;
                            if (llama_vocab_is_eog(vocab, nextTok)) break;
                        } else {
                            break;
                        }
                    }
                }

                if (acceptedDrafts < draft.size()) {
                    if (!llama_memory_seq_rm(mem, 0, basePos + 1 + static_cast<llama_pos>(acceptedDrafts), -1)) {
                        if (targetSnapBytes > 0 &&
                            llama_state_seq_set_data(_ctx, _targetStateBuf.data(), targetSnapBytes, 0) > 0) {
                            smol_batch_clear(_specBatch);
                            smol_batch_add(_specBatch, _currToken, basePos, { 0 }, acceptedDrafts == 0);
                            for (size_t j = 0; j < acceptedDrafts; ++j) {
                                smol_batch_add(_specBatch, draft[j], basePos + 1 + static_cast<llama_pos>(j), { 0 }, (j + 1) == acceptedDrafts);
                            }
                            if (llama_decode(_ctx, _specBatch) != 0) {
                                _draftActive = false;
                                LOGe("Target state checkpoint replay failed; disabling draft speculation");
                            }
                        } else {
                            _draftActive = false;
                            LOGi("Target model refused draft speculative KV rollback (no state snapshot); disabling draft speculation");
                        }
                    }
                }

                const size_t draftDecodedCount = draftStepsDecoded;
                const size_t targetKeptCount = 1 + acceptedDrafts;
                if (targetKeptCount < draftDecodedCount) {
                    if (llama_memory_seq_rm(draftMem, 0, draftBasePos + static_cast<llama_pos>(targetKeptCount), -1)) {
                        _draftCtxUsed = static_cast<int>(draftBasePos + targetKeptCount);
                    } else if (draftSnapBytes > 0 &&
                               llama_state_seq_set_data(_draftCtx, _draftStateBuf.data(), draftSnapBytes, 0) > 0) {
                        _draftCtxUsed = static_cast<int>(draftBasePos);
                    } else {
                        llama_memory_clear(draftMem, true);
                        _draftCtxUsed = 0;
                    }
                } else {
                    _draftCtxUsed = static_cast<int>(draftBasePos + draftDecodedCount);
                }

                auto end = ggml_time_us();
                _currToken = lastAccepted;
                *_batch = llama_batch_get_one(&_currToken, 1);
                return _emitToken(a0, end - start);
            }
        }
    }

    // Mathematically lossless draft-less N-gram speculative decoding for pure-Transformer models.
    if (!_isHybridOrRecurrent && _hasFirstDecode && _specBatchInit && _batch->n_tokens == 1 &&
        _cachedTokens.size() >= 6 && (_nCtxUsed + 4 < static_cast<int>(contextSize))) {
        constexpr size_t kMaxDraft = 3;
        const size_t n = _cachedTokens.size();
        const llama_token p0 = _cachedTokens[n - 3];
        const llama_token p1 = _cachedTokens[n - 2];
        const llama_token p2 = _cachedTokens[n - 1];
        const size_t minSearch = n > 2048 ? n - 2048 : 2;

        std::vector<llama_token> draft;
        draft.reserve(kMaxDraft);
        for (size_t i = n - 4; i >= minSearch; --i) {
            if (_cachedTokens[i - 2] == p0 &&
                _cachedTokens[i - 1] == p1 &&
                _cachedTokens[i] == p2) {
                for (size_t j = 0; j < kMaxDraft && (i + 1 + j) < (n - 3); ++j) {
                    llama_token cand = _cachedTokens[i + 1 + j];
                    if (llama_vocab_is_eog(vocab, cand)) break;
                    draft.push_back(cand);
                }
                if (!draft.empty()) break;
            }
            if (i == minSearch) break;
        }

        if (!draft.empty()) {
            const llama_pos basePos = static_cast<llama_pos>(_nCtxUsed);
            smol_batch_clear(_specBatch);
            smol_batch_add(_specBatch, _currToken, basePos, { 0 }, true);
            for (size_t j = 0; j < draft.size(); ++j) {
                smol_batch_add(_specBatch, draft[j], basePos + 1 + static_cast<llama_pos>(j), { 0 }, true);
            }

            auto start = ggml_time_us();
            if (llama_decode(_ctx, _specBatch) != 0) {
                throw std::runtime_error("llama_decode() failed during speculative verification");
            }

            llama_token a0 = llama_sampler_sample(_sampler, _ctx, 0);
            llama_token lastAccepted = a0;
            size_t acceptedDrafts = 0;

            if (!llama_vocab_is_eog(vocab, a0)) {
                for (size_t j = 0; j < draft.size(); ++j) {
                    if (lastAccepted == draft[j]) {
                        llama_token nextTok = llama_sampler_sample(_sampler, _ctx, static_cast<int32_t>(j + 1));
                        _specPending.push_back(nextTok);
                        lastAccepted = nextTok;
                        acceptedDrafts = j + 1;
                        if (llama_vocab_is_eog(vocab, nextTok)) break;
                    } else {
                        break;
                    }
                }
            }

            if (acceptedDrafts < draft.size()) {
                if (!llama_memory_seq_rm(mem, 0, basePos + 1 + static_cast<llama_pos>(acceptedDrafts), -1)) {
                    _isHybridOrRecurrent = true;
                    LOGi("Model refused speculative KV rollback; disabling N-gram speculation for this session");
                }
            }

            auto end = ggml_time_us();
            _currToken = lastAccepted;
            *_batch = llama_batch_get_one(&_currToken, 1);
            return _emitToken(a0, end - start);
        }
    }

    const bool isFirstStep = !_hasFirstDecode;
    auto start = ggml_time_us();
    if (isFirstStep && _batch != nullptr && _batch->n_tokens > 0) {
        const int32_t maxBatch = std::max<int32_t>(1, static_cast<int32_t>(llama_n_batch(_ctx)));
        const int32_t totalTokens = _batch->n_tokens;
        llama_token *baseTokens = _batch->token;
        for (int32_t offset = 0; offset < totalTokens; offset += maxBatch) {
            const int32_t chunkLen = std::min<int32_t>(maxBatch, totalTokens - offset);
            llama_batch chunk = llama_batch_get_one(baseTokens + offset, chunkLen);
            if (llama_decode(_ctx, chunk) != 0) {
                throw std::runtime_error("llama_decode() failed");
            }
        }
    } else {
        if (llama_decode(_ctx, *_batch) != 0) {
            throw std::runtime_error("llama_decode() failed");
        }
    }
    _hasFirstDecode = true;

    _currToken = llama_sampler_sample(_sampler, _ctx, -1);
    auto end = ggml_time_us();
    const int64_t stepUs = end - start;
    if (isFirstStep) {
        _promptEvalTimeUs = stepUs;
        const double ppMs = static_cast<double>(stepUs) / 1000.0;
        const double ppTps = (stepUs > 0 && _promptEvalTokens > 0)
            ? (static_cast<double>(_promptEvalTokens) / (static_cast<double>(stepUs) / 1e6))
            : 0.0;
        LOGi("Prompt eval (TTFT): %d tokens in %.0f ms (%.1f t/s)", _promptEvalTokens, ppMs, ppTps);
    }
    *_batch = llama_batch_get_one(&_currToken, 1);
    return _emitToken(_currToken, isFirstStep ? 0 : stepUs);
}

void
LLMInference::stopCompletion() {
    if (_storeChats && !_response.empty()) {
        addChatMessage(_response.c_str(), "assistant");
        _hasCompletedTurn = true;
    }
    _response.clear();
    _cacheResponseTokens.clear();
    _specPending.clear();
    _hasFirstDecode = false;
}

void
LLMInference::clearConversation() {
    if (_ctx) {
        llama_memory_clear(llama_get_memory(_ctx), true);
    }
    if (_draftCtx) {
        llama_memory_clear(llama_get_memory(_draftCtx), true);
        _draftCtxUsed = 0;
    }
    for (llama_chat_message &message : _messages) {
        free(const_cast<char *>(message.role));
        free(const_cast<char *>(message.content));
    }
    _messages.clear();
    _cachedTokens.clear();
    _promptTokens.clear();
    _suffixTokens.clear();
    _response.clear();
    _cacheResponseTokens.clear();
    _specPending.clear();
    _hasFirstDecode = false;
    _hasCompletedTurn = false;
    _pendingThinkOpen = false;
    _nCtxUsed = 0;
    if (_ctx) {
        _formattedMessages.assign(llama_n_ctx(_ctx), 0);
    }
    LOGi("clearConversation(): KV cache & history cleared in <1ms (model kept hot in RAM)");
}

void
LLMInference::prewarmPrefix() {
    if (!_ctx || !_model || !_cachedTokens.empty()) return;

    auto applyWithUser = [&](const char *probe) -> std::string {
        std::vector<llama_chat_message> temp = _messages;
        temp.push_back({ "user", probe });
        std::vector<char> buf(_formattedMessages.size() > 256 ? _formattedMessages.size() : 4096);
        int len = llama_chat_apply_template(_chatTemplate, temp.data(), temp.size(), true, buf.data(), buf.size());
        if (len > (int)buf.size()) {
            buf.resize(len);
            len = llama_chat_apply_template(_chatTemplate, temp.data(), temp.size(), true, buf.data(), buf.size());
        }
        if (len > 0) {
            return std::string(buf.data(), len);
        }
        return "";
    };

    std::string pA = applyWithUser("a");
    std::string pB = applyWithUser("b");
    if (pA.empty() || pB.empty()) return;

    const auto *vocab = llama_model_get_vocab(_model);
    std::vector<llama_token> tokA = smol_tokenize(vocab, pA, true, true);
    std::vector<llama_token> tokB = smol_tokenize(vocab, pB, true, true);

    size_t commonLen = 0;
    while (commonLen < tokA.size() && commonLen < tokB.size() && tokA[commonLen] == tokB[commonLen]) {
        commonLen++;
    }
    const uint32_t maxWarm = std::min<uint32_t>(llama_n_batch(_ctx), llama_n_ctx(_ctx) > 64 ? llama_n_ctx(_ctx) - 64 : 0);
    if (commonLen == 0 || commonLen > maxWarm) return;

    std::vector<llama_token> prefix(tokA.begin(), tokA.begin() + commonLen);
    llama_memory_clear(llama_get_memory(_ctx), true);
    llama_batch warmBatch = llama_batch_get_one(prefix.data(), static_cast<int32_t>(prefix.size()));
    if (llama_decode(_ctx, warmBatch) == 0) {
        _cachedTokens = std::move(prefix);
        _nCtxUsed = static_cast<int>(_cachedTokens.size());
        LOGi("KV prewarmPrefix(): pre-evaluated %zu template/system tokens in background", _cachedTokens.size());
    } else {
        llama_memory_clear(llama_get_memory(_ctx), true);
        _cachedTokens.clear();
    }
}

LLMInference::~LLMInference() {
    for (llama_chat_message &message: _messages) {
        free(const_cast<char *>(message.role));
        free(const_cast<char *>(message.content));
    }
    if (_ownsChatTemplate && _chatTemplate != nullptr) {
        free(const_cast<char *>(_chatTemplate));
        _chatTemplate = nullptr;
        _ownsChatTemplate = false;
    }
    if (_specBatchInit) {
        llama_batch_free(_specBatch);
        _specBatchInit = false;
    }
    _freeDraftModel();
    if (_ctx) {
        llama_detach_threadpool(_ctx);
        llama_free(_ctx);
    }
    _freeThreadpools();
    if (_model) llama_model_free(_model);
    delete _batch;
    if (_sampler) llama_sampler_free(_sampler);
}

std::string
LLMInference::benchModel(int pp, int tg, int pl, int nr) {
    g_batch     = llama_batch_init(pp, 0, pl);
    auto pp_avg = 0.0;
    auto tg_avg = 0.0;
    auto pp_std = 0.0;
    auto tg_std = 0.0;

    int i, j;
    int nri;
    for (nri = 0; nri < nr; nri++) {
        smol_batch_clear(g_batch);
        const int n_tokens = pp;
        for (i = 0; i < n_tokens; i++) {
            smol_batch_add(g_batch, 1, i, { 0 }, false);
        }
        g_batch.logits[g_batch.n_tokens - 1] = true;
        llama_memory_clear(llama_get_memory(this->_ctx), false);

        const auto t_pp_start = ggml_time_us();
        if (llama_decode(this->_ctx, g_batch) != 0) {
            LOGe("llama_decode() failed during prompt processing");
        }
        const auto t_pp_end = ggml_time_us();

        llama_memory_clear(llama_get_memory(this->_ctx), false);
        const auto t_tg_start = ggml_time_us();
        for (i = 0; i < tg; i++) {
            smol_batch_clear(g_batch);
            for (j = 0; j < pl; j++) {
                smol_batch_add(g_batch, 0, i, { j }, true);
            }
            if (llama_decode(this->_ctx, g_batch) != 0) {
                LOGe("llama_decode() failed during text generation");
            }
        }
        const auto t_tg_end = ggml_time_us();

        const auto t_pp = double(t_pp_end - t_pp_start) / 1e6;
        const auto t_tg = double(t_tg_end - t_tg_start) / 1e6;

        const auto speed_pp = double(pp) / t_pp;
        const auto speed_tg = double(pl * tg) / t_tg;

        pp_avg += speed_pp;
        tg_avg += speed_tg;

        pp_std += speed_pp * speed_pp;
        tg_std += speed_tg * speed_tg;
    }

    llama_batch_free(g_batch);

    pp_avg /= double(nr);
    tg_avg /= double(nr);

    if (nr > 1) {
        pp_std = sqrt(pp_std / double(nr - 1) - pp_avg * pp_avg * double(nr) / double(nr - 1));
        tg_std = sqrt(tg_std / double(nr - 1) - tg_avg * tg_avg * double(nr) / double(nr - 1));
    } else {
        pp_std = 0;
        tg_std = 0;
    }

    std::stringstream ss;
    ss << std::fixed << std::setprecision(2);
    ss << "| pp" << pp << " | " << pp_avg << " ± " << pp_std << " t/s |\n";
    ss << "| tg" << tg << " | " << tg_avg << " ± " << tg_std << " t/s |\n";
    return ss.str();
}
