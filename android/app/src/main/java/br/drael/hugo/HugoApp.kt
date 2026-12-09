package br.drael.hugo

import android.app.Application
import br.drael.hugo.core.HugoCore
import br.drael.hugo.core.diag.AutotesteInferencia
import br.drael.hugo.core.diag.AutotesteJni
import br.drael.hugo.core.diag.Diagnostico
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

        // Captura qualquer exceção fatal antes do encerramento do processo.
        // Não oculta a falha: registra tudo e deixa o Android encerrar como de costume.
        val anterior = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, erro ->
            try {
                Diagnostico.registrarFalha(this, "thread ${thread.name} (não tratada)", erro)
            } catch (e: Throwable) {
                // o handler de diagnóstico nunca deve mascarar a falha original
            }
            anterior?.uncaughtException(thread, erro)
        }

        core = HugoCore.create(this)

        // Identificação automática do hardware na inicialização (etapa: telemetria).
        appScope.launch { core.probe.coletarERegistrar() }
        // Retomada de jobs interrompidos (queda de energia/reinicialização).
        appScope.launch { core.jobs.retomarAbertos() }
        // Reconhecimento automático dos modelos já baixados (sem exigir ação do usuário).
        appScope.launch { core.models.recalcular() }
        // Registra a causa real de encerramentos inesperados (OOM / crash nativo / exceção).
        appScope.launch { Diagnostico.registrarUltimaSaida(this@HugoApp) }
        // Autoteste da ponte JNI: invoca os métodos nativos de verdade e registra
        // `HUGO_SELFTEST jni=OK` no logcat. O CI exige esse marcador antes de publicar.
        
        // Autoteste REAL de inferência com o modelo já baixado (uma vez por versão).
        // Registra cada etapa e o motivo exato de qualquer falha.
        appScope.launch { if (core.settings.modoProcessamento in setOf("remoto","manual")) return@launch; synchronized(core.models) { AutotesteJni.executar() }; AutotesteInferencia.executarSeNecessario(core) }
    }
}
