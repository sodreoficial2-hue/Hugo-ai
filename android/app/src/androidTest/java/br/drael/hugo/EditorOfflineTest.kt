package br.drael.hugo

import androidx.test.platform.app.InstrumentationRegistry
import android.util.Base64
import br.drael.hugo.core.Anexo
import br.drael.hugo.core.ArquivoGerado
import br.drael.hugo.core.Mensagem
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class EditorOfflineTest {
    private val app get() = InstrumentationRegistry.getInstrumentation()
        .targetContext.applicationContext as HugoApp

    private suspend fun resultado(): Mensagem = withTimeout(15000) {
        app.core.chat.mensagens.first { it.lastOrNull()?.autor == "assistente" }.last()
    }

    private fun verificar(mensagem: Mensagem, esperado: ByteArray): ArquivoGerado {
        assertFalse(mensagem.texto, mensagem.erro)
        val arquivo = requireNotNull(mensagem.arquivo)
        assertArrayEquals(esperado, arquivo.arquivo.readBytes())
        return arquivo
    }

    @Test fun criaArquivoTxt() = runBlocking {
        withTimeout(15000) { app.core.chat.ocupado.first { !it } }
        app.core.chat.novaConversa()
        app.core.chat.enviar("Crie um arquivo TXT: Olá, Hugo!")
        val arquivo = verificar(resultado(), "Olá, Hugo!".toByteArray())
        assertEquals("text/plain", arquivo.mime)
        arquivo.arquivo.delete()
        Unit
    }

    @Test fun editaCopiaComBomEQuebrasPreservados() = runBlocking {
        val entrada = byteArrayOf(-1, -2) + "nome,estado\r\nHugo,pendente\r\n".toByteArray(Charsets.UTF_16LE)
        val esperado = byteArrayOf(-1, -2) + "nome,estado\r\nHugo,pronto\r\n".toByteArray(Charsets.UTF_16LE)
        val arquivoOriginal = java.io.File.createTempFile("original-", ".csv", app.cacheDir)
        try {
            arquivoOriginal.writeBytes(entrada)
            val anexo = Anexo("lista.csv", "text/csv", entrada.size.toLong(), Base64.encodeToString(arquivoOriginal.readBytes(), Base64.NO_WRAP))
            app.core.chat.novaConversa()
            app.core.chat.enviar("Substitua \"pendente\" por \"pronto\"", listOf(anexo))
            val arquivo = verificar(resultado(), esperado)
            assertEquals("text/csv", arquivo.mime)
            assertArrayEquals(entrada, arquivoOriginal.readBytes())
            arquivo.arquivo.delete()
        } finally {
            arquivoOriginal.delete()
        }
        Unit
    }
}
