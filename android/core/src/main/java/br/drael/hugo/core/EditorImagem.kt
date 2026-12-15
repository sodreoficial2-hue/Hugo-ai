package br.drael.hugo.core

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.PowerManager
import android.util.Base64
import java.io.File
import java.io.IOException
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlin.math.roundToInt

internal object EditorImagem {
    enum class Ajuste { AUTOMATICO, BRILHO, CONTRASTE, SATURACAO, CORES, NITIDEZ, RECORTE }
    data class Pedido(val ajuste: Ajuste, val intensidade: Int)

    fun selecionar(texto: String): Pedido? {
        val comando = Normalizer.normalize(texto.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
        if (!Regex("^(por favor,? )?(melhore|ajuste|aumente|diminua|reduza|corrija|recorte|aplique|deixe|clareie|escureca|realce)\\b").containsMatchIn(comando)) return null
        if (Regex("\\b(fundo|objeto|barba|roupa|olhos|rosto|regiao|resolucao|perspectiva)\\b").containsMatchIn(comando)) return null
        // Restauração precisa da IA; o filtro local só mexia no contraste.
        if (Regex("(restaur|recuper|risco|arranh|mancha|antig|rasg|desfoc|borrad|ruido|granul|defeito|danific|colori|nitida demais)").containsMatchIn(comando)) return null
        val ajuste = when {
            comando.contains("recort") -> Ajuste.RECORTE
            comando.contains("nitidez") || comando.contains("nitid") -> Ajuste.NITIDEZ
            comando.contains("contraste") -> Ajuste.CONTRASTE
            comando.contains("satura") -> Ajuste.SATURACAO
            comando.contains("cores") || comando.contains("temperatura") -> Ajuste.CORES
            comando.contains("brilho") || comando.contains("ilumina") || comando.contains("clare") || comando.contains("escure") -> Ajuste.BRILHO
            comando.contains("qualidade") || comando.contains("fotografia") || comando.contains("foto") -> Ajuste.AUTOMATICO
            else -> return null
        }
        val quantidade = Regex("(-?\\d{1,3})\\s*%").find(comando)?.groupValues?.get(1)?.toInt()
        val reduzir = Regex("\\b(diminua|reduza|escureca|menos|fria|frias)\\b").containsMatchIn(comando)
        val intensidade = if (ajuste == Ajuste.RECORTE) (quantidade ?: 80).coerceIn(10, 99)
            else (quantidade ?: 20).let { if (reduzir) -kotlin.math.abs(it) else it }.coerceIn(-75, 75)
        return Pedido(ajuste, intensidade)
    }

    fun executar(
        ctx: Context, pedido: Pedido, anexo: Anexo?, anterior: ArquivoGerado?,
        cancelado: () -> Boolean, progresso: (Int) -> Unit
    ): ArquivoGerado {
        val power = ctx.getSystemService(PowerManager::class.java)
        fun verificar() {
            if (cancelado()) throw CancellationException()
            require(power.currentThermalStatus < PowerManager.THERMAL_STATUS_SEVERE) {
                "O Android sinalizou temperatura elevada. Aguarde o aparelho esfriar e tente novamente."
            }
        }
        verificar()
        val atividade = ctx.getSystemService(ActivityManager::class.java)
        val memoria = ActivityManager.MemoryInfo().also(atividade::getMemoryInfo)
        require(!memoria.lowMemory && memoria.availMem >= 64L * 1024 * 1024) {
            "A memória disponível é insuficiente para editar a foto neste momento."
        }
        require(anexo != null || anterior != null) { "Anexe uma fotografia para editar." }
        val bytes = anexo?.let { Base64.decode(it.base64, Base64.DEFAULT) }
        fun ler(opcoes: BitmapFactory.Options): Bitmap? =
            if (bytes != null) BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opcoes)
            else BitmapFactory.decodeFile(anterior!!.arquivo.path, opcoes)
        val tamanho = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ler(tamanho)
        require(tamanho.outWidth in 1..2048 && tamanho.outHeight in 1..2048) {
            "A imagem preparada é inválida ou supera 2048 pixels por lado."
        }
        val imagem = requireNotNull(ler(BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
        })) { "O Android não conseguiu abrir a imagem." }
        try {
            verificar()
            progresso(10)
            val resultado = if (pedido.ajuste == Ajuste.RECORTE) {
                val w = (imagem.width * pedido.intensidade / 100).coerceAtLeast(1)
                val h = (imagem.height * pedido.intensidade / 100).coerceAtLeast(1)
                Bitmap.createBitmap(imagem, (imagem.width - w) / 2, (imagem.height - h) / 2, w, h)
            } else aplicar(imagem, pedido, ::verificar, progresso)
            try {
                verificar()
                progresso(90)
                val pasta = File(ctx.filesDir, "arquivos-gerados")
                if (!pasta.isDirectory && !pasta.mkdirs()) throw IOException("Pasta indisponível")
                val saida = File.createTempFile("foto-", ".png", pasta)
                try {
                    saida.outputStream().use { if (!resultado.compress(Bitmap.CompressFormat.PNG, 100, it)) throw IOException("Falha ao codificar PNG") }
                    val validacao = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(saida.path, validacao)
                    if (validacao.outWidth != resultado.width || validacao.outHeight != resultado.height) throw IOException("PNG inválido")
                    verificar()
                    progresso(100)
                    return ArquivoGerado(saida, saida.name, "image/png")
                } catch (e: Exception) {
                    saida.delete()
                    throw e
                }
            } finally {
                if (resultado !== imagem) resultado.recycle()
            }
        } finally {
            imagem.recycle()
        }
    }

    private fun aplicar(foto: Bitmap, pedido: Pedido, verificar: () -> Unit, progresso: (Int) -> Unit): Bitmap {
        val w = foto.width
        val h = foto.height
        val saida = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val linha = IntArray(w)
        val acima = IntArray(w)
        val abaixo = IntArray(w)
        val resultado = IntArray(w)
        val intensidade = pedido.intensidade / 100f
        try {
            for (y in 0 until h) {
                if (y % 16 == 0) verificar()
                if (y % 128 == 0) progresso(10 + 78 * y / h)
                foto.getPixels(linha, 0, w, 0, y, w, 1)
                if (pedido.ajuste == Ajuste.NITIDEZ) {
                    foto.getPixels(acima, 0, w, 0, (y - 1).coerceAtLeast(0), w, 1)
                    foto.getPixels(abaixo, 0, w, 0, (y + 1).coerceAtMost(h - 1), w, 1)
                }
                for (x in linha.indices) {
                    val pixel = linha[x]
                    val r = Color.red(pixel)
                    val g = Color.green(pixel)
                    val b = Color.blue(pixel)
                    val cinza = 0.2126f * r + 0.7152f * g + 0.0722f * b
                    fun canal(v: Int, deslocamento: Int, cor: Int): Int {
                        val novo = when (pedido.ajuste) {
                            Ajuste.AUTOMATICO -> (v - 128) * 1.10f + 136f
                            Ajuste.BRILHO -> v + 110 * intensidade
                            Ajuste.CONTRASTE -> (v - 128) * (1 + intensidade) + 128
                            Ajuste.SATURACAO -> cinza + (v - cinza) * (1 + intensidade)
                            Ajuste.CORES -> v + 85 * intensidade * cor
                            Ajuste.NITIDEZ -> {
                                fun componente(p: Int) = (p shr deslocamento) and 255
                                val vizinhos = componente(acima[x]) + componente(abaixo[x]) +
                                    componente(linha[(x - 1).coerceAtLeast(0)]) + componente(linha[(x + 1).coerceAtMost(w - 1)])
                                v + intensidade * (4 * v - vizinhos)
                            }
                            Ajuste.RECORTE -> v.toFloat()
                        }
                        return novo.roundToInt().coerceIn(0, 255)
                    }
                    resultado[x] = Color.argb(Color.alpha(pixel), canal(r, 16, 1), canal(g, 8, 0), canal(b, 0, -1))
                }
                saida.setPixels(resultado, 0, w, 0, y, w, 1)
            }
            return saida
        } catch (e: Exception) {
            saida.recycle()
            throw e
        }
    }
}
