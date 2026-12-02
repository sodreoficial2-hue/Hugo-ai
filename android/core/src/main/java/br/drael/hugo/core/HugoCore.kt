package br.drael.hugo.core

import android.content.Context
import br.drael.hugo.core.coding.CodingService
import br.drael.hugo.core.engine.EngineRegistry
import br.drael.hugo.core.engine.ProviderRegistry
import br.drael.hugo.core.engine.RemoteProvider
import br.drael.hugo.core.github.GitHubClient
import br.drael.hugo.core.job.JobStore
import br.drael.hugo.core.memory.MemoryStore
import br.drael.hugo.core.models.ModelManager
import br.drael.hugo.core.probe.HwProbe
import br.drael.hugo.core.router.Router
import br.drael.hugo.core.selfdev.SelfDev
import br.drael.hugo.core.settings.SettingsStore

/**
 * Orquestrador central (decisões D-01/D-02/D-04/D-12).
 * Sub-sistemas em escopos supervisionados: falha em um módulo não derruba os demais.
 */
class HugoCore private constructor(private val ctx: Context) {
    val probe = HwProbe(ctx)
    val memory by lazy { MemoryStore(ctx) }
    val jobs by lazy { JobStore(ctx) }
    private val inference by lazy {
        val manager = ModelManager(ctx)
        val registry = EngineRegistry(manager)
        manager.setEngines(registry)
        manager to registry
    }
    val models get() = inference.first
    val engines get() = inference.second
    val router = Router(probe)
    val settings by lazy { SettingsStore(ctx) }
    val remote by lazy { RemoteProvider(settings) }
    val providers by lazy { ProviderRegistry(settings) }
    val voice = VoiceKit(ctx)
    val github by lazy { GitHubClient(ctx) }
    val coding = CodingService(this)
    val selfdev = SelfDev(this)
    val chat = ChatFlow(this)

    companion object {
        @JvmStatic
        fun create(ctx: Context): HugoCore {
            return HugoCore(ctx.applicationContext)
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
