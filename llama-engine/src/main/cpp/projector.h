#pragma once
#include <string>

namespace tinyllama {

// Writes a copy of a photo reader (mmproj file) with its big matrices in 8 bits. Phones read a photo
// about three times as fast with it, and it needs half the memory. Returns false, leaving no file
// behind, when the original cannot be read or has nothing to gain.
bool write_compact_projector(const std::string & from, const std::string & to);

}  // namespace tinyllama
