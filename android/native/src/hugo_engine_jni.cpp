// HUGO AI - ponte JNI do motor local (llama.cpp).
#include <jni.h>
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>
#include <thread>
#include <atomic>
#include <mutex>
#include <algorithm>
#include <vulkan/vulkan_core.h>

#ifdef HUGO_HAVE_LLAMA
#include "llama.h"
#endif

static jstring JStr(JNIEnv * env, const char * utf8) { return env->NewStringUTF(utf8); }

static std::string JString(JNIEnv * env, jstring s) {
    if (!s) return std::string();
    const char * c = env->GetStringUTFChars(s, nullptr);
    std::string r(c ? c : "");
    env->ReleaseStringUTFChars(s, c);
    return r;
}

extern "C" {

JNIEXPORT jstring JNICALL Java_br_drael_hugo_core_probe_HwProbe_00024Native_vulkanInfo(
        JNIEnv * env, jclass) {
    uint32_t apiVer = 0;
    if (vkEnumerateInstanceVersion(&apiVer) != VK_SUCCESS) return JStr(env, "");
    VkApplicationInfo app{};
    app.sType = VK_STRUCTURE_TYPE_APPLICATION_INFO;
    app.pApplicationName = "hugo-ai";
    app.applicationVersion = 1;
    VkInstanceCreateInfo ci{};
    ci.sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO;
    ci.pApplicationInfo = &app;
    VkInstance inst = VK_NULL_HANDLE;
    if (vkCreateInstance(&ci, nullptr, &inst) != VK_SUCCESS) return JStr(env, "");
    std::string out;
    uint32_t n = 0;
    if (vkEnumeratePhysicalDevices(inst, &n, nullptr) == VK_SUCCESS && n > 0) {
        std::vector<VkPhysicalDevice> devs(n);
        if (vkEnumeratePhysicalDevices(inst, &n, devs.data()) == VK_SUCCESS) {
            for (uint32_t i = 0; i < n; ++i) {
                VkPhysicalDeviceProperties p{};
                vkGetPhysicalDeviceProperties(devs[i], &p);
                if (!out.empty()) out += "; ";
                out += p.deviceName;
            }
        }
    }
    vkDestroyInstance(inst, nullptr);
    char hdr[48];
    snprintf(hdr, sizeof hdr, "%u.%u | ", VK_VERSION_MAJOR(apiVer), VK_VERSION_MINOR(apiVer));
    return JStr(env, (std::string(hdr) + out).c_str());
}

#ifdef HUGO_HAVE_LLAMA

// Um único motor por processo; todo acesso é serializado pelo mutex.
static llama_model * g_model = nullptr;
static llama_context * g_ctx = nullptr;
static std::atomic<bool> g_cancelar{false};
static std::mutex g_mutex;

static void liberarSemLock() {
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
}

JNIEXPORT jlong JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoCarregar(
        JNIEnv * env, jclass, jstring caminho, jint nctx) {
    std::lock_guard<std::mutex> lock(g_mutex);
    try {
        std::string p = JString(env, caminho);
        liberarSemLock();
        llama_backend_init();
        llama_model_params mp = llama_model_default_params();
        mp.n_gpu_layers = 0; // CPU-first: máxima estabilidade.
        g_model = llama_model_load_from_file(p.c_str(), mp);
        if (!g_model) return -1;
        llama_context_params cp = llama_context_default_params();
        cp.n_ctx = nctx > 0 ? (uint32_t) nctx : 2048u;
        const unsigned hw = std::thread::hardware_concurrency();
        cp.n_threads = (int) std::max(2u, std::min(6u, hw ? hw : 4u));
        cp.n_threads_batch = cp.n_threads;
        g_ctx = llama_init_from_model(g_model, cp);
        if (!g_ctx) { llama_model_free(g_model); g_model = nullptr; return -1; }
        return 0;
    } catch (...) {
        liberarSemLock();
        return -2;
    }
}

JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoDescarregar(
        JNIEnv *, jclass) {
    std::lock_guard<std::mutex> lock(g_mutex);
    liberarSemLock();
}

JNIEXPORT jboolean JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoPronto(
        JNIEnv *, jclass) {
    return (g_ctx && g_model) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoCancelar(
        JNIEnv *, jclass) {
    g_cancelar.store(true);
}

JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoCompletar(
        JNIEnv * env, jclass, jstring prompt, jstring contexto, jint maxTokens, jobject onChunk) {
    if (!onChunk) return;
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_ctx || !g_model) return;
    g_cancelar.store(false);

    const llama_vocab * vocab = llama_model_get_vocab(g_model);
    if (!vocab) return;

    std::string ctx = JString(env, contexto);
    std::string p = JString(env, prompt);
    std::string full = ctx.empty() ? p : (ctx + "\n" + p);

    jclass ftype = env->FindClass("kotlin/jvm/functions/Function1");
    if (!ftype) return;
    jmethodID inv = env->GetMethodID(ftype, "invoke", "(Ljava/lang/Object;)Ljava/lang/Object;");
    if (!inv) { env->DeleteLocalRef(ftype); return; }

    // Tokeniza o prompt completo.
    int32_t n_neg = llama_tokenize(vocab, full.c_str(), (int32_t) full.size(), nullptr, 0, true, true);
    if (n_neg < 0) { env->DeleteLocalRef(ftype); return; }
    std::vector<llama_token> tokens((size_t) n_neg);
    if (llama_tokenize(vocab, full.c_str(), (int32_t) full.size(),
                       tokens.data(), n_neg, true, true) < 0) {
        env->DeleteLocalRef(ftype);
        return;
    }

    // Limita ao contexto disponível (deixa folga para a geração).
    const uint32_t n_ctx = llama_n_ctx(g_ctx);
    const int32_t maxTok = maxTokens > 0 ? maxTokens : 512;
    if ((int32_t) tokens.size() + maxTok > (int32_t) n_ctx) {
        int32_t sobra = (int32_t) n_ctx - maxTok - 8;
        if (sobra < 16) sobra = 16;
        if ((int32_t) tokens.size() > sobra) {
            tokens.erase(tokens.begin(), tokens.end() - sobra);
        }
    }
    if (tokens.empty()) { env->DeleteLocalRef(ftype); return; }

    // Batch explícito: precisamos de logits apenas na última posição do prompt.
    llama_batch batch = llama_batch_init((int32_t) tokens.size(), 0, 1);
    if (!batch.token) { env->DeleteLocalRef(ftype); return; }

    auto liberarBatch = [&]() { llama_batch_free(batch); };

    for (int32_t i = 0; i < (int32_t) tokens.size(); ++i) {
        batch.token[i] = tokens[(size_t) i];
        batch.pos[i] = i;
        batch.n_seq_id[i] = 1;
        batch.seq_id[i][0] = 0;
        batch.logits[i] = (i == (int32_t) tokens.size() - 1) ? 1 : 0;
    }
    batch.n_tokens = (int32_t) tokens.size();

    if (llama_decode(g_ctx, batch) != 0) { liberarBatch(); env->DeleteLocalRef(ftype); return; }

    auto * smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(smpl, llama_sampler_init_top_p(0.95f, 1));
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    int32_t n_past = (int32_t) tokens.size();
    for (int32_t i = 0; i < maxTok && !g_cancelar.load(); ++i) {
        llama_token tok = llama_sampler_sample(smpl, g_ctx, -1);
        llama_sampler_accept(smpl, tok);
        if (llama_vocab_is_eog(vocab, tok)) break;

        char buf[256];
        int len = llama_token_to_piece(vocab, tok, buf, (int32_t) sizeof buf, 0, true);
        if (len > 0) {
            std::string piece(buf, (size_t) len);
            jstring js = JStr(env, piece.c_str());
            env->CallObjectMethod(onChunk, inv, js);
            env->DeleteLocalRef(js);
            if (env->ExceptionCheck()) { env->ExceptionClear(); break; }
        }

        // Reaproveita o batch para o próximo token.
        batch.token[0] = tok;
        batch.pos[0] = n_past++;
        batch.n_seq_id[0] = 1;
        batch.seq_id[0][0] = 0;
        batch.logits[0] = 1;
        batch.n_tokens = 1;
        if (llama_decode(g_ctx, batch) != 0) break;
    }

    llama_sampler_free(smpl);
    liberarBatch();
    env->DeleteLocalRef(ftype);
}

#else
JNIEXPORT jlong JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoCarregar(
        JNIEnv *, jclass, jstring, jint) { return -1; }
JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoDescarregar(
        JNIEnv *, jclass) {}
JNIEXPORT jboolean JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoPronto(
        JNIEnv *, jclass) { return JNI_FALSE; }
JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoCancelar(
        JNIEnv *, jclass) {}
JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoCompletar(
        JNIEnv *, jclass, jstring, jstring, jint, jobject) {}
#endif

}
