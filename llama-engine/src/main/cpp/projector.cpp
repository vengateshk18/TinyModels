#include "projector.h"

#include "ggml-cpp.h"
#include "ggml.h"
#include "gguf.h"

#include <algorithm>
#include <cstdio>
#include <filesystem>
#include <fstream>
#include <regex>
#include <vector>

namespace tinyllama {

namespace {

constexpr int64_t BLOCK = 32;  // values stored together in the 8-bit format

const char * const WIDTH_KEY = "clip.vision.feed_forward_length";

int64_t rounded_up(int64_t n) { return (n + BLOCK - 1) / BLOCK * BLOCK; }

std::vector<float> to_floats(const std::vector<char> & data, ggml_type type, int64_t count) {
    std::vector<float> out(count);
    if (type == GGML_TYPE_F16) ggml_fp16_to_fp32_row(reinterpret_cast<const ggml_fp16_t *>(data.data()), out.data(), count);
    else std::copy_n(reinterpret_cast<const float *>(data.data()), count, out.data());
    return out;
}

// Adds zeros at the end of rows and of columns.
std::vector<float> padded(const std::vector<float> & values, int64_t width, int64_t height, int64_t new_width, int64_t new_height) {
    std::vector<float> out(new_width * new_height, 0.0f);
    for (int64_t y = 0; y < height; y++) std::copy_n(&values[y * width], width, &out[y * new_width]);
    return out;
}

bool convert(const std::string & from, const std::string & to) {
    ggml_context * raw = nullptr;
    gguf_context_ptr in(gguf_init_from_file(from.c_str(), {/*no_alloc*/ true, &raw}));
    ggml_context_ptr in_tensors(raw);
    if (!in || !in_tensors) return false;

    static const std::regex matrix(R"(v\.blk\.\d+\.(attn_(q|k|v|qkv|out)|ffn_(up|down|gate))\.weight)");
    static const std::regex feed_forward(R"(v\.blk\.\d+\.ffn_(up|down|gate)\.(weight|bias))");

    // Some readers (Gemma 3: 4304) have a layer width the 8-bit format cannot hold. Neurons that are
    // all zero change nothing in the result, so the width is filled up with those.
    const int64_t key   = gguf_find_key(in.get(), WIDTH_KEY);
    const int64_t width = key >= 0 && gguf_get_kv_type(in.get(), key) == GGUF_TYPE_UINT32 ? gguf_get_val_u32(in.get(), key) : 0;
    const auto new_size = [&](const std::string & name, int64_t size) {
        return width > 0 && size == width && std::regex_match(name, feed_forward) ? rounded_up(size) : size;
    };
    const auto is_float = [](ggml_type type) { return type == GGML_TYPE_F16 || type == GGML_TYPE_F32; };

    gguf_context_ptr out(gguf_init_empty());
    gguf_set_kv(out.get(), in.get());
    const int64_t count = gguf_get_n_tensors(in.get());
    ggml_context_ptr out_tensors(ggml_init({(size_t) (count + 1) * ggml_tensor_overhead(), nullptr, true}));
    int compacted = 0;
    for (int64_t i = 0; i < count; i++) {
        const std::string name = gguf_get_tensor_name(in.get(), i);
        const ggml_tensor * t  = ggml_get_tensor(in_tensors.get(), name.c_str());
        ggml_type type = t->type;
        int64_t shape[GGML_MAX_DIMS];
        for (int d = 0; d < GGML_MAX_DIMS; d++) shape[d] = is_float(type) && d < 2 ? new_size(name, t->ne[d]) : t->ne[d];
        if (is_float(type) && std::regex_match(name, matrix) && shape[0] % BLOCK == 0) {
            type = GGML_TYPE_Q8_0;
            compacted++;
        }
        ggml_tensor * copy = ggml_new_tensor(out_tensors.get(), type, ggml_n_dims(t), shape);
        ggml_set_name(copy, name.c_str());
        gguf_add_tensor(out.get(), copy);
    }
    if (compacted == 0) return false;
    if (width > 0) gguf_set_val_u32(out.get(), WIDTH_KEY, rounded_up(width));
    if (!gguf_write_to_file(out.get(), to.c_str(), /*only_meta*/ true)) return false;

    // One matrix at a time, so a phone never holds the whole file in memory.
    std::ifstream source(from, std::ios::binary);
    std::ofstream target(to, std::ios::binary | std::ios::app);
    const size_t alignment = gguf_get_alignment(out.get());
    for (int64_t i = 0; i < count; i++) {
        const std::string name = gguf_get_tensor_name(in.get(), i);
        const ggml_tensor * a  = ggml_get_tensor(in_tensors.get(), name.c_str());
        const ggml_tensor * b  = ggml_get_tensor(out_tensors.get(), name.c_str());
        std::vector<char> data(ggml_nbytes(a));
        source.seekg(gguf_get_data_offset(in.get()) + gguf_get_tensor_offset(in.get(), i));
        if (!source.read(data.data(), data.size())) return false;

        if (a->type != b->type || ggml_nelements(a) != ggml_nelements(b)) {
            const auto values = padded(to_floats(data, a->type, ggml_nelements(a)), a->ne[0], a->ne[1], b->ne[0], b->ne[1]);
            data.assign(ggml_nbytes(b), 0);
            if (b->type == GGML_TYPE_F32) std::copy_n(reinterpret_cast<const char *>(values.data()), data.size(), data.data());
            else ggml_quantize_chunk(b->type, values.data(), data.data(), 0, b->ne[1], b->ne[0], nullptr);
        }
        data.resize((data.size() + alignment - 1) / alignment * alignment, 0);
        if (!target.write(data.data(), data.size())) return false;
    }
    target.close();
    return !target.fail();
}

}  // namespace

bool write_compact_projector(const std::string & from, const std::string & to) {
    bool ok = false;
    try {
        ok = convert(from, to);
    } catch (const std::exception &) {}
    std::error_code ignored;
    if (!ok) std::filesystem::remove(to, ignored);
    return ok;
}

}  // namespace tinyllama
