package br.drael.hugo.core.engine

import org.junit.Assert.*
import org.junit.Test

class ProviderRegressionTest {
    @Test fun limpaCredencialCopiadaSemAlterarSeuConteudo() {
        assertEquals("gsk_exemplo", CloudCatalog.chave("  Bearer \"gsk_exemplo\"  "))
        assertTrue(runCatching { CloudCatalog.chave("gsk_a\nb") }.isFailure)
        assertTrue(runCatching { CloudCatalog.chave("  ") }.isFailure)
    }

    @Test fun validaPrecoCompletoInclusiveNoRoteadorGratuito() {
        val zero = mapOf("prompt" to "0", "completion" to "0.0")
        assertTrue(CloudCatalog.zeroPrice("openrouter/free", zero))
        assertTrue(CloudCatalog.zeroPrice("provider/model:free", zero))
        assertFalse(CloudCatalog.zeroPrice("provider/model:free", zero + ("image" to "0.01")))
        assertFalse(CloudCatalog.zeroPrice("openrouter/free", mapOf("prompt" to "0")))
        assertFalse(CloudCatalog.zeroPrice("provider/model", zero))
    }

    @Test fun identificaAcordoDoCloudflareSemCopiarMensagemDoServidor() {
        val json = org.json.JSONObject("""{"errors":[{"code":5016,"message":"valor privado"}]}""")
        assertEquals(5016, CloudCatalog.codigoWorkers(json))
        assertTrue(CloudCatalog.erroWorkers(CloudCatalog.codigoWorkers(json)).contains("termos"))
        assertFalse(CloudCatalog.erroWorkers(CloudCatalog.codigoWorkers(json)).contains("privado"))
    }
}
