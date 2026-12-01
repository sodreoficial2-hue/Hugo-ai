package br.drael.hugo.core

import android.content.Context
import br.drael.hugo.core.coding.CodingService
import br.drael.hugo.core.engine.EngineRegistry
import br.drael.hugo.core.github.GitHubClient
import br.drael.hugo.core.job.JobStore
import br.drael.hugo.core.memory.MemoryStore
import br.drael.hugo.core.models.ModelManager
import br.drael.hugo.core.probe.HwProbe
import br.drael.hugo.core.router.Router
import br.drael.hugo.core.selfdev.SelfDev

data class Mensagem(val texto: String, val erro: Boolean = false)

/**
 * Orquestrador central (decisões D-01/D-02/D-04/D-12).
 * Sub-sistemas em escopos supervisionados: falha em um módulo não derruba os demais.
 */
class HugoCore private constructor(private val ctx: Context) {
    val probe = HwProbe(ctx)
    val memory = MemoryStore(ctx)
    val jobs = JobStore(ctx)
    val models = ModelManager(ctx)
    val engines = EngineRegistry(models)
    val router = Router(probe)
    val voice = VoiceKit(ctx)
    val github = GitHubClient(ctx)
    val coding = CodingService(this)
    val selfdev = SelfDev(this)
    val chat = ChatFlow(this)

    companion object {
        @JvmStatic
        fun create(ctx: Context): HugoCore {
            val c = HugoCore(ctx.applicationContext)
            c.models.setEngines(c.engines)
            return c
        }
    }

    fun appContext(): Context = ctx

    /** Ponto único de escrita de permissão: nada fora daqui concede acesso ao agente. */
    fun solicitarPermissao(dominio: String, nivel: NivelAcesso, motivo: String): Boolean {
        val ok = memory.permissoes.registrar(dominio, nivel.name, motivo)
        memory.auditoria.gravar("permissao", "$dominio=${nivel.name} ($motivo)")
        return ok
    }
}

enum class NivelAcesso { LEITURA, EXECUCAO, ALTERACAO, PUBLICACAO, EXCLUSAO, ADMINISTRACAO }
