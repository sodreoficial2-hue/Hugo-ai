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
    @Test fun escolheModalidadeEExpiraTarifa() {
        assertEquals("image",CloudCatalog.outputType("Crie uma imagem de Brasília"))
        assertEquals("text",CloudCatalog.outputType("Explique geração de imagem"))
        assertEquals("video",CloudCatalog.outputType("Gere um vídeo de nuvens"))
        assertEquals("file",CloudCatalog.inputType("application/pdf"))
        assertEquals("audio",CloudCatalog.inputType("audio/mpeg"))
        assertTrue(CloudCatalog.freeGemma("gemma-4-31b-it",1796601600000L))
        assertTrue(CloudCatalog.freeGemma("gemma-4-31b-it",1798761600000L)) // não expira mais em 2027-01-01
        assertFalse(CloudCatalog.freeGemma("gemini-2.5-pro",1798761600000L))
        assertEquals("image",CloudCatalog.outputType("Quero uma imagem de um gato"))
    }

    @Test fun geminiCompativelComOpenAiUsaEndpointAutorizado() {
        assertEquals("https://generativelanguage.googleapis.com/v1beta/openai",
            CloudCatalog.base("gemini-openai", "https://generativelanguage.googleapis.com/v1beta/openai/"))
        // O sufixo /chat/completions é aceito e normalizado para a base.
        assertEquals("https://generativelanguage.googleapis.com/v1beta/openai",
            CloudCatalog.base("gemini-openai", "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions"))
        listOf(
            "https://generativelanguage.googleapis.com/v1beta",
            "https://evil.example/v1beta/openai",
            "http://generativelanguage.googleapis.com/v1beta/openai"
        ).forEach {
            assertTrue("deveria recusar: $it",
                runCatching { CloudCatalog.base("gemini-openai", it) }.isFailure)
        }
        assertTrue(CloudCatalog.freeGemini("gemini-2.5-flash"))
        assertFalse(CloudCatalog.freeGemini("gemini-2.5-pro"))
    }

    private class Fixture(private val status: Int, private val response: String) :
        java.net.HttpURLConnection(java.net.URL("https://openrouter.ai/api/v1/chat/completions")) {
        val request = java.io.ByteArrayOutputStream()
        var closed = false
        override fun connect() {}
        override fun disconnect() { closed = true }
        override fun usingProxy() = false
        override fun getResponseCode() = status
        override fun getOutputStream(): java.io.OutputStream = request
        override fun getInputStream(): java.io.InputStream = response.byteInputStream()
    }

    @Test fun conversaSimuladaPreservaHistoricoEEntregaUltimoTexto() {
        val response = listOf(
            """data: {"choices":[{"delta":{"content":"Bom"}}]}""",
            """data: {"choices":[{"delta":{"content":" dia!"},"finish_reason":"stop"}]}""",
            "data: [DONE]"
        ).joinToString("\n")
        val fixture = Fixture(200,response)
        val partials = mutableListOf<String>()
        val r = RemoteProvider.chamar("https://openrouter.ai/api/v1","fixture","demo:free","Hoje?",emptyList(),
            listOf("user" to "Ontem?","assistant" to "Sim"),parcial = { partials.add(it) },open = { fixture })
        assertEquals("Bom dia!",r.texto)
        assertEquals("Bom",partials.first())
        assertEquals(r.texto,partials.last())
        val body = org.json.JSONObject(fixture.request.toString("UTF-8"))
        assertEquals(3,body.getJSONArray("messages").length())
        assertEquals(0,body.getJSONObject("provider").getJSONObject("max_price").getInt("completion"))
        assertTrue(fixture.closed)
    }

    @Test fun chavesInvalidasELimitesSaoFalhasSemExporCorpo() {
        for (code in listOf(401,429)) {
            val fixture = Fixture(code,"conteudo confidencial")
            val error = runCatching { RemoteProvider.chamar("https://openrouter.ai/api/v1","fixture","demo:free",
                "Pergunta",emptyList(),emptyList(),open = { fixture }) }.exceptionOrNull()
            assertEquals("HTTP $code",error?.message)
            assertTrue(fixture.closed)
        }
    }
}

