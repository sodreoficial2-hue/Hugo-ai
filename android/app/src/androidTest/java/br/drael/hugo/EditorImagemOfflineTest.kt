package br.drael.hugo

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.util.Base64
import androidx.test.platform.app.InstrumentationRegistry
import br.drael.hugo.core.Anexo
import br.drael.hugo.core.ArquivoGerado
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class EditorImagemOfflineTest {
    @Test fun editaRecortaEVoltaAoOriginalSemNovoAnexo() = runBlocking {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as HugoApp
        val core = app.core
        val modoAnterior = core.settings.modoProcessamento
        val bitmap = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(100, 110, 120))
        val bytes = ByteArrayOutputStream().use {
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            it.toByteArray()
        }
        bitmap.recycle()
        val anexada = Anexo("original.png", "image/png", bytes.size.toLong(), Base64.encodeToString(bytes, Base64.NO_WRAP))
        val resultados = mutableListOf<ArquivoGerado>()
        suspend fun aguardar() = withTimeout(20000) { core.chat.ocupado.first { !it } }
        suspend fun resultado(): ArquivoGerado {
            aguardar()
            val mensagem = core.chat.mensagens.first().last()
            assertFalse(mensagem.texto, mensagem.erro)
            return requireNotNull(mensagem.arquivo).also(resultados::add)
        }
        try {
            aguardar()
            core.chat.novaConversa()
            core.settings.modoProcessamento = "local"
            core.chat.enviar("Aumente o brilho em 20%", listOf(anexada))
            val primeira = resultado()
            val ajustada = requireNotNull(BitmapFactory.decodeFile(primeira.arquivo.path))
            assertEquals("image/png", primeira.mime)
            assertEquals(40, ajustada.width)
            assertEquals(Color.rgb(122, 132, 142), ajustada.getPixel(10, 10))
            ajustada.recycle()
            core.chat.enviar("Recorte a foto para 50%")
            val segunda = resultado()
            val recorte = requireNotNull(BitmapFactory.decodeFile(segunda.arquivo.path))
            assertEquals(20, recorte.width)
            assertEquals(15, recorte.height)
            assertEquals(Color.rgb(122, 132, 142), recorte.getPixel(0, 0))
            recorte.recycle()
            core.chat.enviar("Restaure a foto original")
            aguardar()
            core.chat.enviar("Recorte a foto para 50%")
            val terceira = resultado()
            val restaurada = requireNotNull(BitmapFactory.decodeFile(terceira.arquivo.path))
            assertEquals(Color.rgb(100, 110, 120), restaurada.getPixel(0, 0))
            restaurada.recycle()
            assertArrayEquals(bytes, Base64.decode(anexada.base64, Base64.DEFAULT))
        } finally {
            core.settings.modoProcessamento = modoAnterior
            resultados.forEach { it.arquivo.delete() }
            core.chat.novaConversa()
        }
    }
}
