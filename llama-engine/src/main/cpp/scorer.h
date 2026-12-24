// Reads short token rows and says how likely each of some next tokens is. For models that answer with
// a single token instead of text, such as the chess model. No JNI here (see engine.h).
#pragma once

#include <atomic>
#include <cstdint>
#include <memory>
#include <string>
#include <vector>

namespace tinyllama {

class Scorer {
  public:
    static constexpr int MAX_TOKENS = 96;  // in one row
    static constexpr int MAX_ROWS   = 16;  // read at the same time; score() takes any number

    // Throws std::runtime_error with a readable reason.
    static std::unique_ptr<Scorer> load(const std::string & path, int n_threads);
    ~Scorer();

    // For each row the logits of `wanted` after its last token. A row that only adds to the row at the
    // same place in the last call is continued, not read again. Returns fewer rows only after stop().
    std::vector<std::vector<float>> score(const std::vector<std::vector<int32_t>> & rows, const std::vector<int32_t> & wanted);

    // Ends score() after the rows it is reading. Safe from any thread; the scorer is then finished.
    void stop() { stopped_ = true; }

  private:
    struct Impl;
    explicit Scorer(std::unique_ptr<Impl> impl);
    std::unique_ptr<Impl> impl_;
    std::atomic<bool>     stopped_{false};
};

}  // namespace tinyllama
