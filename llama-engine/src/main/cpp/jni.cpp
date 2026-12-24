// Bridge between LlamaNative.kt and engine.cpp. Text crosses as UTF-8 byte arrays: JNI's own
// strings use a different encoding that breaks on emoji.
#include "embedder.h"
#include "engine.h"
#include "projector.h"
#include "scorer.h"

#include "ggml-backend.h"
#include "llama.h"

#include <android/log.h>
#include <dlfcn.h>
#include <jni.h>

#include <string>
#include <vector>

using namespace tinyllama;

namespace {

constexpr const char * TAG = "TinyLlama";

void throw_java(JNIEnv * env, const char * type, const char * message) {
    if (env->ExceptionCheck()) return;
    if (jclass cls = env->FindClass(type)) env->ThrowNew(cls, message);
}

// Runs `body`, turning C++ exceptions into Java ones.
template <typename T, typename F>
T guarded(JNIEnv * env, T fallback, F body) {
    try {
        return body();
    } catch (const PromptTooLong & e) {
        throw_java(env, "com/ai/tinymodels/llama/LlamaPromptTooLongException", e.what());
    } catch (const std::bad_alloc &) {
        throw_java(env, "java/lang/IllegalStateException", "not enough memory");
    } catch (const std::exception & e) {
        // An exception message can quote model text, which may not be valid for NewStringUTF.
        std::string safe = e.what();
        for (char & c : safe) if ((unsigned char) c >= 0x80) c = '?';
        throw_java(env, "java/lang/IllegalStateException", safe.c_str());
    } catch (...) {
        throw_java(env, "java/lang/IllegalStateException", "unknown native error");
    }
    return fallback;
}

std::string to_string(JNIEnv * env, jbyteArray bytes) {
    if (!bytes) return {};
    std::string out(env->GetArrayLength(bytes), '\0');
    env->GetByteArrayRegion(bytes, 0, out.size(), reinterpret_cast<jbyte *>(out.data()));
    return out;
}

std::vector<std::string> to_strings(JNIEnv * env, jobjectArray items) {
    std::vector<std::string> out;
    for (jsize i = 0; i < env->GetArrayLength(items); i++) {
        const auto item = static_cast<jbyteArray>(env->GetObjectArrayElement(items, i));
        out.push_back(to_string(env, item));
        env->DeleteLocalRef(item);
    }
    return out;
}

jbyteArray to_bytes(JNIEnv * env, const std::string & text) {
    jbyteArray out = env->NewByteArray(text.size());
    if (out) env->SetByteArrayRegion(out, 0, text.size(), reinterpret_cast<const jbyte *>(text.data()));
    return out;
}

Engine * engine(jlong handle) { return reinterpret_cast<Engine *>(handle); }
Embedder * embedder(jlong handle) { return reinterpret_cast<Embedder *>(handle); }
Scorer * scorer(jlong handle) { return reinterpret_cast<Scorer *>(handle); }

std::vector<int32_t> to_ints(JNIEnv * env, jintArray items) {
    std::vector<int32_t> out(env->GetArrayLength(items));
    env->GetIntArrayRegion(items, 0, out.size(), reinterpret_cast<jint *>(out.data()));
    return out;
}

void log_to_android(ggml_log_level level, const char * text, void *) {
    if (level == GGML_LOG_LEVEL_ERROR) __android_log_write(ANDROID_LOG_ERROR, TAG, text);
    if (level == GGML_LOG_LEVEL_WARN) __android_log_write(ANDROID_LOG_WARN, TAG, text);
}

// The libraries stay inside the APK, so there is no folder for ggml to scan. Android can still open
// them by name.
std::string load_best_cpu_library() {
    static const char * const variants[] = {
        "libggml-cpu-android_armv9.2_2.so", "libggml-cpu-android_armv9.2_1.so", "libggml-cpu-android_armv9.0_1.so",
        "libggml-cpu-android_armv8.6_1.so", "libggml-cpu-android_armv8.2_2.so", "libggml-cpu-android_armv8.2_1.so",
        "libggml-cpu-android_armv8.0_1.so",
    };
    const char * best = nullptr;
    int best_score = 0;
    for (const char * name : variants) {
        void * lib = dlopen(name, RTLD_NOW | RTLD_LOCAL);
        if (!lib) {
            __android_log_print(ANDROID_LOG_WARN, TAG, "cannot open %s: %s", name, dlerror());
            continue;
        }
        using score_fn = int (*)();
        const auto score = reinterpret_cast<score_fn>(dlsym(lib, "ggml_backend_score"));
        const int value = score ? score() : 0;
        if (value > best_score) {
            best_score = value;
            best = name;
        }
        dlclose(lib);
    }
    return best && ggml_backend_load(best) ? best : "";
}

}  // namespace

#define JNI(type, name) extern "C" JNIEXPORT type JNICALL Java_com_ai_tinymodels_llama_LlamaNative_##name

JNI(jstring, prepare)(JNIEnv * env, jobject) {
    llama_log_set(log_to_android, nullptr);
    const std::string cpu = guarded(env, std::string(), [] { return load_best_cpu_library(); });
    __android_log_print(ANDROID_LOG_INFO, TAG, "cpu library: %s", cpu.empty() ? "none" : cpu.c_str());
    return env->ExceptionCheck() ? nullptr : env->NewStringUTF(cpu.c_str());
}

JNI(jboolean, writeCompactProjector)(JNIEnv * env, jobject, jbyteArray from, jbyteArray to) {
    return guarded(env, jboolean(JNI_FALSE), [&] { return jboolean(write_compact_projector(to_string(env, from), to_string(env, to))); });
}

JNI(jlong, load)(JNIEnv * env, jobject, jbyteArray path, jbyteArray projector, jint n_ctx, jint n_threads) {
    return guarded(env, jlong(0), [&] {
        LoadOptions options;
        options.path      = to_string(env, path);
        options.projector_path = to_string(env, projector);
        options.n_ctx     = n_ctx;
        options.n_threads = n_threads;
        return reinterpret_cast<jlong>(Engine::load(options).release());
    });
}

JNI(void, free)(JNIEnv *, jobject, jlong handle) { delete engine(handle); }
JNI(void, stop)(JNIEnv *, jobject, jlong handle, jlong request_id) { engine(handle)->stop(request_id); }
JNI(jint, contextSize)(JNIEnv *, jobject, jlong handle) { return engine(handle)->context_size(); }
JNI(jboolean, supportsTools)(JNIEnv * env, jobject, jlong handle) {
    return guarded(env, jboolean(JNI_FALSE), [&] { return jboolean(engine(handle)->supports_tools()); });
}

JNI(jboolean, supportsPhotos)(JNIEnv *, jobject, jlong handle) { return engine(handle)->supports_photos(); }

JNI(jint, countTokens)(JNIEnv * env, jobject, jlong handle, jbyteArray messages, jobjectArray photos, jbyteArray tools, jboolean thinking) {
    return guarded(env, jint(0), [&] {
        Request request;
        request.messages_json = to_string(env, messages);
        request.photos        = to_strings(env, photos);
        request.tools_json    = to_string(env, tools);
        request.thinking      = thinking;
        return jint(engine(handle)->count_tokens(request));
    });
}

JNI(void, generate)(JNIEnv * env, jobject, jlong handle, jlong id, jbyteArray messages, jobjectArray photos, jbyteArray tools,
                    jboolean thinking, jint max_tokens, jfloat temperature, jint top_k, jfloat top_p, jobject listener) {
    const jclass    cls     = env->GetObjectClass(listener);
    const jmethodID on_text = env->GetMethodID(cls, "onText", "([B[B)Z");
    const jmethodID on_done = env->GetMethodID(cls, "onDone", "(I[B[B[BIIIJJ)V");
    const jmethodID on_photo = env->GetMethodID(cls, "onPhoto", "(F)V");
    if (!on_text || !on_done || !on_photo) return;

    guarded(env, 0, [&] {
        Request request;
        request.id            = id;
        request.messages_json = to_string(env, messages);
        request.photos        = to_strings(env, photos);
        request.tools_json    = to_string(env, tools);
        request.thinking      = thinking;
        request.max_tokens    = max_tokens;
        request.temperature   = temperature;
        request.top_k         = top_k;
        request.top_p         = top_p;

        request.on_photo_progress = [&](float progress) {
            // An exception thrown here is still pending when generate() returns, and stops it there.
            if (!env->ExceptionCheck()) env->CallVoidMethod(listener, on_photo, progress);
        };

        const Reply reply = engine(handle)->generate(request, [&](const std::string & content, const std::string & reasoning) {
            // One reply makes thousands of calls, so give the references back each time.
            if (env->PushLocalFrame(4) != 0) return false;
            const bool more = env->CallBooleanMethod(listener, on_text, to_bytes(env, content), to_bytes(env, reasoning));
            const bool failed = env->ExceptionCheck();
            env->PopLocalFrame(nullptr);
            return more && !failed;
        });
        if (env->ExceptionCheck()) return 0;
        env->CallVoidMethod(listener, on_done, jint(reply.stop), to_bytes(env, reply.content), to_bytes(env, reply.reasoning),
                            to_bytes(env, reply.tool_calls_json), jint(reply.prompt_tokens), jint(reply.reused_tokens),
                            jint(reply.generated_tokens), jlong(reply.prompt_ms), jlong(reply.generate_ms));
        return 0;
    });
}

JNI(jlong, loadEmbedder)(JNIEnv * env, jobject, jbyteArray path, jint n_threads) {
    return guarded(env, jlong(0), [&] { return reinterpret_cast<jlong>(Embedder::load(to_string(env, path), n_threads).release()); });
}

JNI(void, freeEmbedder)(JNIEnv *, jobject, jlong handle) { delete embedder(handle); }
JNI(void, stopEmbedder)(JNIEnv *, jobject, jlong handle) { embedder(handle)->stop(); }

JNI(jobjectArray, embed)(JNIEnv * env, jobject, jlong handle, jobjectArray texts) {
    return guarded(env, jobjectArray(nullptr), [&] {
        const auto vectors = embedder(handle)->embed(to_strings(env, texts));
        const jclass type = env->FindClass("[F");
        jobjectArray out = type ? env->NewObjectArray(vectors.size(), type, nullptr) : nullptr;
        for (size_t i = 0; out && i < vectors.size(); i++) {
            const jfloatArray row = env->NewFloatArray(vectors[i].size());
            if (!row) return jobjectArray(nullptr);
            env->SetFloatArrayRegion(row, 0, vectors[i].size(), vectors[i].data());
            env->SetObjectArrayElement(out, i, row);
            env->DeleteLocalRef(row);
        }
        return out;
    });
}

JNI(jlong, loadScorer)(JNIEnv * env, jobject, jbyteArray path, jint n_threads) {
    return guarded(env, jlong(0), [&] { return reinterpret_cast<jlong>(Scorer::load(to_string(env, path), n_threads).release()); });
}

JNI(void, freeScorer)(JNIEnv *, jobject, jlong handle) { delete scorer(handle); }

JNI(jfloatArray, score)(JNIEnv * env, jobject, jlong handle, jintArray tokens, jintArray lengths, jintArray wanted) {
    return guarded(env, jfloatArray(nullptr), [&] {
        const auto flat = to_ints(env, tokens);
        std::vector<std::vector<int32_t>> rows;
        auto at = flat.begin();
        for (const int32_t length : to_ints(env, lengths)) {
            if (length < 0 || length > flat.end() - at) throw std::runtime_error("the rows do not fit their lengths");
            rows.emplace_back(at, at + length);
            at += length;
        }
        std::vector<float> all;
        for (const auto & row : scorer(handle)->score(rows, to_ints(env, wanted))) all.insert(all.end(), row.begin(), row.end());
        const jfloatArray out = env->NewFloatArray(all.size());
        if (out) env->SetFloatArrayRegion(out, 0, all.size(), all.data());
        return out;
    });
}
