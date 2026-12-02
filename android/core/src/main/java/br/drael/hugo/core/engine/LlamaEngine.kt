package br.drael.hugo.core.engine

import java.io.File

/**
 * Backend llama.cpp via JNI (native/CMakeLists.txt).
 * Sem o submódulo compilado (v0.1.1) o stub JNI assume e tudo degrada com elegância.
 */
class LlamaEngine(override val id: String = "llama") : InferenceEngine {
    private var caminhoAtual: String? = null

    /** Contexto efetivamente carregado (0 = nenhum). */
    @Volatile var contextoAtual: Int = 0
        private set

    override fun carregar(caminhoModelo: String): Boolean {
        if (!disponivel() || !File(caminhoModelo).exists()) return false
        // Contexto adaptativo: em celular, 4096 estoura a memória e o Android mata o processo.
        // Tentamos valores decrescentes até um que caiba.
        for (nctx in intArrayOf(2048, 1536, 1024, 512)) {
            val r = Native.nativoCarregar(caminhoModelo, nctx)
            if (r == 0L) {
                caminhoAtual = caminhoModelo
                contextoAtual = nctx
                return true
            }
        }
        return false
    }

    override fun descarregar() { if (disponivel()) Native.nativoDescarregar(); caminhoAtual = null }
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

    companion object Native {
        @Volatile private var carregada = false
        init { try { System.loadLibrary("hugo_native"); carregada = true } catch (e: Throwable) {} }
        @JvmStatic fun libPronta(): Boolean = carregada
        @JvmStatic external fun nativoCarregar(caminho: String, nctx: Int): Long
        @JvmStatic external fun nativoDescarregar()
        @JvmStatic external fun nativoPronto(): Boolean
        @JvmStatic external fun nativoCancelar()
        @JvmStatic external fun nativoCompletar(prompt: String, contexto: String, maxTokens: Int, onChunk: (String) -> Unit)
    }
}
