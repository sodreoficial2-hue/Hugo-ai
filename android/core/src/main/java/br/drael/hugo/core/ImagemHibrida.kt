package br.drael.hugo.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.CancellationException

object ImagemHibrida {
    const val FLUX1 = "@cf/black-forest-labs/flux-1-schnell"
    const val FLUX2 = "@cf/black-forest-labs/flux-2-klein-4b"
    private const val MAX_BASE64 = 12_000_000
    private val edicao = Regex("^(?:(?:me|eu quero|quero|preciso que|pode|voce pode|consegue)\\s+)?(edite|edita|editar|restaure|restaura|restaurar|recupere|recupera|corrija|corrige|conserte|melhore|melhora|limpe|apague|tire|remova|remove|retire|troque|troca|substitua|transforme|altere|modifique|aplique|adicione|aumente|feche|fa[cç]a|faz|deixe|colorize|reconstrua)\\b.*")
    private val geracao = Regex("^(?:(?:me|eu quero|quero|preciso de|preciso que|pode|voce pode|consegue)\\s+)?(gere|gera|gerar|crie|cria|criar|desenhe|desenha|produza|fa[cç]a|faz|imagine)\\b.{0,60}\\b(imagem|imagens|foto|fotografia|ilustracao|desenho|avatar|capa|arte|logotipo|logo|wallpaper|papel de parede)\\b.*")

    private val pedidoDireto = Regex("^(?:eu )?(?:quero|preciso de) (?:uma?|umas|uns) (imagem|imagens|foto|fotografia|desenho|ilustracao|logo|logotipo|avatar|arte|wallpaper)\\b")

    fun pedido(texto: String, comFoto: Boolean): Boolean {
        val comando = Normalizer.normalize(texto.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").removePrefix("por favor, ").lineSequence().firstOrNull().orEmpty()
        return geracao.matches(comando) || pedidoDireto.containsMatchIn(comando) || (comFoto && edicao.matches(comando))
    }

    /** Usa apenas bytes entregues pelo provedor. URLs externas não são baixadas. */
    fun salvar(ctx: Context, base64: String): ArquivoGerado {
        require(base64.length in 1..MAX_BASE64)
        val bytes = Base64.decode(base64, Base64.DEFAULT)
        val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, info)
        val extensao = when (info.outMimeType) {
            "image/png" -> "png"
            "image/jpeg" -> "jpg"
            "image/webp" -> "webp"
            else -> throw IOException("Formato de imagem incompatível.")
        }
        if (info.outWidth !in 1..4096 || info.outHeight !in 1..4096 ||
            info.outWidth.toLong() * info.outHeight > 8_388_608) throw IOException("Imagem fora dos limites de memória.")
        val prova = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw IOException("Imagem inválida.")
        prova.recycle()
        val dir = File(ctx.filesDir, "arquivos-gerados")
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("Pasta indisponível.")
        val arquivo = File.createTempFile("imagem-nuvem-", ".$extensao", dir)
        try {
            arquivo.writeBytes(bytes)
            return ArquivoGerado(arquivo, arquivo.name, requireNotNull(info.outMimeType))
        } catch (e: Exception) {
            arquivo.delete()
            throw e
        }
    }

    internal fun referencia(arquivo: ArquivoGerado): Anexo {
        require(arquivo.arquivo.length() in 1L..8_000_000L)
        return Anexo(arquivo.nome, arquivo.mime, arquivo.arquivo.length(),
            Base64.encodeToString(arquivo.arquivo.readBytes(), Base64.NO_WRAP))
    }

    /** Mantém a proporção da foto enviada (sem isso a edição saía quadrada e cortada). */
    internal fun proporcaoDaFoto(anexo: Anexo): Pair<Int, Int>? {
        val bytes = Base64.decode(anexo.base64, Base64.DEFAULT)
        val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, info)
        if (info.outWidth < 1 || info.outHeight < 1) return null
        return dimensoes(info.outWidth, info.outHeight)
    }

    /** Lado maior 1024, múltiplos de 16, lado menor pelo menos 256. */
    internal fun dimensoes(w: Int, h: Int): Pair<Int, Int> {
        val escala = 1024.0 / maxOf(w, h)
        fun lado(v: Int) = (Math.round(v * escala / 16).toInt() * 16).coerceIn(256, 1024)
        return lado(w) to lado(h)
    }

    fun enviarFlux2(saida: OutputStream, boundary: String, prompt: String,
        anexos: List<Anexo>, cancelado: () -> Boolean) {
        require(anexos.size <= 4 && anexos.all { it.mime.startsWith("image/") })
        fun texto(valor: String) = saida.write(valor.toByteArray(Charsets.UTF_8))
        fun campo(nome: String, valor: String) {
            texto("--$boundary\r\nContent-Disposition: form-data; name=\"$nome\"\r\n\r\n$valor\r\n")
        }
        val proporcao = Regex("\\b(16:9|9:16|4:3|3:4|1:1)\\b").find(prompt)?.value
        val dimensoes = when (proporcao) {
            "16:9" -> 1024 to 576
            "9:16" -> 576 to 1024
            "4:3" -> 1024 to 768
            "3:4" -> 768 to 1024
            "1:1" -> 768 to 768
            else -> anexos.firstOrNull()?.let(::proporcaoDaFoto) ?: (768 to 768)
        }
        if (cancelado()) throw CancellationException()
        campo("prompt", prompt)
        campo("width", dimensoes.first.toString())
        campo("height", dimensoes.second.toString())
        anexos.forEachIndexed { i, anexo ->
            if (cancelado()) throw CancellationException()
            require(anexo.base64.length <= MAX_BASE64)
            val bytes = Base64.decode(anexo.base64, Base64.DEFAULT)
            val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, info)
            require(info.outWidth in 1..4096 && info.outHeight in 1..4096)
            var amostra = 1
            while (maxOf(info.outWidth, info.outHeight) / amostra > 1024) amostra *= 2
            val foto = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
                BitmapFactory.Options().apply { inSampleSize = amostra }))
            try {
                val escala = minOf(1f, 504f / maxOf(foto.width, foto.height))
                val reduzida = Bitmap.createScaledBitmap(foto, (foto.width * escala).toInt().coerceAtLeast(1),
                    (foto.height * escala).toInt().coerceAtLeast(1), true)
                try {
                    texto("--$boundary\r\nContent-Disposition: form-data; name=\"input_image_$i\"; filename=\"foto-$i.png\"\r\nContent-Type: image/png\r\n\r\n")
                    check(reduzida.compress(Bitmap.CompressFormat.PNG, 100, saida))
                    texto("\r\n")
                } finally {
                    if (reduzida !== foto) reduzida.recycle()
                }
            } finally {
                foto.recycle()
            }
        }
        if (cancelado()) throw CancellationException()
        texto("--$boundary--\r\n")
    }
}
