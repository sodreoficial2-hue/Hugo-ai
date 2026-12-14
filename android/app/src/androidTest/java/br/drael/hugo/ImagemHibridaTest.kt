package br.drael.hugo

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.util.Base64
import androidx.test.platform.app.InstrumentationRegistry
import br.drael.hugo.core.Anexo
import br.drael.hugo.core.ImagemHibrida
import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class ImagemHibridaTest {
    @Test fun montaEdicaoComPixelsReaisEExportaRespostaValida() {
        val fonte = Bitmap.createBitmap(12, 9, Bitmap.Config.ARGB_8888)
        fonte.eraseColor(Color.GREEN)
        val bytes = ByteArrayOutputStream().also { fonte.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        fonte.recycle()
        val base64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        val anexo = Anexo("foto.png", "image/png", bytes.size.toLong(), base64)
        val corpo = ByteArrayOutputStream()
        ImagemHibrida.enviarFlux2(corpo, "hugo-teste", "Troque o fundo 16:9", listOf(anexo)) { false }
        val payload = corpo.toString("ISO-8859-1")
        assertTrue(payload.contains("name=\"input_image_0\""))
        assertTrue(payload.contains("\r\n1024\r\n"))
        assertTrue(payload.contains("\r\n576\r\n"))
        val inicio = payload.indexOf("\r\n\r\n", payload.indexOf("Content-Type: image/png")) + 4
        val fim = payload.lastIndexOf("\r\n--hugo-teste--")
        val bitmap = requireNotNull(BitmapFactory.decodeByteArray(corpo.toByteArray(), inicio, fim - inicio))
        assertEquals(Color.GREEN, bitmap.getPixel(1, 1))
        bitmap.recycle()
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val arquivo = ImagemHibrida.salvar(ctx, base64)
        try {
            assertEquals("image/png", arquivo.mime)
            assertArrayEquals(bytes, arquivo.arquivo.readBytes())
        } finally { arquivo.arquivo.delete() }
        assertTrue(ImagemHibrida.pedido("Crie uma capa para meu álbum", false))
        assertTrue(ImagemHibrida.pedido("Troque o fundo por um estúdio", true))
        assertFalse(ImagemHibrida.pedido("Descreva esta foto", true))
        assertFalse(ImagemHibrida.pedido("Como remover um fundo?", true))
    }
}
