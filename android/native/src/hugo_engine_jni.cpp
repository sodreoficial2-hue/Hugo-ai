// HUGO AI - ponte JNI do motor local (llama.cpp).
#include <jni.h>
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>
#include <thread>
#include <atomic>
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
static llama_model * g_model = nullptr;
static llama_context * g_ctx = nullptr;
static std::atomic<bool> g_cancelar{false};

JNIEXPORT jlong JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoCarregar(
        JNIEnv * env, jclass, jstring caminho, jint nctx) {
    try {
        std::string p = JString(env, caminho);
        if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
        if (g_model) { llama_model_free(g_model); g_model = nullptr; }
        llama_backend_init();
        llama_model_params mp = llama_model_default_params();
        mp.n_gpu_layers = 0;
        g_model = llama_model_load_from_file(p.c_str(), mp);
        if (!g_model) return -1;
        llama_context_params cp = llama_context_default_params();
        cp.n_ctx = nctx > 0 ? (uint32_t) nctx : 4096u;
        cp.n_threads = std::max(2, std::min(8, (int) std::thread::hardware_concurrency()));
        cp.n_threads_batch = cp.n_threads;
        g_ctx = llama_init_from_model(g_model, cp);
        if (!g_ctx) { llama_model_free(g_model); g_model = nullptr; return -1; }
        return 0;
    } catch (...) { return -2; }
}

JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoDescarregar(
        JNIEnv *, jclass) {
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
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
    if (!g_ctx || !g_model || !onChunk) return;
    g_cancelar.store(false);
    const llama_vocab * vocab = llama_model_get_vocab(g_model);
    std::string full = JString(env, prompt);

    jclass ftype = env->FindClass("kotlin/jvm/functions/Function1");
    if (!ftype) return;
    jmethodID inv = env->GetMethodID(ftype, "invoke", "(Ljava/lang/Object;)Ljava/lang/Object;");
    if (!inv) { env->DeleteLocalRef(ftype); return; }

    // Tokeniza o prompt.
    std::vector<llama_token> tokens(full.size() + 32);
    int n = llama_tokenize(vocab, full.c_str(), (int32_t) full.size(),
                           tokens.data(), (int32_t) tokens.size(), true, true);
    if (n < 0) { env->DeleteLocalRef(ftype); return; }
    tokens.resize(n);

    llama_batch batch = llama_batch_get_one(tokens.data(), (int32_t) tokens.size());
    if (llama_decode(g_ctx, batch) != 0) { env->DeleteLocalRef(ftype); return; }

    auto * smpl = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(smpl, llama_sampler_init_top_k(40));
    llama_sampler_chain_add(smpl, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(smpl, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));

    int maxTok = maxTokens > 0 ? maxTokens : 512;
    for (int i = 0; i < maxTok && !g_cancelar.load(); ++i) {
        llama_token tok = llama_sampler_sample(smpl, g_ctx, -1);
        if (llama_vocab_is_eog(vocab, tok)) break;
        char buf[256];
        int len = llama_token_to_piece(vocab, tok, buf, sizeof buf, 0, true);
        if (len > 0) {
            std::string piece(buf, len);
            jstring js = JStr(env, piece.c_str());
            env->CallObjectMethod(onChunk, inv, js);
            env->DeleteLocalRef(js);
        }
        llama_batch next = llama_batch_get_one(&tok, 1);
        if (llama_decode(g_ctx, next) != 0) break;
    }
    llama_sampler_free(smpl);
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
