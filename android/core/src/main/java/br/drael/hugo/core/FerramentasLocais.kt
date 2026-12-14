package br.drael.hugo.core

import android.content.Context
import android.os.PowerManager
import android.util.Base64
import java.io.File
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.Locale
import kotlinx.coroutines.CancellationException

data class ArquivoGerado(val arquivo: File, val nome: String, val mime: String)

internal object FerramentasLocais {
    private val formatos = mapOf("txt" to "text/plain", "md" to "text/markdown", "csv" to "text/csv")
    private val criar = Regex("""(?:crie|criar) (?:um )?(?:arquivo )?(txt|md|markdown|csv)\s*:\s?([\s\S]*)""", RegexOption.IGNORE_CASE)
    private val trocar = Regex("""(?:substitua|substituir|troque) "([^"]+)" por "([^"]*)"[.!]?""", RegexOption.IGNORE_CASE)
    private val acrescentar = Regex("""(?:acrescente|adicione|anexe) ao (?:fim|final)\s*:\s?([\s\S]*)""", RegexOption.IGNORE_CASE)

    sealed interface Pedido {
        data class Criar(val formato: String, val conteudo: String) : Pedido
        data class Substituir(val trecho: String, val novo: String) : Pedido
        data class Acrescentar(val conteudo: String) : Pedido
    }

    fun selecionar(texto: String): Pedido? {
        val entrada = texto.trimStart()
        criar.matchEntire(entrada)?.let {
            val ext = it.groupValues[1].lowercase(Locale.ROOT)
            return Pedido.Criar(if (ext == "markdown") "md" else ext, it.groupValues[2])
        }
        trocar.matchEntire(entrada.trimEnd())?.let { return Pedido.Substituir(it.groupValues[1], it.groupValues[2]) }
        acrescentar.matchEntire(entrada)?.let { return Pedido.Acrescentar(it.groupValues[1]) }
        return null
    }

    fun executar(ctx: Context, pedido: Pedido, anexos: List<Anexo>, cancelado: () -> Boolean): ArquivoGerado {
        fun conferirRecursos() {
            if (cancelado()) throw CancellationException()
            val power = ctx.getSystemService(PowerManager::class.java)
            require(power.currentThermalStatus < PowerManager.THERMAL_STATUS_SEVERE) {
                "O Android sinalizou temperatura elevada. Aguarde o aparelho esfriar e tente novamente."
            }
        }
        conferirRecursos()
        val anexo = if (pedido is Pedido.Criar) {
            require(anexos.isEmpty()) { "Para criar um arquivo novo, envie o comando sem anexos." }
            null
        } else {
            requireNotNull(anexos.singleOrNull()) { "Anexe exatamente um arquivo TXT, Markdown ou CSV." }
        }
        val formato = (pedido as? Pedido.Criar)?.formato ?: anexo!!.nome.substringAfterLast('.', "")
            .lowercase(Locale.ROOT).let { if (it == "markdown") "md" else it }
        val mime = requireNotNull(formatos[formato]) { "A edição direta aceita TXT, Markdown e CSV." }
        val original = anexo?.let {
            require(it.tamanho in 1L..LIMITE.toLong() && it.base64.length <= (LIMITE + 2) / 3 * 4) { "O limite de edição é 2 MB." }
            Base64.decode(it.base64, Base64.DEFAULT)
        } ?: byteArrayOf()
        val bytes = editar(original, pedido)
        conferirRecursos()
        val dir = File(ctx.filesDir, "arquivos-gerados")
        check(dir.isDirectory || dir.mkdirs())
        val base = anexo?.nome?.substringBeforeLast('.')?.replace(Regex("[^\\p{L}\\p{N}._ -]"), "_")
            ?.take(50)?.trim(' ', '.')?.ifEmpty { "documento" } ?: "documento"
        val nome = "$base-${if (anexo == null) "novo" else "editado"}.$formato"
        val destino = File.createTempFile("hugo-", ".$formato", dir)
        try {
            destino.writeBytes(bytes)
            check(destino.length() == bytes.size.toLong())
            conferirRecursos()
            return ArquivoGerado(destino, nome, mime)
        } catch (e: Exception) {
            destino.delete()
            throw e
        }
    }

    private const val LIMITE = 2 * 1024 * 1024

    internal fun editar(original: ByteArray, pedido: Pedido): ByteArray {
        require(original.size <= LIMITE) { "O limite de edição é 2 MB." }
        fun comeca(vararg assinatura: Int) = original.size >= assinatura.size &&
            assinatura.indices.all { original[it].toInt() and 255 == assinatura[it] }
        val (charset, bom) = when {
            comeca(0xff, 0xfe, 0, 0) || comeca(0, 0, 0xfe, 0xff) -> throw IllegalArgumentException("UTF-32 ainda não é suportado.")
            comeca(0xff, 0xfe) -> Charsets.UTF_16LE to 2
            comeca(0xfe, 0xff) -> Charsets.UTF_16BE to 2
            comeca(0xef, 0xbb, 0xbf) -> Charsets.UTF_8 to 3
            else -> Charsets.UTF_8 to 0
        }
        try {
            val texto = charset.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(original, bom, original.size - bom)).toString()
            require('\u0000' !in texto) { "O arquivo não possui uma codificação de texto reconhecida." }
            val quebra = Regex("\\r\\n|\\n|\\r").find(texto)?.value ?: "\n"
            fun ajustar(s: String) = Regex("\\r\\n|\\n|\\r").replace(s) { quebra }
            val resultado = when (pedido) {
                is Pedido.Criar -> pedido.conteudo.also { require(it.isNotEmpty()) { "Informe o conteúdo do arquivo." } }
                is Pedido.Substituir -> {
                    val pos = texto.indexOf(pedido.trecho)
                    require(pos >= 0) { "O trecho indicado não foi encontrado no arquivo." }
                    require(texto.indexOf(pedido.trecho, pos + 1) < 0) { "O trecho aparece mais de uma vez. Informe uma passagem única." }
                    texto.replaceRange(pos, pos + pedido.trecho.length, ajustar(pedido.novo))
                }
                is Pedido.Acrescentar -> {
                    require(pedido.conteudo.isNotEmpty()) { "Informe o conteúdo a acrescentar." }
                    val separador = if (texto.isEmpty() || texto.endsWith("\n") || texto.endsWith("\r")) "" else quebra
                    texto + separador + ajustar(pedido.conteudo)
                }
            }
            val encoded = charset.newEncoder().encode(CharBuffer.wrap(resultado))
            require(bom + encoded.remaining() <= LIMITE) { "O arquivo resultante excede 2 MB." }
            return original.copyOfRange(0, bom) + ByteArray(encoded.remaining()).also { encoded.get(it) }
        } catch (e: CharacterCodingException) {
            throw IllegalArgumentException("Codificação não reconhecida. Use UTF-8 ou UTF-16 com BOM.", e)
        }
    }
}
