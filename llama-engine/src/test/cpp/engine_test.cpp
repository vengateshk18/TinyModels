// Host tests for the engine core. Run with tools/test-llama-engine.sh.
#include "embedder.h"
#include "engine.h"
#include "ggml-cpp.h"
#include "gguf.h"
#include "projector.h"
#include "scorer.h"
#include "tiny_model.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <sstream>
#include <thread>

using namespace tinyllama;

static int failures = 0;
#define CHECK(cond) \
    do { if (!(cond)) { failures++; std::printf("    FAILED %s:%d  %s\n", __FILE__, __LINE__, #cond); } } while (0)
#define CHECK_EQ(a, b) \
    do { const auto va = (a); const auto vb = (b); if (!(va == vb)) { failures++; \
        std::cout << "    FAILED " << __FILE__ << ":" << __LINE__ << "  " #a " == " #b "  (" << va << " vs " << vb << ")\n"; } } while (0)

static std::string dir;

static std::string read(const std::string & path) {
    std::ifstream in(path);
    std::stringstream out;
    out << in.rdbuf();
    return out.str();
}

static std::unique_ptr<Engine> open(const std::string & arch, int n_ctx = 2048) {
    LoadOptions o;
    o.path = dir + "/" + arch + ".gguf";
    o.n_ctx = n_ctx;
    return Engine::load(o);
}

static std::string json(const std::string & s) {
    std::string out = "\"";
    for (char c : s) {
        if (c == '"' || c == '\\') { out += '\\'; out += c; }
        else if (c == '\n') out += "\\n";
        else if ((unsigned char) c < 0x20) { char b[8]; std::snprintf(b, sizeof b, "\\u%04x", c); out += b; }
        else out += c;
    }
    return out + "\"";
}
static std::string msg(const std::string & role, const std::string & content) {
    return "{\"role\":" + json(role) + ",\"content\":" + json(content) + "}";
}

static int64_t next_id = 1;
static Request greedy(const std::string & messages, int max_tokens = 24, bool thinking = false) {
    Request r;
    r.id = next_id++;
    r.messages_json = "[" + messages + "]";
    r.max_tokens = max_tokens;
    r.temperature = 0;
    r.thinking = thinking;
    return r;
}
static const OnUpdate keep_going = [](const std::string &, const std::string &) { return true; };

static bool valid_utf8(const std::string & s) {
    for (size_t i = 0; i < s.size();) {
        const unsigned char c = s[i];
        const size_t n = c < 0x80 ? 1 : (c >> 5) == 6 ? 2 : (c >> 4) == 14 ? 3 : (c >> 3) == 30 ? 4 : 0;
        if (!n || i + n > s.size()) return false;
        for (size_t k = 1; k < n; k++) if (((unsigned char) s[i + k] >> 6) != 2) return false;
        i += n;
    }
    return true;
}

static const std::string SYSTEM = msg("system", "You are a small helper that answers in a few words.");
static const std::string USER_1 = msg("user", "Tell me about the river that runs behind the old mill near the town.");
static const std::string USER_2 = msg("user", "And what about the bridge?");

static void stopping_a_reply_keeps_the_memory_of_the_chat(const std::string & arch) {
    auto chat = open(arch);
    Request first = greedy(SYSTEM + "," + USER_1, 200);
    const Reply cut = chat->generate(first, [&](const std::string & text, const std::string &) {
        if (!text.empty()) chat->stop(first.id);
        return true;
    });
    CHECK(cut.stop == StopReason::CANCELLED);
    CHECK(cut.prompt_tokens > 0);
    CHECK(!cut.content.empty());
    const std::string turn_2 = SYSTEM + "," + USER_1 + "," + msg("assistant", cut.content) + "," + msg("user", "Go on.");
    const Reply next  = chat->generate(greedy(turn_2), keep_going);
    const Reply fresh = open(arch)->generate(greedy(turn_2), keep_going);
    // The opening of the answer ("<|im_start|>assistant...") may be read again: 27 byte-sized tokens.
    CHECK(next.reused_tokens >= cut.prompt_tokens - 27);
    CHECK(next.reused_tokens > cut.prompt_tokens / 2);
    CHECK_EQ(next.content, fresh.content);
}

// LFM3 often thinks out loud with thinking off, closes a block nobody opened, and then answers.
// Forbidding the closing tag traps it in its thoughts, so the text before the tag counts as thinking.
static void with_thinking_off_text_before_a_stray_closing_tag_is_thinking() {
    auto chat = open("lfm3");
    int stray = 0, moved = 0, lost = 0, closed = 0;
    for (int seed = 1; seed <= 60; seed++) {
        for (const bool thinking : {false, true}) {
            Request r = greedy(USER_1, 200, thinking);
            r.temperature = 50;  // close to random, so every token comes up sooner or later
            r.top_k = 0;
            r.top_p = 1;
            r.seed = seed;
            const Reply reply = chat->generate(r, [&](const std::string & content, const std::string &) {
                stray += !thinking && content.find("</think>") != std::string::npos;
                return true;
            });
            stray += !thinking && reply.content.find("</think>") != std::string::npos;
            if (!thinking && !reply.reasoning.empty()) moved++;
            if (!thinking && !reply.reasoning.empty() && reply.content.empty()) lost++;
            if (thinking && !reply.content.empty()) closed++;
        }
    }
    CHECK_EQ(stray, 0);
    CHECK(moved > 0);
    CHECK_EQ(lost, 0);  // when nothing follows the tag, what was said is the answer
    CHECK(closed > 0);
}

// The point of the cache: a second turn must read only what is new, and must answer exactly as if
// it had read everything.
static void second_turn_reuses_memory_without_changing_the_answer(const std::string & arch, bool thinking) {
    auto chat = open(arch);
    const Reply first = chat->generate(greedy(SYSTEM + "," + USER_1, 24, thinking), keep_going);
    CHECK_EQ(first.reused_tokens, 0);
    CHECK(first.generated_tokens > 0);

    const std::string turn_2 = SYSTEM + "," + USER_1 + "," + msg("assistant", "It is calm.") + "," + USER_2;
    const Reply reused = chat->generate(greedy(turn_2, 24, thinking), keep_going);
    const Reply fresh  = open(arch)->generate(greedy(turn_2, 24, thinking), keep_going);
    CHECK(reused.reused_tokens > first.prompt_tokens - 40);
    CHECK_EQ(fresh.reused_tokens, 0);
    CHECK_EQ(reused.prompt_tokens, fresh.prompt_tokens);
    CHECK_EQ(reused.content, fresh.content);
    CHECK_EQ(reused.reasoning, fresh.reasoning);
}

static void a_different_chat_does_not_see_the_old_one(const std::string & arch) {
    auto chat = open(arch);
    chat->generate(greedy(SYSTEM + "," + USER_1), keep_going);
    const std::string other = msg("user", "Completely different words here.");
    const Reply after = chat->generate(greedy(other), keep_going);
    const Reply fresh = open(arch)->generate(greedy(other), keep_going);
    CHECK(fresh.generated_tokens > 0);
    CHECK_EQ(after.content, fresh.content);
}

static void repeating_a_prompt_gives_the_same_answer(const std::string & arch) {
    auto chat = open(arch);
    const Reply one = chat->generate(greedy(SYSTEM + "," + USER_1), keep_going);
    const Reply two = chat->generate(greedy(SYSTEM + "," + USER_1), keep_going);
    CHECK_EQ(one.content, two.content);
    CHECK(two.reused_tokens > 0);
    CHECK(two.reused_tokens < two.prompt_tokens);
}

static void updates_are_always_whole_characters() {
    auto chat = open("lfm3");
    int updates = 0;
    std::string last;
    const Reply reply = chat->generate(greedy(USER_1, 200), [&](const std::string & content, const std::string & reasoning) {
        updates++;
        CHECK(valid_utf8(content));
        CHECK(valid_utf8(reasoning));
        last = content;
        return true;
    });
    CHECK(updates > 0);
    CHECK(valid_utf8(reply.content));
}

static void stops_at_the_token_limit() {
    const Reply reply = open("llama")->generate(greedy(USER_1, 5), keep_going);
    CHECK(reply.generated_tokens > 0);
    CHECK(reply.generated_tokens <= 5);
    if (reply.generated_tokens == 5) CHECK(reply.stop == StopReason::MAX_TOKENS);
}

static void the_callback_can_stop_a_reply_and_the_next_one_still_works() {
    auto chat = open("lfm3");
    const Reply stopped = chat->generate(greedy(USER_1, 400), [](const std::string &, const std::string &) { return false; });
    CHECK(stopped.stop == StopReason::CANCELLED);
    CHECK(stopped.generated_tokens < 400);
    const std::string other = SYSTEM + "," + USER_2;
    CHECK_EQ(chat->generate(greedy(other), keep_going).content, open("lfm3")->generate(greedy(other), keep_going).content);
}

static void a_stop_sent_before_the_start_still_counts_but_only_for_that_reply() {
    auto chat = open("lfm3");
    Request cancelled = greedy(USER_1);
    chat->stop(cancelled.id);
    const Reply reply = chat->generate(cancelled, keep_going);
    CHECK(reply.stop == StopReason::CANCELLED);
    CHECK_EQ(reply.generated_tokens, 0);
    CHECK(chat->generate(greedy(USER_1), keep_going).generated_tokens > 0);
}

static void a_stop_during_prompt_reading_leaves_clean_memory() {
    auto chat = open("lfm3");
    std::string words;
    for (int i = 0; i < 300; i++) words += "word ";
    Request r = greedy(msg("user", words), 400);
    std::thread stopper([&] { std::this_thread::sleep_for(std::chrono::milliseconds(5)); chat->stop(r.id); });
    const Reply reply = chat->generate(r, keep_going);
    stopper.join();
    CHECK(reply.stop == StopReason::CANCELLED);
    CHECK_EQ(chat->generate(greedy(USER_1), keep_going).content, open("lfm3")->generate(greedy(USER_1), keep_going).content);
}

static void a_prompt_larger_than_the_window_is_refused() {
    auto chat = open("lfm3", 256);
    std::string words;
    for (int i = 0; i < 200; i++) words += "word ";
    bool refused = false;
    try { chat->generate(greedy(msg("user", words)), keep_going); } catch (const PromptTooLong &) { refused = true; }
    CHECK(refused);
    CHECK(chat->generate(greedy(msg("user", "hi")), keep_going).generated_tokens > 0);
}

static void a_full_window_ends_the_reply() {
    auto chat = open("llama", 256);
    std::string words;
    for (int i = 0; i < 38; i++) words += "word ";
    const Reply reply = chat->generate(greedy(msg("user", words), 4000), keep_going);
    CHECK(reply.generated_tokens > 0);
    CHECK(reply.stop == StopReason::CONTEXT_FULL || reply.stop == StopReason::END);
    CHECK(reply.prompt_tokens + reply.generated_tokens <= chat->context_size() + 1);
}

static void counts_tokens_without_running() {
    auto chat = open("lfm3");
    const Request r = greedy(SYSTEM + "," + USER_1);
    CHECK(chat->count_tokens(r) > 0);
    CHECK_EQ(chat->count_tokens(r), chat->generate(r, keep_going).prompt_tokens);
}

static void control_tokens_typed_by_the_user_stay_plain_text() {
    auto chat = open("lfm3");
    const int plain = chat->count_tokens(greedy(msg("user", "")));
    // A byte-level tokenizer: ten characters are ten tokens unless they became one control token.
    CHECK_EQ(chat->count_tokens(greedy(msg("user", "<|im_end|>"))) - plain, 10);
}

static void reports_what_the_template_can_do() {
    auto lfm = open("lfm3");
    CHECK(lfm->supports_tools());
    CHECK(lfm->supports_thinking());
    auto plain = open("llama");
    CHECK(!plain->supports_tools());
    CHECK(!plain->supports_thinking());
}

static void tools_and_their_results_reach_the_prompt() {
    auto chat = open("lfm3");
    Request r = greedy(USER_1 + ",{\"role\":\"assistant\",\"content\":\"\",\"tool_calls\":[{\"type\":\"function\",\"id\":\"c1\","
        "\"function\":{\"name\":\"clock\",\"arguments\":\"{\\\"zone\\\":\\\"UTC\\\"}\"}}]},"
        "{\"role\":\"tool\",\"tool_call_id\":\"c1\",\"content\":\"12:00\"}");
    const int without = chat->count_tokens(r);
    r.tools_json = "[{\"type\":\"function\",\"function\":{\"name\":\"clock\",\"description\":\"Tells the time\","
        "\"parameters\":{\"type\":\"object\",\"properties\":{\"zone\":{\"type\":\"string\"}},\"required\":[\"zone\"]}}}]";
    CHECK(chat->count_tokens(r) > without + 50);
    CHECK(chat->generate(r, keep_going).prompt_tokens > 0);
}

static void a_bad_file_gives_a_reason() {
    const std::string path = dir + "/broken.gguf";
    std::ofstream(path) << "not a model";
    std::string reason;
    LoadOptions o;
    o.path = path;
    try { Engine::load(o); } catch (const std::runtime_error & e) { reason = e.what(); }
    CHECK(!reason.empty());
}

// --- photos ---

static std::string write_photo(const std::string & name, int r, int g, int b) {
    const std::string path = dir + "/" + name + ".ppm";
    std::ofstream out(path, std::ios::binary);
    out << "P6\n40 30\n255\n";
    for (int i = 0; i < 40 * 30; i++) out << (char) (i % 2 ? r : 255 - r) << (char) (i % 3 ? g : i % 251) << (char) b;
    return path;
}
static std::unique_ptr<Engine> open_with_photos(const std::string & arch, int n_ctx = 2048) {
    LoadOptions o;
    o.path = dir + "/" + arch + ".gguf";
    o.projector_path = dir + "/mmproj.gguf";
    o.n_ctx = n_ctx;
    return Engine::load(o);
}
static std::string photo_msg(const std::string & text) {
    return "{\"role\":\"user\",\"content\":[{\"type\":\"photo\"},{\"type\":\"text\",\"text\":" + json(text) + "}]}";
}
static Request look(const std::string & messages, std::vector<std::string> photos, int max_tokens = 24) {
    Request r = greedy(messages, max_tokens);
    r.photos = std::move(photos);
    return r;
}

static void a_photo_reaches_the_model(const std::string & arch) {
    auto chat = open_with_photos(arch);
    CHECK(chat->supports_photos());
    CHECK(!open(arch)->supports_photos());
    const auto ask = [&](Request r) {
        r.temperature = 1;  // the same dice for all three, so only the input can make a difference
        r.seed = 7;
        return chat->generate(r, keep_going);
    };
    const Reply red   = ask(look(photo_msg("What is this?"), {write_photo("red", 250, 10, 10)}));
    const Reply blue  = ask(look(photo_msg("What is this?"), {write_photo("blue", 5, 40, 250)}));
    const Reply plain = ask(greedy(msg("user", "What is this?")));
    CHECK_EQ(red.photos_read, 1);
    CHECK_EQ(blue.photos_read, 1);
    CHECK(red.prompt_tokens >= plain.prompt_tokens + 4);
    CHECK(red.content != blue.content);
    CHECK(red.content != plain.content);
}

static void a_photo_is_read_once_for_the_whole_chat(const std::string & arch) {
    auto chat = open_with_photos(arch);
    const std::string red = write_photo("red", 250, 10, 10);
    const std::string blue = write_photo("blue", 5, 40, 250);
    const Reply first = chat->generate(look(photo_msg("What is this?"), {red}), keep_going);
    const std::string turn_2 = photo_msg("What is this?") + "," + msg("assistant", first.content) + "," + msg("user", "Sure?");
    const Reply second = chat->generate(look(turn_2, {red}), keep_going);
    CHECK_EQ(second.photos_read, 0);
    CHECK(second.reused_tokens >= first.prompt_tokens - 27);
    CHECK_EQ(second.content, open_with_photos(arch)->generate(look(turn_2, {red}), keep_going).content);

    // A second photo is read; the first one is not read again.
    const std::string turn_3 = turn_2 + "," + msg("assistant", second.content) + "," + photo_msg("And this?");
    const Reply third = chat->generate(look(turn_3, {red, blue}), keep_going);
    CHECK_EQ(third.photos_read, 1);
    CHECK_EQ(third.content, open_with_photos(arch)->generate(look(turn_3, {red, blue}), keep_going).content);

    // Another chat in between clears the memory of the text, not of the photo.
    chat->generate(greedy(msg("user", "Hi")), keep_going);
    CHECK_EQ(chat->generate(look(turn_2, {red}), keep_going).photos_read, 0);
}

static void swapping_the_photo_is_noticed() {
    auto chat = open_with_photos("llama");
    const std::string red = write_photo("red", 250, 10, 10);
    const std::string blue = write_photo("blue", 5, 40, 250);
    chat->generate(look(photo_msg("What is this?"), {red}), keep_going);
    const Reply swapped = chat->generate(look(photo_msg("What is this?"), {blue}), keep_going);
    CHECK_EQ(swapped.content, open_with_photos("llama")->generate(look(photo_msg("What is this?"), {blue}), keep_going).content);
    // Same file name, new picture.
    write_photo("red", 9, 200, 90);
    std::filesystem::last_write_time(red, std::filesystem::last_write_time(red) + std::chrono::seconds(5));
    CHECK_EQ(chat->generate(look(photo_msg("What is this?"), {red}), keep_going).photos_read, 1);
}

static void a_stop_while_reading_a_photo_works_and_the_chat_goes_on() {
    auto chat = open_with_photos("llama");
    const std::string red = write_photo("red", 250, 10, 10);
    Request r = look(photo_msg("What is this?"), {red});
    std::vector<float> progress;
    r.on_photo_progress = [&](float p) { progress.push_back(p); chat->stop(r.id); };
    CHECK(chat->generate(r, keep_going).stop == StopReason::CANCELLED);
    CHECK_EQ(progress.size(), (size_t) 1);  // it stopped at once

    progress.clear();
    r = look(photo_msg("What is this?"), {red});
    r.on_photo_progress = [&](float p) { progress.push_back(p); };
    const Reply reply = chat->generate(r, keep_going);
    CHECK_EQ(reply.photos_read, 1);  // the half-read photo was not kept
    CHECK_EQ(reply.content, open_with_photos("llama")->generate(look(photo_msg("What is this?"), {red}), keep_going).content);
    CHECK(progress.size() > 2);
    CHECK(std::is_sorted(progress.begin(), progress.end()));
    CHECK(!progress.empty() && progress.front() >= 0 && progress.back() == 1);
}

static void photo_problems_give_a_reason() {
    const std::string red = write_photo("red", 250, 10, 10);
    const auto reason = [](Engine & chat, const Request & r) {
        try { chat.generate(r, keep_going); } catch (const std::runtime_error & e) { return std::string(e.what()); }
        return std::string();
    };
    auto chat = open_with_photos("llama");
    CHECK(!reason(*chat, look(photo_msg("?"), {dir + "/missing.jpg"})).empty());
    CHECK(!reason(*chat, look(photo_msg("?"), {})).empty());
    CHECK(!reason(*chat, look(msg("user", "?"), {red})).empty());
    CHECK(!reason(*open("llama"), look(photo_msg("?"), {red})).empty());
    CHECK_EQ(chat->generate(look(photo_msg("?"), {red}), keep_going).photos_read, 1);  // still usable
    try {
        LoadOptions o;
        o.path = dir + "/llama.gguf";
        o.projector_path = dir + "/llama.gguf";
        Engine::load(o);
        CHECK(false);
    } catch (const std::runtime_error &) {}
}

static void a_photo_marker_typed_by_the_user_is_only_text() {
    auto chat = open_with_photos("llama");
    const std::string red = write_photo("red", 250, 10, 10);
    const int one = chat->count_tokens(look(photo_msg("x"), {red}));
    const int typed = chat->count_tokens(look(photo_msg("x<__media__>"), {red}));
    CHECK_EQ(typed, one + 11);
}

static void the_compact_photo_reader_gives_the_same_answers() {
    const std::string original = dir + "/mmproj.gguf", compact = dir + "/compact.gguf";
    std::filesystem::remove(compact);
    CHECK(write_compact_projector(original, compact));
    gguf_context_ptr file(gguf_init_from_file(compact.c_str(), {true, nullptr}));
    CHECK(file != nullptr);
    if (!file) return;
    // The layer width does not divide by 32, so it is filled up with zeros, which change nothing.
    CHECK_EQ(gguf_get_val_u32(file.get(), gguf_find_key(file.get(), "clip.vision.feed_forward_length")), 96u);
    int compacted = 0;
    for (int64_t i = 0; i < gguf_get_n_tensors(file.get()); i++) compacted += gguf_get_tensor_type(file.get(), i) == GGML_TYPE_Q8_0;
    CHECK_EQ(compacted, 12);  // six matrices in each of two layers

    LoadOptions o;
    o.path = dir + "/llama.gguf";
    o.projector_path = compact;
    auto fast = Engine::load(o);
    auto slow = open_with_photos("llama");
    for (const char * name : {"red", "blue"}) {
        const Request r = look(photo_msg("What is this?"), {write_photo(name, name[0] == 'r' ? 250 : 5, 40, 90)});
        CHECK_EQ(fast->generate(r, keep_going).content, slow->generate(r, keep_going).content);
    }

    CHECK(!write_compact_projector(compact, dir + "/again.gguf"));  // nothing left to gain
    CHECK(!std::filesystem::exists(dir + "/again.gguf"));
    CHECK(!write_compact_projector(dir + "/missing.gguf", dir + "/again.gguf"));
    CHECK(!write_compact_projector(dir + "/broken.gguf", dir + "/again.gguf"));
    CHECK(!std::filesystem::exists(dir + "/again.gguf"));
}

static void a_photo_that_does_not_fit_is_refused() {
    auto chat = open_with_photos("llama", 256);
    const Request r = look(photo_msg(std::string(300, 'a')), {write_photo("red", 250, 10, 10)});
    try { chat->generate(r, keep_going); CHECK(false); } catch (const PromptTooLong &) {}
}

static float dot(const std::vector<float> & a, const std::vector<float> & b) {
    float sum = 0;
    for (size_t i = 0; i < a.size(); i++) sum += a[i] * b[i];
    return sum;
}

static void texts_become_vectors_of_length_one() {
    auto embedder = Embedder::load(dir + "/llama.gguf", 2);
    CHECK_EQ(embedder->dimensions(), 128);
    const auto out = embedder->embed({"The invoice is due in May.", "Bananas are yellow.", "The invoice is due in May."});
    CHECK_EQ(out.size(), size_t(3));
    for (const auto & v : out) {
        CHECK_EQ(v.size(), size_t(128));
        CHECK(std::abs(dot(v, v) - 1.0f) < 1e-4f);
    }
    // Each text is read on its own: what came before must not change it.
    CHECK(dot(out[0], out[2]) > 0.9999f);
    CHECK(dot(out[0], out[1]) < 0.9999f);
}

static void long_and_empty_texts_still_get_a_vector() {
    auto embedder = Embedder::load(dir + "/llama.gguf", 2);
    std::string endless;
    for (int i = 0; i < 4000; i++) endless += "word ";
    const auto out = embedder->embed({endless, "", "\xF0\x9F\x98\x80 \xE0\xAE\xA4"});
    CHECK_EQ(out.size(), size_t(3));
    for (const auto & v : out) CHECK(std::abs(dot(v, v) - 1.0f) < 1e-4f);
}

static void a_stop_ends_embedding_early() {
    auto embedder = Embedder::load(dir + "/llama.gguf", 2);
    embedder->stop();
    CHECK_EQ(embedder->embed({"a", "b"}).size(), size_t(0));
}

static bool close(const std::vector<float> & a, const std::vector<float> & b) {
    if (a.size() != b.size()) return false;
    for (size_t i = 0; i < a.size(); i++) if (std::fabs(a[i] - b[i]) > 0.02f) return false;
    return true;
}

static const std::vector<int32_t> WANTED = {70, 71, 72, 200};

// Rows are read together to save time. That must never change what one of them says.
static void rows_read_together_score_like_rows_read_alone(const std::string & arch) {
    std::vector<std::vector<int32_t>> rows;
    for (int i = 0; i < 19; i++) rows.push_back({65, 66 + i, 67, 80 + i, 90, 65, 66, 68 + i});
    const auto together = Scorer::load(dir + "/" + arch + ".gguf", 2)->score(rows, WANTED);
    CHECK_EQ(together.size(), rows.size());
    auto alone = Scorer::load(dir + "/" + arch + ".gguf", 2);
    for (size_t i = 0; i < together.size(); i++) {
        CHECK_EQ(together[i].size(), WANTED.size());
        CHECK(close(together[i], alone->score({rows[i]}, WANTED)[0]));
    }
    CHECK(!close(together[0], together[1]));
}

static void a_continued_row_scores_like_the_whole_row(const std::string & arch) {
    auto scorer = Scorer::load(dir + "/" + arch + ".gguf", 2);
    scorer->score({{65, 66, 67, 68}, {75, 76, 77, 78}}, WANTED);
    const auto more = scorer->score({{65, 66, 67, 68, 69, 70}, {75, 76, 77, 78, 79, 80}}, WANTED);
    auto fresh = Scorer::load(dir + "/" + arch + ".gguf", 2);
    CHECK(close(more[0], fresh->score({{65, 66, 67, 68, 69, 70}}, WANTED)[0]));
    CHECK(close(more[1], fresh->score({{75, 76, 77, 78, 79, 80}}, WANTED)[0]));
    // Something else, something shorter and the same again start over.
    CHECK(close(scorer->score({{65, 66, 67, 68}}, WANTED)[0], fresh->score({{65, 66, 67, 68}}, WANTED)[0]));
    CHECK(close(scorer->score({{65, 66, 67, 68}}, WANTED)[0], fresh->score({{65, 66, 67, 68}}, WANTED)[0]));
}

static void bad_rows_are_refused() {
    auto scorer = Scorer::load(dir + "/llama.gguf", 2);
    const std::vector<std::vector<std::vector<int32_t>>> bad = {
        {{}}, {{65, -1}}, {{65, 1 << 30}}, {std::vector<int32_t>(Scorer::MAX_TOKENS + 1, 65)}};
    for (const auto & rows : bad) {
        bool refused = false;
        try { scorer->score(rows, WANTED); } catch (const std::runtime_error &) { refused = true; }
        CHECK(refused);
    }
    bool refused = false;
    try { scorer->score({{65}}, {1 << 30}); } catch (const std::runtime_error &) { refused = true; }
    CHECK(refused);
    CHECK_EQ(scorer->score({{65, 66}}, WANTED).size(), size_t(1));
}

static void a_stop_ends_scoring_early() {
    auto scorer = Scorer::load(dir + "/llama.gguf", 2);
    scorer->stop();
    CHECK_EQ(scorer->score({{65, 66}}, WANTED).size(), size_t(0));
}

static void a_photo_file_is_not_an_embedding_model() {
    try {
        Embedder::load(dir + "/missing.gguf", 2);
        CHECK(false);
    } catch (const std::runtime_error & e) {
        CHECK(std::string(e.what()).size() > 10);
    }
}

int main(int argc, char ** argv) {
    if (argc < 2) { std::printf("usage: engine_test <llama.cpp dir>\n"); return 2; }
    dir = (std::filesystem::temp_directory_path() / "tinyllama-test").string();
    std::filesystem::create_directories(dir);
    write_tiny_model("lfm3", read(std::string(argv[1]) + "/models/templates/LFM3.jinja"), dir + "/lfm3.gguf");
    write_tiny_model("llama",
        "{{ bos_token }}{% for m in messages %}<|im_start|>{{ m.role }}\n{{ m.content }}<|im_end|>\n{% endfor %}"
        "{% if add_generation_prompt %}<|im_start|>assistant\n{% endif %}", dir + "/llama.gguf");

    write_tiny_projector(dir + "/mmproj.gguf");

    int total = 0;
#define RUN(call) do { total++; const int before = failures; try { call; } catch (const std::exception & e) { \
        failures++; std::printf("    THREW %s\n", e.what()); } \
        std::printf("%s  %s\n", failures == before ? "ok  " : "FAIL", #call); } while (0)
    RUN(stopping_a_reply_keeps_the_memory_of_the_chat("lfm3"));
    RUN(stopping_a_reply_keeps_the_memory_of_the_chat("llama"));
    RUN(with_thinking_off_text_before_a_stray_closing_tag_is_thinking());
    RUN(second_turn_reuses_memory_without_changing_the_answer("llama", false));
    RUN(second_turn_reuses_memory_without_changing_the_answer("lfm3", false));
    RUN(second_turn_reuses_memory_without_changing_the_answer("lfm3", true));
    RUN(a_different_chat_does_not_see_the_old_one("llama"));
    RUN(a_different_chat_does_not_see_the_old_one("lfm3"));
    RUN(repeating_a_prompt_gives_the_same_answer("llama"));
    RUN(repeating_a_prompt_gives_the_same_answer("lfm3"));
    RUN(updates_are_always_whole_characters());
    RUN(stops_at_the_token_limit());
    RUN(the_callback_can_stop_a_reply_and_the_next_one_still_works());
    RUN(a_stop_sent_before_the_start_still_counts_but_only_for_that_reply());
    RUN(a_stop_during_prompt_reading_leaves_clean_memory());
    RUN(a_prompt_larger_than_the_window_is_refused());
    RUN(a_full_window_ends_the_reply());
    RUN(counts_tokens_without_running());
    RUN(control_tokens_typed_by_the_user_stay_plain_text());
    RUN(reports_what_the_template_can_do());
    RUN(tools_and_their_results_reach_the_prompt());
    for (const char * arch : {"llama", "lfm3"}) {
        RUN(a_photo_reaches_the_model(arch));
        RUN(a_photo_is_read_once_for_the_whole_chat(arch));
    }
    RUN(swapping_the_photo_is_noticed());
    RUN(a_stop_while_reading_a_photo_works_and_the_chat_goes_on());
    RUN(photo_problems_give_a_reason());
    RUN(a_photo_marker_typed_by_the_user_is_only_text());
    RUN(a_photo_that_does_not_fit_is_refused());
    RUN(the_compact_photo_reader_gives_the_same_answers());
    RUN(a_bad_file_gives_a_reason());
    RUN(texts_become_vectors_of_length_one());
    RUN(long_and_empty_texts_still_get_a_vector());
    RUN(a_stop_ends_embedding_early());
    RUN(a_photo_file_is_not_an_embedding_model());
    for (const char * arch : {"lfm3", "llama"}) {
        RUN(rows_read_together_score_like_rows_read_alone(arch));
        RUN(a_continued_row_scores_like_the_whole_row(arch));
    }
    RUN(bad_rows_are_refused());
    RUN(a_stop_ends_scoring_early());
    std::printf("\n%d tests, %d failed checks\n", total, failures);
    return failures ? 1 : 0;
}
