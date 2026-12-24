#include "scorer.h"

#include "common.h"
#include "llama-cpp.h"

#include <algorithm>
#include <stdexcept>

namespace tinyllama {

struct Scorer::Impl {
    llama_model_ptr   model;
    llama_context_ptr ctx;
    common_batch      batch;
    int               n_vocab = 0;
    std::vector<std::vector<int32_t>> remembered;  // what each sequence has read

    void init(const std::string & path, int n_threads) {
        llama_model_params model_params = llama_model_default_params();
        model_params.n_gpu_layers       = 0;
        model_params.progress_callback  = [](float, void *) { return true; };
        model.reset(llama_model_load_from_file(path.c_str(), model_params));
        if (!model) throw std::runtime_error("llama.cpp could not read this model");
        n_vocab = llama_vocab_n_tokens(llama_model_get_vocab(model.get()));

        llama_context_params params = llama_context_default_params();
        params.n_seq_max       = MAX_ROWS;
        params.n_ctx           = MAX_ROWS * MAX_TOKENS;
        params.n_batch         = MAX_ROWS * MAX_TOKENS;
        params.n_ubatch        = 512;
        params.kv_unified      = false;  // rows share nothing
        params.n_threads       = n_threads;
        params.n_threads_batch = n_threads;
        params.no_perf         = true;
        ctx.reset(llama_init_from_model(model.get(), params));
        if (!ctx) throw std::runtime_error("not enough memory for this model");
        batch = common_batch(ctx.get());
        remembered.resize(MAX_ROWS);
    }

    void check(const std::vector<int32_t> & tokens) const {
        for (const int32_t token : tokens) if (token < 0 || token >= n_vocab) throw std::runtime_error("a token is not in this model");
    }

    // Reads up to MAX_ROWS rows, each in its own sequence.
    void score(const std::vector<int32_t> * rows, size_t count, const std::vector<int32_t> & wanted, std::vector<std::vector<float>> & out) {
        batch.clear();
        std::vector<int> last(count);
        int added = 0;
        for (size_t seq = 0; seq < count; seq++) {
            const auto & row  = rows[seq];
            auto &       seen = remembered[seq];
            // Models with a running state can only go on, never back.
            const bool goes_on = !seen.empty() && row.size() > seen.size() && std::equal(seen.begin(), seen.end(), row.begin());
            size_t from = goes_on ? seen.size() : 0;
            if (!goes_on) llama_memory_seq_rm(llama_get_memory(ctx.get()), seq, -1, -1);
            seen.clear();  // until it is read without an error
            for (; from < row.size(); from++, added++) batch.add(row[from], from, seq, from + 1 == row.size());
            last[seq] = added - 1;
        }
        if (llama_process(ctx.get(), LLAMA_PROCESS_TYPE_DECODE, batch.get()) != 0) {
            llama_memory_clear(llama_get_memory(ctx.get()), true);
            for (auto & seen : remembered) seen.clear();
            throw std::runtime_error("the model could not read a row");
        }
        for (size_t seq = 0; seq < count; seq++) {
            const float * logits = llama_get_logits_ith(ctx.get(), last[seq]);
            if (!logits) throw std::runtime_error("the model gave no result");
            std::vector<float> values;
            values.reserve(wanted.size());
            for (const int32_t token : wanted) values.push_back(logits[token]);
            out.push_back(std::move(values));
            remembered[seq] = rows[seq];
        }
    }
};

Scorer::Scorer(std::unique_ptr<Impl> impl) : impl_(std::move(impl)) {}
Scorer::~Scorer() = default;

std::unique_ptr<Scorer> Scorer::load(const std::string & path, int n_threads) {
    auto impl = std::make_unique<Impl>();
    impl->init(path, n_threads);
    return std::unique_ptr<Scorer>(new Scorer(std::move(impl)));
}

std::vector<std::vector<float>> Scorer::score(const std::vector<std::vector<int32_t>> & rows, const std::vector<int32_t> & wanted) {
    impl_->check(wanted);
    for (const auto & row : rows) {
        if (row.empty() || row.size() > MAX_TOKENS) throw std::runtime_error("a row has too few or too many tokens");
        impl_->check(row);
    }
    std::vector<std::vector<float>> out;
    out.reserve(rows.size());
    for (size_t at = 0; at < rows.size() && !stopped_.load(); at += MAX_ROWS) {
        impl_->score(rows.data() + at, std::min<size_t>(MAX_ROWS, rows.size() - at), wanted, out);
    }
    return out;
}

}  // namespace tinyllama
