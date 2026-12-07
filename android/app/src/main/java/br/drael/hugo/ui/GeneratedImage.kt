package br.drael.hugo.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun GeneratedImage(encoded: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember(encoded) { mutableStateOf("") }
    val bitmap by produceState<android.graphics.Bitmap?>(null, encoded) {
        value = withContext(Dispatchers.Default) {
            runCatching {
                val data = Base64.decode(encoded, Base64.DEFAULT)
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(data,0,data.size,options)
                require(options.outWidth in 1..16384 && options.outHeight in 1..16384)
                options.inJustDecodeBounds = false
                while (maxOf(options.outWidth,options.outHeight) / options.inSampleSize.coerceAtLeast(1) > 1536)
                    options.inSampleSize = options.inSampleSize.coerceAtLeast(1) * 2
                BitmapFactory.decodeByteArray(data,0,data.size,options)
            }.getOrNull()
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        if (uri != null) scope.launch {
            status = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)!!.use { check(bitmap!!.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)) }
                    "Imagem salva."
                }.getOrElse { "Falha ao salvar imagem." }
            }
        }
    }
    bitmap?.let {
        Image(it.asImageBitmap(), contentDescription = "Imagem gerada pela inteligência artificial")
        OutlinedButton(onClick = { save.launch("Hugo-IA.png") }) { Text("Salvar imagem") }
    }
    if (status.isNotEmpty()) Text(status)
}
