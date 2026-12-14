package br.drael.hugo.ui

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import br.drael.hugo.core.ArquivoGerado
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun AcoesArquivo(resultado: ArquivoGerado) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    val salvar = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(resultado.mime)) { uri ->
        if (uri != null) scope.launch {
            status = try {
                withContext(Dispatchers.IO) {
                    val stream = ctx.contentResolver.openOutputStream(uri, "w")
                        ?: throw java.io.IOException("Destino indisponível")
                    stream.use { saida -> resultado.arquivo.inputStream().use { it.copyTo(saida) } }
                }
                "Cópia salva."
            } catch (_: java.io.IOException) {
                "Não foi possível salvar a cópia."
            } catch (_: SecurityException) {
                "O Android negou acesso ao destino."
            }
        }
    }
    fun abrir(acao: String) {
        try {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.arquivos", resultado.arquivo)
            val intent = Intent(acao).apply {
                if (acao == Intent.ACTION_VIEW) setDataAndType(uri, resultado.mime)
                else {
                    type = resultado.mime
                    putExtra(Intent.EXTRA_STREAM, uri)
                }
                clipData = ClipData.newUri(ctx.contentResolver, resultado.nome, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(Intent.createChooser(intent, resultado.nome))
        } catch (_: android.content.ActivityNotFoundException) {
            status = "Nenhum aplicativo disponível para esse arquivo."
        } catch (_: IllegalArgumentException) {
            status = "Arquivo indisponível."
        }
    }
    Text(resultado.nome)
    OutlinedButton(onClick = { abrir(Intent.ACTION_VIEW) }) { Text("Abrir arquivo") }
    OutlinedButton(onClick = { salvar.launch(resultado.nome) }) { Text("Salvar cópia") }
    OutlinedButton(onClick = { abrir(Intent.ACTION_SEND) }) { Text("Compartilhar arquivo") }
    if (status.isNotEmpty()) Text(status)
}
