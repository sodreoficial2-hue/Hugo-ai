package br.drael.hugo.core

/**
 * Extração local (offline) de texto de documentos anexados.
 *
 * Formatos de texto simples são lidos diretamente. PDF, Office (Word/Excel) e
 * imagens não têm texto extraível sem bibliotecas pesadas ou OCR — esses ficam
 * com texto vazio e são encaminhados a um provedor multimodal autorizado.
 */
object ExtratorDocumento {

    private val TEXTUAIS = setOf(
        "txt", "md", "log", "csv", "json", "xml", "html", "htm",
        "properties", "ini", "conf", "yml", "yaml",
        "kt", "java", "py", "js", "ts", "c", "cpp", "h", "sh"
    )

    /** Retorna o texto extraído, ou string vazia se o formato exigir nuvem multimodal. */
    fun extrair(nome: String, mime: String, base64: String): String {
        val ext = nome.substringAfterLast('.', "").lowercase()
        return when {
            ext in TEXTUAIS || mime.startsWith("text/") ->
                runCatching {
                    String(android.util.Base64.decode(base64, android.util.Base64.DEFAULT), Charsets.UTF_8)
                }.getOrDefault("")
            else -> ""
        }
    }
}
