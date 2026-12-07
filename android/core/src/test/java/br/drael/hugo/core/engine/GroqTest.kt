package br.drael.hugo.core.engine

import org.junit.Assert.*
import org.junit.Test

class GroqTest {
    @Test fun reconheceGroqSomenteNoEnderecoOficial() {
        assertEquals("groq", CloudCatalog.known("https://api.groq.com/openai/v1/"))
        assertNull(CloudCatalog.known("https://api.groq.com.example/openai/v1"))
    }
    @Test fun planoDesconhecidoBloqueiaAntesDeAbrirConexao() {
        var abriu = false
        val falha = runCatching {
            RemoteProvider.chamar("https://api.groq.com/openai/v1","fixture","openai/gpt-oss-120b","Oi",
                emptyList(),emptyList(),open = { abriu = true; error("não esperado") })
        }
        assertTrue(falha.isFailure)
        assertFalse(abriu)
    }
    @Test fun diagnosticosPreservamCodigo() {
        for (code in listOf(401,403,404,429,503)) {
            assertTrue(CloudCatalog.diagnostic(CloudCatalog.HttpFailure(code)).startsWith("HTTP " + code))
        }
    }
}
