package br.drael.hugo.core

import java.util.zip.ZipInputStream
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.helpers.DefaultHandler

internal object TextoOffice {
    fun legado(bytes: ByteArray, excel: Boolean): String {
        val text = if (excel) org.apache.poi.hssf.usermodel.HSSFWorkbook(bytes.inputStream()).use { book ->
            buildString {
                for (sheet in book) for (row in sheet) {
                    appendLine(row.joinToString("\t") { it.toString() })
                    require(length <= 100000) { "Documento muito longo para análise integral." }
                }
            }
        } else org.apache.poi.hwpf.HWPFDocument(bytes.inputStream()).use { it.range.text() }
        require(text.isNotBlank() && text.length <= 100000) { "Documento vazio ou muito longo." }
        return text
    }
    fun extrair(bytes: ByteArray): String {
        val docs = linkedMapOf<String,ByteArray>()
        var total = 0
        ZipInputStream(bytes.inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                if (name == "word/document.xml" || name == "xl/sharedStrings.xml" || Regex("""xl/worksheets/sheet\d+\.xml""").matches(name)) {
                    val output = java.io.ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    while (true) {
                        val n = zip.read(buf)
                        if (n < 0) break
                        total += n
                        require(total <= 16*1024*1024) { "Documento expandido muito grande." }
                        output.write(buf,0,n)
                    }
                    docs[name] = output.toByteArray()
                }
            }
        }
        val strings = mutableListOf<String>()
        val out = StringBuilder()
        for ((name,xml) in docs.entries.sortedBy { if (it.key == "xl/sharedStrings.xml") "" else it.key }) {
            val factory = SAXParserFactory.newInstance()
            factory.isNamespaceAware = true
            factory.setFeature("http://xml.org/sax/features/external-general-entities",false)
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities",false)
            require(!String(xml,Charsets.UTF_8).contains("<!DOCTYPE", true)) { "Documento XML incompatível." }
            val shared = name == "xl/sharedStrings.xml"
            val word = name == "word/document.xml"
            val value = StringBuilder()
            var cellType = ""
            var capture = false
            factory.newSAXParser().parse(xml.inputStream(),object: DefaultHandler() {
                override fun startElement(uri:String, local:String, q:String, a:Attributes) {
                    if (local == "si" || local == "c") value.clear()
                    if (local == "c") cellType = a.getValue("t").orEmpty()
                    if (local == "t" || local == "v") capture = true
                }
                override fun characters(ch:CharArray,start:Int,length:Int) {
                    if (capture) (if (word) out else value).append(ch,start,length)
                }
                override fun endElement(uri:String,local:String,q:String) {
                    when(local) {
                        "t","v" -> capture=false
                        "si" -> if(shared) strings.add(value.toString())
                        "c" -> out.append(if(cellType=="s") strings.getOrNull(value.toString().toIntOrNull() ?: -1).orEmpty() else value.toString()).append('\t')
                        "row","p" -> out.append('\n')
                    }
                }
            })
        }
        val text=out.toString().trim()
        require(text.isNotEmpty()) { "O documento não contém texto ou células legíveis." }
        require(text.length <= 100000) { "Documento muito longo para análise integral." }
        return text
    }
}
