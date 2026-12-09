package br.drael.hugo

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.drael.hugo.core.LeitorAnexo
import br.drael.hugo.core.settings.SettingsStore
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LeituraFotoTest {
    @Test fun leFotoSemTextoViaContentResolver() {
        val r = InstrumentationRegistry.getInstrumentation().targetContext.contentResolver
        val uri = r.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME,"teste-hugo.png")
            put(MediaStore.Images.Media.MIME_TYPE,"image/png")
        })!!
        try {
            val src = Bitmap.createBitmap(48,32,Bitmap.Config.ARGB_8888)
            src.eraseColor(Color.RED)
            r.openOutputStream(uri)!!.use { assertTrue(src.compress(Bitmap.CompressFormat.PNG,100,it)) }
            val a = LeitorAnexo.ler(r,uri)
            assertEquals("teste-hugo.png",a.nome)
            assertTrue(a.texto.isEmpty())
            val data = android.util.Base64.decode(a.base64,0)
            val img = BitmapFactory.decodeByteArray(data,0,data.size)
            val pixel = img.getPixel(24,16)
            assertTrue(Color.red(pixel)>240 && Color.blue(pixel)<10)
        } finally { r.delete(uri,null,null) }
        assertTrue(runCatching { LeitorAnexo.ler(r,uri) }.isFailure)
    }
    @Test fun modoPersisteEAcompanhaConfiguracao() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val settings = SettingsStore(ctx)
        val anterior = settings.modoProcessamento
        try {
            for (modo in listOf("remoto","local","automatico")) {
                settings.modoProcessamento = modo
                assertEquals(modo,settings.processamento.value)
                assertEquals(modo,SettingsStore(ctx).modoProcessamento)
            }
        } finally { settings.modoProcessamento = anterior }
    }
}
