#pragma once
#include <string>

// Writes a tiny random-weight model with a byte-level tokenizer. `arch` is "lfm3" (attention,
// convolution and sliding-window layers) or "llama" (plain attention).
void write_tiny_model(const std::string & arch, const std::string & chat_template, const std::string & path);

// Writes a tiny random-weight photo reader (Gemma 3 layout) for the models above: 28x28 pixels become
// 4 tokens. Like many real files it is stored as 16-bit floats, with a layer width (`n_ff`) that
// does not divide by 32.
void write_tiny_projector(const std::string & path, int n_ff = 72);
