#include "embedder.h"

#include "common.h"
#include "llama-cpp.h"

#include <algorithm>
#include <cmath>
#include <stdexcept>

namespace tinyllama {

namespace {
// Passages are far shorter. A model made for longer texts would only take more memory.
constexpr int MAX_TOKENS = 512;
}  // namespace

struct Embedder::Impl {
    llama_model_ptr     model;
    llama_context_ptr   ctx;
    const llama_vocab * vocab = nullptr;
    common_batch        batch;
    int                 max_tokens = MAX_TOKENS;

    void init(const std::string & path, int n_threads) {
        llama_model_params model_params = llama_model_default_params();
        model_params.n_gpu_layers      = 0;
        model_params.progress_callback = [](float, void *) { return true; };
        model.reset(llama_model_load_from_file(path.c_str(), model_params));
        if (!model) throw std::runtime_error("llama.cpp could not read this embedding model");
        if (llama_model_has_encoder(model.get()) && llama_model_has_decoder(model.get())) {
            throw std::runtime_error("this kind of model cannot compare texts");
        }
        vocab      = llama_model_get_vocab(model.get());
        max_tokens = std::min(MAX_TOKENS, (int) llama_model_n_ctx_train(model.get()));

        llama_context_params params = llama_context_default_params();
        params.embeddings      = true;
        // A model that reads the whole text at once needs all of it in one step.
        params.n_ctx           = max_tokens;
        params.n_batch         = max_tokens;
        params.n_ubatch        = max_tokens;
        params.n_threads       = n_threads;
        params.n_threads_batch = n_threads;
        params.no_perf         = true;
        ctx.reset(llama_init_from_model(model.get(), params));
        if (ctx && llama_pooling_type(ctx.get()) == LLAMA_POOLING_TYPE_NONE) {
            // The file does not say how to turn words into one vector; the average is the usual way.
            params.pooling_type = LLAMA_POOLING_TYPE_MEAN;
            ctx.reset(llama_init_from_model(model.get(), params));
        }
        if (!ctx) throw std::runtime_error("not enough memory for the embedding model");
        if (llama_pooling_type(ctx.get()) == LLAMA_POOLING_TYPE_RANK) {
            throw std::runtime_error("this model sorts texts, it does not turn them into vectors");
        }
        batch = common_batch(ctx.get());
    }

    std::vector<float> embed(const std::string & text) {
        llama_tokens tokens = common_tokenize(vocab, text, /*add_special*/ true, /*parse_special*/ false);
        if (tokens.empty()) tokens = common_tokenize(vocab, " ", true, false);
        if ((int) tokens.size() > max_tokens) {
            // Keep the closing token: some models read the meaning from it.
            const llama_token last = tokens.back();
            tokens.resize(max_tokens);
            tokens.back() = last;
        }
        llama_memory_clear(llama_get_memory(ctx.get()), true);
        batch.clear();
        for (size_t i = 0; i < tokens.size(); i++) batch.add(tokens[i], i, 0, true);
        if (llama_process(ctx.get(), LLAMA_PROCESS_TYPE_DECODE, batch.get()) != 0) {
            throw std::runtime_error("the embedding model could not read a text");
        }
        const float * out = llama_get_embeddings_seq(ctx.get(), 0);
        if (!out) throw std::runtime_error("the embedding model gave no result");
        std::vector<float> vector(llama_model_n_embd_out(model.get()));
        common_embd_normalize(out, vector.data(), vector.size(), 2);
        return vector;
    }
};

Embedder::Embedder(std::unique_ptr<Impl> impl) : impl_(std::move(impl)) {}
Embedder::~Embedder() = default;

std::unique_ptr<Embedder> Embedder::load(const std::string & path, int n_threads) {
    auto impl = std::make_unique<Impl>();
    impl->init(path, n_threads);
    return std::unique_ptr<Embedder>(new Embedder(std::move(impl)));
}

int Embedder::dimensions() const { return llama_model_n_embd_out(impl_->model.get()); }

std::vector<std::vector<float>> Embedder::embed(const std::vector<std::string> & texts) {
    std::vector<std::vector<float>> out;
    out.reserve(texts.size());
    for (const auto & text : texts) {
        if (stopped_.load()) break;
        out.push_back(impl_->embed(text));
    }
    return out;
}

}  // namespace tinyllama
