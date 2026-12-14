package br.drael.hugo.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import br.drael.hugo.core.Anexo
import br.drael.hugo.core.ArquivoGerado
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun PreviaImagem(anexo: Anexo?, arquivo: ArquivoGerado?, descricao: String) {
    val bitmap by produceState<Bitmap?>(null, anexo, arquivo) {
        value = withContext(Dispatchers.IO) {
            val bytes = anexo?.let { Base64.decode(it.base64, Base64.DEFAULT) }
            fun ler(opcoes: BitmapFactory.Options): Bitmap? = when {
                bytes != null -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opcoes)
                arquivo != null -> BitmapFactory.decodeFile(arquivo.arquivo.path, opcoes)
                else -> null
            }
            val tamanho = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ler(tamanho)
            val maior = maxOf(tamanho.outWidth, tamanho.outHeight)
            if (maior < 1) null else {
                var amostra = 1
                while (maior / amostra > 640) amostra *= 2
                ler(BitmapFactory.Options().apply { inSampleSize = amostra })
            }
        }
    }
    bitmap?.let { Image(it.asImageBitmap(), descricao, Modifier.fillMaxWidth().heightIn(max = 240.dp)) }
}
