package br.drael.hugo.core.engine

import org.junit.Assert.*
import org.junit.Test
import java.net.URI

class OmniRouteTest {
    @Test fun aceitaHttpsEHttpSomenteNaRedeLocal() {
        assertEquals("http://192.168.0.10:20128/v1", CloudCatalog.omniBase("http://192.168.0.10:20128/v1/chat/completions"))
        assertEquals("http://100.101.1.2:20128/v1", CloudCatalog.omniBase("http://100.101.1.2:20128/v1/"))
        assertEquals("https://omni.exemplo.com/v1", CloudCatalog.omniBase("https://omni.exemplo.com/v1"))
        for (ruim in listOf("http://omni.exemplo.com/v1", "http://8.8.8.8/v1", "http://172.32.0.1/v1", "https://u:s@h/v1", "ftp://10.0.0.1/v1"))
            assertTrue(ruim, runCatching { CloudCatalog.omniBase(ruim) }.isFailure)
    }
    @Test fun omnirouteChamaOEndpointDoDonoComModeloAuto() {
        var aberto: URI? = null
        runCatching {
            RemoteProvider.chamar("http://192.168.0.10:20128/v1", "fixture", "auto", "Oi", emptyList(), emptyList(),
                open = { aberto = it; error("parar") }, omniroute = true)
        }
        assertEquals(URI("http://192.168.0.10:20128/v1/chat/completions"), aberto)
    }
    @Test fun semFlagOEnderecoLocalContinuaBloqueado() {
        var abriu = false
        runCatching {
            RemoteProvider.chamar("http://192.168.0.10:20128/v1", "fixture", "auto", "Oi", emptyList(), emptyList(),
                open = { abriu = true; error("não esperado") })
        }
        assertFalse(abriu)
    }
}
