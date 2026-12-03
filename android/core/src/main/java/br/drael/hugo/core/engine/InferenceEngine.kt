package br.drael.hugo.core.engine

/** Contrato único de motor (D-01/D-02): qualquer backend implementa esta interface. */
interface InferenceEngine {
    val id: String
    fun carregar(caminhoModelo: String): Boolean
    fun descarregar()
    fun pronto(): Boolean
    fun disponivel(): Boolean
    fun completar(prompt: String, contexto: List<String>, maxTokens: Int = 1024, onChunk: (String) -> Unit): String
}

/** Registro de backends; modelos carregados/descarregados dinamicamente sob demanda. */
class EngineRegistry(private val models: br.drael.hugo.core.models.ModelManager) {
    private val llama = LlamaEngine("llama")
    val disponivel: Boolean get() = llama.disponivel()

    /** Motivo real da última falha do motor nativo (vazio quando deu certo). */
    val ultimoErro: String get() = llama.ultimoErro

    fun pronto(idModelo: String) = llama.pronto() && models.carregadoAtual == idModelo
    fun carregar(idModelo: String, caminho: String) = llama.carregar(caminho)
    fun descarregar() = llama.descarregar()
    fun completar(prompt: String, contexto: List<String>, maxTokens: Int = 1024, onChunk: (String) -> Unit): String =
        llama.completar(prompt, contexto, maxTokens, onChunk)
    fun cancelar() = llama.cancelar()

    /** ABI da biblioteca nativa em uso (diagnóstico). */
    fun abi(): String = llama.abi()

    /** Motor real embutido ou stub (diagnóstico). */
    fun versaoMotor(): String = llama.versaoMotor()
}
