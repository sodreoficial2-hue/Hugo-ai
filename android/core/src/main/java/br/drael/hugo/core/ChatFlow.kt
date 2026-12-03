package br.drael.hugo.core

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

data class Mensagem(
    val texto: String,
    val autor: String = "assistente", // "usuario" | "assistente"
    val erro: Boolean = false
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

    fun novaConversa() {
        _mensagens.value = emptyList()
    }

    /** Interrompe a geração em andamento (motor local ou requisição remota). */
    fun parar() {
        interrompido = true
        if (gerando) core.engines.cancelar()
    }

    fun enviar(texto: String) {
        if (texto.isBlank() || _ocupado.value) return
        _mensagens.value = _mensagens.value + Mensagem(texto, autor = "usuario")
        _ocupado.value = true
        interrompido = false
        metrica.value = ""
        val inicio = SystemClock.elapsedRealtime()
        scope.launch {
            try {
                br.drael.hugo.core.diag.Diagnostico.etapaAtual = "buscando memória"
                val contexto = core.memory.buscar(texto, k = 4)
                val decisao = core.router.decidir(texto)

                // 1) Motor local (llama.cpp) — prioridade quando pronto.
                br.drael.hugo.core.diag.Diagnostico.etapaAtual = "carregando modelo local"
                br.drael.hugo.core.diag.Diagnostico.estadoMotor = "carregando"
                val (motor, resposta) = synchronized(core.models) {
                    val rota = ModeloRouter.escolher(texto, core.settings.modoResposta)
                    if (interrompido) return@launch
                    val m = core.models.motorProntoParaChat(rota.modelo)
                    if (m == null) null to "" else {
                        val buffer = StringBuilder()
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
                                    parcial.value = buffer.toString()
                                    ultimo = agora
                                }
                            }
                            fun gerar(pedido: String, memoria: List<String>, limite: Int): Int {
                                core.engines.completar(pedido, memoria, limite, ::receber)
                                return Regex("""\btokens=(\d+)""").find(core.engines.ultimoErro)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                            }
                            var tokens = gerar(texto, contexto, rota.limite)
                            val primeiroFim = core.engines.ultimoErro
                            var continuou = false
                            if (!interrompido && ListaPendente.detectar(buffer.toString(), primeiroFim)) {
                                val anterior = buffer.toString().trimEnd()
                                val pedido = """Pedido original: ${texto.takeLast(1200)}
                                    |Trecho já exibido: ${anterior.takeLast(800)}
                                    |Escreva agora os itens prometidos para o pedido original. Comece pelo primeiro item, sem repetir a introdução. Seja breve.""".trimMargin()
                                if (!interrompido) {
                                    buffer.append("\n\n")
                                    tokens += gerar(pedido, emptyList(), rota.limite)
                                    continuou = true
                                }
                            }
                            val resposta = buffer.toString().trimEnd()
                            val motivo = Regex("""\bfim=(\S+)""").find(core.engines.ultimoErro)?.groupValues?.get(1) ?: "?"
                            val fim = SystemClock.elapsedRealtime()
                            
                            val taxa = 1000.0 * tokens / (fim - inicioGeracao).coerceAtLeast(1)
                            metrica.value = "${m.nome} · primeiro texto ${if (primeiro == 0L) "—" else "${primeiro-inicio} ms"} · ${"%.1f".format(taxa)} tokens/s · total ${fim-inicio} ms · fim: $motivo"
                            android.util.Log.i("HugoRota", "modelo=${m.id} tokens=$tokens interrompido=$interrompido continuou=$continuou")
                            m to resposta
                        } finally { gerando = false }
                    }
                }
                if (interrompido) {
                    if (resposta.isNotBlank()) responder(resposta)
                    return@launch
                }
                if (motor != null) {
                    br.drael.hugo.core.diag.Diagnostico.modeloSelecionado = "${motor.nome} (${motor.id})"
                    br.drael.hugo.core.diag.Diagnostico.estadoMotor = "local pronto"
                    br.drael.hugo.core.diag.Diagnostico.etapaAtual = "gerando resposta local"
                    check(resposta.isNotBlank()) { core.engines.ultimoErro }
                    br.drael.hugo.core.diag.Diagnostico.etapaAtual = "concluído"
                    responder(resposta)
                    core.memory.auditoria.gravar("chat", "local (${decisao.alvo}) · ${motor.id}")
                    return@launch
                }
                br.drael.hugo.core.diag.Diagnostico.estadoMotor = "local indisponível"
                br.drael.hugo.core.diag.Diagnostico.etapaAtual = "avaliando provedor remoto"

                // 2) Rede de provedores remotos autorizados (failover automático).
                if (core.settings.modoProcessamento != "local" && core.providers.configurados().isNotEmpty()) {
                    val historico = _mensagens.value.takeLast(10).mapNotNull { m ->
                        val role = when (m.autor) {
                            "usuario" -> "user"
                            else -> "assistant"
                        }
                        role to m.texto
                    }
                    val r = core.providers.completar(texto, contexto, historico)
                    if (interrompido) return@launch
                    responder(r.texto)
                    core.memory.auditoria.gravar("chat", "remoto: ${r.provedor} · ${r.modelo}")
                    return@launch
                }

                // 3) Nenhum motor disponível — diagnóstico real, sem fingir resposta.
                val motivo = core.models.ultimoErro
                br.drael.hugo.core.diag.Diagnostico.motivoMotor = motivo
                br.drael.hugo.core.diag.Diagnostico.etapaAtual = "sem motor disponível"
                responder(
                    "Não consegui ativar uma inteligência artificial neste aparelho.\n\n" +
                        (if (motivo.isNotBlank()) "Motivo técnico: $motivo\n\n" else "") +
                        "O que você pode fazer:\n" +
                        "• Em Configurações > Modelos, baixe um modelo de conversação (Qwen3 1.7B é o mais leve).\n" +
                        "• Ou configure um provedor remoto em Configurações > Modelos e IA.\n\n" +
                        "O aplicativo tenta ativar automaticamente qualquer modelo já baixado.",
                    erro = true
                )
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

    private fun responder(t: String, erro: Boolean = false) {
        _mensagens.value = _mensagens.value + Mensagem(t, erro = erro)
    }
}
