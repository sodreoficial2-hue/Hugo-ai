// HUGO AI - ponte JNI do motor local (llama.cpp) e da telemetria Vulkan.
//
// LIGACAO KOTLIN <-> C++ (causa do UnsatisfiedLinkError da v0.1.11):
//   Os metodos nativos sao declarados em Kotlin dentro de objetos
//   (`LlamaEngine.Native`, `HwProbe.Native`) com `@JvmStatic`. O compilador Kotlin
//   gera o metodo NATIVO na CLASSE EXTERNA (LlamaEngine / HwProbe), nao no objeto.
//   O ART procura, portanto:
//       Java_br_drael_hugo_core_engine_LlamaEngine_nativoCarregar
//   e o codigo antigo exportava `..._LlamaEngine_00024Companion_nativoCarregar`
//   (companion chamado "Companion", que nem existe: o objeto se chama "Native").
//
// SOLUCAO: registrar explicitamente os metodos em JNI_OnLoad (RegisterNatives) nas
//   duas formas possiveis de classe, e manter tambem os simbolos por nome. Assim a
//   ligacao nao depende de nenhum nome gerado pelo compilador.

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

// =============================== HwProbe.vulkanInfo ===============================

static jstring implVulkanInfo(JNIEnv * env, jclass) {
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

// =============================== motor llama.cpp ===============================

#ifdef HUGO_HAVE_LLAMA

// Um unico motor por processo; todo acesso e serializado pelo mutex.
static llama_model * g_model = nullptr;
static llama_context * g_ctx = nullptr;
static std::atomic<bool> g_cancelar{false};
static std::mutex g_mutex;

static void liberarSemLock() {
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
}

static jlong implCarregar(JNIEnv * env, jclass, jstring caminho, jint nctx) {
    std::lock_guard<std::mutex> lock(g_mutex);
    try {
        std::string p = JString(env, caminho);
        if (p.empty()) return -1;
        liberarSemLock();
        llama_backend_init();
        llama_model_params mp = llama_model_default_params();
        mp.n_gpu_layers = 0; // CPU-first: maxima estabilidade.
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

static void implDescarregar(JNIEnv *, jclass) {
    std::lock_guard<std::mutex> lock(g_mutex);
    liberarSemLock();
}

static jboolean implPronto(JNIEnv *, jclass) {
    return (g_ctx && g_model) ? JNI_TRUE : JNI_FALSE;
}

static void implCancelar(JNIEnv *, jclass) {
    g_cancelar.store(true);
}

static void implCompletar(JNIEnv * env, jclass, jstring prompt, jstring contexto,
                          jint maxTokens, jobject onChunk) {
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

    // Limita ao contexto disponivel (deixa folga para a geracao).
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

    // Batch explicito: precisamos de logits apenas na ultima posicao do prompt.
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

        // Reaproveita o batch para o proximo token.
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

#else // !HUGO_HAVE_LLAMA — stub honesto: nunca finge sucesso.

static jlong implCarregar(JNIEnv *, jclass, jstring, jint) { return -1; }
static void implDescarregar(JNIEnv *, jclass) {}
static jboolean implPronto(JNIEnv *, jclass) { return JNI_FALSE; }
static void implCancelar(JNIEnv *, jclass) {}
static void implCompletar(JNIEnv *, jclass, jstring, jstring, jint, jobject) {}

#endif

// =============================== registro explicito ===============================

static const JNINativeMethod kMetodosLlama[] = {
    { (char *) "nativoCarregar",    (char *) "(Ljava/lang/String;I)J", (void *) implCarregar },
    { (char *) "nativoDescarregar", (char *) "()V",                    (void *) implDescarregar },
    { (char *) "nativoPronto",      (char *) "()Z",                    (void *) implPronto },
    { (char *) "nativoCancelar",    (char *) "()V",                    (void *) implCancelar },
    { (char *) "nativoCompletar",
      (char *) "(Ljava/lang/String;Ljava/lang/String;ILkotlin/jvm/functions/Function1;)V",
      (void *) implCompletar },
};
static const int kQtdLlama = (int) (sizeof(kMetodosLlama) / sizeof(kMetodosLlama[0]));

static const JNINativeMethod kMetodosHw[] = {
    { (char *) "vulkanInfo", (char *) "()Ljava/lang/String;", (void *) implVulkanInfo },
};
static const int kQtdHw = (int) (sizeof(kMetodosHw) / sizeof(kMetodosHw[0]));

// Registra em uma classe; se a classe nao existir ou o metodo nao for nativo ali, ignora.
static void registrarEm(JNIEnv * env, const char * classe,
                        const JNINativeMethod * metodos, int qtd) {
    jclass c = env->FindClass(classe);
    if (!c) { env->ExceptionClear(); return; }
    env->RegisterNatives(c, metodos, qtd);
    if (env->ExceptionCheck()) env->ExceptionClear();
    env->DeleteLocalRef(c);
}

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM * vm, void *) {
    JNIEnv * env = nullptr;
    if (vm->GetEnv((void **) &env, JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;
    // `@JvmStatic` gera o metodo nativo na classe externa; registramos nas duas formas
    // para nao depender do nome que o compilador Kotlin escolher.
    registrarEm(env, "br/drael/hugo/core/engine/LlamaEngine", kMetodosLlama, kQtdLlama);
    registrarEm(env, "br/drael/hugo/core/engine/LlamaEngine$Native", kMetodosLlama, kQtdLlama);
    registrarEm(env, "br/drael/hugo/core/probe/HwProbe", kMetodosHw, kQtdHw);
    registrarEm(env, "br/drael/hugo/core/probe/HwProbe$Native", kMetodosHw, kQtdHw);
    return JNI_VERSION_1_6;
}

// =============================== simbolos por nome (reforco) ===============================
// Mantidos porque a resolucao por nome e o caminho mais antigo e mais previsivel do ART.
// Nomes conforme o erro real do dispositivo em arm64:
//   "No implementation found for long ...LlamaEngine.nativoCarregar(java.lang.String, int)"

extern "C" {

JNIEXPORT jstring JNICALL Java_br_drael_hugo_core_probe_HwProbe_vulkanInfo(JNIEnv * env, jclass c) {
    return implVulkanInfo(env, c);
}
JNIEXPORT jstring JNICALL Java_br_drael_hugo_core_probe_HwProbe_00024Native_vulkanInfo(JNIEnv * env, jclass c) {
    return implVulkanInfo(env, c);
}

JNIEXPORT jlong JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_nativoCarregar(
        JNIEnv * env, jclass c, jstring caminho, jint nctx) {
    return implCarregar(env, c, caminho, nctx);
}
JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_nativoDescarregar(JNIEnv * env, jclass c) {
    implDescarregar(env, c);
}
JNIEXPORT jboolean JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_nativoPronto(JNIEnv * env, jclass c) {
    return implPronto(env, c);
}
JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_nativoCancelar(JNIEnv * env, jclass c) {
    implCancelar(env, c);
}
JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_nativoCompletar(
        JNIEnv * env, jclass c, jstring prompt, jstring contexto, jint maxTokens, jobject onChunk) {
    implCompletar(env, c, prompt, contexto, maxTokens, onChunk);
}

JNIEXPORT jlong JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Native_nativoCarregar(
        JNIEnv * env, jclass c, jstring caminho, jint nctx) {
    return implCarregar(env, c, caminho, nctx);
}
JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Native_nativoDescarregar(JNIEnv * env, jclass c) {
    implDescarregar(env, c);
}
JNIEXPORT jboolean JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Native_nativoPronto(JNIEnv * env, jclass c) {
    return implPronto(env, c);
}
JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Native_nativoCancelar(JNIEnv * env, jclass c) {
    implCancelar(env, c);
}
JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Native_nativoCompletar(
        JNIEnv * env, jclass c, jstring prompt, jstring contexto, jint maxTokens, jobject onChunk) {
    implCompletar(env, c, prompt, contexto, maxTokens, onChunk);
}

} // extern "C"
