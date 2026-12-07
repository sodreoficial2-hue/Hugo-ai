package br.drael.hugo.core.engine

import java.io.File

/**
 * Backend llama.cpp via JNI (native/CMakeLists.txt).
 *
 * O carregamento valida o arquivo (tamanho + magic GGUF) antes de chamar o llama.cpp:
 * um GGUF corrompido fazia o processo morrer com SIGABRT, sem stack trace em Kotlin.
 * Agora todo erro volta como código negativo + motivo legível em [ultimoErro].
 */
class LlamaEngine(override val id: String = "llama") : InferenceEngine {
    private var caminhoAtual: String? = null

    /** Contexto efetivamente carregado (0 = nenhum). */
    @Volatile var contextoAtual: Int = 0
        private set

    /** Último motivo real de falha vindo do motor nativo. */
    val ultimoErro: String
        get() = runCatching { Native.nativoUltimoErro() }.getOrDefault("")

    override fun carregar(caminhoModelo: String): Boolean {
        if (!disponivel()) return false
        if (caminhoAtual == caminhoModelo && pronto()) return true
        caminhoAtual = null
        val f = File(caminhoModelo)
        if (!f.exists() || f.length() == 0L) return false

        // Contexto conservador por tamanho do modelo: contexto grande = KV cache grande,
        // e o Android mata o processo por memória (o app "some" e fica nos recentes).
        val mb = f.length() / (1024 * 1024)
        val candidatos = when {
            mb >= 2500 -> intArrayOf(1024, 512)
            mb >= 900 -> intArrayOf(1536, 1024, 512)
            else -> intArrayOf(2048, 1536, 1024)
        }
        for (nctx in candidatos) {
            val codigo = Native.nativoCarregar(caminhoModelo, nctx)
            if (codigo == 0L) {
                caminhoAtual = caminhoModelo
                contextoAtual = nctx
                return true
            }
            // -3 = arquivo inválido; -1 = modelo recusado pelo llama.cpp.
            // Em ambos nenhum contexto menor resolve, e recarregar 1,2 GB é lento.
            if (codigo == -3L || codigo == -1L) return false
        }
        return false
    }

    override fun descarregar() {
        if (disponivel()) Native.nativoDescarregar()
        caminhoAtual = null
        contextoAtual = 0
    }

    override fun pronto(): Boolean = disponivel() && Native.nativoPronto()
    override fun disponivel(): Boolean = Native.libPronta()

    override fun completar(prompt: String, contexto: List<String>, maxTokens: Int, onChunk: (String) -> Unit): String {
        require(pronto()) { "modelo não carregado" }
        val ctxStr = contexto.joinToString("\n")
        val sb = StringBuilder()
        Native.nativoCompletar(prompt, ctxStr, maxTokens) { t -> sb.append(t); onChunk(t) }
        return sb.toString()
    }

    /** Interrompe a geração em andamento (botão Parar). */
    fun cancelar() { if (disponivel()) Native.nativoCancelar() }

    /**
     * Apaga o último erro do motor. Chamado ao fim dos autotestes, que provocam
     * falhas propositais e não devem poluir o diagnóstico com erros inexistentes.
     */
    fun limparErro() { if (disponivel()) runCatching { Native.nativoLimparErro() } }

    /** ABI da biblioteca nativa efetivamente carregada (para o diagnóstico). */
    fun abi(): String = runCatching { Native.nativoAbi() }.getOrDefault("?")

    /** Se este APK traz o motor real ou apenas o stub. */
    fun versaoMotor(): String = runCatching { Native.nativoVersaoMotor() }.getOrDefault("?")

    companion object Native {
        @Volatile private var carregada = false

        /** Motivo real da falha ao carregar a biblioteca (vazio quando deu certo). */
        @Volatile var erroCarga: String = ""

        init {
            try {
                System.loadLibrary("hugo_native")
                carregada = true
            } catch (e: Throwable) {
                erroCarga = "${e.javaClass.simpleName}: ${e.message}"
            }
        }

        @JvmStatic fun libPronta(): Boolean = carregada
        @JvmStatic external fun nativoCarregar(caminho: String, nctx: Int): Long
        @JvmStatic external fun nativoDescarregar()
        @JvmStatic external fun nativoPronto(): Boolean
        @JvmStatic external fun nativoCancelar()
        @JvmStatic external fun nativoUltimoErro(): String
        @JvmStatic external fun nativoLimparErro()
        @JvmStatic external fun nativoAbi(): String
        @JvmStatic external fun nativoVersaoMotor(): String
        @JvmStatic external fun nativoCompletar(prompt: String, contexto: String, maxTokens: Int, onChunk: (String) -> Unit)
    }
}

