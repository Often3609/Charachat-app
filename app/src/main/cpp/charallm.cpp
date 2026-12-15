#include <cstring>
// Minimal on-device chat engine on top of llama.cpp's C API. One model, one chat at a time.
#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <string>
#include <vector>
#include <algorithm>
#include <unistd.h>
#include <cstdio>
#include <ctime>
#include "llama.h"
#include "ggml-backend.h"

#define TAG "charallm"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

static llama_model *g_model = nullptr;
static llama_context *g_ctx = nullptr;
static const llama_vocab *g_vocab = nullptr;
static llama_sampler *g_smpl = nullptr;
static int g_nctx = 4096;
static std::vector<llama_token> g_cached;       // tokens currently in the KV cache
static std::atomic<bool> g_stop{false};
static std::string g_pending;                   // bytes of an unfinished UTF-8 character
static int g_left = 0;                          // tokens we may still generate
static std::string g_err;
static std::vector<llama_token> g_prompt;       // tokens of the current prompt
static size_t g_pdone = 0;                      // how many of them are in the KV cache
static int g_reused = 0;
static int g_threads = 0;

// Threads: only the fast ("big") cores. Mixing in the slow cores makes every step wait for the slowest thread.
static int big_core_threads() {
    int n = (int) sysconf(_SC_NPROCESSORS_CONF);
    std::vector<long> f;
    for (int i = 0; i < n; i++) {
        char path[96];
        snprintf(path, sizeof(path), "/sys/devices/system/cpu/cpu%d/cpufreq/cpuinfo_max_freq", i);
        FILE *fp = fopen(path, "r");
        long v = 0;
        if (fp) { if (fscanf(fp, "%ld", &v) != 1) v = 0; fclose(fp); }
        f.push_back(v);
    }
    long hi = 0, lo = 0;
    for (long v : f) if (v > 0) { hi = std::max(hi, v); lo = lo ? std::min(lo, v) : v; }
    int count = 0;
    if (hi > 0 && hi != lo) { for (long v : f) if (v > (hi + lo) / 2) count++; }
    else count = std::min(n, 4);
    if (count < 2) count = 4;
    return std::max(2, std::min(count, 6));
}

static std::string jstr(JNIEnv *e, jstring s) {
    const char *c = e->GetStringUTFChars(s, nullptr);
    std::string r(c ? c : "");
    if (c) e->ReleaseStringUTFChars(s, c);
    return r;
}

static void quiet_log(ggml_log_level lvl, const char *text, void *) {
    if (lvl >= GGML_LOG_LEVEL_WARN) __android_log_print(ANDROID_LOG_WARN, TAG, "%s", text);
}

extern "C" JNIEXPORT void JNICALL Java_app_charachat_LocalLlm_nInit(JNIEnv *env, jclass, jstring libDir) {
    llama_log_set(quiet_log, nullptr);
    std::string d = jstr(env, libDir);
    ggml_backend_load_all_from_path(d.c_str());
    llama_backend_init();
}

static void free_all() {
    if (g_smpl) { llama_sampler_free(g_smpl); g_smpl = nullptr; }
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
    g_cached.clear();
}

extern "C" JNIEXPORT void JNICALL Java_app_charachat_LocalLlm_nUnload(JNIEnv *, jclass) { free_all(); }

extern "C" JNIEXPORT jstring JNICALL Java_app_charachat_LocalLlm_nLoad(JNIEnv *env, jclass, jstring path, jint nctx) {
    free_all();
    g_err.clear();
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;   // no GPU backend is built in; phone GPU back-ends are slower than the CPU kernels
    g_model = llama_model_load_from_file(jstr(env, path).c_str(), mp);
    if (!g_model) return env->NewStringUTF("Could not read this model file. Is it a valid GGUF?");
    g_vocab = llama_model_get_vocab(g_model);
    int train = llama_model_n_ctx_train(g_model);
    g_nctx = std::max(512, std::min((int) nctx, train > 0 ? train : (int) nctx));
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = g_nctx;
    cp.n_batch = 512;
    cp.n_ubatch = 256;
    int n = big_core_threads();
    LOGI("using %d threads", n);
    g_threads = n;
    cp.n_threads = n;
    cp.n_threads_batch = n;
    g_ctx = llama_init_from_model(g_model, cp);
    if (!g_ctx) { free_all(); return env->NewStringUTF("Not enough memory for this model. Try a smaller one or a lower context size."); }
    return nullptr;
}

extern "C" JNIEXPORT jstring JNICALL Java_app_charachat_LocalLlm_nInfo(JNIEnv *env, jclass) {
    if (!g_model) return env->NewStringUTF("");
    char d[256] = {0};
    llama_model_desc(g_model, d, sizeof(d));
    return env->NewStringUTF((std::string(d) + " | ctx " + std::to_string(g_nctx)).c_str());
}

static std::string apply_template(const std::vector<std::string> &roles, const std::vector<std::string> &texts, size_t from_msg) {
    std::vector<llama_chat_message> m;
    // keep the first (system) message, then messages from `from_msg` on
    if (!roles.empty()) m.push_back({roles[0].c_str(), texts[0].c_str()});
    for (size_t i = std::max<size_t>(from_msg, 1); i < roles.size(); i++) m.push_back({roles[i].c_str(), texts[i].c_str()});
    const char *tmpl = llama_model_chat_template(g_model, nullptr);
    // Gemma 4 uses <|turn>role ... <turn|>, which the built-in template list doesn't know yet.
    if (tmpl && strstr(tmpl, "<|turn>")) {
        std::string o;
        for (auto &mm : m) {
            std::string r = mm.role;
            if (r == "assistant") r = "model";
            o += "<|turn>" + r + "\n" + mm.content + "<turn|>\n";
        }
        o += "<|turn>model\n";
        return o;
    }
    size_t total = 256;
    for (auto &t : texts) total += t.size() * 2 + 32;
    std::vector<char> buf(total);
    int n = llama_chat_apply_template(tmpl ? tmpl : "chatml", m.data(), m.size(), true, buf.data(), (int) buf.size());
    if (n > (int) buf.size()) { buf.resize(n); n = llama_chat_apply_template(tmpl ? tmpl : "chatml", m.data(), m.size(), true, buf.data(), (int) buf.size()); }
    if (n < 0) return "";
    return std::string(buf.data(), n);
}

static std::vector<llama_token> tokenize(const std::string &s) {
    std::vector<llama_token> t(s.size() + 16);
    int n = llama_tokenize(g_vocab, s.c_str(), (int) s.size(), t.data(), (int) t.size(), true, true);
    if (n < 0) { t.resize(-n); n = llama_tokenize(g_vocab, s.c_str(), (int) s.size(), t.data(), (int) t.size(), true, true); }
    t.resize(std::max(n, 0));
    return t;
}

extern "C" JNIEXPORT jstring JNICALL Java_app_charachat_LocalLlm_nStart(
        JNIEnv *env, jclass, jobjectArray jroles, jobjectArray jtexts, jfloat temp, jint maxTokens,
        jint topK, jfloat topP, jfloat repPen, jfloat freqPen, jboolean skipThink) {
    if (!g_ctx) return env->NewStringUTF("No model is loaded.");
    g_stop = false;
    g_pending.clear();
    int n = env->GetArrayLength(jroles);
    std::vector<std::string> roles, texts;
    for (int i = 0; i < n; i++) {
        roles.push_back(jstr(env, (jstring) env->GetObjectArrayElement(jroles, i)));
        texts.push_back(jstr(env, (jstring) env->GetObjectArrayElement(jtexts, i)));
    }
    g_left = std::max(16, (int) maxTokens);
    int room = g_nctx - g_left - 8;
    std::vector<llama_token> toks;
    size_t from = 1;
    for (;;) {                       // drop the oldest messages until the prompt fits
        std::string p = apply_template(roles, texts, from);
        if (skipThink && !p.empty()) p += "<think>\n\n</think>\n\n";   // Qwen3-style models: answer without reasoning
        if (p.empty()) return env->NewStringUTF("This model's chat format isn't supported yet.");
        toks = tokenize(p);
        if ((int) toks.size() <= room || from + 1 >= roles.size()) break;
        from++;
    }
    if ((int) toks.size() > room) toks.erase(toks.begin() + 1, toks.end() - (room - 1));

    size_t common = 0;
    while (common < toks.size() && common < g_cached.size() && toks[common] == g_cached[common]) common++;
    if (common == toks.size() && common > 0) common--;       // always decode at least one token
    llama_memory_t mem = llama_get_memory(g_ctx);
    if (!llama_memory_seq_rm(mem, 0, (llama_pos) common, -1)) { llama_memory_clear(mem, true); common = 0; }
    g_cached.assign(toks.begin(), toks.begin() + common);
    g_prompt = toks;
    g_pdone = common;
    g_reused = (int) common;
    if (g_smpl) llama_sampler_free(g_smpl);
    g_smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(g_smpl, llama_sampler_init_penalties(llama_vocab_n_tokens(g_vocab), 64, repPen > 0.0f ? repPen : 1.08f, freqPen, 0.0f));
    llama_sampler_chain_add(g_smpl, llama_sampler_init_top_k(topK > 0 ? topK : 40));
    llama_sampler_chain_add(g_smpl, llama_sampler_init_top_p(topP > 0.0f ? topP : 0.95f, 1));
    llama_sampler_chain_add(g_smpl, llama_sampler_init_min_p(0.05f, 1));
    llama_sampler_chain_add(g_smpl, llama_sampler_init_temp(temp > 0.01f ? temp : 0.8f));
    llama_sampler_chain_add(g_smpl, llama_sampler_init_dist((uint32_t) time(nullptr)));
    return nullptr;
}

// Returns the next piece of text as UTF-8 bytes (empty if the token was a partial character), or null when the reply is finished.
extern "C" JNIEXPORT jbyteArray JNICALL Java_app_charachat_LocalLlm_nNext(JNIEnv *env, jclass) {
    if (!g_ctx || !g_smpl || g_stop || g_left <= 0) return nullptr;
    llama_token t = llama_sampler_sample(g_smpl, g_ctx, -1);
    if (llama_vocab_is_eog(g_vocab, t)) return nullptr;
    g_left--;
    llama_sampler_accept(g_smpl, t);
    char buf[256];
    int n = llama_token_to_piece(g_vocab, t, buf, sizeof(buf), 0, false);
    if (n > 0) g_pending.append(buf, n);
    g_cached.push_back(t);
    llama_batch b = llama_batch_get_one(&t, 1);
    if (llama_decode(g_ctx, b) != 0) g_left = 0;
    // emit only complete UTF-8 characters
    size_t end = g_pending.size(), i = end;
    while (i > 0 && (g_pending[i - 1] & 0xC0) == 0x80) i--;
    if (i > 0) {
        unsigned char lead = (unsigned char) g_pending[i - 1];
        size_t need = lead >= 0xF0 ? 4 : lead >= 0xE0 ? 3 : lead >= 0xC0 ? 2 : 1;
        if (end - (i - 1) >= need) i = end; else i = i - 1;
    }
    std::string out = g_pending.substr(0, i);
    g_pending.erase(0, i);
    jbyteArray arr = env->NewByteArray((jsize) out.size());   // raw UTF-8; Java decodes it (emoji-safe)
    env->SetByteArrayRegion(arr, 0, (jsize) out.size(), (const jbyte *) out.data());
    return arr;
}

extern "C" JNIEXPORT void JNICALL Java_app_charachat_LocalLlm_nStop(JNIEnv *, jclass) { g_stop = true; }

// Reads the next chunk of the prompt. Returns 0..100 (percent done), -1 on error, -2 if stopped.
extern "C" JNIEXPORT jint JNICALL Java_app_charachat_LocalLlm_nPrefill(JNIEnv *, jclass) {
    if (!g_ctx) return -1;
    if (g_stop) { g_cached.assign(g_prompt.begin(), g_prompt.begin() + g_pdone); return -2; }
    const size_t CHUNK = 128;
    if (g_pdone < g_prompt.size()) {
        size_t n = std::min(CHUNK, g_prompt.size() - g_pdone);
        llama_batch b = llama_batch_get_one(g_prompt.data() + g_pdone, (int) n);
        if (llama_decode(g_ctx, b) != 0) { g_cached.clear(); llama_memory_clear(llama_get_memory(g_ctx), true); return -1; }
        g_pdone += n;
    }
    if (g_pdone >= g_prompt.size()) { g_cached = g_prompt; return 100; }
    return (int) (g_pdone * 100 / g_prompt.size());
}

extern "C" JNIEXPORT jint JNICALL Java_app_charachat_LocalLlm_nPromptTokens(JNIEnv *, jclass) { return (jint) g_prompt.size(); }
extern "C" JNIEXPORT jint JNICALL Java_app_charachat_LocalLlm_nReused(JNIEnv *, jclass) { return (jint) g_reused; }

extern "C" JNIEXPORT jint JNICALL Java_app_charachat_LocalLlm_nThreads(JNIEnv *, jclass) { return g_threads; }
extern "C" JNIEXPORT jstring JNICALL Java_app_charachat_LocalLlm_nSysInfo(JNIEnv *env, jclass) {
    const char *s = llama_print_system_info();
    return env->NewStringUTF(s ? s : "");
}
