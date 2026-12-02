package br.drael.hugo.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import br.drael.hugo.core.models.ModelDef
import br.drael.hugo.core.models.Progresso

/** Formata bytes para leitura por voz: "1,2 GB" em vez de números crus. */
fun fmtBytes(b: Long): String = when {
    b >= 1_000_000_000L -> "%.2f GB".format(b / 1e9)
    b >= 1_000_000L -> "%.0f MB".format(b / 1e6)
    b >= 1_000L -> "%.0f KB".format(b / 1e3)
    else -> "$b bytes"
}

fun fmtVelocidade(bps: Long): String = when {
    bps >= 1_000_000L -> "%.1f MB por segundo".format(bps / 1e6)
    bps >= 1_000L -> "%.0f KB por segundo".format(bps / 1e3)
    else -> "$bps bytes por segundo"
}

fun fmtTempo(seg: Long): String = when {
    seg < 0 -> "calculando"
    seg < 60 -> "$seg segundos"
    seg < 3600 -> "${seg / 60} minutos"
    else -> "${seg / 3600} horas e ${(seg % 3600) / 60} minutos"
}

/**
 * Janela de download centralizada, ampla e de alto contraste.
 * Todo o conteúdo é anunciado por TalkBack; o percentual é o elemento de maior destaque.
 */
@Composable
fun JanelaDownload(
    modelo: ModelDef,
    p: Progresso,
    aoMinimizar: () -> Unit,
    aoPausar: () -> Unit,
    aoRetomar: () -> Unit,
    aoCancelar: () -> Unit,
    aoFechar: () -> Unit
) {
    val fundo = Color.Black
    val texto = Color.White
    val destaque = Color(0xFFFFEB3B)

    val situacao = when {
        p.ativado -> "Sua inteligência artificial está instalada, configurada e pronta para utilização."
        p.etapa.isNotBlank() -> p.etapa
        p.concluido -> "Download concluído e verificado. Preparando a inteligência artificial."
        p.erro.isNotBlank() -> "Download interrompido. Motivo: ${p.erro}."
        p.pausado -> "Download pausado."
        p.iniciado -> "Download em andamento."
        else -> "Preparando o download."
    }
    val emPreparacao = p.etapa.isNotBlank() || p.ativado

    Dialog(
        onDismissRequest = aoMinimizar,
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = true)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = fundo,
            modifier = Modifier
                .padding(16.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .heightIn(min = 320.dp)
                .semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = "Download de ${modelo.nome}. $situacao ${p.percentual} por cento."
                }
        ) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    "Baixando modelo",
                    color = destaque,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    modelo.nome,
                    color = texto,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(situacao, color = texto, fontSize = 18.sp)

                if (!emPreparacao) {
                    Text(
                        "${p.percentual}%",
                        color = destaque,
                        fontSize = 64.sp,
                        fontWeight = FontWeight.Black,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "${p.percentual} por cento concluído" }
                    )

                    LinearProgressIndicator(
                        progress = { p.fracao.toFloat() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(20.dp)
                            .semantics { contentDescription = "Barra de progresso: ${p.percentual} por cento" },
                        color = destaque,
                        trackColor = Color(0xFF333333)
                    )

                    Text(
                        "${fmtBytes(p.bytesFeitos)} de ${fmtBytes(p.bytesTotais)}",
                        color = texto,
                        fontSize = 18.sp
                    )
                    Text(
                        "Velocidade: ${fmtVelocidade(p.velocidadeBps)}",
                        color = texto,
                        fontSize = 18.sp
                    )
                    Text(
                        "Tempo restante: ${fmtTempo(p.segundosRestantes)}",
                        color = texto,
                        fontSize = 18.sp
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(20.dp)
                            .semantics { contentDescription = "Preparando a inteligência artificial" },
                        color = destaque,
                        trackColor = Color(0xFF333333)
                    )
                    Text("100% baixado", color = destaque, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                }

                Spacer(Modifier.height(4.dp))

                if (p.ativado) {
                    Button(
                        onClick = aoFechar,
                        modifier = Modifier.fillMaxWidth().height(64.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = destaque, contentColor = Color.Black)
                    ) { Text("Concluir", fontSize = 20.sp, fontWeight = FontWeight.Bold) }
                } else if (emPreparacao) {
                    // Preparação em curso: sem percentual fictício, sem botões de pausa.
                    OutlinedButton(
                        onClick = aoMinimizar,
                        modifier = Modifier.fillMaxWidth().height(60.dp)
                    ) { Text("Minimizar e continuar usando", color = texto, fontSize = 18.sp) }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (p.pausado) {
                            BotaoGrande("Retomar", destaque, Color.Black, Modifier.weight(1f), aoRetomar)
                        } else {
                            BotaoGrande("Pausar", Color(0xFF37474F), texto, Modifier.weight(1f), aoPausar)
                        }
                        BotaoGrande("Cancelar", Color(0xFFB71C1C), texto, Modifier.weight(1f), aoCancelar)
                    }
                    if (p.erro.isNotBlank()) {
                        BotaoGrande("Tentar novamente", destaque, Color.Black, Modifier.fillMaxWidth(), aoRetomar)
                    }
                    OutlinedButton(
                        onClick = aoMinimizar,
                        modifier = Modifier.fillMaxWidth().height(60.dp)
                    ) { Text("Minimizar e continuar usando", color = texto, fontSize = 18.sp) }
                }
            }
        }
    }
}

@Composable
private fun BotaoGrande(
    rotulo: String, fundo: Color, cor: Color, mod: Modifier, acao: () -> Unit
) {
    Button(
        onClick = acao,
        modifier = mod.height(64.dp),
        colors = ButtonDefaults.buttonColors(containerColor = fundo, contentColor = cor)
    ) { Text(rotulo, fontSize = 19.sp, fontWeight = FontWeight.Bold) }
}
