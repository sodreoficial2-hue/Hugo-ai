package br.drael.hugo

import android.app.Application
import br.drael.hugo.core.HugoCore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class HugoApp : Application() {
    lateinit var core: HugoCore
        private set
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        core = HugoCore.create(this)
        // Identificação automática do hardware na inicialização (etapa: telemetria).
        appScope.launch { core.probe.coletarERegistrar() }
        // Retomada de jobs interrompidos (queda de energia/reinicialização).
        appScope.launch { core.jobs.retomarAbertos() }
        // Reconhecimento automático dos modelos já baixados (sem exigir ação do usuário).
        appScope.launch { core.models.recalcular() }
        // Registra a causa real de encerramentos inesperados (OOM / crash nativo).
        appScope.launch { br.drael.hugo.diag.Diagnostico.registrarUltimaSaida(this@HugoApp) }
    }
}
