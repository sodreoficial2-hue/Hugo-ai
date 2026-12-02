package br.drael.hugo.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import br.drael.hugo.core.diag.Diagnostico

/**
 * Janela acessível de diagnóstico, exibida automaticamente na reabertura do app
 * quando houve uma falha registrada. Alto contraste, letras grandes, TalkBack e
 * botão grande "Copiar diagnóstico" — o usuário não precisa procurar em menus.
 */
@Composable
fun JanelaDiagnostico(ctx: Context, aoFechar: () -> Unit) {
    val fundo = Color.Black
    val texto = Color.White
    val destaque = Color(0xFFFFEB3B)
    var copiado by remember { mutableStateOf(false) }
    val diagnostico = remember { Diagnostico.texto(ctx) }

    Dialog(onDismissRequest = aoFechar) {
        Surface(
            color = fundo,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .semantics { liveRegion = LiveRegionMode.Polite }
        ) {
            Column(
                Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "O Hugo AI registrou uma falha",
                    color = destaque,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "O relatório técnico abaixo permite corrigir a causa. " +
                        "Copie e envie ao desenvolvedor. Nenhuma senha ou chave é incluída.",
                    color = texto,
                    fontSize = 18.sp
                )
                Surface(
                    color = Color(0xFF1A1A1A),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp)
                ) {
                    Text(
                        diagnostico,
                        color = texto,
                        fontSize = 15.sp,
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(12.dp)
                    )
                }
                Button(
                    onClick = {
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("diagnóstico Hugo AI", diagnostico))
                        copiado = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
                        .semantics { contentDescription = "Copiar diagnóstico completo para a área de transferência" },
                    colors = ButtonDefaults.buttonColors(containerColor = destaque, contentColor = Color.Black)
                ) {
                    Text(
                        if (copiado) "Diagnóstico copiado" else "Copiar diagnóstico",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                OutlinedButton(
                    onClick = {
                        Diagnostico.limpar(ctx)
                        aoFechar()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(60.dp)
                        .semantics { contentDescription = "Fechar a janela de diagnóstico e continuar" }
                ) { Text("Fechar e continuar", color = texto, fontSize = 18.sp) }
                Spacer(Modifier.height(4.dp))
                Text(
                    "A falha foi registrada em arquivo local e permanece disponível " +
                        "no botão \"Copiar diagnóstico\" das mensagens de erro.",
                    color = Color(0xFFBDBDBD),
                    fontSize = 14.sp
                )
            }
        }
    }
}
