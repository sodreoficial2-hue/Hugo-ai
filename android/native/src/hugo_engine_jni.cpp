// HUGO AI - ponte JNI do motor local (llama.cpp) e da telemetria Vulkan.
//
// HISTORICO DAS FALHAS (nao repetir):
//  v0.1.11: UnsatisfiedLinkError. Os metodos nativos sao declarados em Kotlin dentro de
//           `companion object Native` com `@JvmStatic`; o compilador gera o metodo NATIVO
//           na CLASSE EXTERNA. O ART procura Java_..._LlamaEngine_nativoCarregar, e o codigo
//           exportava ..._LlamaEngine_00024Companion_... (objeto chamado "Companion", que
//           nem existe). Corrigido com RegisterNatives em JNI_OnLoad + simbolos corretos.
//  v0.1.12: o app sumia em "carregando modelo local" SEM stack trace. Causa: falha FATAL
//           dentro de llama_model_load_from_file (SIGABRT/SIGSEGV em codigo nativo). Isso
//           NAO e Throwable: nenhum catch em Kotlin pega, o processo morre e o handler global
//           nunca roda. Correcoes aplicadas aqui:
//             - validacao do arquivo (tamanho + magic "GGUF") ANTES de chamar o llama.cpp;
//             - llama_backend_init() uma unica vez, protegido;
//             - captura de std::exception e mensagem de erro legivel para o Kotlin;
//             - logcat explicito em cada etapa (tag HugoMotor) para o diagnostico.
//
// REGRA: este arquivo nunca deve derrubar o processo por causa de um modelo ruim.
// Todo caminho de erro devolve codigo negativo e preenche g_ultimoErro.

#include <jni.h>
#include <codecvt>
#include <locale>
#include <cstdio>
#include <cstring>
#include <cstdint>
#include <string>
#include <vector>
#include <thread>
#include <atomic>
#include <mutex>
#include <algorithm>
#include <vulkan/vulkan_core.h>

#include <android/log.h>

#ifdef HUGO_HAVE_LLAMA
#include "llama.h"
#endif

#define LOG_TAG "HugoMotor"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO,  LOG_TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)

static jstring JStr(JNIEnv * env, const char * utf8) { return env->NewStringUTF(utf8); }

static std::string JString(JNIEnv * env, jstring s) {
    if (!s) return std::string();
    const jchar *chars = env->GetStringChars(s, nullptr);
    if (!chars) return {};
    std::u16string u(chars, chars + env->GetStringLength(s));
    env->ReleaseStringChars(s, chars);
    std::wstring_convert<std::codecvt_utf8_utf16<char16_t>, char16_t> conv;
    return conv.to_bytes(u);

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

namespace {

#ifdef HUGO_HAVE_LLAMA

std::mutex g_mutex;
llama_model * g_model = nullptr;
llama_context * g_ctx = nullptr;
std::atomic<bool> g_cancelar{false};
std::atomic<bool> g_backendPronto{false};
std::string g_ultimoErro;

// Captura o log do proprio llama.cpp. Sem isto o motivo real da recusa
// ("unknown model architecture: qwen3", "failed to load model", ...) se perdia
// e so sobrava uma mensagem generica na interface.
std::mutex g_logMutex;
std::string g_logMotor;

void hugoLog(ggml_log_level, const char * texto, void *) {
    if (!texto) return;
    std::lock_guard<std::mutex> l(g_logMutex);
    g_logMotor += texto;
    if (g_logMotor.size() > 8000) g_logMotor.erase(0, g_logMotor.size() - 8000);
}

/** Ultima linha nao vazia do log do motor (motivo concreto da falha). */
std::string ultimaMensagemMotor() {
    std::lock_guard<std::mutex> l(g_logMutex);
    std::string s = g_logMotor;
    while (!s.empty() && (s.back() == '\n' || s.back() == '\r' || s.back() == ' ')) s.pop_back();
    const size_t p = s.find_last_of('\n');
    if (p != std::string::npos) s = s.substr(p + 1);
    if (s.size() > 300) s = s.substr(0, 300);
    return s;
}

void definirErro(const std::string & e) {
    g_ultimoErro = e;
    LOGE("%s", e.c_str());
}

void liberarSemLock() {
    if (g_ctx) { llama_free(g_ctx); g_ctx = nullptr; }
    if (g_model) { llama_model_free(g_model); g_model = nullptr; }
}

// Valida o arquivo ANTES de entregar ao llama.cpp. Um GGUF corrompido ou truncado
// faz o llama.cpp abortar o processo (SIGABRT) — e nenhum catch em Kotlin pega isso.
bool validarGguf(const std::string & caminho, std::string & motivo) {
    FILE * f = fopen(caminho.c_str(), "rb");
    if (!f) { motivo = "arquivo do modelo nao pode ser aberto"; return false; }
    fseek(f, 0, SEEK_END);
    const long tam = ftell(f);
    fseek(f, 0, SEEK_SET);
    char magic[4] = {0, 0, 0, 0};
    const size_t lido = fread(magic, 1, 4, f);
    fclose(f);
    if (lido < 4) { motivo = "arquivo do modelo esta vazio ou truncado"; return false; }
    if (memcmp(magic, "GGUF", 4) != 0) {
        motivo = "arquivo do modelo nao e GGUF valido (cabecalho incorreto)";
        return false;
    }
    if (tam < 1024 * 1024) {
        motivo = "arquivo do modelo e pequeno demais para ser um modelo de conversa";
        return false;
    }
    return true;
}

jlong implCarregar(JNIEnv * env, jclass, jstring caminho, jint nctx) {
    std::lock_guard<std::mutex> lock(g_mutex);
    try {
        const std::string p = JString(env, caminho);
        if (p.empty()) { definirErro("caminho do modelo vazio"); return -1; }

        std::string motivo;
        if (!validarGguf(p, motivo)) { definirErro(motivo); return -3; }

        liberarSemLock();

        if (!g_backendPronto.exchange(true)) {
            llama_log_set(hugoLog, nullptr);
            llama_backend_init();
            LOGI("backend llama.cpp inicializado");
        }
        { std::lock_guard<std::mutex> l(g_logMutex); g_logMotor.clear(); }

        llama_model_params mp = llama_model_default_params();
        mp.n_gpu_layers = 0; // CPU-first: maxima estabilidade no Android.
        LOGI("carregando modelo: %s (nctx=%d)", p.c_str(), (int) nctx);
        g_model = llama_model_load_from_file(p.c_str(), mp);
        if (!g_model) {
            const std::string d = ultimaMensagemMotor();
            definirErro(d.empty()
                ? "llama.cpp recusou o modelo (arquitetura nao suportada ou arquivo invalido)"
                : d);
            return -1;
        }

        llama_context_params cp = llama_context_default_params();
        cp.n_ctx = nctx > 0 ? (uint32_t) nctx : 2048u;
        const unsigned hw = std::thread::hardware_concurrency();
        cp.n_threads = (int) std::max(2u, std::min(6u, hw ? hw : 4u));
        cp.n_threads_batch = cp.n_threads;

        g_ctx = llama_init_from_model(g_model, cp);
        if (!g_ctx) {
            const std::string d = ultimaMensagemMotor();
            liberarSemLock();
            definirErro(d.empty()
                ? "contexto nao pode ser criado (memoria insuficiente para o contexto pedido)"
                : d);
            return -2;
        }
        LOGI("modelo carregado com sucesso (nctx=%u, threads=%d)", cp.n_ctx, cp.n_threads);
        g_ultimoErro.clear();
        return 0;
    } catch (const std::exception & e) {
        liberarSemLock();
        definirErro(std::string("excecao C++ ao carregar: ") + e.what());
        return -2;
    } catch (...) {
        liberarSemLock();
        definirErro("excecao desconhecida ao carregar o modelo");
        return -2;
    }
}

void implDescarregar(JNIEnv *, jclass) {
    std::lock_guard<std::mutex> lock(g_mutex);
    liberarSemLock();
    LOGI("modelo descarregado");
}

jboolean implPronto(JNIEnv *, jclass) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return (g_ctx && g_model) ? JNI_TRUE : JNI_FALSE;
}

void implCancelar(JNIEnv *, jclass) { g_cancelar.store(true); }

jstring implUltimoErro(JNIEnv * env, jclass) {
    std::lock_guard<std::mutex> lock(g_mutex);
    return JStr(env, g_ultimoErro.c_str());
}

// Apaga o ultimo erro registrado. Usado ao fim dos autotestes, que provocam
// falhas PROPOSITAIS (caminho inexistente) e nao devem aparecer no diagnostico
// como se fossem um erro real de execucao.
void implLimparErro(JNIEnv *, jclass) {
    std::lock_guard<std::mutex> lock(g_mutex);
    g_ultimoErro.clear();
}

void implCompletar(JNIEnv * env, jclass, jstring prompt, jstring contexto,
                   jint maxTokens, jobject onChunk) {
    if (!onChunk) return;
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_ctx || !g_model) { definirErro("geracao pedida sem modelo carregado"); return; }
    g_cancelar.store(false);

    const llama_vocab * vocab = llama_model_get_vocab(g_model);
    if (!vocab) { definirErro("vocabulario do modelo indisponivel"); return; }

    const std::string ctx = JString(env, contexto);
    const std::string p = JString(env, prompt);
    const std::string question = (ctx.empty() ? p : ctx + "\n" + p) + " /no_think";
    const llama_chat_message message{"user", question.c_str()};
    const char *tmpl = llama_model_chat_template(g_model, nullptr);
    int size = llama_chat_apply_template(tmpl, &message, 1, true, nullptr, 0);
    if (size <= 0) { definirErro("chat template indisponivel"); return; }
    std::vector<char> formatted(size + 1);
    int written = llama_chat_apply_template(tmpl, &message, 1, true, formatted.data(), formatted.size());
    if (written != size) { definirErro("falha no chat template"); return; }
    std::string full(formatted.data(), written);
    // Prefixo que o template oficial Qwen3 emite com enable_thinking=false.
    full += "<think>\n\n</think>\n\n";
    int count = -llama_tokenize(vocab, full.data(), full.size(), nullptr, 0, true, true);
    if (count <= 0) { definirErro("tokenizacao: prompt vazio"); return; }
    std::vector<llama_token> tokens(count);
    if (llama_tokenize(vocab, full.data(), full.size(), tokens.data(), count, true, true) != count) {
        definirErro("tokenizacao: tamanho inconsistente"); return;
    }
    const int limit = std::min<int>(maxTokens, llama_n_ctx(g_ctx) - std::min<int>(count, llama_n_ctx(g_ctx)));
    if (limit < 1) { definirErro("fim=contexto tokens=0: prompt excede o contexto"); return; }
    llama_kv_self_clear(g_ctx);
    int rc = 0;
    int generated = 0;
    std::string output;
    int delivered = 0;
    auto cls = env->GetObjectClass(onChunk);
    auto invoke = env->GetMethodID(cls, "invoke", "(Ljava/lang/Object;)Ljava/lang/Object;");
    if (!invoke) return;
    std::wstring_convert<std::codecvt_utf8_utf16<char16_t>, char16_t> conv;
    const char *stop = limit < maxTokens ? "contexto" : "limite";
    for (int pos = 0; pos < count;) {
        int n = std::min<int>(count-pos, llama_n_batch(g_ctx));
        rc = llama_decode(g_ctx, llama_batch_get_one(tokens.data()+pos, n));
        if (rc) break;
        pos += n;
    }
    auto *sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(sampler, llama_sampler_init_top_k(20));
    llama_sampler_chain_add(sampler, llama_sampler_init_top_p(0.8f, 1));
    llama_sampler_chain_add(sampler, llama_sampler_init_temp(0.7f));
    llama_sampler_chain_add(sampler, llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
    while (!rc && generated < limit && !g_cancelar.load()) {
        llama_token tok = llama_sampler_sample(sampler, g_ctx, -1);
        if (llama_vocab_is_eog(vocab, tok)) { stop = "EOG"; break; }
        std::vector<char> piece(128);
        int n = llama_token_to_piece(vocab,tok,piece.data(),piece.size(),0,false);
        if (n < 0) {
            piece.resize(-n);
            n = llama_token_to_piece(vocab,tok,piece.data(),piece.size(),0,false);
        }
        if (n < 0) { stop = "token_to_piece"; break; }
        output.append(piece.data(), n);
        ++generated;
        try {
            auto chars = conv.from_bytes(output);
            const size_t consumed = conv.converted();
            if (!chars.empty()) {
                auto js = env->NewString(reinterpret_cast<const jchar *>(chars.data()), chars.size());
                if (!js) break;
                auto result = env->CallObjectMethod(onChunk, invoke, js);
                env->DeleteLocalRef(js);
                if (env->ExceptionCheck()) break;
                if (result) env->DeleteLocalRef(result);
                delivered += chars.size();
            }
            output.erase(0, consumed);
        } catch (const std::range_error &) { stop = "UTF-8"; break; }
        if (generated < limit) rc = llama_decode(g_ctx, llama_batch_get_one(&tok, 1));
    }
    llama_sampler_free(sampler);
    if (rc) stop = rc == 1 ? "recursos" : "decode";
    if (!output.empty() && !rc && !g_cancelar.load() && std::string(stop) == "EOG") stop = "UTF-8";
    if (g_cancelar.load()) stop = "cancelado";
    g_ultimoErro = "prompt=" + std::to_string(count) + " decode=" + std::to_string(rc) +
        " tokens=" + std::to_string(generated) + " fim=" + stop + " caracteres=" + std::to_string(delivered);
    LOGI("%s", g_ultimoErro.c_str());
}

#else // !HUGO_HAVE_LLAMA — stub honesto: nunca finge sucesso.

static std::string g_ultimoErro = "motor llama.cpp nao foi compilado neste APK";

jlong implCarregar(JNIEnv *, jclass, jstring, jint) {
    LOGE("%s", g_ultimoErro.c_str());
    return -1;
}
void implDescarregar(JNIEnv *, jclass) {}
jboolean implPronto(JNIEnv *, jclass) { return JNI_FALSE; }
void implCancelar(JNIEnv *, jclass) {}
jstring implUltimoErro(JNIEnv * env, jclass) { return JStr(env, g_ultimoErro.c_str()); }
void implLimparErro(JNIEnv *, jclass) {}
void implCompletar(JNIEnv *, jclass, jstring, jstring, jint, jobject) {}

#endif

// Verifica a ABI em tempo de execucao: se o APK trouxer uma .so de arquitetura errada,
// o System.loadLibrary falharia antes; aqui so registramos para o diagnostico.
const char * abiAtual() {
#if defined(__aarch64__)
    return "arm64-v8a";
#elif defined(__arm__)
    return "armeabi-v7a";
#elif defined(__x86_64__)
    return "x86_64";
#elif defined(__i386__)
    return "x86";
#else
    return "desconhecida";
#endif
}

jstring implAbi(JNIEnv * env, jclass) { return JStr(env, abiAtual()); }

jstring implVersaoMotor(JNIEnv * env, jclass) {
#ifdef HUGO_HAVE_LLAMA
    return JStr(env, "llama.cpp embutido " HUGO_LLAMA_TREE);
#else
    return JStr(env, "stub (sem motor)");
#endif
}

} // namespace

// =============================== registro explicito ===============================

static const JNINativeMethod kMetodosLlama[] = {
    { (char *) "nativoCarregar",    (char *) "(Ljava/lang/String;I)J", (void *) implCarregar },
    { (char *) "nativoDescarregar", (char *) "()V",                    (void *) implDescarregar },
    { (char *) "nativoPronto",      (char *) "()Z",                    (void *) implPronto },
    { (char *) "nativoCancelar",    (char *) "()V",                    (void *) implCancelar },
    { (char *) "nativoUltimoErro",  (char *) "()Ljava/lang/String;",   (void *) implUltimoErro },
    { (char *) "nativoLimparErro",  (char *) "()V",                    (void *) implLimparErro },
    { (char *) "nativoAbi",         (char *) "()Ljava/lang/String;",   (void *) implAbi },
    { (char *) "nativoVersaoMotor", (char *) "()Ljava/lang/String;",   (void *) implVersaoMotor },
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
    if (env->RegisterNatives(c, metodos, qtd) == 0) {
        LOGI("metodos JNI registrados em %s", classe);
    } else {
        env->ExceptionClear();
    }
    env->DeleteLocalRef(c);
}

extern "C" JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM * vm, void *) {
    JNIEnv * env = nullptr;
    if (vm->GetEnv((void **) &env, JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;
#ifdef HUGO_HAVE_LLAMA
    LOGI("JNI_OnLoad em %s (motor llama.cpp embutido)", abiAtual());
#else
    LOGI("JNI_OnLoad em %s (STUB: sem motor)", abiAtual());
#endif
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
JNIEXPORT jstring JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_nativoUltimoErro(JNIEnv * env, jclass c) {
    return implUltimoErro(env, c);
}
JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_nativoLimparErro(JNIEnv * env, jclass c) {
    implLimparErro(env, c);
}
JNIEXPORT jstring JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_nativoAbi(JNIEnv * env, jclass c) {
    return implAbi(env, c);
}
JNIEXPORT jstring JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_nativoVersaoMotor(JNIEnv * env, jclass c) {
    return implVersaoMotor(env, c);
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
JNIEXPORT jstring JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Native_nativoUltimoErro(JNIEnv * env, jclass c) {
    return implUltimoErro(env, c);
}
JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Native_nativoLimparErro(JNIEnv * env, jclass c) {
    implLimparErro(env, c);
}
JNIEXPORT jstring JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Native_nativoAbi(JNIEnv * env, jclass c) {
    return implAbi(env, c);
}
JNIEXPORT jstring JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Native_nativoVersaoMotor(JNIEnv * env, jclass c) {
    return implVersaoMotor(env, c);
}
JNIEXPORT void JNICALL Java_br_drael_hugo_core_engine_LlamaEngine_00024Native_nativoCompletar(
        JNIEnv * env, jclass c, jstring prompt, jstring contexto, jint maxTokens, jobject onChunk) {
    implCompletar(env, c, prompt, contexto, maxTokens, onChunk);
}

} // extern "C"

