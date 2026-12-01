// HUGO AI — ponte JNI do motor local.
// Vulkan: consulta de dispositivos para telemetria (sempre compilada).
// LLM: llama.cpp (tag b5297) quando presente em ../libs/llama.cpp (HUGO_HAVE_LLAMA).
#include <jni.h>
#include <cstdio>
#include <cstring>
#include <string>
#include <vector>
#include <thread>
#include <algorithm>
#include <vulkan/vulkan_core.h>

#ifdef HUGO_HAVE_LLAMA
#include "llama.h"
#endif

static jstring JStr(JNIEnv * env, const char * utf8) { return env->NewStringUTF(utf8); }
static std::string JString(JNIEnv * env, jstring s) {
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

JNIEXPORT jlong JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoCarregar(
        JNIEnv * env, jclass, jstring caminho, jint nctx) {
    try {
        std::string p = JString(env, caminho);
        if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
        if (g_model) { llama_model_free(g_model); g_model = nullptr; }
        llama_model_params mp = llama_model_default_params();
        g_model = llama_model_load_from_file(p.c_str(), mp);
        if (!g_model) return -1;
        llama_context_params cp = llama_context_default_params();
        cp.n_ctx = nctx > 0 ? nctx : 4096;
        cp.n_threads = std::max(2, std::min(8, (int) std::thread::hardware_concurrency()));
        cp.n_threads_batch = cp.n_threads;
        cp.use_mmap = true;
        g_ctx = llama_init_from_gpt_model(g_model, cp);
        return g_ctx ? 0 : -1;
    } catch (...) { return -2; }
}

JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoDescarregar(
        JNIEnv *, jclass) {
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
}

JNIEXPORT jboolean JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoPronto(
        JNIEnv *, jclass) {
    return g_ctx ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoCompletar(
        JNIEnv * env, jclass, jstring prompt, jstring contexto, jint maxTokens, jobject onChunk) {
    if (!g_ctx || !g_model) return;
    const llama_vocab * vocab = llama_model_get_vocab(g_model);
    std::string full = JString(env, prompt);
    std::string ctx = JString(env, contexto);
    if (!ctx.empty()) full = ctx + "\n" + full;
    int maxTok = maxTokens > 0 ? maxTokens : 512;

    jclass ftype = env->FindClass("kotlin/jvm/functions/Function1");
    if (!ftype) return;
    jmethodID inv = env->GetMethodID(ftype, "invoke", "(Ljava/lang/Object;)Ljava/lang/Object;");

    llama_batch batch = llama_batch_get_one(full.c_str());
    if (llama_decode(g_ctx, batch) != 0) { llama_batch_free(batch); env->DeleteLocalRef(ftype); return; }
    int pos = batch.n_tokens; // posição seguinte na sequência
    llama_batch_free(batch);

    try {
        for (int i = 0; i < maxTok; ++i) {
            float * logit = llama_get_logits(g_ctx);
            llama_sample_temperature(g_ctx, logit, 0.7f);
            llama_sample_top_k(g_ctx, logit, 40);
            llama_token tok = llama_sample_token(g_ctx);

            char buf[512];
            int n = llama_token_to_piece(g_ctx, tok, buf, sizeof buf);
            if (n > 0) {
                jstring js = JStr(env, buf);
                env->CallObjectMethod(onChunk, inv, js);
                env->DeleteLocalRef(js);
            }
            if (llama_vocab_is_eos(*vocab, tok)) break;

            llama_pos p = (llama_pos)(pos + i);
            llama_seq_id seq = 0;
            llama_batch next = llama_batch_get_one(&tok, &p, &seq, 1, (int) llama_n_embd(g_model));
            if (llama_decode(g_ctx, next) != 0) break;
            llama_batch_free(next);
        }
    } catch (...) {}
    env->DeleteLocalRef(ftype);
}
#else
JNIEXPORT jlong JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoCarregar(
        JNIEnv *, jclass, jstring, jint) { return -1; }
JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoDescarregar(
        JNIEnv *, jclass) {}
JNIEXPORT jboolean JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoPronto(
        JNIEnv *, jclass) { return JNI_FALSE; }
JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Companion_nativoCompletar(
        JNIEnv *, jclass, jstring, jstring, jint, jobject) {}
#endif
}
