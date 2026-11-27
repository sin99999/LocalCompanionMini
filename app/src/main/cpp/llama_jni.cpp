#include <jni.h>
#include <android/log.h>
#include <unistd.h>
#include <algorithm>
#include <atomic>
#include <cstdio>
#include <mutex>
#include <string>
#include <vector>

#include "ggml-backend.h"
#include "llama.h"

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, "MiniLlama", __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, "MiniLlama", __VA_ARGS__)

namespace {

std::mutex g_mu;
llama_model *g_model = nullptr;
llama_context *g_ctx = nullptr;
llama_sampler *g_smpl = nullptr;
std::atomic<bool> g_stop{false};
bool g_backend = false;

void free_locked() {
    if (g_smpl) {
        llama_sampler_free(g_smpl);
        g_smpl = nullptr;
    }
    if (g_ctx) {
        llama_free(g_ctx);
        g_ctx = nullptr;
    }
    if (g_model) {
        llama_model_free(g_model);
        g_model = nullptr;
    }
}

int cpu_max_khz(int cpu) {
    char path[128];
    std::snprintf(path, sizeof(path),
        "/sys/devices/system/cpu/cpu%d/cpufreq/cpuinfo_max_freq", cpu);
    FILE *f = std::fopen(path, "r");
    if (!f) {
        return 0;
    }
    long khz = 0;
    if (std::fscanf(f, "%ld", &khz) != 1) {
        khz = 0;
    }
    std::fclose(f);
    return (int)khz;
}

// Fast cores = max-freq cluster (not LITTLE). Cap count for heat.
// MediaTek: threads > big-core count can collapse (~100x). Pixel: all 9
// cores heat and throttle. Japanese Pixel notes + llama.cpp #21763.
void pick_threads(int requested, int *gen, int *batch) {
    const long nproc_l = sysconf(_SC_NPROCESSORS_ONLN);
    int n = nproc_l > 0 ? (int)nproc_l : 1;
    if (requested > 0) {
        *gen = std::max(1, requested);
        *batch = std::max(*gen, std::min(4, *gen + 1));
        return;
    }
    int maxk = 0;
    std::vector<int> khz((size_t)n, 0);
    for (int i = 0; i < n; i++) {
        khz[(size_t)i] = cpu_max_khz(i);
        if (khz[(size_t)i] > maxk) {
            maxk = khz[(size_t)i];
        }
    }
    int fast = 0;
    if (maxk > 0) {
        const int floor_k = (int)((long)maxk * 70 / 100);
        for (int i = 0; i < n; i++) {
            if (khz[(size_t)i] >= floor_k) {
                fast++;
            }
        }
    }
    if (fast < 2) {
        fast = std::max(2, n / 3);
        if (fast > 4) {
            fast = 4;
        }
    }
    *gen = std::max(2, std::min(3, fast));
    *batch = std::max(*gen, std::min(4, fast));
}

void rebuild_sampler_locked(float temp, int top_k, float top_p) {
    if (g_smpl) {
        llama_sampler_free(g_smpl);
        g_smpl = nullptr;
    }
    if (temp < 0.f) {
        temp = 0.f;
    }
    if (temp > 2.f) {
        temp = 2.f;
    }
    if (top_k < 1) {
        top_k = 1;
    }
    if (top_k > 100) {
        top_k = 100;
    }
    if (top_p < 0.05f) {
        top_p = 0.05f;
    }
    if (top_p > 1.f) {
        top_p = 1.f;
    }
    g_smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(g_smpl, llama_sampler_init_top_k(top_k));
    llama_sampler_chain_add(g_smpl, llama_sampler_init_top_p(top_p, 1));
    llama_sampler_chain_add(g_smpl, llama_sampler_init_temp(temp));
    llama_sampler_chain_add(g_smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
}

int utf8_lead_len(unsigned char c) {
    if (c < 0x80) {
        return 1;
    }
    if ((c & 0xE0) == 0xC0) {
        return 2;
    }
    if ((c & 0xF0) == 0xE0) {
        return 3;
    }
    if ((c & 0xF8) == 0xF0) {
        return 4;
    }
    return -1;
}

// Bytes that are complete UTF-8 characters. Trailing incomplete sequence stays in `s`.
size_t utf8_complete_len(const std::string &s) {
    size_t i = 0;
    const auto *p = reinterpret_cast<const unsigned char *>(s.data());
    const size_t n = s.size();
    while (i < n) {
        const int need = utf8_lead_len(p[i]);
        if (need < 1) {
            break;
        }
        if (i + (size_t)need > n) {
            break;
        }
        bool ok = true;
        for (int k = 1; k < need; k++) {
            if ((p[i + (size_t)k] & 0xC0) != 0x80) {
                ok = false;
                break;
            }
        }
        if (!ok) {
            break;
        }
        i += (size_t)need;
    }
    return i;
}

size_t utf8_cut_before(const std::string &s, size_t keep_tail) {
    if (s.size() <= keep_tail) {
        return 0;
    }
    size_t cut = s.size() - keep_tail;
    while (cut > 0 && (static_cast<unsigned char>(s[cut]) & 0xC0) == 0x80) {
        cut--;
    }
    return cut;
}

struct Utf8Hold {
    std::string rest;

    std::string push(const std::string &in) {
        rest += in;
        const size_t n = utf8_complete_len(rest);
        std::string out = rest.substr(0, n);
        rest.erase(0, n);
        if (rest.size() > 8) {
            // Longer than any valid UTF-8 tail: garbage bytes, drop them.
            rest.clear();
        }
        return out;
    }

    std::string flush() {
        std::string out = rest;
        rest.clear();
        return out;
    }
};

jstring jstr(JNIEnv *env, const std::string &s) {
    // NewStringUTF aborts on 4-byte UTF-8. Go through Java String(byte[], UTF-8).
    jbyteArray bytes = env->NewByteArray((jsize)s.size());
    if (bytes == nullptr) {
        return env->NewStringUTF("");
    }
    if (!s.empty()) {
        env->SetByteArrayRegion(bytes, 0, (jsize)s.size(), reinterpret_cast<const jbyte *>(s.data()));
    }
    jclass cls = env->FindClass("java/lang/String");
    jmethodID ctor = env->GetMethodID(cls, "<init>", "([BLjava/lang/String;)V");
    jstring cs = env->NewStringUTF("UTF-8");
    jstring out = reinterpret_cast<jstring>(env->NewObject(cls, ctor, bytes, cs));
    env->DeleteLocalRef(bytes);
    env->DeleteLocalRef(cs);
    env->DeleteLocalRef(cls);
    if (out == nullptr) {
        env->ExceptionClear();
        return env->NewStringUTF("");
    }
    return out;
}

bool call_status(JNIEnv *env, jobject callback, jmethodID on_status, const std::string &msg) {
    if (!on_status) {
        return true;
    }
    jstring jp = jstr(env, msg);
    env->CallVoidMethod(callback, on_status, jp);
    env->DeleteLocalRef(jp);
    return !env->ExceptionCheck();
}

bool call_piece(JNIEnv *env, jobject callback, jmethodID on_piece, const std::string &piece) {
    if (piece.empty()) {
        return true;
    }
    jstring jp = jstr(env, piece);
    env->CallVoidMethod(callback, on_piece, jp);
    env->DeleteLocalRef(jp);
    return !env->ExceptionCheck();
}

// Drop Gemma 4 thought / channel markup; tags may split across tokens.
// Kotlin ReplySanitizer still cleans the final reply (ghost planning without tags).
struct ThoughtFilter {
    std::string buf;
    bool hiding = false;

    static bool is_tag_prefix(const std::string &s, size_t from) {
        static const char *kTags[] = {
                "<|channel>thought",
                "<|channel>",
                "<channel|>",
                "<channel>",
                "ThinkingProcess",
        };
        const size_t n = s.size() - from;
        for (const char *tag : kTags) {
            const size_t tlen = std::char_traits<char>::length(tag);
            const size_t m = std::min(n, tlen);
            if (m > 0 && s.compare(from, m, tag, m) == 0) {
                return true;
            }
        }
        return false;
    }

    bool emit_visible(JNIEnv *env, jobject cb, jmethodID on_piece, std::string chunk) {
        // Orphan closes must not reach the bubble.
        for (;;) {
            const auto e = chunk.find("<channel|>");
            if (e == std::string::npos) {
                break;
            }
            chunk.erase(e, 10);
        }
        for (;;) {
            const auto e = chunk.find("<channel>");
            if (e == std::string::npos) {
                break;
            }
            chunk.erase(e, 9);
        }
        if (chunk.empty()) {
            return true;
        }
        return call_piece(env, cb, on_piece, chunk);
    }

    bool feed(JNIEnv *env, jobject cb, jmethodID on_piece, const std::string &piece) {
        buf += piece;
        while (true) {
            if (!hiding) {
                const auto th = buf.find("<|channel>thought");
                const auto tp = buf.find("ThinkingProcess");
                size_t p = std::string::npos;
                if (th != std::string::npos && tp != std::string::npos) {
                    p = std::min(th, tp);
                } else if (th != std::string::npos) {
                    p = th;
                } else if (tp != std::string::npos) {
                    p = tp;
                }
                if (p != std::string::npos) {
                    if (!emit_visible(env, cb, on_piece, buf.substr(0, p))) {
                        return false;
                    }
                    buf.erase(0, p);
                    hiding = true;
                    continue;
                }
                if (buf.size() > 24) {
                    const size_t cut = utf8_cut_before(buf, 24);
                    if (cut == 0) {
                        break;
                    }
                    // Keep a short tail so split tags / "ThinkingProcess" can still match.
                    if (!emit_visible(env, cb, on_piece, buf.substr(0, cut))) {
                        return false;
                    }
                    buf.erase(0, cut);
                }
                break;
            }
            const auto e = buf.find("<channel|>");
            if (e == std::string::npos) {
                if (buf.size() > 256) {
                    buf.erase(0, buf.size() - 32);
                }
                break;
            }
            buf.erase(0, e + 10);
            hiding = false;
        }
        return true;
    }

    bool flush(JNIEnv *env, jobject cb, jmethodID on_piece) {
        if (hiding || buf.empty()) {
            return true;
        }
        const auto p = buf.rfind('<');
        if (p != std::string::npos && is_tag_prefix(buf, p)) {
            buf.erase(p);
        }
        if (buf.size() >= 8) {
            const auto t = buf.rfind("Thinking");
            if (t != std::string::npos && is_tag_prefix(buf, t)) {
                buf.erase(t);
            }
        }
        if (buf.empty()) {
            return true;
        }
        return emit_visible(env, cb, on_piece, buf);
    }
};

bool load_progress(float progress, void * /* ud */) {
    LOGI("load %.0f%%", progress * 100.0f);
    return !g_stop.load();
}

} // namespace

extern "C" JNIEXPORT void JNICALL
Java_com_localcompanion_mini_engine_LlamaBridge_nativeInit(JNIEnv *env, jclass /* clazz */, jstring jdir) {
    if (g_backend) {
        return;
    }
    const char *dir = env->GetStringUTFChars(jdir, nullptr);
    LOGI("backend load from %s", dir ? dir : "(null)");
    if (dir && dir[0] != '\0') {
        ggml_backend_load_all_from_path(dir);
    }
    llama_backend_init();
    llama_log_set(
            [](enum ggml_log_level level, const char *text, void *) {
                if (level >= GGML_LOG_LEVEL_ERROR) {
                    LOGE("%s", text);
                } else if (level >= GGML_LOG_LEVEL_INFO) {
                    LOGI("%s", text);
                }
            },
            nullptr);
    g_backend = true;
    env->ReleaseStringUTFChars(jdir, dir);
    LOGI("backend ready regs=%zu", (size_t)ggml_backend_reg_count());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_localcompanion_mini_engine_LlamaBridge_nativeVersion(JNIEnv *env, jclass /* clazz */) {
    const char *ver = llama_version();
    if (ver == nullptr) {
        ver = "unknown";
    }
    return env->NewStringUTF(ver);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_localcompanion_mini_engine_LlamaBridge_nativeSystemInfo(JNIEnv *env, jclass /* clazz */) {
    const char *info = llama_print_system_info();
    return env->NewStringUTF(info ? info : "");
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_localcompanion_mini_engine_LlamaBridge_nativeLoad(
        JNIEnv *env,
        jclass /* clazz */,
        jstring jpath,
        jint n_ctx,
        jint n_threads) {
    if (!g_backend) {
        return jstr(env, "backend-not-init");
    }
    const char *path = env->GetStringUTFChars(jpath, nullptr);
    std::string err;
    int threads_gen = 0;
    int threads_batch = 0;
    pick_threads((int)n_threads, &threads_gen, &threads_batch);
    {
        std::lock_guard<std::mutex> lock(g_mu);
        free_locked();
        LOGI("loading model %s threads_gen=%d threads_batch=%d", path, threads_gen, threads_batch);
        llama_model_params mp = llama_model_default_params();
        // Pixel has no NVIDIA CUDA. Tensor NPU is unused. CPU only this wave.
        mp.n_gpu_layers = 0;
        mp.progress_callback = load_progress;
        g_model = llama_model_load_from_file(path, mp);
        if (!g_model) {
            err = g_stop ? "stopped" : "model-load-failed";
        } else {
            llama_context_params cp = llama_context_default_params();
            cp.n_ctx = n_ctx;
            cp.n_batch = 256;
            cp.n_ubatch = 256;
            cp.n_threads = threads_gen;
            cp.n_threads_batch = threads_batch;
            g_ctx = llama_init_from_model(g_model, cp);
            if (!g_ctx) {
                err = "context-failed";
                llama_model_free(g_model);
                g_model = nullptr;
            } else {
                rebuild_sampler_locked(0.3f, 40, 0.95f);
                LOGI("model ready cpu-only ngl=0 gen=%d batch=%d", threads_gen, threads_batch);
            }
        }
    }
    env->ReleaseStringUTFChars(jpath, path);
    return jstr(env, err);
}

extern "C" JNIEXPORT void JNICALL
Java_com_localcompanion_mini_engine_LlamaBridge_nativeUnload(JNIEnv * /* env */, jclass /* clazz */) {
    std::lock_guard<std::mutex> lock(g_mu);
    free_locked();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_localcompanion_mini_engine_LlamaBridge_nativeIsLoaded(JNIEnv * /* env */, jclass /* clazz */) {
    std::lock_guard<std::mutex> lock(g_mu);
    return (g_model && g_ctx && g_smpl) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_localcompanion_mini_engine_LlamaBridge_nativeRequestStop(JNIEnv * /* env */, jclass /* clazz */) {
    g_stop = true;
    LOGI("stop requested");
}

extern "C" JNIEXPORT void JNICALL
Java_com_localcompanion_mini_engine_LlamaBridge_nativeResetStop(JNIEnv * /* env */, jclass /* clazz */) {
    // Called once when a new job starts. Load/generate never clear g_stop
    // themselves, so a stop pressed between load and generate still sticks.
    g_stop = false;
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_localcompanion_mini_engine_LlamaBridge_nativeGenerate(
        JNIEnv *env,
        jclass /* clazz */,
        jstring jprompt,
        jint max_tokens,
        jfloat temperature,
        jint top_k,
        jfloat top_p,
        jobject callback) {
    const char *prompt_c = env->GetStringUTFChars(jprompt, nullptr);
    std::string prompt(prompt_c);
    env->ReleaseStringUTFChars(jprompt, prompt_c);

    jclass cb_class = env->GetObjectClass(callback);
    jmethodID on_piece = env->GetMethodID(cb_class, "onPiece", "(Ljava/lang/String;)V");
    jmethodID on_status = env->GetMethodID(cb_class, "onStatus", "(Ljava/lang/String;)V");
    if (!on_piece) {
        LOGE("onPiece missing");
        return jstr(env, "callback-missing");
    }

    // Hold g_mu for the whole generation: unload/load then block until we
    // finish instead of freeing memory under our feet. requestStop stays
    // lock-free (atomic), so the stop button still works.
    std::lock_guard<std::mutex> lock(g_mu);
    if (!g_model || !g_ctx) {
        return jstr(env, "not-loaded");
    }
    rebuild_sampler_locked((float)temperature, (int)top_k, (float)top_p);
    if (!g_smpl) {
        return jstr(env, "sampler-failed");
    }
    if (g_stop) {
        return jstr(env, "stopped");
    }
    llama_model *model = g_model;
    llama_context *ctx = g_ctx;
    llama_sampler *smpl = g_smpl;
    llama_memory_clear(llama_get_memory(ctx), true);
    llama_sampler_reset(smpl);

    const llama_vocab *vocab = llama_model_get_vocab(model);
    const int n_prompt = -llama_tokenize(vocab, prompt.c_str(), (int32_t)prompt.size(), nullptr, 0, true, true);
    if (n_prompt <= 0) {
        return jstr(env, "tokenize-failed");
    }
    std::vector<llama_token> prompt_tokens((size_t)n_prompt);
    if (llama_tokenize(
                vocab,
                prompt.c_str(),
                (int32_t)prompt.size(),
                prompt_tokens.data(),
                (int32_t)prompt_tokens.size(),
                true,
                true) < 0) {
        return jstr(env, "tokenize-failed");
    }
    LOGI("prompt tokens=%d", n_prompt);
    if (!call_status(env, callback, on_status, "プロンプト処理中 0/" + std::to_string(n_prompt))) {
        return jstr(env, "callback-exception");
    }

    const int chunk = 128;
    for (int i = 0; i < n_prompt; i += chunk) {
        if (g_stop) {
            return jstr(env, "stopped");
        }
        const int n = std::min(chunk, n_prompt - i);
        llama_batch batch = llama_batch_get_one(prompt_tokens.data() + i, n);
        if (llama_decode(ctx, batch) != 0) {
            LOGE("decode failed at prompt %d", i);
            return jstr(env, "decode-failed");
        }
        if (i == 0 || (i / chunk) % 4 == 0) {
            if (!call_status(
                        env,
                        callback,
                        on_status,
                        "プロンプト処理中 " + std::to_string(std::min(i + n, n_prompt)) + "/" + std::to_string(n_prompt))) {
                return jstr(env, "callback-exception");
            }
        }
    }

    if (!call_status(env, callback, on_status, "生成中…")) {
        return jstr(env, "callback-exception");
    }

    ThoughtFilter filter;
    Utf8Hold utf8;
    int emitted = 0;
    int hidden = 0;
    while (!g_stop && emitted < max_tokens) {
        const int n_ctx_used = llama_memory_seq_pos_max(llama_get_memory(ctx), 0) + 1;
        if (n_ctx_used + 1 > llama_n_ctx(ctx)) {
            const std::string tail = utf8.flush();
            if (!tail.empty() && !filter.feed(env, callback, on_piece, tail)) {
                return jstr(env, "callback-exception");
            }
            filter.flush(env, callback, on_piece);
            return jstr(env, "context-overflow");
        }

        llama_token new_token_id = llama_sampler_sample(smpl, ctx, -1);
        if (llama_vocab_is_eog(vocab, new_token_id)) {
            break;
        }

        char buf[256];
        const int n = llama_token_to_piece(vocab, new_token_id, buf, sizeof(buf), 0, true);
        if (n < 0) {
            return jstr(env, "piece-failed");
        }
        const std::string complete = utf8.push(std::string(buf, (size_t)n));
        if (complete.empty()) {
            emitted++;
            llama_batch batch = llama_batch_get_one(&new_token_id, 1);
            if (llama_decode(ctx, batch) != 0) {
                return jstr(env, "decode-failed");
            }
            continue;
        }
        const bool hiding_before = filter.hiding;
        if (!filter.feed(env, callback, on_piece, complete)) {
            return jstr(env, "callback-exception");
        }
        emitted++;
        if (filter.hiding || hiding_before) {
            hidden++;
            if (hidden == 1 || hidden % 8 == 0) {
                if (!call_status(
                            env,
                            callback,
                            on_status,
                            "思考を飛ばしています " + std::to_string(hidden))) {
                    return jstr(env, "callback-exception");
                }
            }
        }

        llama_batch batch = llama_batch_get_one(&new_token_id, 1);
        if (llama_decode(ctx, batch) != 0) {
            return jstr(env, "decode-failed");
        }
    }

    {
        const std::string tail = utf8.flush();
        if (!tail.empty() && !filter.feed(env, callback, on_piece, tail)) {
            return jstr(env, "callback-exception");
        }
    }
    if (!filter.flush(env, callback, on_piece)) {
        return jstr(env, "callback-exception");
    }
    LOGI("done emitted=%d stopped=%d", emitted, (int)g_stop.load());
    return jstr(env, g_stop ? "stopped" : "");
}
