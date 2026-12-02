package br.drael.hugo.core.engine

import java.io.File

/**
 * Backend llama.cpp via JNI (native/CMakeLists.txt).
 * Sem o submódulo compilado (v0.1.1) o stub JNI assume e tudo degrada com elegância.
 */
class LlamaEngine(override val id: String = "llama") : InferenceEngine {
    private var caminhoAtual: String? = null

    override fun carregar(caminhoModelo: String): Boolean {
        if (!disponivel() || !File(caminhoModelo).exists()) return false
        val ok = Native.nativoCarregar(caminhoModelo, 4096) == 0L
        if (ok) caminhoAtual = caminhoModelo
        return ok
    }

    override fun descarregar() { if (disponivel()) Native.nativoDescarregar(); caminhoAtual = null }
    override fun pronto(): Boolean = disponivel() && Native.nativoPronto()
    override fun disponivel(): Boolean = Native.libPronta()

    override fun completar(prompt: String, contexto: List<String>, onChunk: (String) -> Unit): String {
        require(pronto()) { "modelo não carregado" }
        val ctxStr = contexto.joinToString("\n")
        val sb = StringBuilder()
        Native.nativoCompletar(prompt, ctxStr, 1024) { t -> sb.append(t); onChunk(t) }
        return if (sb.isEmpty()) "(motor local não respondeu neste build)" else sb.toString()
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
