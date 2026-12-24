// Turns text into vectors, so passages can be found by meaning. No JNI here (see engine.h).
#pragma once

#include <atomic>
#include <memory>
#include <string>
#include <vector>

namespace tinyllama {

class Embedder {
  public:
    // Throws std::runtime_error with a readable reason.
    static std::unique_ptr<Embedder> load(const std::string & path, int n_threads);
    ~Embedder();

    int dimensions() const;

    // One vector of length 1 for each text. Text past the model's limit is left out. Returns fewer
    // vectors than texts only after stop().
    std::vector<std::vector<float>> embed(const std::vector<std::string> & texts);

    // Ends embed() after the text it is reading. Safe from any thread; the embedder is then finished.
    void stop() { stopped_ = true; }

  private:
    struct Impl;
    explicit Embedder(std::unique_ptr<Impl> impl);
    std::unique_ptr<Impl> impl_;
    std::atomic<bool>     stopped_{false};
};

}  // namespace tinyllama
