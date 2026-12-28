// Missu on-device LLM bridge (llama.cpp -> Kotlin). Streams UTF-8-safe token bytes, supports stop + full unload.
#include <jni.h>
#include <android/log.h>
#include <atomic>
#include <string>
#include <vector>
#include <cstring>
#include <algorithm>
#include "llama.h"
#include "mtmd.h"
#include "mtmd-helper.h"

#define TAG "MissuLLM"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)

namespace {
struct Engine {
    llama_model*   model = nullptr;
    llama_context* ctx   = nullptr;
    const llama_vocab* vocab = nullptr;
    int n_ctx = 0;
    std::atomic<bool> stop{false};
};
std::string g_err;

// Longest prefix of s that does not cut a UTF-8 sequence in half (Devanagari = 3 bytes per char!).
size_t utf8_safe_len(const std::string& s) {
    size_t n = s.size(), i = n;
    int back = 0;
    while (i > 0 && back < 4) {
        unsigned char c = (unsigned char)s[i - 1];
        if ((c & 0xC0) == 0x80) { i--; back++; continue; }
        size_t need = (c >= 0xF0) ? 4 : (c >= 0xE0) ? 3 : (c >= 0xC0) ? 2 : 1;
        size_t have = n - (i - 1);
        return have >= need ? n : i - 1;
    }
    return n;
}

void log_cb(enum ggml_log_level level, const char* text, void*) {
    if (level >= GGML_LOG_LEVEL_WARN) __android_log_print(ANDROID_LOG_WARN, TAG, "%s", text);
}

jstring jstr(JNIEnv* env, const std::string& s) {
    jbyteArray arr = env->NewByteArray((jsize)s.size());
    env->SetByteArrayRegion(arr, 0, (jsize)s.size(), (const jbyte*)s.data());
    jclass sc = env->FindClass("java/lang/String");
    jmethodID ctor = env->GetMethodID(sc, "<init>", "([BLjava/lang/String;)V");
    jstring enc = env->NewStringUTF("UTF-8");
    jstring out = (jstring)env->NewObject(sc, ctor, arr, enc);
    env->DeleteLocalRef(arr); env->DeleteLocalRef(enc); env->DeleteLocalRef(sc);
    return out;
}
std::string cstr(JNIEnv* env, jstring s) {
    if (!s) return "";
    jclass sc = env->FindClass("java/lang/String");
    jmethodID gb = env->GetMethodID(sc, "getBytes", "(Ljava/lang/String;)[B");
    jstring enc = env->NewStringUTF("UTF-8");
    jbyteArray arr = (jbyteArray)env->CallObjectMethod(s, gb, enc);
    jsize n = env->GetArrayLength(arr);
    std::string out(n, '\0');
    env->GetByteArrayRegion(arr, 0, n, (jbyte*)out.data());
    env->DeleteLocalRef(arr); env->DeleteLocalRef(enc); env->DeleteLocalRef(sc);
    return out;
}
} // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_com_shadowarc_missu_llm_Native_load(JNIEnv* env, jobject, jstring jpath, jint n_ctx, jint n_threads, jboolean use_mmap) {
    static bool inited = false;
    if (!inited) { llama_log_set(log_cb, nullptr); llama_backend_init(); inited = true; }
    std::string path = cstr(env, jpath);
    llama_model_params mp = llama_model_default_params();
    mp.n_gpu_layers = 0;
    mp.load_mode = use_mmap ? LLAMA_LOAD_MODE_MMAP : LLAMA_LOAD_MODE_NONE;   // API of llama.cpp tag b10621 (pinned in CI)
    llama_model* model = llama_model_load_from_file(path.c_str(), mp);
    if (!model) { g_err = "model load failed (file damaged, too big for RAM, or architecture not supported by this llama.cpp build)"; return 0; }
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = n_ctx; cp.n_batch = 256; cp.n_ubatch = 256;
    cp.n_threads = n_threads; cp.n_threads_batch = n_threads;
    llama_context* ctx = llama_init_from_model(model, cp);
    if (!ctx) { llama_model_free(model); g_err = "context creation failed (not enough RAM for this context size)"; return 0; }
    auto* e = new Engine();
    e->model = model; e->ctx = ctx; e->vocab = llama_model_get_vocab(model); e->n_ctx = (int)llama_n_ctx(ctx);
    LOGI("loaded %s ctx=%d threads=%d", path.c_str(), e->n_ctx, n_threads);
    return (jlong)(intptr_t)e;
}

JNIEXPORT jstring JNICALL Java_com_shadowarc_missu_llm_Native_lastError(JNIEnv* env, jobject) { return jstr(env, g_err); }

JNIEXPORT void JNICALL Java_com_shadowarc_missu_llm_Native_free(JNIEnv*, jobject, jlong h) {
    auto* e = (Engine*)(intptr_t)h; if (!e) return;
    if (e->ctx) llama_free(e->ctx);
    if (e->model) llama_model_free(e->model);          // this is what really gives the RAM back
    delete e;
    LOGI("unloaded");
}

JNIEXPORT void JNICALL Java_com_shadowarc_missu_llm_Native_stop(JNIEnv*, jobject, jlong h) { auto* e = (Engine*)(intptr_t)h; if (e) e->stop = true; }

// Chat generation. `prefix` is appended after the assistant tag (Qwen3.x "thinking off" = "<think>\n\n</think>\n\n").
// cb.onToken(byte[]) returns false to stop.
JNIEXPORT jstring JNICALL Java_com_shadowarc_missu_llm_Native_chat(JNIEnv* env, jobject, jlong h, jobjectArray jroles, jobjectArray jcontents,
        jstring jprefix, jstring jgrammar, jint max_new, jfloat temp, jobject cb) {
    auto* e = (Engine*)(intptr_t)h;
    if (!e) return jstr(env, "ERR: model not loaded");
    e->stop = false;

    jsize n = env->GetArrayLength(jroles);
    std::vector<std::string> roles(n), contents(n);
    std::vector<llama_chat_message> msgs(n);
    for (jsize i = 0; i < n; i++) {
        jstring r = (jstring)env->GetObjectArrayElement(jroles, i), c = (jstring)env->GetObjectArrayElement(jcontents, i);
        roles[i] = cstr(env, r); contents[i] = cstr(env, c);
        env->DeleteLocalRef(r); env->DeleteLocalRef(c);
        msgs[i] = { roles[i].c_str(), contents[i].c_str() };
    }
    const char* tmpl = llama_model_chat_template(e->model, nullptr);
    if (!tmpl) tmpl = "chatml";
    size_t total = 0; for (auto& c : contents) total += c.size();
    std::vector<char> buf(std::max<size_t>(4096, total * 2 + 1024));
    int len = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, buf.data(), (int)buf.size());
    if (len > (int)buf.size()) { buf.resize(len + 1); len = llama_chat_apply_template(tmpl, msgs.data(), msgs.size(), true, buf.data(), (int)buf.size()); }
    if (len < 0) {                                   // template not understood by the simple C engine -> ChatML (Qwen format)
        len = llama_chat_apply_template("chatml", msgs.data(), msgs.size(), true, buf.data(), (int)buf.size());
        if (len < 0) return jstr(env, "ERR: chat template");
    }
    std::string prompt(buf.data(), (size_t)len);
    prompt += cstr(env, jprefix);

    std::vector<llama_token> toks(prompt.size() + 16);
    int nt = llama_tokenize(e->vocab, prompt.c_str(), (int)prompt.size(), toks.data(), (int)toks.size(), true, true);
    if (nt < 0) { toks.resize(-nt); nt = llama_tokenize(e->vocab, prompt.c_str(), (int)prompt.size(), toks.data(), (int)toks.size(), true, true); }
    if (nt <= 0) return jstr(env, "ERR: tokenize");
    toks.resize(nt);
    if (nt + max_new + 8 > e->n_ctx) return jstr(env, "ERR: context full (" + std::to_string(nt) + " prompt tokens, ctx " + std::to_string(e->n_ctx) + ")");

    llama_memory_clear(llama_get_memory(e->ctx), true);           // history is re-fed every turn (kept short)

    llama_sampler* smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    std::string grammar = cstr(env, jgrammar);                    // GBNF: forces valid JSON actions for the phone-control agent
    if (!grammar.empty()) llama_sampler_chain_add(smpl, llama_sampler_init_grammar(e->vocab, grammar.c_str(), "root"));
    llama_sampler_chain_add(smpl, llama_sampler_init_penalties(llama_vocab_n_tokens(e->vocab), 64, 1.1f, 0.0f, 0.0f));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.9f, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(temp));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    jclass cbc = env->GetObjectClass(cb);
    jmethodID onTok = env->GetMethodID(cbc, "onToken", "([B)Z");
    std::string result, pending, err;

    int pos = 0;
    while (pos < nt && !e->stop) {
        int chunk = std::min(256, nt - pos);
        llama_batch b = llama_batch_get_one(toks.data() + pos, chunk);
        if (llama_decode(e->ctx, b) != 0) { err = "ERR: decode (prompt)"; break; }
        pos += chunk;
    }
    int produced = 0;
    while (err.empty() && !e->stop && produced < max_new) {
        llama_token id = llama_sampler_sample(smpl, e->ctx, -1);
        if (llama_vocab_is_eog(e->vocab, id)) break;
        char piece[256];
        int pl = llama_token_to_piece(e->vocab, id, piece, sizeof(piece), 0, false);
        if (pl > 0) pending.append(piece, (size_t)pl);
        size_t ok = utf8_safe_len(pending);
        if (ok > 0) {
            std::string out = pending.substr(0, ok); pending.erase(0, ok);
            result += out;
            jbyteArray arr = env->NewByteArray((jsize)out.size());
            env->SetByteArrayRegion(arr, 0, (jsize)out.size(), (const jbyte*)out.data());
            jboolean cont = env->CallBooleanMethod(cb, onTok, arr);
            env->DeleteLocalRef(arr);
            if (env->ExceptionCheck()) { env->ExceptionClear(); break; }
            if (!cont) break;
        }
        llama_batch nb = llama_batch_get_one(&id, 1);
        if (llama_decode(e->ctx, nb) != 0) { err = "ERR: decode"; break; }
        produced++;
    }
    llama_sampler_free(smpl);
    env->DeleteLocalRef(cbc);
    if (!err.empty()) return jstr(env, err);
    return jstr(env, result);
}

JNIEXPORT jlong JNICALL Java_com_shadowarc_missu_llm_Native_modelParams(JNIEnv*, jobject, jlong h) {
    auto* e = (Engine*)(intptr_t)h; return e ? (jlong)llama_model_n_params(e->model) : 0;
}
} // extern "C"

// ===================== Vision: camera photo -> text (SmolVLM2 etc. via llama.cpp mtmd) =====================
namespace {
struct Vlm {
    llama_model*   model = nullptr;
    llama_context* ctx   = nullptr;
    mtmd_context*  mtmd  = nullptr;
    const llama_vocab* vocab = nullptr;
    int n_ctx = 0;
    std::atomic<bool> stop{false};
};
}

extern "C" {

JNIEXPORT jlong JNICALL Java_com_shadowarc_missu_llm_Native_vlmLoad(JNIEnv* env, jobject, jstring jmodel, jstring jmmproj, jint n_ctx, jint n_threads) {
    static bool inited = false;
    if (!inited) { llama_log_set(log_cb, nullptr); llama_backend_init(); inited = true; }
    std::string mp = cstr(env, jmodel), pp = cstr(env, jmmproj);
    llama_model_params mparams = llama_model_default_params();
    mparams.n_gpu_layers = 0;
    llama_model* model = llama_model_load_from_file(mp.c_str(), mparams);
    if (!model) { g_err = "vision model load failed"; return 0; }
    llama_context_params cp = llama_context_default_params();
    cp.n_ctx = n_ctx; cp.n_batch = 512; cp.n_ubatch = 512; cp.n_threads = n_threads; cp.n_threads_batch = n_threads;
    llama_context* ctx = llama_init_from_model(model, cp);
    if (!ctx) { llama_model_free(model); g_err = "vision context failed"; return 0; }
    mtmd_context_params xp = mtmd_context_params_default();
    xp.use_gpu = false; xp.n_threads = n_threads; xp.print_timings = false; xp.warmup = false;
    mtmd_context* mt = mtmd_init_from_file(pp.c_str(), model, xp);
    if (!mt || !mtmd_support_vision(mt)) { if (mt) mtmd_free(mt); llama_free(ctx); llama_model_free(model); g_err = "mmproj load failed (not a vision projector?)"; return 0; }
    auto* v = new Vlm();
    v->model = model; v->ctx = ctx; v->mtmd = mt; v->vocab = llama_model_get_vocab(model); v->n_ctx = (int)llama_n_ctx(ctx);
    LOGI("vision loaded %s", mp.c_str());
    return (jlong)(intptr_t)v;
}

JNIEXPORT void JNICALL Java_com_shadowarc_missu_llm_Native_vlmFree(JNIEnv*, jobject, jlong h) {
    auto* v = (Vlm*)(intptr_t)h; if (!v) return;
    if (v->mtmd) mtmd_free(v->mtmd);
    if (v->ctx) llama_free(v->ctx);
    if (v->model) llama_model_free(v->model);
    delete v;
    LOGI("vision unloaded");
}

JNIEXPORT void JNICALL Java_com_shadowarc_missu_llm_Native_vlmStop(JNIEnv*, jobject, jlong h) { auto* v = (Vlm*)(intptr_t)h; if (v) v->stop = true; }

// image = JPEG/PNG bytes. Returns the description text ("ERR: ..." on failure).
JNIEXPORT jstring JNICALL Java_com_shadowarc_missu_llm_Native_vlmDescribe(JNIEnv* env, jobject, jlong h, jbyteArray jimg, jstring jprompt, jint max_new) {
    auto* v = (Vlm*)(intptr_t)h;
    if (!v) return jstr(env, "ERR: vision model not loaded");
    v->stop = false;
    jsize n = env->GetArrayLength(jimg);
    std::vector<unsigned char> img((size_t)n);
    env->GetByteArrayRegion(jimg, 0, n, (jbyte*)img.data());

    mtmd_helper_bitmap_wrapper bw = mtmd_helper_bitmap_init_from_buf(v->mtmd, img.data(), img.size(), false);
    if (!bw.bitmap) return jstr(env, "ERR: image decode");
    std::string user = std::string(mtmd_default_marker()) + "\n" + cstr(env, jprompt);
    llama_chat_message msg = { "user", user.c_str() };
    const char* tmpl = llama_model_chat_template(v->model, nullptr);
    if (!tmpl) tmpl = "chatml";
    std::vector<char> buf(user.size() * 2 + 2048);
    int len = llama_chat_apply_template(tmpl, &msg, 1, true, buf.data(), (int)buf.size());
    if (len > (int)buf.size()) { buf.resize(len + 1); len = llama_chat_apply_template(tmpl, &msg, 1, true, buf.data(), (int)buf.size()); }
    if (len < 0) len = llama_chat_apply_template("chatml", &msg, 1, true, buf.data(), (int)buf.size());
    if (len < 0) { mtmd_bitmap_free(bw.bitmap); return jstr(env, "ERR: chat template"); }
    std::string prompt(buf.data(), (size_t)len);

    mtmd_input_text txt; txt.text = prompt.c_str(); txt.text_len = prompt.size(); txt.add_special = true; txt.parse_special = true;
    mtmd_input_chunks* chunks = mtmd_input_chunks_init();
    const mtmd_bitmap* bitmaps[1] = { bw.bitmap };
    int32_t rc = mtmd_tokenize(v->mtmd, chunks, &txt, bitmaps, 1);
    mtmd_bitmap_free(bw.bitmap);
    if (rc != 0) { mtmd_input_chunks_free(chunks); return jstr(env, "ERR: tokenize image (" + std::to_string(rc) + ")"); }
    if ((int)mtmd_helper_get_n_tokens(chunks) + max_new + 8 > v->n_ctx) { mtmd_input_chunks_free(chunks); return jstr(env, "ERR: image too large for context"); }

    llama_memory_clear(llama_get_memory(v->ctx), true);
    llama_pos n_past = 0;
    rc = mtmd_helper_eval_chunks(v->mtmd, v->ctx, chunks, 0, 0, 512, true, &n_past);
    mtmd_input_chunks_free(chunks);
    if (rc != 0) return jstr(env, "ERR: image eval (" + std::to_string(rc) + ")");

    llama_sampler* smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(0.2f));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    std::string result, pending;
    for (int i = 0; i < max_new && !v->stop; i++) {
        llama_token id = llama_sampler_sample(smpl, v->ctx, -1);
        if (llama_vocab_is_eog(v->vocab, id)) break;
        char piece[256];
        int pl = llama_token_to_piece(v->vocab, id, piece, sizeof(piece), 0, false);
        if (pl > 0) pending.append(piece, (size_t)pl);
        size_t ok = utf8_safe_len(pending);
        if (ok > 0) { result += pending.substr(0, ok); pending.erase(0, ok); }
        llama_batch nb = llama_batch_get_one(&id, 1);
        if (llama_decode(v->ctx, nb) != 0) break;
    }
    llama_sampler_free(smpl);
    return jstr(env, result);
}

} // extern "C"
