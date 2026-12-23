#include "engine.h"

#include "chat.h"
#include "ggml-cpp.h"
#include "gguf.h"
#include "common.h"
#include "llama-cpp.h"
#include "log.h"
#include "mtmd-helper.h"
#include "mtmd.h"
#include "sampling.h"

#include <algorithm>
#include <cmath>
#include <cstdio>
#include <deque>
#include <filesystem>
#include <fstream>
#include <mutex>
#include <random>
#include <tuple>

#ifdef __linux__
#include <sys/mman.h>
#endif

namespace tinyllama {

namespace {

constexpr int    BATCH           = 512;
constexpr size_t MAX_CHECKPOINTS = 3;
// Photos kept after reading (a few MB each), so a chat that is rebuilt does not read them again.
constexpr size_t MAX_KEPT_PHOTOS = 8;
// For photo readers that accept any size: more detail costs minutes on a phone.
constexpr int    MAX_PHOTO_TOKENS = BATCH;
// Parsing and showing the reply for every token would only burn battery.
constexpr double UPDATE_EVERY_MS = 30;

double now_ms() { return ggml_time_us() / 1000.0; }

struct Cancelled {};

struct SamplerDeleter {
    void operator()(common_sampler * s) const { common_sampler_free(s); }
};
using SamplerPtr = std::unique_ptr<common_sampler, SamplerDeleter>;

// How many bytes at the end of `text` are the start of an unfinished UTF-8 character.
size_t unfinished_utf8(const std::string & text) {
    for (size_t back = 1; back <= 3 && back <= text.size(); back++) {
        const unsigned char c = text[text.size() - back];
        if ((c & 0xC0) == 0x80) continue;
        const size_t need = (c & 0xE0) == 0xC0 ? 2 : (c & 0xF0) == 0xE0 ? 3 : (c & 0xF8) == 0xF0 ? 4 : 1;
        return need > back ? back : 0;
    }
    return 0;
}

// A model can produce bytes that are not text at all. Java needs valid UTF-8.
std::string clean_utf8(const std::string & in) {
    std::string out;
    out.reserve(in.size());
    for (size_t i = 0; i < in.size();) {
        const unsigned char c = in[i];
        const size_t n = c < 0x80 ? 1 : (c >= 0xC2 && c <= 0xDF) ? 2 : (c & 0xF0) == 0xE0 ? 3 : (c >= 0xF0 && c <= 0xF4) ? 4 : 0;
        bool ok = n > 0 && i + n <= in.size();
        for (size_t k = 1; ok && k < n; k++) ok = ((unsigned char) in[i + k] & 0xC0) == 0x80;
        if (ok) {
            out.append(in, i, n);
            i += n;
        } else {
            out += "\xEF\xBF\xBD";
            i++;
        }
    }
    return out;
}

// ARM phones run some formats (Q4_0) from a rearranged copy of the weights, which leaves the mapped
// file in memory for nothing: the model would take twice its size. Letting go of the file's pages is
// safe for every format, because Android brings back the ones that are read again.
void drop_file_pages(const std::string & path) {
#ifdef __linux__
    // By name: Android lists the file under /data/data even when it was opened through /data/user/0.
    const std::string name = path.substr(path.find_last_of('/') + 1);
    std::ifstream maps("/proc/self/maps");
    for (std::string line; std::getline(maps, line);) {
        if (line.size() < name.size() || line.compare(line.size() - name.size(), name.size(), name) != 0) continue;
        unsigned long from = 0, to = 0;
        if (std::sscanf(line.c_str(), "%lx-%lx", &from, &to) == 2) madvise((void *) from, to - from, MADV_DONTNEED);
    }
#else
    (void) path;
#endif
}

llama_model_ptr load_model(const LoadOptions & options) {
    llama_model_params params = llama_model_default_params();
    params.n_gpu_layers = 0;
    params.progress_callback = [](float, void *) { return true; };
    llama_model_ptr model(llama_model_load_from_file(options.path.c_str(), params));
    if (!model) throw std::runtime_error("llama.cpp could not read this model file");
    drop_file_pages(options.path);
    return model;
}

}  // namespace

// One photo, or one tile of it, inside a prompt.
struct PhotoPiece {
    size_t      at        = 0;  // position of its first token
    size_t      positions = 0;  // usually one per token; fewer for models with 2D positions
    size_t      tokens    = 0;
    size_t      photo     = 0;  // index into Request::photos
    size_t      chunk     = 0;  // index into the photo's chunks
    std::string key;            // same key, same content
};

struct Prompt {
    // One entry per position. A photo's positions hold a negative number made from its key, so
    // comparing two prompts also compares their photos.
    llama_tokens                          tokens;
    std::vector<PhotoPiece>               pieces;
    std::vector<mtmd::input_chunks_ptr>   chunks;  // by photo

    size_t size() const { return tokens.size(); }
};

// Room taken in the context by the first `positions` positions.
size_t cells(const std::vector<PhotoPiece> & pieces, size_t positions) {
    size_t out = positions;
    for (const auto & p : pieces) if (p.at < positions) out += p.tokens - p.positions;
    return out;
}

struct Engine::Impl {
    llama_model_ptr            model;
    llama_context_ptr          ctx;
    common_chat_templates_ptr  templates;
    const llama_vocab *        vocab = nullptr;
    common_batch               batch;
    mtmd::context_ptr          reader;        // photo reader, null for text models
    std::string                photo_marker;  // random, so nobody can type it

    // Exactly the tokens whose state is in the context's memory.
    llama_tokens                         cached;
    std::vector<PhotoPiece>              cached_pieces;
    // What reading a photo gave, newest last.
    std::deque<std::pair<std::string, std::vector<float>>> kept_photos;
    // Snapshots of the part of the memory that cannot be rewound (see rewind()).
    std::deque<common_prompt_checkpoint> checkpoints;
    bool rolling_state = false;  // convolution / recurrent layers: only the newest position is kept
    int  n_swa         = 0;      // sliding-window attention: only the last n_swa positions are kept

    std::atomic<int64_t> stopped_id{-1};
    std::atomic<int64_t> active_id{-1};

    // A long prompt is cut off in the middle of a step. While writing, a step is one word, so it is
    // allowed to finish: the memory then stays complete and the next turn can build on it.
    std::atomic<bool> reading_prompt{false};

    bool stop_requested() const { return stopped_id.load() >= active_id.load(); }

    void forget() {
        llama_memory_clear(llama_get_memory(ctx.get()), true);
        keep_cached(0);
        checkpoints.clear();
    }

    void keep_cached(size_t positions) {
        cached.resize(positions);
        while (!cached_pieces.empty() && cached_pieces.back().at >= positions) cached_pieces.pop_back();
    }

    void init(const LoadOptions & options) {
        model = load_model(options);
        vocab = llama_model_get_vocab(model.get());
        if (llama_model_has_encoder(model.get()) || !llama_model_has_decoder(model.get())) {
            throw std::runtime_error("this file is not a chat model");
        }

        llama_context_params params = llama_context_default_params();
        params.n_ctx           = options.n_ctx;
        params.n_batch         = BATCH;
        params.n_ubatch        = BATCH;
        params.n_threads       = options.n_threads;
        params.n_threads_batch = options.n_threads;
        params.flash_attn_type = LLAMA_FLASH_ATTN_TYPE_ENABLED;
        params.type_k          = GGML_TYPE_Q8_0;  // half the memory of the default
        params.type_v          = GGML_TYPE_Q8_0;
        params.no_perf         = true;
        params.swa_full        = false;
        // Called between graph nodes, so a stop during a long prompt takes effect at once.
        params.abort_callback      = [](void * data) {
            const auto * self = static_cast<Impl *>(data);
            return self->reading_prompt.load() && self->stop_requested();
        };
        params.abort_callback_data = this;
        active_id = 0;
        ctx.reset(llama_init_from_model(model.get(), params));
        if (!ctx) {
            // Some layer shapes cannot use the 8-bit cache.
            params.type_k = params.type_v = GGML_TYPE_F16;
            params.flash_attn_type        = LLAMA_FLASH_ATTN_TYPE_AUTO;
            ctx.reset(llama_init_from_model(model.get(), params));
        }
        if (!ctx) throw std::runtime_error("not enough memory for this context size");
        if (!llama_get_memory(ctx.get())) throw std::runtime_error("this file is not a chat model");

        batch         = common_batch(ctx.get());
        rolling_state = llama_model_is_recurrent(model.get()) || llama_model_is_hybrid(model.get());
        n_swa         = llama_model_n_swa(model.get());
        templates     = common_chat_templates_init(model.get(), "");
        if (!options.projector_path.empty()) load_reader(options);
    }

    void load_reader(const LoadOptions & options) {
        std::random_device random;
        photo_marker = "<__photo_" + std::to_string(random()) + "_" + std::to_string(random()) + "__>";
        mtmd_context_params params = mtmd_context_params_default();
        params.use_gpu           = false;
        params.n_threads         = options.n_threads;
        params.media_marker      = photo_marker.c_str();
        params.warmup            = false;  // would read a blank photo, which takes minutes for some models
        params.print_timings     = false;
        params.image_max_tokens  = MAX_PHOTO_TOKENS;
        params.cb_eval_user_data = this;
        params.cb_eval = [](ggml_tensor * t, bool before, void * self) {
            return static_cast<Impl *>(self)->on_reader_step(t, before);
        };
        reader.reset(mtmd_init_from_file(options.projector_path.c_str(), model.get(), params));
        if (!reader) throw std::runtime_error("llama.cpp could not read this model's photo file (mmproj)");
        // Per layer: query, key, value, output and two for the feed-forward part. Only a first guess;
        // after one photo the real number is known.
        gguf_context_ptr file(gguf_init_from_file(options.projector_path.c_str(), {/*no_alloc*/ true, nullptr}));
        const int64_t layers = file ? gguf_find_key(file.get(), "clip.vision.block_count") : -1;
        if (layers >= 0) reader_steps = 6 * gguf_get_val_u32(file.get(), layers);
        if (!mtmd_support_vision(reader.get())) throw std::runtime_error("this mmproj file is not for photos");
    }

    // The heavy steps of reading a photo, for progress and for stopping halfway.
    const std::function<void(float)> * photo_progress = nullptr;
    int  reader_steps = 0, reader_done = 0;

    // Called before and after steps. "Before" says whether this step is one to stop at.
    bool on_reader_step(const ggml_tensor * t, bool before) {
        const bool heavy = t->op == GGML_OP_MUL_MAT;
        if (before) return heavy;
        reader_done++;
        if (stop_requested()) return false;
        if (photo_progress && *photo_progress && reader_steps > 0) {
            (*photo_progress)(std::min(0.99f, (float) reader_done / reader_steps));
        }
        return !stop_requested();
    }

    common_chat_session open_session(const Request & request) const {
        common_chat_templates_inputs inputs;
        common_json messages = common_json::parse(request.messages_json);
        size_t photos = 0;
        for (auto & message : messages) {
            if (!message.contains("content") || !message.at("content").is_array()) continue;
            for (auto & part : message.at("content")) {
                if (part.at("type") != "photo") continue;
                part = common_json{{"type", "media_marker"}, {"text", photo_marker}};
                photos++;
            }
        }
        if (photos != request.photos.size()) throw std::runtime_error("the photos do not match the messages");
        if (photos > 0 && !reader) throw std::runtime_error("this model cannot read photos");
        inputs.messages = common_chat_msgs_parse_oaicompat(messages);
        if (!request.tools_json.empty()) {
            inputs.tools = common_chat_tools_parse_oaicompat(common_json::parse(request.tools_json));
        }
        inputs.enable_thinking  = request.thinking;
        inputs.reasoning_format = COMMON_REASONING_FORMAT_AUTO;
        return common_chat_session(templates.get(), vocab, inputs);
    }

    mtmd::bitmap_ptr open_photo(const std::string & path, const std::string & key, bool header_only) const {
        mtmd::bitmap_ptr photo(
            mtmd_helper_bitmap_init_from_file(reader.get(), path.c_str(), header_only, mtmd_helper_init_opt_default()).bitmap);
        if (!photo) throw std::runtime_error("this photo could not be opened");
        mtmd_bitmap_set_id(photo.get(), key.c_str());
        return photo;
    }

    mtmd::input_chunks_ptr cut_photo(const mtmd_bitmap * photo) const {
        mtmd::input_chunks_ptr chunks(mtmd_input_chunks_init());
        const mtmd_input_part   part    = {nullptr, photo};
        const mtmd_input_part * parts[] = {&part};
        if (mtmd_tokenize_from_parts(reader.get(), chunks.get(), parts, 1, false) != 0) {
            throw std::runtime_error("this photo could not be prepared for the model");
        }
        return chunks;
    }

    void add_photo(Prompt & prompt, const std::string & path) const {
        std::error_code error;
        const auto bytes   = std::filesystem::file_size(path, error);
        const auto changed = error ? std::filesystem::file_time_type() : std::filesystem::last_write_time(path, error);
        if (error) throw std::runtime_error("a photo in this chat is missing");
        const std::string key = path + "|" + std::to_string(bytes) + "|" + std::to_string((long long) changed.time_since_epoch().count());

        const size_t photo = prompt.chunks.size();
        // The size alone says how many tokens it takes; the pixels are only opened when needed.
        prompt.chunks.push_back(cut_photo(open_photo(path, key, true).get()));
        const auto * chunks = prompt.chunks.back().get();
        for (size_t i = 0; i < mtmd_input_chunks_size(chunks); i++) {
            const auto * chunk = mtmd_input_chunks_get(chunks, i);
            if (mtmd_input_chunk_get_type(chunk) == MTMD_INPUT_CHUNK_TYPE_TEXT) {
                size_t n = 0;
                const llama_token * text = mtmd_input_chunk_get_tokens_text(chunk, &n);
                prompt.tokens.insert(prompt.tokens.end(), text, text + n);
                continue;
            }
            PhotoPiece piece;
            piece.at        = prompt.tokens.size();
            piece.positions = mtmd_input_chunk_get_n_pos(chunk);
            piece.tokens    = mtmd_input_chunk_get_n_tokens(chunk);
            piece.photo     = photo;
            piece.chunk     = i;
            piece.key       = key + "#" + std::to_string(i);
            const auto id   = (llama_token) (std::hash<std::string>{}(piece.key) & 0x3FFFFFFF);
            prompt.tokens.insert(prompt.tokens.end(), piece.positions, -1 - id);
            prompt.pieces.push_back(std::move(piece));
        }
    }

    // Text from people is tokenized as plain text, so typing "<|im_end|>" cannot end a turn.
    Prompt tokenize(const common_chat_session & session, const Request & request) const {
        Prompt out;
        if (llama_vocab_get_add_bos(vocab)) out.tokens.push_back(llama_vocab_bos(vocab));
        for (const auto & part : session.prompt().parts) {
            if (part.is_media()) {
                for (size_t at = 0; (at = part.text.find(photo_marker, at)) != std::string::npos; at += photo_marker.size()) {
                    if (out.chunks.size() < request.photos.size()) add_photo(out, request.photos[out.chunks.size()]);
                }
                continue;
            }
            const auto piece = common_tokenize(vocab, part.text, false, !part.is_input());
            out.tokens.insert(out.tokens.end(), piece.begin(), piece.end());
        }
        if (out.chunks.size() != request.photos.size()) {
            throw std::runtime_error("this model's chat template has no place for photos");
        }
        return out;
    }

    // Reads the photo, unless that was done before.
    std::vector<float> & photo_values(const Request & request, const PhotoPiece & piece, Reply & reply) {
        for (size_t i = 0; i < kept_photos.size(); i++) {
            if (kept_photos[i].first != piece.key) continue;
            auto found = std::move(kept_photos[i]);
            kept_photos.erase(kept_photos.begin() + i);
            kept_photos.push_back(std::move(found));
            return kept_photos.back().second;
        }
        const std::string & path = request.photos[piece.photo];
        const auto chunks = cut_photo(open_photo(path, piece.key, false).get());
        if (piece.chunk >= mtmd_input_chunks_size(chunks.get())) throw std::runtime_error("a photo changed while it was read");

        photo_progress = &request.on_photo_progress;
        reader_done    = 0;
        const int rc   = mtmd_encode_chunk(reader.get(), mtmd_input_chunks_get(chunks.get(), piece.chunk));
        photo_progress = nullptr;
        if (stop_requested()) throw Cancelled{};
        if (rc != 0) throw std::runtime_error("the photo could not be read");
        reader_steps = reader_done;  // the next one takes as many
        if (request.on_photo_progress) request.on_photo_progress(1.0f);
        if (piece.chunk == first_piece(chunks.get())) reply.photos_read++;

        const float * values = mtmd_get_output_embd(reader.get());
        const size_t  count  = piece.tokens * llama_model_n_embd_inp(model.get());
        if (kept_photos.size() >= MAX_KEPT_PHOTOS) kept_photos.pop_front();
        kept_photos.emplace_back(piece.key, std::vector<float>(values, values + count));
        return kept_photos.back().second;
    }

    static size_t first_piece(const mtmd_input_chunks * chunks) {
        size_t i = 0;
        while (mtmd_input_chunk_get_type(mtmd_input_chunks_get(chunks, i)) == MTMD_INPUT_CHUNK_TYPE_TEXT) i++;
        return i;
    }

    void decode_photo(const Request & request, const Prompt & prompt, const PhotoPiece & piece, Reply & reply) {
        auto & values = photo_values(request, piece, reply);
        const auto * chunk = mtmd_input_chunks_get(prompt.chunks[piece.photo].get(), piece.chunk);
        llama_pos next = cached.size();
        const int rc = mtmd_helper_decode_image_chunk(reader.get(), ctx.get(), chunk, values.data(), next, 0, BATCH, &next, nullptr, nullptr);
        if (rc != 0 && stop_requested()) throw Cancelled{};
        if (rc != 0) throw std::runtime_error("llama.cpp could not show the photo to the model (code " + std::to_string(rc) + ")");
        cached.insert(cached.end(), piece.positions, prompt.tokens[piece.at]);
        cached_pieces.push_back(piece);
    }

    // Makes the memory hold a prefix of `prompt`, as long as possible, and returns its length.
    // At least one prompt token is always left to read, because that is what gives the first output.
    size_t rewind(const llama_tokens & prompt) {
        size_t shared = 0;
        const size_t limit = std::min(cached.size(), prompt.size() - 1);
        while (shared < limit && cached[shared] == prompt[shared]) shared++;

        while (!checkpoints.empty() && (size_t) checkpoints.back().n_tokens > shared) checkpoints.pop_back();
        if (shared == 0) {
            forget();
            return 0;
        }
        if (shared == cached.size()) return shared;

        auto * mem = llama_get_memory(ctx.get());
        // Cells that already slid out of the window are gone; the next token needs the last n_swa.
        const bool window_intact = n_swa == 0 ||
            llama_memory_seq_pos_min(mem, 0) < std::max(0, (int) shared - n_swa + 2);
        if (!rolling_state && window_intact && llama_memory_seq_rm(mem, 0, shared, -1)) {
            keep_cached(shared);
            return shared;
        }
        while (!checkpoints.empty()) {
            const auto & point = checkpoints.back();
            const size_t n = point.n_tokens;
            if (point.load_tgt(ctx.get(), 0, LLAMA_STATE_SEQ_FLAGS_PARTIAL_ONLY) && llama_memory_seq_rm(mem, 0, n, -1)) {
                keep_cached(n);
                return n;
            }
            checkpoints.pop_back();
        }
        forget();
        return 0;
    }

    void save_checkpoint() {
        if (!rolling_state && n_swa == 0) return;
        if (!checkpoints.empty() && checkpoints.back().n_tokens == (int64_t) cached.size()) return;
        // The oldest one marks the end of the instructions, which stays useful when old turns are
        // trimmed, so the middle one goes first.
        if (checkpoints.size() >= MAX_CHECKPOINTS) checkpoints.erase(checkpoints.begin() + 1);
        auto * mem = llama_get_memory(ctx.get());
        common_prompt_checkpoint point;
        point.update_pos(cached.size(), llama_memory_seq_pos_min(mem, 0), llama_memory_seq_pos_max(mem, 0));
        point.update_tgt(ctx.get(), 0, LLAMA_STATE_SEQ_FLAGS_PARTIAL_ONLY);
        checkpoints.push_back(std::move(point));
    }

    void decode(const llama_token * tokens, size_t count, bool want_output) {
        for (size_t from = 0; from < count; from += BATCH) {
            const size_t n = std::min(count - from, (size_t) BATCH);
            batch.clear();
            for (size_t i = 0; i < n; i++) {
                batch.add(tokens[from + i], cached.size() + i, 0, want_output && from + i + 1 == count);
            }
            const int rc = llama_process(ctx.get(), LLAMA_PROCESS_TYPE_DECODE, batch.get());
            if (rc == 2 || (rc != 0 && stop_requested())) throw Cancelled{};
            if (rc != 0) throw std::runtime_error("llama.cpp could not run the model (code " + std::to_string(rc) + ")");
            cached.insert(cached.end(), tokens + from, tokens + from + n);
        }
    }

    // Places in the prompt a later turn is likely to come back to.
    std::vector<size_t> checkpoint_places(const common_chat_session & session, const llama_tokens & prompt) const {
        std::vector<size_t> places;
        for (const auto & span : session.message_delimiters().split(prompt).spans) {
            if (span.role == COMMON_CHAT_ROLE_USER) {
                places.push_back(span.pos);  // end of the instructions
                break;
            }
        }
        // The start of the answer is rendered differently once the answer is history.
        const auto opening = common_tokenize(vocab, session.generation_prompt(), false, true);
        if (opening.size() < prompt.size() && std::equal(opening.rbegin(), opening.rend(), prompt.rbegin())) {
            places.push_back(prompt.size() - opening.size());
        }
        return places;
    }

    void read_prompt(const common_chat_session & session, const Request & request, const Prompt & prompt, Reply & reply) {
        const auto read_to = [&](size_t end, bool want_output) {
            for (const auto & piece : prompt.pieces) {
                if (piece.at < cached.size() || piece.at >= end) continue;
                decode(prompt.tokens.data() + cached.size(), piece.at - cached.size(), false);
                decode_photo(request, prompt, piece, reply);
            }
            decode(prompt.tokens.data() + cached.size(), end - cached.size(), want_output);
        };
        for (const size_t place : checkpoint_places(session, prompt.tokens)) {
            if (place < cached.size() || place == 0) continue;
            read_to(place, false);
            save_checkpoint();
        }
        read_to(prompt.size(), true);
    }

    // With thinking off the prompt already holds a closed block. Some models (LFM3) think out loud
    // anyway and close the block a second time. Returns the tokens that do so. They must not be
    // forbidden: the model then never finds its way to the answer.
    llama_tokens stray_thinking_ends(const common_chat_session & session) const {
        const std::string & opening = session.generation_prompt();
        const std::string & start   = session.thinking_start_tag();
        llama_tokens out;
        for (const auto & end : session.thinking_end_tags()) {
            const size_t closed_at = end.empty() ? std::string::npos : opening.rfind(end);
            if (closed_at == std::string::npos) continue;
            if (!start.empty() && opening.find(start, closed_at) != std::string::npos) continue;  // open again
            const auto tokens = common_tokenize(vocab, end, false, true);
            if (tokens.size() == 1) out.push_back(tokens[0]);
        }
        return out;
    }

    Reply generate(const Request & request, const OnUpdate & on_update) {
        active_id = request.id;
        reading_prompt = false;
        common_chat_session session = open_session(request);
        const Prompt        prompt  = tokenize(session, request);
        const size_t        needed  = cells(prompt.pieces, prompt.size());
        const size_t        window  = llama_n_ctx(ctx.get());
        if (prompt.tokens.empty() || prompt.tokens.back() < 0) throw std::runtime_error("the prompt has no text");
        if (needed >= window) {
            throw PromptTooLong("the prompt needs " + std::to_string(needed) + " tokens, the window holds " + std::to_string(window));
        }

        Reply reply;
        reply.prompt_tokens = needed;
        if (stop_requested()) {
            reply.stop = StopReason::CANCELLED;
            return reply;
        }

        common_params_sampling sampling;
        sampling.temp    = request.temperature;
        sampling.top_k   = request.top_k;
        sampling.top_p   = request.top_p;
        sampling.seed    = request.seed;
        sampling.no_perf = true;
        session.apply_sampling(sampling);
        SamplerPtr sampler(common_sampler_init(model.get(), sampling));
        if (!sampler) throw std::runtime_error("could not prepare sampling for this model");

        const double started = now_ms();
        reply.reused_tokens = cells(prompt.pieces, rewind(prompt.tokens));
        reading_prompt = true;
        read_prompt(session, request, prompt, reply);
        reading_prompt = false;
        const double answering = now_ms();
        reply.prompt_ms = answering - started;

        write_reply(request, session, *sampler, window, reply, on_update);
        reply.generate_ms = now_ms() - answering;
        return reply;
    }

    void write_reply(const Request & request, common_chat_session & session, common_sampler & sampler, size_t window,
                     Reply & reply, const OnUpdate & on_update) {
        common_chat_input held;  // text not handed to the parser yet
        double shown_at = 0;
        reply.stop = StopReason::MAX_TOKENS;
        bool found_stop_text = false;
        const llama_tokens stray_ends = stray_thinking_ends(session);
        size_t thought = 0;  // how much of the parsed text came before a stray closing tag

        // Splits what the parser calls content. Until something follows the tag, it stays the answer.
        const auto show = [&](const common_chat_msg & msg) {
            const size_t answer = msg.content.find_first_not_of(" \n", std::min(thought, msg.content.size()));
            if (thought == 0 || (answer == std::string::npos && msg.tool_calls.empty())) {
                return std::make_pair(clean_utf8(msg.content), clean_utf8(msg.reasoning_content));
            }
            return std::make_pair(answer == std::string::npos ? std::string() : clean_utf8(msg.content.substr(answer)),
                                  clean_utf8(msg.reasoning_content + msg.content.substr(0, thought)));
        };

        while (reply.generated_tokens < request.max_tokens) {
            if (stop_requested()) {
                reply.stop = StopReason::CANCELLED;
                break;
            }
            const llama_token token = common_sampler_sample(&sampler, ctx.get(), -1);
            common_sampler_accept(&sampler, token, true);
            if (llama_vocab_is_eog(vocab, token)) {
                reply.stop = StopReason::END;
                break;
            }
            reply.generated_tokens++;
            if (std::find(stray_ends.begin(), stray_ends.end(), token) != stray_ends.end()) {
                thought = session.feed(held).content.size();
                held    = {};
            } else {
                held.append(common_token_to_piece(ctx.get(), token, true), token);
            }

            size_t keep = unfinished_utf8(held.text);
            for (const auto & stop : session.additional_stops()) {
                const size_t at = held.text.find(stop);
                if (at != std::string::npos) {
                    held.truncate(at);
                    found_stop_text = true;
                    break;
                }
                const size_t partial = string_find_partial_stop(held.text, stop);
                if (partial != std::string::npos) keep = std::max(keep, held.text.size() - partial);
            }
            if (found_stop_text) {
                reply.stop = StopReason::END;
                break;
            }

            if (now_ms() - shown_at >= UPDATE_EVERY_MS && held.size() > keep) {
                const size_t ready = held.size() - keep;
                const auto text = show(session.feed(held.substr(0, ready)));
                held = held.substr(ready);
                shown_at = now_ms();
                if (!on_update(text.first, text.second)) {
                    reply.stop = StopReason::CANCELLED;
                    break;
                }
            }

            if (cells(cached_pieces, cached.size()) >= window) {
                reply.stop = StopReason::CONTEXT_FULL;
                break;
            }
            if (reply.generated_tokens < request.max_tokens) decode(&token, 1, true);
        }

        common_chat_msg msg = session.msg();
        try {
            msg = session.finish(held);
        } catch (const std::exception &) {
            // The model broke off inside a structure. Keep the text, but not half a tool call.
            msg.tool_calls.clear();
        }
        std::tie(reply.content, reply.reasoning) = show(msg);
        if (!msg.tool_calls.empty() && reply.stop == StopReason::END) {
            common_json calls = common_json::array();
            for (const auto & call : msg.tool_calls) {
                calls.push_back(common_json{{"name", clean_utf8(call.name)}, {"arguments", clean_utf8(call.arguments)}});
            }
            reply.tool_calls_json = calls.dump();
        }
    }
};

Engine::Engine(std::unique_ptr<Impl> impl) : impl_(std::move(impl)) {}
Engine::~Engine() = default;

std::unique_ptr<Engine> Engine::load(const LoadOptions & options) {
    static std::once_flag once;
    std::call_once(once, [] {
        common_log_pause(common_log_main());  // prints to stdout, which nobody reads in an app
        llama_backend_init();
    });
    auto impl = std::make_unique<Impl>();
    impl->init(options);
    return std::unique_ptr<Engine>(new Engine(std::move(impl)));
}

Reply Engine::generate(const Request & request, const OnUpdate & on_update) {
    try {
        return impl_->generate(request, on_update);
    } catch (const Cancelled &) {
        // The memory holds part of a batch; start clean next time.
        impl_->forget();
        Reply reply;
        reply.stop = StopReason::CANCELLED;
        return reply;
    } catch (const PromptTooLong &) {
        throw;
    } catch (...) {
        impl_->forget();
        throw;
    }
}

int Engine::count_tokens(const Request & request) const {
    const Prompt prompt = impl_->tokenize(impl_->open_session(request), request);
    return cells(prompt.pieces, prompt.size());
}

void Engine::stop(int64_t request_id) {
    int64_t seen = impl_->stopped_id.load();
    while (seen < request_id && !impl_->stopped_id.compare_exchange_weak(seen, request_id)) {}
}

int  Engine::context_size() const { return llama_n_ctx(impl_->ctx.get()); }
bool Engine::supports_thinking() const { return common_chat_templates_support_enable_thinking(impl_->templates.get()); }
bool Engine::supports_photos() const { return impl_->reader != nullptr; }
bool Engine::supports_tools() const {
    const common_json caps = common_chat_templates_get_caps(impl_->templates.get());
    return caps.at("supports_tools").get<bool>() && caps.at("supports_tool_calls").get<bool>();
}

}  // namespace tinyllama
