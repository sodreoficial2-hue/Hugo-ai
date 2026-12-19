package br.drael.hugo.core

import br.drael.hugo.core.diag.EnvioDiagnostico
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import br.drael.hugo.core.router.ModeloRouter
import android.os.SystemClock
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Arquivo anexado a uma mensagem. Para documentos de texto, [texto] guarda o
 * conteúdo extraído localmente; imagens e documentos não-extraíveis ficam com
 * [texto] vazio e são encaminhados a um provedor multimodal autorizado.
 */
data class Anexo(
    val nome: String,
    val mime: String,
    val tamanho: Long,
    val base64: String,
    val texto: String = ""
)

data class Mensagem(
    val texto: String,
    val autor: String = "assistente", // "usuario" | "assistente"
    val erro: Boolean = false,
    val imagem: String? = null,
    val origem: String = "",
    val anexos: List<Anexo> = emptyList(),
    val arquivo: ArquivoGerado? = null
)

/**
 * Fluxo do modo Chat: texto e voz compartilham o mesmo caminho.
 * Arquitetura híbrida: tenta o motor local primeiro; se indisponível,
 * usa o provedor remoto autorizado (configurável); se nenhum estiver
 * pronto, orienta o usuário de forma clara. Nunca simula resposta.
 */
class ChatFlow(private val core: HugoCore) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _mensagens = MutableStateFlow<List<Mensagem>>(emptyList())
    private val _ocupado = MutableStateFlow(false)

    val mensagens: Flow<List<Mensagem>> = _mensagens.asStateFlow()
    val ocupado: Flow<Boolean> = _ocupado.asStateFlow()

    val parcial = MutableStateFlow("")
    val metrica = MutableStateFlow("")
    @Volatile private var interrompido = false
    @Volatile private var gerando = false

    val incompleta = MutableStateFlow("")
    private var perguntaPendente = ""

    fun continuar() {
        if (_ocupado.value || incompleta.value.isBlank()) return
        iniciar(perguntaPendente, _mensagens.value.lastOrNull()?.texto.orEmpty(), true)
    }

    fun repetirComAnexos() {
        if (_ocupado.value || _mensagens.value.lastOrNull()?.erro != true) return
        val pedido = _mensagens.value.lastOrNull { it.autor == "usuario" } ?: return
        if (pedido.anexos.isNotEmpty()) {
            _mensagens.value = _mensagens.value.dropLast(2)
            enviar(pedido.texto, pedido.anexos)
        }
    }

    fun novaConversa() {
        incompleta.value = ""
        _mensagens.value = emptyList()
    }

    /** Interrompe a geração em andamento (motor local ou requisição remota). */
    fun parar() {
        interrompido = true
        if (gerando) core.engines.cancelar()
    }

    fun enviar(texto: String, anexos: List<Anexo> = emptyList()) = iniciar(texto, "", false, anexos)

    private fun iniciar(texto: String, anterior: String, retomando: Boolean, anexos: List<Anexo> = emptyList()) {
        if (texto.isBlank() && anexos.isEmpty()) return
        if (!_ocupado.compareAndSet(false, true)) return
        val contextoImagem = _mensagens.value.lastOrNull { mensagem ->
            mensagem.arquivo?.mime?.startsWith("image/") == true ||
                mensagem.anexos.any { it.mime.startsWith("image/") }
        }
        val originalImagem = _mensagens.value.asReversed().firstNotNullOfOrNull { mensagem ->
            mensagem.anexos.singleOrNull()?.takeIf { it.mime.startsWith("image/") }
        }
        if (!retomando) _mensagens.value = _mensagens.value + Mensagem(texto, autor = "usuario", anexos = anexos)
        incompleta.value = ""
        perguntaPendente = texto
        EnvioDiagnostico.iniciar(anexos)
        interrompido = false
        metrica.value = ""
        val inicio = SystemClock.elapsedRealtime()
        scope.launch {
            try {
                br.drael.hugo.core.diag.Diagnostico.etapaAtual = "buscando memória"
                // A memória semântica é um complemento: se ela falhar (modelo de
                // embedding ausente, índice corrompido), a conversa continua normalmente.
                val modo = core.settings.modoProcessamento
                val podeEditarLocal = modo in setOf("local", "automatico", "economia")
                val pedidoImagem = if (retomando) null else EditorImagem.selecionar(texto)
                val restaurar = !retomando && texto.trim().trimEnd('.').equals("Restaure a foto original", ignoreCase = true)
                val fonteAtual = anexos.singleOrNull()?.takeIf { it.mime.startsWith("image/") }
                if (podeEditarLocal && restaurar && anexos.isEmpty()) {
                    if (originalImagem == null) responder("Ainda não há uma fotografia original nesta conversa.", erro = true)
                    else _mensagens.value += Mensagem("Original selecionado para a próxima edição.", anexos = listOf(originalImagem))
                    return@launch
                }
                val temContextoImagem = anexos.any { it.mime.startsWith("image/") } ||
                    (anexos.isEmpty() && contextoImagem != null)
                if (podeEditarLocal && pedidoImagem != null && temContextoImagem) {
                    if (anexos.isNotEmpty() && fonteAtual == null) {
                        responder("Para editar, envie uma única fotografia por vez.", erro = true)
                        return@launch
                    }
                    metrica.value = "Editor de imagens no aparelho · preparando"
                    try {
                        val arquivo = kotlinx.coroutines.withContext(Dispatchers.IO) {
                            EditorImagem.executar(
                                core.appContext(),
                                pedidoImagem,
                                fonteAtual ?: contextoImagem?.anexos?.singleOrNull(),
                                contextoImagem?.arquivo,
                                { interrompido }
                            ) { porcentagem -> metrica.value = "Editor de imagens no aparelho · $porcentagem%" }
                        }
                        if (interrompido) {
                            arquivo.arquivo.delete()
                            responder("Edição cancelada.")
                        } else {
                            val duracao = SystemClock.elapsedRealtime() - inicio
                            metrica.value = "Imagem pronta · ${duracao} ms"
                            EnvioDiagnostico.concluido("local", "editor-convencional")
                            _mensagens.value += Mensagem("Imagem editada. Você pode salvar, compartilhar ou pedir outro ajuste nesta conversa.", arquivo = arquivo)
                        }
                    } catch (_: kotlinx.coroutines.CancellationException) {
                        responder("Edição cancelada.")
                    } catch (e: IllegalArgumentException) {
                        responder(e.message ?: "Não foi possível editar esta fotografia.", erro = true)
                    } catch (_: java.io.IOException) {
                        responder("Não foi possível gravar a foto editada. Verifique o espaço disponível.", erro = true)
                    }
                    return@launch
                }
                val ferramenta = if (retomando) null else FerramentasLocais.selecionar(texto)
                if (ferramenta != null) {
                    metrica.value = "Preparando arquivo no aparelho"
                    try {
                        val arquivo = kotlinx.coroutines.withContext(Dispatchers.IO) {
                            FerramentasLocais.executar(core.appContext(), ferramenta, anexos) { interrompido }
                        }
                        if (interrompido) {
                            arquivo.arquivo.delete()
                            responder("Operação cancelada.")
                        } else {
                            metrica.value = "Editor local · arquivo pronto"
                            _mensagens.value += Mensagem("Arquivo pronto. Salve ou compartilhe a cópia.", arquivo = arquivo)
                        }
                    } catch (_: kotlinx.coroutines.CancellationException) {
                        responder("Operação cancelada.")
                    } catch (e: IllegalArgumentException) {
                        responder(e.message ?: "Não foi possível editar este arquivo.", erro = true)
                    } catch (_: java.io.IOException) {
                        responder("Não foi possível gravar a cópia. Verifique o espaço disponível.", erro = true)
                    }
                    return@launch
                }
                val pedidoVisual = ImagemHibrida.pedido(texto, anexos.any { it.mime.startsWith("image/") } ||
                    (anexos.isEmpty() && contextoImagem != null && Regex("foto|imagem|fundo|barba|rosto|olhos|desenho", RegexOption.IGNORE_CASE).containsMatchIn(texto)))
                val tipoSaida = if (pedidoVisual || pedidoImagem != null && temContextoImagem) "image"
                    else br.drael.hugo.core.engine.CloudCatalog.outputType(texto)
                val contexto = if (modo in setOf("remoto","manual")) emptyList() else runCatching { core.memory.buscar(texto, k = 4) }.getOrElse {
                    android.util.Log.w("HugoRota", "memória semântica indisponível: ${it.message}")
                    emptyList()
                }
                var pendencia = ""
                var motivoNuvem = ""
                val decisao = core.router.decidir(texto)

                // Extração local de texto de documentos; imagens/documentos não-extraíveis
                // exigem um provedor multimodal autorizado (o motor local é textual).
                val textoExtraido = anexos.mapNotNull { it.texto.takeIf { t -> t.isNotBlank() } }
                val anexosNuvem = anexos.filter { it.texto.isBlank() }
                val precisaMultimodal = anexosNuvem.isNotEmpty()
                val promptLocal = if (textoExtraido.isEmpty()) texto else
                    texto + "\n\n[Conteúdo dos documentos anexados]\n" + textoExtraido.joinToString("\n\n")
                val promptNuvem = promptLocal
                fun tentarNuvem(): Boolean {
                    if (interrompido || modo == "local" || !core.settings.permiteNuvem || retomando) return false
                    val historico = if (core.settings.compartilharHistorico) _mensagens.value.dropLast(1)
                        .filter { !it.erro }.takeLast(8).map { (if (it.autor == "usuario") "user" else "assistant") to it.texto.takeLast(3000) }
                        else emptyList()
                    metrica.value = "Consultando provedores externos compatíveis"
                    val referencia = if (pedidoVisual && anexos.isEmpty() && contextoImagem != null)
                        contextoImagem.arquivo?.let(ImagemHibrida::referencia) ?: contextoImagem.anexos.singleOrNull()
                    else null
                    val entradas = if (referencia == null) anexosNuvem else listOf(referencia)
                    val r = core.providers.completar(promptNuvem, emptyList(), historico, entradas,
                        cancelado = { interrompido }, output = tipoSaida) { parcial.value = TextoLimpo.limpar(it) }
                    val arquivo = r.image?.takeUnless { interrompido }?.let { ImagemHibrida.salvar(core.appContext(), it) }
                    if (interrompido) arquivo?.arquivo?.delete()
                    if (!interrompido && tipoSaida == "image" && arquivo == null)
                        throw java.io.IOException("O provedor não retornou uma imagem válida.")
                    if (!interrompido) {
                        EnvioDiagnostico.concluido("nuvem", r.modelo)
                        metrica.value = "Nuvem · ${r.provedor} · ${r.modelo}"
                        _mensagens.value = _mensagens.value + Mensagem(TextoLimpo.limpar(r.texto), origem = metrica.value, arquivo = arquivo)
                    } else if (parcial.value.isNotBlank()) responder(parcial.value)
                    return true
                }
                // A nuvem é uma ALTERNATIVA, nunca um requisito. Só o modo "local"
                // (ou a ausência de autorização) impede o envio para fora.
                                val exigeNuvem = precisaMultimodal || tipoSaida != "text"
                val rotaPedido = RotaPedido.decidir(modo, core.settings.permiteNuvem, exigeNuvem)
                val nuvemBloqueada = !rotaPedido.nuvem
                val prefereNuvem = modo in setOf("manual", "remoto")
                val tentouNuvem = !retomando && !nuvemBloqueada &&
                    (exigeNuvem || prefereNuvem || (modo == "automatico" && texto.length > 700))
                if (tentouNuvem) {
                    try { if (tentarNuvem()) return@launch }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) {
                        // Indisponibilidade de um provedor externo NÃO interrompe o Chat:
                        // registra o motivo e segue para o motor local.
                        motivoNuvem = e.message?.take(160) ?: e.javaClass.simpleName
                        android.util.Log.w("HugoRota", "nuvem indisponível: $motivoNuvem")
                    }
                    if (interrompido) return@launch
                }
                if (!rotaPedido.local) {
                    if (nuvemBloqueada) EnvioDiagnostico.bloqueio(if (modo == "local") "Tarefa incompatível com o modo local" else "Consentimento pendente")
                    // O motor local é textual: não pode analisar imagem/documento não-extraível.
                    responder(
                        (if (modo == "local") "O motor local não pode executar esta tarefa multimodal."
                        else if (nuvemBloqueada) "Envio à nuvem desativado nas configurações."
                        else "Nenhum provedor externo autorizado e compatível concluiu o pedido. " + motivoNuvem),
                        erro = true
                    )
                    return@launch
                }

                // 1) Motor local (llama.cpp) — prioridade quando pronto.
                br.drael.hugo.core.diag.Diagnostico.etapaAtual = "carregando modelo local"
                br.drael.hugo.core.diag.Diagnostico.estadoMotor = "carregando"
                val (motor, resposta) = synchronized(core.models) {
                    val rota = ModeloRouter.escolher(promptLocal, core.settings.modoResposta)
                    if (interrompido) return@launch
                    val m = core.models.motorProntoParaChat(rota.modelo)
                    if (m == null && retomando) {
                        incompleta.value = "Resposta incompleta: motor local indisponível."
                        return@launch
                    }
                    if (m == null) null to "" else {
                        val buffer = StringBuilder(anterior)
                        var primeiro = 0L
                        var ultimo = 0L
                        gerando = true
                        try {
                            if (interrompido) return@launch
                            val inicioGeracao = SystemClock.elapsedRealtime()
                            fun receber(parte: String) {
                                if (interrompido) core.engines.cancelar()
                                buffer.append(parte)
                                val agora = SystemClock.elapsedRealtime()
                                if (primeiro == 0L) {
                                    primeiro = agora
                                    android.util.Log.i("HugoRota", "primeiro texto: ${m.id}, ${primeiro-inicio} ms")
                                }
                                if (ultimo == 0L || agora - ultimo >= 80) {
                                    parcial.value = TextoLimpo.limpar(buffer.toString())
                                    ultimo = agora
                                }
                            }
                            var tokens = 0
                            var motivo = "erro técnico"
                            var continuou = retomando
                            var etapas = 0
                            val historico = _mensagens.value.dropLast(if (retomando) 2 else 1)
                                .takeLast(2).map { "${it.autor}: ${it.texto.takeLast(240)}" }
                            while (!interrompido && tokens < rota.total && etapas < 4) {
                                val prefixo = buffer.toString()
                                val retomar = prefixo.isNotBlank()
                                val pedido = if (!retomar) promptLocal else
                                    "Pedido: ${promptLocal.take(700)}\nTrecho já entregue: ${prefixo.takeLast(700)}\n" +
                                    "Continue exatamente de onde parou. Escreva apenas conteúdo novo até concluir."
                                val memoria = if (retomar) emptyList() else historico + contexto
                                val limite = minOf(rota.total - tokens, if (etapas == 0) rota.limite else rota.limite * 2)
                                val inicioTrecho = StringBuilder()
                                var juntou = !retomar
                                fun juntar() {
                                    val trecho = inicioTrecho.toString().trimStart()
                                    if (trecho.isEmpty()) return
                                    val max = minOf(prefixo.length, trecho.length)
                                    val iguais = (max downTo 3).firstOrNull { prefixo.endsWith(trecho.take(it)) } ?: 0
                                    val novo = trecho.drop(iguais)
                                    if (novo.isEmpty()) return
                                    receber((if (iguais == 0) "\n" else "") + novo)
                                    juntou = true
                                }
                                try {
                                    core.engines.completar(pedido, memoria, limite) { parte ->
                                        if (juntou) receber(parte) else {
                                            inicioTrecho.append(parte)
                                            if (inicioTrecho.length >= 80) juntar()
                                        }
                                    }
                                } catch (e: Exception) {
                                    if (!juntou) juntar()
                                    pendencia = e.message ?: "erro técnico"
                                    break
                                }
                                if (!juntou) juntar()
                                val diag = core.engines.ultimoErro
                                val novos = Regex("""\btokens=(\d+)""").find(diag)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                                tokens += novos
                                etapas++
                                motivo = Regex("""\bfim=(\S+)""").find(diag)?.groupValues?.get(1) ?: "erro técnico"
                                if (interrompido || motivo == "cancelado") break
                                val promete = ListaPendente.detectar(buffer.toString(), diag)
                                if (motivo == "EOG" && !promete && buffer.length > prefixo.length) {
                                    pendencia = ""
                                    break
                                }
                                pendencia = when (motivo) {
                                    "contexto" -> "limite de contexto"
                                    "limite" -> "limite de geração"
                                    "decode" -> "falha de decodificação"
                                    "recursos" -> "recursos insuficientes"
                                    "EOG" -> "resposta sem conclusão"
                                    else -> motivo
                                }
                                if (motivo !in setOf("limite", "contexto", "EOG") || novos == 0 ||
                                    buffer.length <= prefixo.length || SystemClock.elapsedRealtime()-inicio > 120000L) break
                                continuou = true
                            }
                            if (interrompido) motivo = "cancelado"
                            val resposta = buffer.toString().trimEnd()
                            val fim = SystemClock.elapsedRealtime()
                            
                            val taxa = 1000.0 * tokens / (fim - inicioGeracao).coerceAtLeast(1)
                            metrica.value = "${m.nome} · primeiro texto ${if (primeiro == 0L) "—" else "${primeiro-inicio} ms"} · ${"%.1f".format(taxa)} tokens/s · total ${fim-inicio} ms · $tokens tokens · fim: $motivo"
                            android.util.Log.i("HugoRota", "modelo=${m.id} tokens=$tokens interrompido=$interrompido continuou=$continuou etapas=$etapas fim=$motivo primeiroMs=${primeiro-inicio} taxa=$taxa")
                            m to resposta
                        } finally { gerando = false }
                    }
                }
                if (interrompido) {
                    if (resposta.isNotBlank()) finalizar(resposta, retomando)
                    return@launch
                }
                if (motor != null) {
                    EnvioDiagnostico.concluido("local",motor.id)
                    br.drael.hugo.core.diag.Diagnostico.modeloSelecionado = "${motor.nome} (${motor.id})"
                    br.drael.hugo.core.diag.Diagnostico.estadoMotor = "local pronto"
                    br.drael.hugo.core.diag.Diagnostico.etapaAtual = "gerando resposta local"
                    if (pendencia.isNotEmpty()) incompleta.value = "Resposta incompleta: $pendencia."
                    br.drael.hugo.core.diag.Diagnostico.etapaAtual = if (pendencia.isEmpty()) "concluído" else pendencia
                    finalizar(resposta, retomando)
                    core.memory.auditoria.gravar("chat", "local (${decisao.alvo}) · ${motor.id}")
                    return@launch
                }
                br.drael.hugo.core.diag.Diagnostico.estadoMotor = "local indisponível"
                br.drael.hugo.core.diag.Diagnostico.etapaAtual = "avaliando provedor remoto"

                if (!tentouNuvem && tentarNuvem()) return@launch

                // 3) Nenhum motor disponível — diagnóstico real, sem fingir resposta.
                val motivo = core.models.ultimoErro
                br.drael.hugo.core.diag.Diagnostico.motivoMotor = motivo
                br.drael.hugo.core.diag.Diagnostico.etapaAtual = "sem motor disponível"
                val detalheNuvem = when {
                    motivoNuvem.isNotBlank() -> "O provedor externo não respondeu: $motivoNuvem\n\n"
                    exigeNuvem && nuvemBloqueada ->
                        "Este pedido precisa de um provedor externo, que está desativado nas configurações.\n\n"
                    else -> ""
                }
                responder(
                    "Não consegui ativar uma inteligência artificial neste aparelho.\n\n" +
                        detalheNuvem +
                        (if (motivo.isNotBlank()) "Motivo técnico: $motivo\n\n" else "") +
                        "O que você pode fazer:\n" +
                        "• Em Configurações > Modelos, baixe um modelo de conversação (Qwen3 1.7B é o mais leve).\n" +
                        "• Ou configure um provedor remoto em Configurações > Modelos e IA.\n\n" +
                        "O aplicativo tenta ativar automaticamente qualquer modelo já baixado.",
                    erro = true
                )
            } catch (_: kotlinx.coroutines.CancellationException) {
                responder("Operação cancelada.")
            } catch (e: Throwable) {
                // Registra tipo, mensagem, stack trace, thread, modelo e estado do motor.
                br.drael.hugo.core.diag.Diagnostico.registrarFalha(core.appContext(), "chat.enviar", e)
                // Mantém o app aberto e informa de forma clara e copiável.
                val detalhe = e.message?.take(200) ?: e.javaClass.simpleName
                responder(
                    "Não consegui concluir esta mensagem.\n\n" +
                        "Detalhe técnico: $detalhe\n\n" +
                        "A mensagem foi preservada. Use o botão \"Copiar diagnóstico\" para enviar o relatório técnico.",
                    erro = true
                )
            } finally {
                parcial.value = ""
                _ocupado.value = false
            }
        }
    }

    private fun finalizar(bruto: String, retomando: Boolean) {
        val texto = TextoLimpo.limpar(bruto)
        if (retomando) _mensagens.value = _mensagens.value.dropLast(1) + Mensagem(texto)
        else responder(texto)
    }

    private fun responder(t: String, erro: Boolean = false) {
        _mensagens.value = _mensagens.value + Mensagem(t, erro = erro)
    }
}

