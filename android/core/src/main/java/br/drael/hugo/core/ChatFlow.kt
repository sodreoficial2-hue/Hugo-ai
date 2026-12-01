package br.drael.hugo.core

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Fluxo do modo Chat: texto, voz (mesmo fluxo), memória consultada antes da resposta. */
class ChatFlow(private val core: HugoCore) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _mensagens = MutableStateFlow<List<Mensagem>>(emptyList())
    val mensagens: Flow<List<Mensagem>> = _mensagens.asStateFlow()

    fun enviar(texto: String) {
        if (texto.isBlank()) return
        _mensagens.value = _mensagens.value + Mensagem(texto)
        core.scopeEnvio(lanca = {
            try {
                val contexto = core.memory.buscar(texto, k = 4)
                val decisao = core.router.decidir(texto)
                val motor = core.models.motorProntoParaChat()
                    ?: run { responder("(nenhum modelo local carregado — baixe um em Configurações > Modelos)"); return@scopeEnvio }
                val resposta = core.engines.completar(texto, contexto) { }
                responder(resposta)
                core.memory.auditoria.gravar("chat", "roteado p/ ${decisao.alvo}: ${decisao.motivo}")
            } catch (e: Exception) {
                responder("[falha no motor: ${e.message}]")
            }
        })
    }

    private fun responder(t: String) { _mensagens.value = _mensagens.value + Mensagem(t) }

    private fun core.scopeEnvio(lanca: () -> Unit) = scope.launch { lanca() }
}
