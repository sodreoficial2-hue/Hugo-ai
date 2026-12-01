package br.drael.hugo.core.models

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest

data class ModelDef(
    val id: String, val nome: String, val classe: Classe, val url: String,
    val bytesEstimados: Long, val sha256: String?, val urlValidada: Boolean, val nota: String
) { enum class Classe { LLM, VLM, STT, EMBED, TTS, DIFUSAO } }

/**
 * Gerenciamento de modelos: catálogo, download retomável (HTTP Range), verificação
 * SHA-256, carga/descarga dinâmica. Sem limite comercial: o teto é o armazenamento.
 */
class ModelManager(private val ctx: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dirModels = File(ctx.filesDir, "modelos").also { it.mkdirs() }
    private val _estado = MutableStateFlow<Map<String, Estado>>(emptyMap())
    private val _baixando = MutableStateFlow<Map<String, Double>>(emptyMap())
    private val _carregadoAtual = MutableStateFlow<String?>(null)
    private var engineRef: br.drael.hugo.core.engine.EngineRegistry? = null

    data class Estado(val presente: Boolean, val bytes: Long, val validado: Boolean, val mensagem: String = "")

    /** Catálogo inicial. URLs marcadas false são validadas no primeiro teste real (P-06). */
    val catalogo = listOf(
        ModelDef("qwen3-4b-q4_k_m", "Qwen3 4B Q4_K_M (chat principal)", ModelDef.Classe.LLM,
            "https://huggingface.co/ggml-org/Qwen3-4B-GGUF/resolve/main/qwen3-4b-q4_k_m.gguf",
            2_600_000_000L, null, false, "recomendado p/ GT3 12 GB"),
        ModelDef("qwen3-1-7b-q4_k_m", "Qwen3 1.7B Q4_K_M (leve, rápido)", ModelDef.Classe.LLM,
            "https://huggingface.co/ggml-org/Qwen3-1.7B-GGUF/resolve/main/qwen3-1.7b-q4_k_m.gguf",
            1_200_000_000L, null, false, "fallback de desempenho"),
        ModelDef("whisper-small", "Whisper small (voz pt-BR)", ModelDef.Classe.STT,
            "https://huggingface.co/ggml-org/whisper-small/resolve/main/ggml-small.bin",
            466_000_000L, null, false, "STT offline"),
        ModelDef("qwen3-embed-0-6b-q8", "Qwen3 Embedding 0.6B (memória semântica)", ModelDef.Classe.EMBED,
            "https://huggingface.co/Qwen/Qwen3-Embedding-0.6B-GGUF/resolve/main/qwen3_embedding_0.6b_q8_0.gguf",
            650_000_000L, null, false, "busca vetorial local"),
    )

    val estados get() = _estado.value
    val baixando = _baixando.asStateFlow()
    val carregadoAtual get() = _carregadoAtual.value

    fun setEngines(e: br.drael.hugo.core.engine.EngineRegistry) { engineRef = e }

    fun recalcular() {
        _estado.value = catalogo.associate { m ->
            val f = arquivo(m.id)
            m.id to Estado(f.exists(), f.length(), m.urlValidada,
                if (!f.exists()) if (f.parentFile?.name == ".part") "download parcial" else "não baixado"
                else if (!m.urlValidada) "baixado (checksum pendente)" else "ok")
        }
    }

    fun arquivo(id: String) = File(dirModels, "$id.gguf.bin")

    /** Download retomável com Range; progresso 0..1 no StateFlow. */
    fun baixar(modelo: ModelDef, aoConcluir: (Boolean) -> Unit = {}) {
        scope.launch {
            val alvo = arquivo(modelo.id)
            val parcial = File(alvo.parentFile, alvo.name + ".part")
            var feito = parcial.length()
            _baixando.value = (_baixando.value + (modelo.id to 0.0))
            try {
                for (tentativa in 1..5) {
                    val conn = java.net.URI(modelo.url).toURL().openConnection() as java.net.HttpURLConnection
                    conn.setRequestProperty("User-Agent", "hugo-ai/0.1")
                    if (feito > 0) conn.setRequestProperty("Range", "bytes=$feito-")
                    val codigo = conn.responseCode
                    if (codigo !in listOf(200, 206)) throw Exception("HTTP $codigo")
                    if (codigo == 200 && feito > 0L) { feito = 0L; parcial.writeBytes(ByteArray(0)) }
                    conn.inputStream.use { input ->
                        java.io.FileOutputStream(parcial, codigo == 206).buffered().use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                feito += n.toLong()
                                _baixando.value = _baixando.value + (modelo.id to ((feito.toDouble() / modelo.bytesEstimados.coerceAtLeast(1L)).coerceIn(0.0, 1.0)))
                            }
                        }
                    }
                    break
                }
                validarEFinalizar(modelo, parcial, alvo)
                recalcular(); _baixando.value = _baixando.value - modelo.id
                aoConcluir(true)
            } catch (e: Exception) {
                recalcular(); _baixando.value = _baixando.value - modelo.id
                aoConcluir(false)
            }
        }
    }

    private fun validarEFinalizar(modelo: ModelDef, parcial: File, alvo: File) {
        if (modelo.sha256.isNullOrBlank()) {
            if (parcial.exists()) { if (alvo.exists()) alvo.delete(); parcial.renameTo(alvo) }
            return
        }
        val md = MessageDigest.getInstance("SHA-256")
        parcial.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            var count = input.read(buffer)
            while (count != -1) {
                md.update(buffer, 0, count)
                count = input.read(buffer)
            }
        }
        val hash = md.digest().joinToString("") { "%02x".format(it) }
        if (hash != modelo.sha256) throw Exception("SHA-256 divergente")
        if (alvo.exists()) alvo.delete()
        parcial.renameTo(alvo)
    }

    /** Garante um LLM local pronto: já carregado, ou carrega o primeiro baixado. */
    fun motorProntoParaChat(): ModelDef? {
        val e = engineRef ?: return null
        if (!e.disponivel) return null
        val atual = carregadoAtual
        if (atual != null && e.pronto(atual)) return catalogo.firstOrNull { it.id == atual }
        val candidatos = catalogo.filter { it.classe == ModelDef.Classe.LLM && estados[it.id]?.presente == true }
        for (m in candidatos) {
            if (e.carregar(m.id, arquivo(m.id).absolutePath)) {
                _carregadoAtual.value = m.id
                return m
            }
        }
        return null
    }
}
