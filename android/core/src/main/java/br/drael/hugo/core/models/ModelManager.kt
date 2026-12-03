package br.drael.hugo.core.models

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class ModelDef(
    val id: String, val nome: String, val classe: Classe, val url: String,
    val bytesEstimados: Long, val sha256: String?, val urlValidada: Boolean, val nota: String,
    val extensao: String = "gguf",
    /** Espelhos oficiais/alternativos, tentados em ordem quando a fonte principal falha. */
    val espelhos: List<String> = emptyList(),
    /** Caminho absoluto quando o modelo foi achado no aparelho (fora do catálogo). */
    val caminho: String? = null
) { enum class Classe { LLM, VLM, STT, EMBED, TTS, DIFUSAO } }

/** Progresso detalhado de um download, exposto à UI e ao TalkBack. */
data class Progresso(
    val id: String,
    val nome: String,
    val iniciado: Boolean = false,
    val bytesFeitos: Long = 0,
    val bytesTotais: Long = 0,
    val velocidadeBps: Long = 0,
    val pausado: Boolean = false,
    val cancelado: Boolean = false,
    val concluido: Boolean = false,
    val erro: String = "",
    /** Etapa de preparação/ativação após o download (vazio = não iniciada). */
    val etapa: String = "",
    val ativado: Boolean = false
) {
    val fracao: Double get() = if (bytesTotais <= 0) 0.0 else (bytesFeitos.toDouble() / bytesTotais).coerceIn(0.0, 1.0)
    val percentual: Int get() = (fracao * 100).toInt()
    val segundosRestantes: Long
        get() = if (velocidadeBps <= 0 || bytesTotais <= 0) -1
        else ((bytesTotais - bytesFeitos) / velocidadeBps).coerceAtLeast(0)
}

/**
 * Gerenciamento de modelos: catálogo, download retomável (HTTP Range), espelhos
 * alternativos, verificação SHA-256, carga/descarga dinâmica.
 */
class ModelManager(private val ctx: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dirModels = File(ctx.filesDir, "modelos").also { it.mkdirs() }
    private val _estado = MutableStateFlow<Map<String, Estado>>(emptyMap())
    private val _progresso = MutableStateFlow<Map<String, Progresso>>(emptyMap())
    private val _carregadoAtual = MutableStateFlow<String?>(null)
    private var engineRef: br.drael.hugo.core.engine.EngineRegistry? = null
    @Volatile private var pausarPedido = false
    @Volatile private var cancelarPedido = false

    data class Estado(val presente: Boolean, val bytes: Long, val validado: Boolean, val mensagem: String = "")

    /**
     * Catálogo. Nomes de arquivo verificados nos repositórios oficiais (maiúsculas importam:
     * o Hugging Face diferencia maiúsculas de minúsculas e devolve 404 quando o nome não bate).
     * sha256 null = verificação por tamanho mínimo.
     */
    val catalogo = listOf(
        ModelDef("qwen3-4b-q4_k_m", "Qwen3 4B Q4_K_M (chat principal)", ModelDef.Classe.LLM,
            "https://huggingface.co/ggml-org/Qwen3-4B-GGUF/resolve/main/Qwen3-4B-Q4_K_M.gguf",
            2_497_282_464L, null, true, "recomendado p/ GT3 12 GB",
            espelhos = listOf("https://hf-mirror.com/ggml-org/Qwen3-4B-GGUF/resolve/main/Qwen3-4B-Q4_K_M.gguf")),
        ModelDef("qwen3-1-7b-q4_k_m", "Qwen3 1.7B Q4_K_M (leve, rápido)", ModelDef.Classe.LLM,
            "https://huggingface.co/ggml-org/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf",
            1_107_405_376L, null, true, "fallback de desempenho",
            espelhos = listOf("https://hf-mirror.com/ggml-org/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf")),
        ModelDef("whisper-small", "Whisper small (voz pt-BR)", ModelDef.Classe.STT,
            "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small.bin",
            487_601_967L, null, true, "STT offline", extensao = "bin",
            espelhos = listOf("https://hf-mirror.com/ggerganov/whisper.cpp/resolve/main/ggml-small.bin")),
        ModelDef("qwen3-embed-0-6b-q8", "Qwen3 Embedding 0.6B (memória semântica)", ModelDef.Classe.EMBED,
            "https://huggingface.co/Qwen/Qwen3-Embedding-0.6B-GGUF/resolve/main/Qwen3-Embedding-0.6B-Q8_0.gguf",
            639_151_072L, null, true, "busca vetorial local",
            espelhos = listOf("https://hf-mirror.com/Qwen/Qwen3-Embedding-0.6B-GGUF/resolve/main/Qwen3-Embedding-0.6B-Q8_0.gguf")),
    )

    val estados get() = _estado.value
    val progresso = _progresso.asStateFlow()
    val carregadoAtual get() = _carregadoAtual.value

    /** Modelos achados no armazenamento que não estão no catálogo (nome antigo/renomeado). */
    private val _descobertos = MutableStateFlow<List<ModelDef>>(emptyList())

    /** Catálogo + tudo o que foi realmente encontrado no disco. */
    val todos: List<ModelDef> get() = catalogo + _descobertos.value

    /** Pastas onde uma versão anterior pode ter gravado o modelo. */
    private val dirsBusca: List<File> get() = buildList {
        add(dirModels)
        add(File(ctx.filesDir, "models"))
        runCatching { ctx.getExternalFilesDir(null) }.getOrNull()?.let {
            add(it); add(File(it, "modelos")); add(File(it, "models"))
        }
        runCatching {
            android.os.Environment.getExternalStoragePublicDirectory(
                android.os.Environment.DIRECTORY_DOWNLOADS
            )
        }.getOrNull()?.let { add(it) }
    }

    /**
     * Reconhece modelos que já estão no aparelho, mesmo com nome diferente do catálogo.
     * Não baixa nem altera nada: apenas registra o que existe no disco.
     */
    fun varrerArquivosLocais() {
        val achados = mutableListOf<ModelDef>()
        for (dir in dirsBusca) {
            val arquivos = runCatching { dir.listFiles() }.getOrNull() ?: continue
            for (f in arquivos) {
                if (!f.isFile || f.length() < 50L * 1024 * 1024) continue
                val nome = f.name.lowercase()
                if (nome.endsWith(".part") || nome.endsWith(".tmp")) continue
                val ext = when {
                    nome.endsWith(".gguf") -> "gguf"
                    nome.endsWith(".bin") -> "bin"
                    else -> continue
                }
                // Já conhecido pelo catálogo (mesmo caminho)? Não duplica.
                if (catalogo.any { arquivo(it.id).absolutePath == f.absolutePath }) continue
                val id = f.name.substringBeforeLast('.')
                    .lowercase().replace(Regex("[^a-z0-9._-]"), "-")
                if (todos.any { it.id == id }) continue
                val classe = when {
                    ext == "bin" -> ModelDef.Classe.STT
                    nome.contains("embed") -> ModelDef.Classe.EMBED
                    else -> ModelDef.Classe.LLM
                }
                achados += ModelDef(
                    id, f.name, classe, "", f.length(), null, true,
                    "encontrado no aparelho", extensao = ext, caminho = f.absolutePath
                )
            }
        }
        _descobertos.value = achados
    }

    fun setEngines(e: br.drael.hugo.core.engine.EngineRegistry) { engineRef = e }

    /** Registra que o motor nativo já tem este modelo carregado (reaproveita o pré-carregamento). */
    fun marcarCarregado(id: String?) { _carregadoAtual.value = id }

    fun recalcular() {
        _estado.value = todos.associate { m ->
            val f = arquivo(m.id)
            m.id to Estado(f.exists(), f.length(), m.urlValidada,
                when {
                    f.exists() && m.urlValidada -> "pronto"
                    f.exists() -> "baixado (verificando integridade)"
                    File(dirModels, "${m.id}.${m.extensao}.part").exists() -> "download interrompido — retome"
                    else -> "não baixado"
                })
        }
    }

    fun arquivo(id: String): File {
        val m = todos.firstOrNull { it.id == id }
        val caminho = m?.caminho
        if (!caminho.isNullOrBlank()) return File(caminho)
        return File(dirModels, "$id.${m?.extensao ?: "gguf"}")
    }

    fun pausar(id: String) {
        pausarPedido = true
        _progresso.value = _progresso.value + (id to ((_progresso.value[id] ?: return).copy(pausado = true)))
    }

    fun cancelar(id: String) {
        cancelarPedido = true
        val p = _progresso.value[id] ?: return
        _progresso.value = _progresso.value + (id to p.copy(cancelado = true, pausado = false))
    }

    fun limparProgresso(id: String) { _progresso.value = _progresso.value - id }

    /** Retoma um download pausado (continua do byte onde parou). */
    fun retomar(id: String) {
        pausarPedido = false
        cancelarPedido = false
        val p = _progresso.value[id] ?: return
        _progresso.value = _progresso.value + (id to p.copy(pausado = false, cancelado = false))
    }

    /** Download retomável com Range, espelhos e progresso detalhado. */
    fun baixar(modelo: ModelDef, aoConcluir: (Boolean, String) -> Unit = { _, _ -> }) {
        if (_progresso.value[modelo.id]?.iniciado == true && _progresso.value[modelo.id]?.concluido != true
            && _progresso.value[modelo.id]?.erro.isNullOrEmpty()) return
        pausarPedido = false; cancelarPedido = false
        scope.launch {
            val alvo = arquivo(modelo.id)
            val parcial = File(dirModels, "${modelo.id}.${modelo.extensao}.part")
            var erroFinal = ""

            fun emitir(p: Progresso) { _progresso.value = _progresso.value + (modelo.id to p) }

            emitir(Progresso(modelo.id, modelo.nome, iniciado = true, bytesFeitos = parcial.length(),
                bytesTotais = modelo.bytesEstimados))

            val fontes = listOf(modelo.url) + modelo.espelhos
            var sucesso = false
            for (fonte in fontes) {
                if (sucesso || cancelarPedido) break
                for (tentativa in 1..4) {
                    if (cancelarPedido) break
                    try {
                        var feito = parcial.length()
                        val conn = URL(fonte).openConnection() as HttpURLConnection
                        conn.instanceFollowRedirects = true
                        conn.connectTimeout = 20_000
                        conn.readTimeout = 30_000
                        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) hugo-ai/0.2")
                        conn.setRequestProperty("Accept", "*/*")
                        if (feito > 0) conn.setRequestProperty("Range", "bytes=$feito-")
                        val codigo = conn.responseCode
                        if (codigo == 416) { parcial.delete(); continue }
                        if (codigo !in listOf(200, 206)) {
                            erroFinal = when (codigo) {
                                401, 403 -> "acesso negado pela fonte (HTTP $codigo)"
                                404 -> "arquivo não encontrado na fonte (HTTP 404)"
                                else -> "falha na conexão (HTTP $codigo)"
                            }
                            if (codigo == 404 || codigo == 401 || codigo == 403) break
                            else continue
                        }
                        val total = if (codigo == 206) {
                            feito + (conn.getHeaderField("Content-Length")?.toLongOrNull() ?: 0L)
                        } else (conn.getHeaderField("Content-Length")?.toLongOrNull() ?: modelo.bytesEstimados)
                        if (codigo == 200 && feito > 0L) { feito = 0L; parcial.writeBytes(ByteArray(0)) }
                        val inicio = System.currentTimeMillis()
                        var bytesJanela = 0L
                        var tJanela = inicio
                        conn.inputStream.use { input ->
                            java.io.FileOutputStream(parcial, codigo == 206).buffered().use { out ->
                                val buf = ByteArray(128 * 1024)
                                while (true) {
                                    if (cancelarPedido) throw InterruptedException("cancelado")
                                    if (pausarPedido) {
                                        emitir(Progresso(modelo.id, modelo.nome, true, feito, total,
                                            pausado = true))
                                        while (pausarPedido && !cancelarPedido) Thread.sleep(200)
                                        if (cancelarPedido) throw InterruptedException("cancelado")
                                        emitir(Progresso(modelo.id, modelo.nome, true, feito, total))
                                    }
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    out.write(buf, 0, n)
                                    feito += n.toLong(); bytesJanela += n.toLong()
                                    val agora = System.currentTimeMillis()
                                    if (agora - tJanela >= 500) {
                                        val vel = bytesJanela * 1000 / (agora - tJanela).coerceAtLeast(1)
                                        emitir(Progresso(modelo.id, modelo.nome, true, feito,
                                            total.coerceAtLeast(feito), velocidadeBps = vel))
                                        bytesJanela = 0; tJanela = agora
                                    }
                                }
                            }
                        }
                        validarEFinalizar(modelo, parcial, alvo)
                        sucesso = true
                        break
                    } catch (e: InterruptedException) {
                        erroFinal = "cancelado"; break
                    } catch (e: Exception) {
                        erroFinal = e.message?.take(120) ?: e.javaClass.simpleName
                        if (cancelarPedido) break
                        Thread.sleep(1500L * tentativa)
                    }
                }
            }

            if (sucesso) {
                emitir(Progresso(modelo.id, modelo.nome, true, alvo.length(), alvo.length(), concluido = true))
                recalcular()
                aoConcluir(true, "download concluído e verificado")
            } else {
                val msg = if (cancelarPedido) "cancelado" else erroFinal.ifBlank { "falha desconhecida" }
                emitir(Progresso(modelo.id, modelo.nome, true, parcial.length(), modelo.bytesEstimados, erro = msg))
                recalcular()
                aoConcluir(false, msg)
            }
        }
    }

    private fun validarEFinalizar(modelo: ModelDef, parcial: File, alvo: File) {
        if (!parcial.exists() || parcial.length() == 0L) throw Exception("arquivo vazio")
        if (!modelo.sha256.isNullOrBlank()) {
            val md = MessageDigest.getInstance("SHA-256")
            parcial.inputStream().use { input ->
                val buffer = ByteArray(128 * 1024)
                var count = input.read(buffer)
                while (count != -1) { md.update(buffer, 0, count); count = input.read(buffer) }
            }
            val hash = md.digest().joinToString("") { "%02x".format(it) }
            if (hash != modelo.sha256) { parcial.delete(); throw Exception("SHA-256 divergente") }
        } else if (modelo.bytesEstimados > 0 && parcial.length() < modelo.bytesEstimados / 2) {
            throw Exception("download incompleto")
        }
        if (alvo.exists()) alvo.delete()
        if (!parcial.renameTo(alvo)) throw Exception("não foi possível gravar o arquivo")
    }

    /** Último motivo de falha de ativação, em linguagem compreensível. */
    @Volatile var ultimoErro: String = ""

    /**
     * Garante um LLM local pronto: já carregado, ou carrega o primeiro baixado.
     * Revarre o disco quando o estado em memória está vazio (app recém-aberto),
     * testa a geração real e cai para um modelo mais leve se o maior falhar.
     */
    fun motorProntoParaChat(): ModelDef? {
        val e = engineRef ?: run { ultimoErro = "motor de inferência não inicializado"; return null }
        if (!e.disponivel) {
            ultimoErro = "a biblioteca nativa do motor não pôde ser carregada neste aparelho"
            return null
        }
        if (_estado.value.isEmpty()) recalcular()
        val atual = carregadoAtual
        if (atual != null && e.pronto(atual)) return todos.firstOrNull { it.id == atual }

        // Reconhece modelos já baixados, mesmo com nomes de versões anteriores.
        varrerArquivosLocais()
        val candidatos = todos
            .filter { it.classe == ModelDef.Classe.LLM && arquivo(it.id).length() > 0 }
            // Prioriza o modelo mais leve (Qwen3 1.7B) para provar o funcionamento primeiro.
            // Modelo grande demais esgota a memória do aparelho e derruba o processo.
            .sortedBy { it.bytesEstimados }
        if (candidatos.isEmpty()) {
            ultimoErro = "nenhum modelo de conversação encontrado no armazenamento" +
                " (pastas verificadas: ${dirsBusca.joinToString { it.name }})"
            return null
        }
        for (m in candidatos) {
            br.drael.hugo.core.diag.Diagnostico.modeloSelecionado = "tentando: ${m.nome}"
            br.drael.hugo.core.diag.Diagnostico.estadoMotor = "carregando ${m.id}"
            if (e.carregar(m.id, arquivo(m.id).absolutePath)) {
                _carregadoAtual.value = m.id
                if (testeFuncional()) { ultimoErro = ""; return m }
                e.descarregar()
                _carregadoAtual.value = null
                ultimoErro = "${m.nome} carregou, mas não conseguiu gerar texto"
            } else {
                val detalhe = e.ultimoErro
                ultimoErro = if (detalhe.isNullOrBlank())
                    "${m.nome} não pôde ser carregado (memória insuficiente ou arquivo incompatível)"
                else
                    "${m.nome}: $detalhe"
            }
        }
        return null
    }

    /** Teste funcional mínimo: o motor precisa produzir ao menos um caractere. */
    private fun testeFuncional(): Boolean = try {
        val sb = StringBuilder()
        engineRef?.completar("Responda apenas: ok", emptyList(), maxTokens = 24) { sb.append(it) }
        sb.isNotBlank()
    } catch (e: Throwable) { false }

    /**
     * Prepara e ativa um modelo já baixado, sem exigir nada do usuário.
     * Emite cada etapa para a janela acessível.
     */
    fun prepararEAtivar(id: String, aoEtapa: (String) -> Unit = {}): Boolean {
        val m = todos.firstOrNull { it.id == id } ?: return false
        fun etapa(t: String) {
            val base = _progresso.value[id] ?: Progresso(id, m.nome, iniciado = true, concluido = true)
            _progresso.value = _progresso.value + (id to base.copy(etapa = t))
            aoEtapa(t)
        }
        etapa("Verificando integridade do arquivo")
        val f = arquivo(id)
        if (!f.exists() || f.length() == 0L) { ultimoErro = "arquivo ausente"; return false }
        if (m.bytesEstimados > 0 && f.length() < m.bytesEstimados / 2) {
            ultimoErro = "arquivo incompleto"; return false
        }
        aoEtapa("Registrando o modelo")
        recalcular()
        if (m.classe != ModelDef.Classe.LLM) {
            // STT/EMBED: registrado; o motor correspondente consome sob demanda.
            aoEtapa("Modelo registrado para ${m.classe.name}")
            return true
        }
        aoEtapa("Preparando a inteligência artificial")
        val e = engineRef ?: return false
        aoEtapa("Configurando o motor de processamento")
        if (!e.carregar(m.id, f.absolutePath)) {
            ultimoErro = "o motor não conseguiu carregar ${m.nome}"
            aoEtapa("Falha ao carregar o modelo")
            return false
        }
        _carregadoAtual.value = m.id
        aoEtapa("Realizando teste de funcionamento")
        if (!testeFuncional()) {
            e.descarregar(); _carregadoAtual.value = null
            ultimoErro = "${m.nome} não gerou texto no teste"
            aoEtapa("O teste de funcionamento falhou")
            return false
        }
        aoEtapa("Inteligência artificial pronta para utilização")
        ultimoErro = ""
        return true
    }

    init {
        // Ao abrir o app, reconhece o que já está no disco — sem ação do usuário.
        try { migrarArquivos(); varrerArquivosLocais(); recalcular() } catch (_: Throwable) {}
    }

    /** Corrige nomes/extensões divergentes de downloads antigos (ex.: .gguf.bin). */
    private fun migrarArquivos() {
        val arquivos = dirModels.listFiles() ?: return
        for (m in catalogo) {
            val alvo = arquivo(m.id)
            if (alvo.exists() && alvo.length() > 0) continue
            val candidato = arquivos.firstOrNull { f ->
                f.name.startsWith(m.id) && !f.name.endsWith(".part") && f.length() > 0
            } ?: continue
            candidato.renameTo(alvo)
        }
    }
}
