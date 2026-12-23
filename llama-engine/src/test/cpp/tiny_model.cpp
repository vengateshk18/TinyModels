#include "tiny_model.h"

#include "ggml-backend.h"
#include "ggml-cpp.h"
#include "ggml.h"
#include "gguf.h"
#include "llama-cpp.h"

#include <functional>
#include <random>
#include <stdexcept>
#include <vector>

namespace {

std::string utf8(uint32_t cp) {
    if (cp < 0x80) return std::string(1, (char) cp);
    return {(char) (0xC0 | (cp >> 6)), (char) (0x80 | (cp & 0x3F))};
}

// GPT-2's printable stand-in for each byte.
std::vector<std::string> byte_tokens() {
    std::vector<std::string> out(256);
    uint32_t next = 256;
    for (int b = 0; b < 256; b++) {
        const bool printable = (b >= '!' && b <= '~') || (b >= 0xA1 && b <= 0xAC) || b >= 0xAE;
        out[b] = utf8(printable ? b : next++);
    }
    return out;
}

void fill(ggml_tensor * t, void *) {
    std::mt19937 gen((uint32_t) std::hash<std::string>{}(t->name));
    std::normal_distribution<float> dist(0.0f, 0.2f);
    std::vector<float> values(ggml_nelements(t));
    for (float & v : values) v = dist(gen);
    if (std::string(t->name).find("rope_freqs") != std::string::npos) {
        for (float & v : values) v = 1.0f + std::abs(v);
    }
    ggml_backend_tensor_set(t, values.data(), 0, ggml_nbytes(t));
}

}  // namespace

void write_tiny_model(const std::string & arch, const std::string & chat_template, const std::string & path) {
    gguf_context_ptr meta(gguf_init_empty());
    gguf_context * g = meta.get();
    const auto key = [&](const char * name) { return arch + "." + name; };
    const auto u32 = [&](const char * name, uint32_t v) { gguf_set_val_u32(g, key(name).c_str(), v); };
    const auto f32 = [&](const char * name, float v) { gguf_set_val_f32(g, key(name).c_str(), v); };
    const auto arr = [&](const char * name, std::vector<uint32_t> v) {
        gguf_set_arr_data(g, key(name).c_str(), GGUF_TYPE_UINT32, v.data(), v.size());
    };

    std::vector<std::string> tokens = byte_tokens();
    std::vector<int32_t> types(tokens.size(), 1);
    for (const char * special : {"<|startoftext|>", "<|im_start|>", "<|im_end|>", "<think>", "</think>",
                                 "<tool_call>", "</tool_call>"}) {
        tokens.push_back(special);
        types.push_back(3);
    }
    std::vector<const char *> token_ptrs;
    for (const auto & t : tokens) token_ptrs.push_back(t.c_str());
    const char * merge = "a b";

    gguf_set_val_str(g, "general.architecture", arch.c_str());
    gguf_set_val_str(g, "tokenizer.ggml.model", "gpt2");
    gguf_set_val_str(g, "tokenizer.ggml.pre", "default");
    gguf_set_arr_str(g, "tokenizer.ggml.tokens", token_ptrs.data(), token_ptrs.size());
    gguf_set_arr_data(g, "tokenizer.ggml.token_type", GGUF_TYPE_INT32, types.data(), types.size());
    gguf_set_arr_str(g, "tokenizer.ggml.merges", &merge, 1);
    gguf_set_val_u32(g, "tokenizer.ggml.bos_token_id", 256);
    gguf_set_val_u32(g, "tokenizer.ggml.eos_token_id", 258);
    gguf_set_val_bool(g, "tokenizer.ggml.add_bos_token", true);

    u32("vocab_size", tokens.size());
    u32("context_length", 4096);
    u32("embedding_length", 128);
    u32("feed_forward_length", 192);
    f32("attention.layer_norm_rms_epsilon", 1e-5f);
    f32("rope.freq_base", 10000.0f);
    if (arch == "lfm3") {
        u32("block_count", 3);
        arr("attention.head_count", {2, 0, 2});
        arr("attention.head_count_kv", {2, 0, 2});
        arr("attention.sliding_window_pattern", {0, 0, 1});
        u32("attention.sliding_window", 32);
        u32("attention.key_length", 64);
        u32("attention.value_length", 64);
        u32("shortconv.l_cache", 3);
        f32("rope.freq_base_swa", 10000.0f);
    } else {
        u32("block_count", 2);
        u32("attention.head_count", 2);
        u32("attention.head_count_kv", 2);
        u32("rope.dimension_count", 64);
    }

    llama_model_params params = llama_model_default_params();
    params.progress_callback = [](float, void *) { return true; };
    llama_model_ptr model(llama_model_init_from_user(g, fill, nullptr, params));
    if (!model) throw std::runtime_error("could not create the test model");
    llama_model_save_to_file(model.get(), path.c_str());

    // The saver leaves the chat template out.
    ggml_context * data = nullptr;
    gguf_context_ptr saved(gguf_init_from_file(path.c_str(), {/*no_alloc*/ false, &data}));
    ggml_context_ptr owned(data);
    gguf_context_ptr full(gguf_init_empty());
    gguf_set_kv(full.get(), saved.get());
    gguf_set_val_str(full.get(), "tokenizer.chat_template", chat_template.c_str());
    for (int64_t i = 0; i < gguf_get_n_tensors(saved.get()); i++) {
        gguf_add_tensor(full.get(), ggml_get_tensor(data, gguf_get_tensor_name(saved.get(), i)));
    }
    if (!gguf_write_to_file(full.get(), path.c_str(), false)) throw std::runtime_error("could not write the test model");
}

void write_tiny_projector(const std::string & path, int n_ff) {
    const int n_embd = 32, n_patches = 16, n_out = 128;
    gguf_context_ptr meta(gguf_init_empty());
    gguf_context * g = meta.get();
    gguf_set_val_str(g, "general.architecture", "clip");
    gguf_set_val_str(g, "clip.projector_type", "gemma3");
    gguf_set_val_bool(g, "clip.has_vision_encoder", true);
    gguf_set_val_bool(g, "clip.use_gelu", true);
    gguf_set_val_u32(g, "clip.vision.image_size", 28);
    gguf_set_val_u32(g, "clip.vision.patch_size", 7);
    gguf_set_val_u32(g, "clip.vision.projector.scale_factor", 2);
    gguf_set_val_u32(g, "clip.vision.embedding_length", n_embd);
    gguf_set_val_u32(g, "clip.vision.feed_forward_length", n_ff);
    gguf_set_val_u32(g, "clip.vision.projection_dim", n_out);
    gguf_set_val_u32(g, "clip.vision.block_count", 2);
    gguf_set_val_u32(g, "clip.vision.attention.head_count", 2);
    gguf_set_val_f32(g, "clip.vision.attention.layer_norm_epsilon", 1e-6f);
    const float half[] = {0.5f, 0.5f, 0.5f};
    gguf_set_arr_data(g, "clip.vision.image_mean", GGUF_TYPE_FLOAT32, half, 3);
    gguf_set_arr_data(g, "clip.vision.image_std", GGUF_TYPE_FLOAT32, half, 3);

    ggml_context_ptr ctx(ggml_init({4 * 1024 * 1024, nullptr, false}));
    const auto add = [&](const std::string & name, ggml_type type, std::vector<int64_t> shape) {
        ggml_tensor * t = ggml_new_tensor(ctx.get(), type, shape.size(), shape.data());
        ggml_set_name(t, name.c_str());
        std::mt19937 gen((uint32_t) std::hash<std::string>{}(name));
        std::normal_distribution<float> dist(name.find("norm") != std::string::npos ? 1.0f : 0.0f, 0.2f);
        std::vector<float> values(ggml_nelements(t));
        for (float & v : values) v = dist(gen);
        if (type == GGML_TYPE_F16) ggml_fp32_to_fp16_row(values.data(), (ggml_fp16_t *) t->data, values.size());
        else std::copy(values.begin(), values.end(), (float *) t->data);
        gguf_add_tensor(g, t);
    };
    add("v.patch_embd.weight", GGML_TYPE_F16, {7, 7, 3, n_embd});
    add("v.patch_embd.bias", GGML_TYPE_F32, {n_embd});
    add("v.position_embd.weight", GGML_TYPE_F32, {n_embd, n_patches});
    add("v.post_ln.weight", GGML_TYPE_F32, {n_embd});
    add("v.post_ln.bias", GGML_TYPE_F32, {n_embd});
    add("mm.input_projection.weight", GGML_TYPE_F32, {n_out, n_embd});
    add("mm.soft_emb_norm.weight", GGML_TYPE_F32, {n_embd});
    for (int i = 0; i < 2; i++) {
        const std::string blk = "v.blk." + std::to_string(i) + ".";
        for (const char * ln : {"ln1", "ln2"}) {
            add(blk + ln + ".weight", GGML_TYPE_F32, {n_embd});
            add(blk + ln + ".bias", GGML_TYPE_F32, {n_embd});
        }
        for (const char * at : {"attn_q", "attn_k", "attn_v", "attn_out"}) {
            add(blk + at + ".weight", GGML_TYPE_F16, {n_embd, n_embd});
            add(blk + at + ".bias", GGML_TYPE_F32, {n_embd});
        }
        // Gemma 3 files name these two the wrong way round.
        add(blk + "ffn_down.weight", GGML_TYPE_F16, {n_embd, n_ff});
        add(blk + "ffn_down.bias", GGML_TYPE_F32, {n_ff});
        add(blk + "ffn_up.weight", GGML_TYPE_F16, {n_ff, n_embd});
        add(blk + "ffn_up.bias", GGML_TYPE_F32, {n_embd});
    }
    if (!gguf_write_to_file(g, path.c_str(), false)) throw std::runtime_error("could not write the test photo reader");
}
