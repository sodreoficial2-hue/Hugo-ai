package br.drael.hugo.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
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

    fun novaConversa() {
        _mensagens.value = emptyList()
    }

    /** Interrompe a geração em andamento (motor local ou requisição remota). */
    fun parar() {
        core.engines.cancelar()
        _ocupado.value = false
    }

    fun enviar(texto: String) {
        if (texto.isBlank() || _ocupado.value) return
        _mensagens.value = _mensagens.value + Mensagem(texto, autor = "usuario")
        _ocupado.value = true
        scope.launch {
            try {
                br.drael.hugo.core.diag.Diagnostico.etapaAtual = "buscando memória"
                val contexto = core.memory.buscar(texto, k = 4)
                val decisao = core.router.decidir(texto)

                // 1) Motor local (llama.cpp) — prioridade quando pronto.
                br.drael.hugo.core.diag.Diagnostico.etapaAtual = "carregando modelo local"
                br.drael.hugo.core.diag.Diagnostico.estadoMotor = "carregando"
                val (motor, resposta) = synchronized(core.models) {
                    val m = core.models.motorProntoParaChat()
                    m to if (m == null) "" else core.engines.completar(texto, contexto, 256) { }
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
                _ocupado.value = false
            }
        }
    }

    private fun responder(t: String, erro: Boolean = false) {
        _mensagens.value = _mensagens.value + Mensagem(t, erro = erro)
    }
}
