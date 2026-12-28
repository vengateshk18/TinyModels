#include <jni.h>
#include <array>
#include <atomic>
#include <cmath>
#include <cstdlib>
#include <memory>
#include <mutex>
#include <string>
#include <vector>

#include "stable-diffusion.h"
#include "ggml-backend.h"
#if defined(TINY_IMAGE_VULKAN)
#include "ggml-vulkan.h"
#endif
#include "png_writer.h"

namespace {
// Stable statuses consumed by SdCppImageBackend. Never forward upstream error
// strings: they can include prompts or private device paths.
enum Status : jint { OK = 0, INVALID_REQUEST, INVALID_MODEL, LOW_RAM, CANCELLED, LOW_STORAGE, FAILED, BACKEND_UNAVAILABLE };
Status status(sd_status_t code) {
    switch (code) {
        case SD_STATUS_OK: return OK;
        case SD_STATUS_OUT_OF_MEMORY: return LOW_RAM;
        case SD_STATUS_CANCELLED: return CANCELLED;
        case SD_STATUS_LOAD_FAILED:
        case SD_STATUS_UNSUPPORTED: return INVALID_MODEL;
        case SD_STATUS_INVALID_ARGUMENT:
        case SD_STATUS_OUT_OF_RANGE: return INVALID_REQUEST;
        default: return FAILED;
    }
}

using Options = std::unique_ptr<sd_opt_t, decltype(&sd_opt_free)>;
struct Session {
    sd_ctx_t* ctx = nullptr;
    std::array<std::string, 4> files;
    std::array<std::string, 4> canonicalFiles;
    std::atomic<jlong> cancelled{0};
#if defined(TINY_IMAGE_VULKAN)
    ggml_backend_reg_t vulkanRegistry = nullptr;
#endif
    ~Session() {
        if (ctx) sd_ctx_free(ctx);
#if defined(TINY_IMAGE_VULKAN)
        // Remove the Vulkan device from GGML's registry only after all native
        // work for this session is drained. CPU fallback cannot enumerate it.
        if (vulkanRegistry) ggml_backend_unload(vulkanRegistry);
#endif
    }
};

// No implicit dependencies, prompt-supplied files, scripts, or file writes.
bool allowed(const char* path, sd_dgl_file_access_t access, void* userdata) {
    if (access != SD_DGL_FILE_READ_MODEL || !path || !*path) return false;
    const auto& session = *static_cast<Session*>(userdata);
    for (size_t i = 0; i < session.files.size(); ++i) {
        if (session.files[i] == path || session.canonicalFiles[i] == path) return true;
    }
    return false;
}

// Paths and sampler names contain only ASCII. Never use GetStringUTFChars on prompts.
std::string ascii(JNIEnv* env, jstring text) {
    if (!text || env->ExceptionCheck()) return {};
    const auto length = env->GetStringUTFLength(text);
    if (length < 1 || length > 4096) return {};
    std::string result(length, '\0');
    env->GetStringUTFRegion(text, 0, env->GetStringLength(text), result.data());
    return result;
}

std::string utf8(JNIEnv* env, jbyteArray data, jsize limit) {
    if (!data || env->ExceptionCheck()) return {};
    jsize length = env->GetArrayLength(data);
    if (length < 1 || length > limit) return {};
    std::string value(length, '\0');
    env->GetByteArrayRegion(data, 0, length, reinterpret_cast<jbyte*>(value.data()));
    return value;
}

struct Progress {
    JNIEnv* env;
    jobject receiver;
    jmethodID step;
    Session* session;
    jlong run;
    bool callbackFailed = false;
};

// The pinned API guarantees synchronous callbacks on the executing thread.
// A cancellation that raced the native entry can arrive before sd.cpp marks
// its run active; reapply that request at the first engine event.
void progress(const sd_generation_progress_t* event, void* data) {
    auto& p = *static_cast<Progress*>(data);
    if (!p.callbackFailed && p.session->cancelled.load() != p.run &&
        event && event->stage && strcmp(event->stage, "sampling") == 0) {
        p.env->CallVoidMethod(p.receiver, p.step, jint(event->completed), jint(event->total));
        p.callbackFailed = p.env->ExceptionCheck();
    }
    if (p.callbackFailed || p.session->cancelled.load() == p.run) {
        sd_cancel_generation(p.session->ctx, SD_CANCEL_ALL);
    }
}
} // namespace

extern "C" JNIEXPORT jboolean JNICALL
Java_com_ai_tinymodels_core_imagegen_StableDiffusionBridge_nativeVulkanRegistered(JNIEnv*, jobject) {
    return ggml_backend_reg_by_name("Vulkan") != nullptr;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_ai_tinymodels_core_imagegen_StableDiffusionBridge_nativeLoad(
    JNIEnv* env, jobject, jlongArray out, jstring checkpoint, jstring vae, jstring tae,
    jstring clip, jint threads, jboolean vulkan) try {
    if (!out || env->GetArrayLength(out) != 1 || threads < 1 || threads > 4) return INVALID_MODEL;
    static std::once_flag silent;
    std::call_once(silent, [] {
        sd_set_log_callback([](sd_log_level_t, const char*, void*) {}, nullptr, false);
    });
    // Explicit CPU is essential even in a multi-backend build; only accelerate
    // diffusion on a real registered GPU, keeping the text encoder and VAE on CPU.
    auto session = std::make_unique<Session>();
    std::string backend = "CPU";
    if (vulkan) {
#if defined(TINY_IMAGE_VULKAN)
        // The CPU registry constructor is compiled without automatic Vulkan.
        // This is the sole path that starts the Vulkan driver.
        session->vulkanRegistry = ggml_backend_vk_reg();
        if (!session->vulkanRegistry) return BACKEND_UNAVAILABLE;
        ggml_backend_register(session->vulkanRegistry);
        const size_t bytes = sd_list_devices(nullptr, 0);
        if (bytes == 0 || bytes > 64 * 1024) return BACKEND_UNAVAILABLE;
        std::vector<char> devices(bytes + 1, '\0');
        sd_list_devices(devices.data(), devices.size());
        const std::string list(devices.data());
        size_t pos = 0;
        bool found = false;
        while (pos < list.size()) {
            const size_t end = list.find('\n', pos);
            const auto line = list.substr(pos, end == std::string::npos ? end : end - pos);
            const auto name = line.substr(0, line.find('\t'));
            if (name.size() > 6 && name.compare(0, 6, "Vulkan") == 0 &&
                name.find_first_not_of("0123456789", 6) == std::string::npos) {
                backend += ",diffusion=" + name;
                found = true;
                break;
            }
            if (end == std::string::npos) break;
            pos = end + 1;
        }
        if (!found) return BACKEND_UNAVAILABLE;
#else
        return BACKEND_UNAVAILABLE;
#endif
    }
    session->files = {ascii(env, checkpoint), ascii(env, vae), ascii(env, tae), ascii(env, clip)};
    if (env->ExceptionCheck() || session->files[0].empty()) return INVALID_MODEL;
    Options opts(sd_ctx_opt_create(), sd_opt_free);
    if (!opts) return LOW_RAM;
    const char* keys[] = {"model_path", "vae_path", "taesd_path", "clip_l_path"};
    for (size_t i = 0; i < session->files.size(); ++i) {
        if (session->files[i].empty()) continue;
        // Android aliases /data/user/0 to /data/data. sd.cpp probes the original
        // spelling and then reopens the canonical one. Resolve only trusted
        // manifest paths, never arbitrary file names supplied by a prompt.
        std::unique_ptr<char, decltype(&free)> resolved(realpath(session->files[i].c_str(), nullptr), free);
        if (!resolved) return INVALID_MODEL;
        session->canonicalFiles[i] = resolved.get();
        const auto code = sd_opt_set_string(opts.get(), keys[i], session->files[i].c_str());
        if (code != SD_STATUS_OK) return status(code);
    }
    // Release each component after its last use (CLIP, denoiser, decoder).
    if (sd_opt_set_string(opts.get(), "backend", backend.c_str()) != SD_STATUS_OK ||
        sd_opt_set_int(opts.get(), "n_threads", threads) != SD_STATUS_OK ||
        sd_opt_set_bool(opts.get(), "enable_mmap", true) != SD_STATUS_OK ||
        sd_opt_set_bool(opts.get(), "run_once", true) != SD_STATUS_OK) return FAILED;
    auto code = sd_ctx_create(opts.get(), &session->ctx);
    if (code != SD_STATUS_OK) return status(code);
    code = sd_ctx_set_file_access_callback(session->ctx, allowed, session.get());
    if (code != SD_STATUS_OK) return status(code);
    const jlong handle = reinterpret_cast<jlong>(session.get());
    env->SetLongArrayRegion(out, 0, 1, &handle);
    if (env->ExceptionCheck()) return FAILED;
    session.release();
    return OK;
} catch (const std::bad_alloc&) { return LOW_RAM; }
  catch (...) { return FAILED; }

extern "C" JNIEXPORT jint JNICALL
Java_com_ai_tinymodels_core_imagegen_StableDiffusionBridge_nativeGenerate(
    JNIEnv* env, jobject, jlong handle, jlong run, jstring path, jbyteArray prompt,
    jbyteArray negative, jint width, jint height, jint steps, jfloat cfg, jlong seed,
    jstring sampler, jstring scheduler, jint clipSkip, jboolean tiled, jbyteArray start,
    jfloat strength, jobject receiver) try {
    auto* session = reinterpret_cast<Session*>(handle);
    if (!session || !receiver || run <= 0 || width < 64 || width > 1024 || width % 64 ||
        height < 64 || height > 1024 || height % 64 || steps < 1 || steps > 100 ||
        !std::isfinite(cfg) || cfg < 1 || cfg > 20) return INVALID_REQUEST;
    const auto dest = ascii(env, path);
    const auto method = ascii(env, sampler);
    const auto schedule = ascii(env, scheduler);
    const auto text = utf8(env, prompt, 16384);
    const auto neg = utf8(env, negative, 16384);
    if (env->ExceptionCheck() || dest.empty() || text.empty() ||
        (method != "euler_a" && method != "euler" && method != "dpm++2m" && method != "dpm++2m_sde" && method != "lcm") ||
        (schedule != "discrete" && schedule != "karras") || clipSkip < 0 || clipSkip > 2) return INVALID_REQUEST;
    // Owned until the image is finished: the options only keep their own reference.
    std::unique_ptr<sd_tensor_t, decltype(&sd_tensor_free)> init(nullptr, sd_tensor_free);
    if (start) {
        const jsize bytes = env->GetArrayLength(start);
        if (bytes != width * height * 3 || !std::isfinite(strength) || strength <= 0 || strength > 1) return INVALID_REQUEST;
        std::vector<uint8_t> pixels(bytes);
        env->GetByteArrayRegion(start, 0, bytes, reinterpret_cast<jbyte*>(pixels.data()));
        if (env->ExceptionCheck()) return FAILED;
        const int64_t shape[] = {3, width, height};
        init.reset(sd_tensor_create(SD_TENSOR_U8, 3, shape, pixels.data(), pixels.size()));
        if (!init) return LOW_RAM;
    }
    if (session->cancelled.load() == run) return CANCELLED;

    Options opts(sd_img_gen_opt_create(), sd_opt_free);
    if (!opts) return LOW_RAM;
    if (sd_opt_set_string(opts.get(), "prompt", text.c_str()) != SD_STATUS_OK ||
        sd_opt_set_string(opts.get(), "negative_prompt", neg.c_str()) != SD_STATUS_OK ||
        sd_opt_set_int(opts.get(), "width", width) != SD_STATUS_OK ||
        sd_opt_set_int(opts.get(), "height", height) != SD_STATUS_OK ||
        sd_opt_set_int(opts.get(), "seed", seed) != SD_STATUS_OK ||
        sd_opt_set_int(opts.get(), "sample.steps", steps) != SD_STATUS_OK ||
        sd_opt_set_string(opts.get(), "sample.method", method.c_str()) != SD_STATUS_OK ||
        sd_opt_set_string(opts.get(), "sample.scheduler", schedule.c_str()) != SD_STATUS_OK ||
        (clipSkip && sd_opt_set_int(opts.get(), "clip_skip", clipSkip) != SD_STATUS_OK) ||
        (tiled && sd_opt_set_bool(opts.get(), "vae_tiling.enabled", true) != SD_STATUS_OK) ||
        (init && (sd_opt_set_tensor(opts.get(), "init_image", init.get()) != SD_STATUS_OK ||
                  sd_opt_set_float(opts.get(), "strength", strength) != SD_STATUS_OK)) ||
        sd_opt_set_float(opts.get(), "sample.guidance.txt_cfg", cfg) != SD_STATUS_OK) return INVALID_REQUEST;

    const auto cls = env->GetObjectClass(receiver);
    if (!cls) return FAILED;
    const auto step = env->GetMethodID(cls, "step", "(II)V");
    if (!step) return FAILED;
    Progress callback{env, receiver, step, session, run};
    sd_progress_options_t noPreviews{};
    auto code = sd_ctx_set_progress_callback(session->ctx, progress, &callback, &noPreviews);
    if (code != SD_STATUS_OK) return status(code);
    sd_result_t* result = nullptr;
    code = sd_generate_image(session->ctx, opts.get(), &result);
    sd_ctx_set_progress_callback(session->ctx, nullptr, nullptr, nullptr);
    std::unique_ptr<sd_result_t, decltype(&sd_result_free)> owned(result, sd_result_free);
    if (callback.callbackFailed) return FAILED;
    if (session->cancelled.load() == run) return CANCELLED;
    if (code != SD_STATUS_OK) return status(code);
    if (!result || sd_result_get_image_count(result) != 1) return FAILED;

    const auto* im = sd_result_get_image(result, 0);
    if (!im || sd_tensor_type(im) != SD_TENSOR_U8 || sd_tensor_rank(im) != 3 ||
        sd_tensor_dim(im, 1) != width || sd_tensor_dim(im, 2) != height) return FAILED;
    int error = tiny_png::write(dest, static_cast<const uint8_t*>(sd_tensor_data(im)),
                                sd_tensor_byte_size(im), width, height, sd_tensor_dim(im, 0));
    if (session->cancelled.load() == run) return CANCELLED;
    if (error == ENOSPC || error == EDQUOT) return LOW_STORAGE;
    if (error == ENOMEM) return LOW_RAM;
    return error ? FAILED : OK;
} catch (const std::bad_alloc&) { return LOW_RAM; }
  catch (...) { return FAILED; }

extern "C" JNIEXPORT void JNICALL
Java_com_ai_tinymodels_core_imagegen_StableDiffusionBridge_nativeCancel(
    JNIEnv*, jobject, jlong handle, jlong run) {
    auto* session = reinterpret_cast<Session*>(handle);
    if (!session) return;
    session->cancelled.store(run);
    sd_cancel_generation(session->ctx, SD_CANCEL_ALL);
}

extern "C" JNIEXPORT void JNICALL
Java_com_ai_tinymodels_core_imagegen_StableDiffusionBridge_nativeClose(
    JNIEnv*, jobject, jlong handle) {
    delete reinterpret_cast<Session*>(handle);
}
