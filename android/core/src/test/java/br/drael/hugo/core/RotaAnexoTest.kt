package br.drael.hugo.core

import br.drael.hugo.core.engine.RemoteProvider
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class RotaAnexoTest {
    @Test fun rotasAplicamExclusividade() {
        assertEquals(RotaPedido(false,true),RotaPedido.decidir("remoto",true,false))
        assertEquals(RotaPedido(false,true),RotaPedido.decidir("remoto",true,true))
        assertEquals(RotaPedido(false,false),RotaPedido.decidir("remoto",false,false))
        assertEquals(RotaPedido(false,true),RotaPedido.decidir("automatico",true,true))
        assertEquals(RotaPedido(false,false),RotaPedido.decidir("local",true,true))
        assertEquals(RotaPedido(true,false),RotaPedido.decidir("local",true,false))
    }
    @Test fun enviaTodosOsBytesEmPartesDistintas() {
        val body = ByteArrayOutputStream()
        val conn = object: HttpURLConnection(URL("https://openrouter.ai")) {
            override fun connect() {}
            override fun disconnect() {}
            override fun usingProxy() = false
            override fun getOutputStream() = body
            override fun getResponseCode() = 429
        }
        val anexos = listOf(Anexo("a","image/jpeg",3,"AQID"),Anexo("b","image/jpeg",3,"BAUG"),Anexo("c","application/pdf",3,"BwgJ"))
        runCatching { RemoteProvider.chamar("https://openrouter.ai/api/v1","fixture","demo:free","analisar",
            emptyList(),emptyList(),anexos,open = { conn }) }
        val partes = JSONObject(body.toString("UTF-8")).getJSONArray("messages").getJSONObject(0).getJSONArray("content")
        assertEquals(4,partes.length())
        for (i in 0..1) assertEquals("data:image/jpeg;base64,"+anexos[i].base64,
            partes.getJSONObject(i+1).getJSONObject("image_url").getString("url"))
        assertEquals("data:application/pdf;base64,BwgJ",partes.getJSONObject(3).getJSONObject("file").getString("file_data"))
    }
    @Test fun extraiTextoECelulas() {
        fun zip(vararg files: Pair<String,String>):ByteArray {
            val bytes=ByteArrayOutputStream()
            ZipOutputStream(bytes).use { z ->
                for ((name,xml) in files) { z.putNextEntry(ZipEntry(name)); z.write(xml.toByteArray()); z.closeEntry() }
            }
            return bytes.toByteArray()
        }
        assertEquals("Brasília",TextoOffice.extrair(zip("word/document.xml" to "<document><p><t>Brasília</t></p></document>")))
        val sheet=zip("xl/sharedStrings.xml" to "<sst><si><t>Total</t></si></sst>",
            "xl/worksheets/sheet1.xml" to "<sheet><row><c t='s'><v>0</v></c><c><v>42</v></c></row></sheet>")
        assertEquals("Total\t42",TextoOffice.extrair(sheet))
    }
}
