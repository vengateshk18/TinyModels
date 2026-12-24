// TinyModels' own text engine on top of upstream llama.cpp. No JNI here, so the same code runs in
// the host tests (src/test/cpp).
#pragma once

#include <atomic>
#include <cstdint>
#include <functional>
#include <memory>
#include <stdexcept>
#include <string>
#include <vector>

namespace tinyllama {

struct LoadOptions {
    std::string path;
    std::string projector_path;  // the mmproj file that reads photos, empty for none
    int  n_ctx     = 4096;
    int  n_threads = 4;
};

struct Request {
    // Stop requests name an id, so one that arrives before generate() starts is not lost and one
    // that arrives late cannot stop the next reply.
    int64_t     id = 0;
    std::string messages_json;  // OpenAI-style messages array; {"type":"photo"} in a content array is a photo
    std::vector<std::string> photos;  // one file for each of those, in the same order
    std::function<void(float)> on_photo_progress;  // 0 to 1 for each photo that has to be read
    std::string tools_json;     // OpenAI-style tools array, empty for none
    bool        thinking    = false;
    int         max_tokens  = 512;
    float       temperature = 0.7f;
    int         top_k       = 40;
    float       top_p       = 0.95f;
    uint32_t    seed        = 0xFFFFFFFF;  // random
};

enum class StopReason { END = 0, MAX_TOKENS = 1, CONTEXT_FULL = 2, CANCELLED = 3 };

struct Reply {
    StopReason  stop = StopReason::END;
    std::string content;
    std::string reasoning;
    std::string tool_calls_json;  // [{"name":..,"arguments":".."}], empty for none
    int    prompt_tokens    = 0;
    int    reused_tokens    = 0;  // prompt tokens that were still in memory from the last turn
    int    photos_read      = 0;  // photos that were not in memory and had to be read
    int    generated_tokens = 0;
    double prompt_ms        = 0;
    double generate_ms      = 0;
};

struct PromptTooLong : std::runtime_error {
    using std::runtime_error::runtime_error;
};

// Receives the whole reply so far. Returns false to stop.
using OnUpdate = std::function<bool(const std::string & content, const std::string & reasoning)>;

// Every call except stop() must come from one thread at a time.
class Engine {
  public:
    // Throws std::runtime_error with a readable reason.
    static std::unique_ptr<Engine> load(const LoadOptions & options);
    ~Engine();

    Reply generate(const Request & request, const OnUpdate & on_update);
    int   count_tokens(const Request & request) const;

    // Stops the reply with this id, and any older one. Safe from any thread.
    void stop(int64_t request_id);

    int  context_size() const;
    bool supports_tools() const;
    bool supports_thinking() const;
    bool supports_photos() const;

  private:
    struct Impl;
    explicit Engine(std::unique_ptr<Impl> impl);
    std::unique_ptr<Impl> impl_;
};

}  // namespace tinyllama
