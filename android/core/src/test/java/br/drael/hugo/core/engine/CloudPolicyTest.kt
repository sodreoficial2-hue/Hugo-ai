package br.drael.hugo.core.engine

import org.junit.Assert.*
import org.junit.Test

class CloudPolicyTest {
    @Test fun precosDesconhecidosOuExtrasSaoBloqueados() {
        val zero = mapOf("prompt" to "0", "completion" to "0.000")
        assertTrue(CloudCatalog.zeroPrice("vendor/model:free", zero))
        assertFalse(CloudCatalog.zeroPrice("vendor/model", zero))
        assertFalse(CloudCatalog.zeroPrice("vendor/model:free", emptyMap()))
        assertFalse(CloudCatalog.zeroPrice("vendor/model:free", zero + ("image" to "0.01")))
        assertFalse(CloudCatalog.zeroPrice("vendor/model:free", zero + ("request" to "unknown")))
    }
    @Test fun credencialFicaNoProvedor() {
        assertEquals("https://openrouter.ai/api/v1", CloudCatalog.base("openrouter","https://openrouter.ai/api/v1"))
        listOf("http://openrouter.ai/api/v1","https://openrouter.ai.example/api/v1","https://other.com/api/v1","https://user@openrouter.ai/api/v1").forEach {
            assertTrue(runCatching { CloudCatalog.base("openrouter",it) }.isFailure)
        }
    }
}
