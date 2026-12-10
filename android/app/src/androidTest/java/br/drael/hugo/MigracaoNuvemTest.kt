package br.drael.hugo

import androidx.test.platform.app.InstrumentationRegistry
import br.drael.hugo.core.settings.SettingsStore
import br.drael.hugo.core.diag.EnvioDiagnostico
import org.junit.Test
import org.junit.Assert.*

class MigracaoNuvemTest {
    private fun fase() = InstrumentationRegistry.getArguments().getString("fase")
    private fun app() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as HugoApp

    @Test fun prepararLegado() {
        if (fase() != "legado") return
        val settings = app().core.settings
        settings.modoProcessamento = "remoto"
        settings.provedoresJson = """[{"id":"groq","nome":"Groq","url":"https://api.groq.com/openai/v1","modelo":"","ativo":true,"prioridade":0,"chave":"fixture-sem-credencial"}]"""
        val ctx = app()
        val mk = androidx.security.crypto.MasterKey.Builder(ctx).setKeyScheme(androidx.security.crypto.MasterKey.KeyScheme.AES256_GCM).build()
        val old = androidx.security.crypto.EncryptedSharedPreferences.create(ctx,"hugo_settings",mk,androidx.security.crypto.EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,androidx.security.crypto.EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
        assertTrue(old.edit().putString("modo","remoto").putBoolean("nuvem_pedido",false).commit())
        assertEquals("remoto",settings.modoProcessamento)
        assertFalse(settings.permiteNuvem)
    }

    @Test fun confirmarAtualizacao() {
        if (fase() != "atualizado") return
        val core = app().core
        val settings = core.settings
        assertEquals("remoto", settings.modoProcessamento)
        assertTrue(settings.permiteNuvem)
        assertTrue(SettingsStore(app()).permiteNuvem)
        assertEquals("fixture-sem-credencial",core.providers.todos().single().chave)
        // Consulta real, somente GET de catálogo. A chave de teste é deliberadamente inválida.
        core.chat.enviar("Teste de conectividade")
        val limit = android.os.SystemClock.elapsedRealtime()+45000
        var report = ""
        do {
            Thread.sleep(200)
            report = EnvioDiagnostico.relatorio(settings)
        } while(!report.contains("bloqueado ou indisponível") && android.os.SystemClock.elapsedRealtime()<limit)
        assertTrue(report,report.contains("groq"))
        assertTrue(report,report.contains("HTTP: 401") || report.contains("HTTP: 403"))
        assertFalse(report.contains("fixture-sem-credencial"))
        assertFalse(report.contains("Modo utilizado na última resposta: local"))
        settings.modoProcessamento = "local"
        assertFalse(SettingsStore(app()).permiteNuvem)
        settings.modoProcessamento = "automatico"
        assertFalse(settings.permiteNuvem)
        settings.autorizarModo()
        assertTrue(SettingsStore(app()).permiteNuvem)
        settings.modoProcessamento = "local"
    }
}
