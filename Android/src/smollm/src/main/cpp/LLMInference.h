#ifndef LLMINFERENCE_H
#define LLMINFERENCE_H

#include "llama.h"
#include "ggml.h"
#include "ggml-cpu.h"
#include <cstdint>
#include <string>
#include <vector>

class LLMInference {
public:
    void loadModel(const char *model_path, float minP, float temperature, float topP, int topK,
                   float repeatPenalty, bool storeChats, long contextSize, const char *chatTemplate,
                   int nThreads, bool useMmap, bool useMlock, bool useGpu = true,
                   const char *kvCacheType = "turbo3");
    void addChatMessage(const char *message, const char *role);
    float getResponseGenerationTime() const;
    int getContextSizeUsed() const;
    void startCompletion(const char *query);
    std::string completionLoop();
    void stopCompletion();
    void prewarmPrefix();
    void clearConversation();
    std::string benchModel(int pp, int tg, int pl, int nr);
    ~LLMInference();

private:
    llama_model *_model = nullptr;
    llama_context *_ctx = nullptr;
    llama_sampler *_sampler = nullptr;
    llama_batch *_batch = nullptr;

    // Big-core P-core pinned decode threadpool + multi-core prefill threadpool
    ggml_threadpool_t _tpDecode = nullptr;
    ggml_threadpool_t _tpBatch = nullptr;

    // Auto-detected Draft-Model Speculative Decoding (e.g. Qwen3.5-0.8B drafting for Qwen3.5-4B)
    llama_model *_draftModel = nullptr;
    llama_context *_draftCtx = nullptr;
    llama_sampler *_draftSampler = nullptr;
    llama_batch _draftBatch{};
    bool _draftBatchInit = false;
    bool _draftActive = false;
    bool _draftIsHybridOrRecurrent = false;
    int _draftCtxUsed = 0;
    std::vector<uint8_t> _targetStateBuf;
    std::vector<uint8_t> _draftStateBuf;

    llama_token _currToken = 0;

    std::vector<llama_chat_message> _messages;
    std::vector<char> _formattedMessages;
    std::vector<llama_token> _promptTokens;
    std::vector<llama_token> _suffixTokens;
    std::vector<llama_token> _cachedTokens;
    std::string _response;
    std::string _cacheResponseTokens;
    const char *_chatTemplate = nullptr;
    bool _ownsChatTemplate = false;
    bool _storeChats = true;
    bool _isChatMl = false;
    bool _isHybridOrRecurrent = false;
    bool _hasCompletedTurn = false;
    std::string _assistantRole = "assistant";

    int64_t _responseGenerationTime = 0;
    int64_t _promptEvalTimeUs = 0;
    int _promptEvalTokens = 0;
    int _responseNumTokens = 0;
    int _nCtxUsed = 0;

    llama_batch g_batch{};

    // Lossless draft-less N-gram speculative decoding state (disabled automatically on hybrid/recurrent models)
    std::vector<llama_token> _specPending;
    llama_batch _specBatch{};
    bool _specBatchInit = false;
    bool _hasFirstDecode = false;
    bool _pendingThinkOpen = false;

    std::string _emitToken(llama_token tok, int64_t elapsedUs);
    static bool _isValidUtf8(const char *response);
    void _freeThreadpools();
    void _freeDraftModel();
    void _tryLoadDraftModel(const char *targetPath, long contextSize, int pCoreThreads);
};

#endif // LLMINFERENCE_H
