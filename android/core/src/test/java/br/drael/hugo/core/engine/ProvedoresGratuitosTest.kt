package br.drael.hugo.core.engine

import org.junit.Assert.*
import org.junit.Test
import java.net.URI

class ProvedoresGratuitosTest {
    @Test fun provedorCompativelUsaOProprioEnderecoSoComConfirmacao() {
        var aberto: URI? = null
        val bloqueado = runCatching {
            RemoteProvider.chamar("https://api.mistral.ai/v1", "fixture", "mistral-small-latest", "Oi", emptyList(), emptyList(),
                open = { aberto = it; error("parar") })
        }
        assertTrue(bloqueado.isFailure)
        assertNull(aberto)
        runCatching {
            RemoteProvider.chamar("https://api.mistral.ai/v1", "fixture", "mistral-small-latest", "Oi", emptyList(), emptyList(),
                open = { aberto = it; error("parar") }, confirmado = true)
        }
        assertEquals(URI("https://api.mistral.ai/v1/chat/completions"), aberto)
        assertEquals("sambanova", CloudCatalog.known("https://api.sambanova.ai/v1"))
    }

    @Test fun pollinationsMontaPedidoSemChaveEDevolveLimite() {
        var aberto: URI? = null
        val falha = runCatching {
            RemoteProvider.pollinations("Gere uma imagem 16:9 de um farol", { false }, open = {
                aberto = it
                object : java.net.HttpURLConnection(it.toURL()) {
                    override fun connect() {}
                    override fun disconnect() {}
                    override fun usingProxy() = false
                    override fun getResponseCode() = 402
                }
            })
        }.exceptionOrNull()
        assertEquals("image.pollinations.ai", aberto?.host)
        assertTrue(aberto!!.rawQuery.contains("width=1024&height=576"))
        assertFalse(aberto!!.rawPath.contains("+"))
        assertEquals(402, (falha as CloudCatalog.HttpFailure).code)
    }
}
