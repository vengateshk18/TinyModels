// Bounded pixel-only encoder. No plaintext prompt is written, even to a temporary
// file. GalleryPng adds authenticated, encrypted metadata to the private copy.
#pragma once

#include <cerrno>
#include <cstdio>
#include <cstdint>
#include <cstring>
#include <fcntl.h>
#include <string>
#include <sys/stat.h>
#include <unistd.h>
#include <vector>
#include <zlib.h>

namespace tiny_png {
inline void be32(uint8_t* bytes, uint32_t v) {
    bytes[0] = v >> 24;
    bytes[1] = v >> 16;
    bytes[2] = v >> 8;
    bytes[3] = v;
}

inline bool chunk(FILE* out, const char* name, const void* data, uint32_t size) {
    uint8_t length[4], checksum[4];
    be32(length, size);
    uLong crc = crc32(0, reinterpret_cast<const Bytef*>(name), 4);
    if (size) crc = crc32(crc, static_cast<const Bytef*>(data), size);
    be32(checksum, crc);
    return fwrite(length, 1, 4, out) == 4 && fwrite(name, 1, 4, out) == 4 &&
           (!size || fwrite(data, 1, size, out) == size) && fwrite(checksum, 1, 4, out) == 4;
}

// Returns errno values. The engine already allocated a unique, empty temporary
// file. Fail closed on links and existing output rather than truncate or create.
inline int write(const std::string& path, const uint8_t* pixels, size_t byteCount,
                 int width, int height, int channels) {
    if (!pixels || width < 1 || height < 1 || width > 1024 || height > 1024 ||
        (channels != 3 && channels != 4) || byteCount != size_t(width) * height * channels) return EINVAL;

    const size_t stride = width * channels;
    std::vector<uint8_t> raw((stride + 1) * height);
    for (int y = 0; y < height; ++y) {
        // Filter 0: leave each scanline intact.
        memcpy(raw.data() + y * (stride + 1) + 1, pixels + y * stride, stride);
    }
    uLongf size = compressBound(raw.size());
    std::vector<uint8_t> compressed(size);
    int result = compress2(compressed.data(), &size, raw.data(), raw.size(), Z_BEST_SPEED);
    if (result != Z_OK) return result == Z_MEM_ERROR ? ENOMEM : EIO;

    const uint8_t signature[] = {137, 80, 78, 71, 13, 10, 26, 10};
    uint8_t header[13] = {};
    be32(header, width);
    be32(header + 4, height);
    header[8] = 8;
    header[9] = channels == 3 ? 2 : 6;

    const int fd = open(path.c_str(), O_WRONLY | O_NOFOLLOW | O_CLOEXEC | O_NONBLOCK);
    if (fd < 0) return errno;
    struct stat info{};
    if (fstat(fd, &info) || !S_ISREG(info.st_mode) || info.st_size != 0 || info.st_nlink != 1) {
        close(fd);
        return EINVAL;
    }
    FILE* out = fdopen(fd, "wb");
    if (!out) {
        const int saved = errno;
        close(fd);
        return saved;
    }
    bool ok = fwrite(signature, 1, sizeof(signature), out) == sizeof(signature) &&
              chunk(out, "IHDR", header, sizeof(header)) &&
              chunk(out, "IDAT", compressed.data(), size) &&
              chunk(out, "IEND", nullptr, 0);
    int error = ok ? 0 : (errno ? errno : EIO);
    if (fclose(out) && !error) error = errno ? errno : EIO;
    return error;
}
} // namespace tiny_png
