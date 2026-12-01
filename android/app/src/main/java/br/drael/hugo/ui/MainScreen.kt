@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package br.drael.hugo.ui

import android.app.Activity
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import br.drael.hugo.core.HugoCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val MODULOS = listOf(
    "Chat", "Programação", "Assistente", "Estúdio Criativo", "Inteligência Musical",
    "Memória", "Central de Tarefas", "Autodesenvolvimento", "Configurações",
)

@Composable
fun MainScreen(core: HugoCore) {
    var modulo by remember { mutableStateOf("Chat") }
    val activity = LocalContext.current as Activity
    MaterialTheme(colorScheme = darkColorScheme()) {
        Scaffold(topBar = {
            TopAppBar(title = {
                Column {
                    Text("HUGO AI", style = MaterialTheme.typography.titleLarge)
                    Text(modulo, style = MaterialTheme.typography.labelMedium)
                }
            })
        }) { pad ->
            Column(Modifier.padding(pad).fillMaxSize()) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MODULOS.forEach { m ->
                        OutlinedButton(
                            onClick = { modulo = m },
                            modifier = Modifier.semantics { contentDescription = "Ir para o módulo $m" }
                        ) { Text(m, maxLines = 1, style = MaterialTheme.typography.labelSmall) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                when (modulo) {
                    "Chat" -> ChatPane(core, activity)
                    "Programação" -> ProgramacaoPane(core)
                    "Autodesenvolvimento" -> AutoPane(core)
                    "Memória" -> MemoriaPane(core)
                    "Central de Tarefas" -> TarefasPane(core)
                    "Configurações" -> ConfigPane(core)
                    else -> Placeholder(modulo)
                }
            }
        }
    }
}

@Composable
fun ChatPane(core: HugoCore, activity: Activity) {
    val clipboard = LocalClipboardManager.current
    val mensagens by core.chat.mensagens.collectAsState(initial = emptyList())
    var texto by remember { mutableStateOf("") }
    var escutando by remember { mutableStateOf(false) }
    var fala by remember { mutableStateOf(true) }
    LaunchedEffect(mensagens.lastOrNull()?.texto) {
        val ultima = mensagens.lastOrNull() ?: return@LaunchedEffect
        if (!ultima.erro && ultima.texto.length > 2) core.voice.falar(ultima.texto)
    }
    LaunchedEffect(escutando) { if (escutando) { delay(9000); escutando = false } }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(8.dp)) {
            items(mensagens) { m ->
                Column(Modifier.padding(vertical = 6.dp)) {
                    Text(m.texto, style = MaterialTheme.typography.bodyLarge)
                    if (m.erro) Text("falha", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = {
                        clipboard.setText(AnnotatedString(m.texto.take(2000)))
                    }, modifier = Modifier.padding(top = 4.dp)) {
                        Text("copiar", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                if (escutando) core.voice.pararTranscricao()
                else {
                    escutando = true
                    core.voice.iniciarTranscricao(activity) { t ->
                        if (t.isNotBlank()) core.chat.enviar(t)
                        escutando = false
                    }
                }
            }) { Text(if (escutando) "parar" else "falar", style = MaterialTheme.typography.bodyMedium) }
            OutlinedButton(onClick = {
                core.voice.alternarFala(); fala = core.voice.falaAtiva
            }) { Text(if (core.voice.falaAtiva) "voz:on" else "voz:off", style = MaterialTheme.typography.bodyMedium) }
            OutlinedTextField(
                value = texto, onValueChange = { texto = it },
                modifier = Modifier.weight(1f), label = { Text("escreva ou fale") }
            )
            Button(onClick = {
                val t = texto.trim()
                if (t.isNotEmpty()) { core.chat.enviar(t); texto = "" }
            }) { Text("enviar") }
        }
    }
}

@Composable
fun ProgramacaoPane(core: HugoCore) {
    var descricao by remember { mutableStateOf("") }
    var resultado by remember { mutableStateOf("") }
    var ocupado by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(value = descricao, onValueChange = { descricao = it }, minLines = 3,
            label = { Text("descreva o app/software que você quer desenvolver") })
        Button(enabled = !ocupado && descricao.isNotBlank(), onClick = {
            ocupado = true
            scope.launch(Dispatchers.IO) {
                resultado = core.coding.iniciar(descricao)
                ocupado = false
            }
        }) { Text(if (ocupado) "criando..." else "criar projeto") }
        if (resultado.isNotBlank()) Text(resultado, style = MaterialTheme.typography.bodyMedium)
        Text("tarefas de programação:", style = MaterialTheme.typography.titleSmall)
        LazyColumn(Modifier.weight(1f)) {
            items(core.coding.tarefas()) { t ->
                Text("${t.estado}: ${t.titulo}", style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    }
}

@Composable
fun AutoPane(core: HugoCore) {
    var solicitacao by remember { mutableStateOf("") }
    var arquivo by remember { mutableStateOf("") }
    var estado by remember { mutableStateOf("") }
    var ocupado by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val sessoes = remember(estado, solicitacao) { core.selfdev.sessoes() }
    Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Peça ao Hugo AI para corrigir/melhorar seu próprio código. Ele abre branch e PR no repositório do projeto; o merge é sempre aprovado por você.",
            style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(value = solicitacao, onValueChange = { solicitacao = it }, minLines = 2,
            label = { Text("ex.: corrija seu reconhecimento de voz") })
        OutlinedTextField(value = arquivo, onValueChange = { arquivo = it },
            label = { Text("arquivo-alvo (opcional, padrão PROJECT_STATE.md)") })
        Button(enabled = !ocupado && solicitacao.isNotBlank(), onClick = {
            ocupado = true
            scope.launch(Dispatchers.IO) {
                estado = core.selfdev.auto(solicitacao, arquivo.ifBlank { null })
                ocupado = false
            }
        }) { Text(if (ocupado) "trabalhando..." else "solicitar evolução") }
        if (estado.isNotBlank()) {
            Text(estado, style = MaterialTheme.typography.bodyMedium)
            val branch = sessoes.firstOrNull()?.branch
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = branch != null, onClick = {
                    scope.launch(Dispatchers.IO) { estado += "\n" + core.selfdev.checar(branch!!) }
                }) { Text("checar CI") }
                OutlinedButton(enabled = branch != null, onClick = {
                    scope.launch(Dispatchers.IO) { estado += "\n" + core.selfdev.aprovar(branch!!) }
                }) { Text("aprovar/mergar") }
            }
        }
        if (sessoes.isNotEmpty()) {
            Text("sessões anteriores:", style = MaterialTheme.typography.titleSmall)
            sessoes.take(5).forEach { s ->
                Text("${s.estado} · ${s.branch} · ${s.solicitacao}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
fun MemoriaPane(core: HugoCore) {
    var tipo by remember { mutableStateOf("fato") }
    var conteudo by remember { mutableStateOf("") }
    var busca by remember { mutableStateOf("") }
    var resultados by remember { mutableStateOf<List<String>>(emptyList()) }
    val scope = rememberCoroutineScope()
    val memoria = remember(conteudo, busca) { core.memory.listar() }
    Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("fato", "preferencia", "procedimento", "nota").forEach { t ->
                OutlinedButton(onClick = { tipo = t }) { Text(t, style = MaterialTheme.typography.labelSmall) }
            }
        }
        OutlinedTextField(value = conteudo, onValueChange = { conteudo = it }, minLines = 2,
            label = { Text("“lembre-se disso”") })
        Button(onClick = {
            val c = conteudo.trim()
            if (c.isEmpty()) return@Button
            if (tipo == "procedimento") core.memory.registrarProcedimento(c.lines().first(), c.lines().drop(1))
            else core.memory.memorizar(tipo, c)
            conteudo = ""
        }) { Text("memorizar") }
        OutlinedTextField(value = busca, onValueChange = { busca = it },
            label = { Text("buscar na memória") })
        OutlinedButton(onClick = {
            scope.launch(Dispatchers.IO) { resultados = core.memory.buscar(busca, 8) }
        }) { Text("buscar") }
        if (resultados.isNotEmpty()) resultados.forEach { Text("→ $it", style = MaterialTheme.typography.bodyMedium) }
        Text("armazenado (${memoria.size}):", style = MaterialTheme.typography.titleSmall)
        LazyColumn(Modifier.weight(1f)) {
            items(memoria.take(80)) { (id, c) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(c.take(140), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    TextButtonExclui(core, id)
                }
            }
        }
    }
}

@Composable
private fun TextButtonExclui(core: HugoCore, id: Long) {
    val scope = rememberCoroutineScope()
    OutlinedButton(onClick = { scope.launch(Dispatchers.IO) { core.memory.excluir(id) } }) {
        Text("x", style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun TarefasPane(core: HugoCore) {
    var refresh by remember { mutableStateOf(0) }
    val jobs = remember(refresh) { core.jobs.listar() }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(8.dp)) {
        Row(horizontalArrangement = Arrangement.SpaceBetween) {
            Text("tarefas (persistidas, retomáveis)", style = MaterialTheme.typography.titleSmall)
            OutlinedButton(onClick = { refresh++ }) { Text("atualizar") }
        }
        LazyColumn(Modifier.fillMaxSize()) {
            items(jobs) { j ->
                Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(j.rotulo, style = MaterialTheme.typography.bodyLarge)
                        Text("${j.categoria} · ${j.estado} · ${j.id.take(8)}", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(onClick = { scope.launch(Dispatchers.IO) { core.jobs.pausar(j.id); refresh++ } }) { Text("pausar") }
                    OutlinedButton(onClick = { scope.launch(Dispatchers.IO) { core.jobs.retomar(j.id); refresh++ } }) { Text("retomar") }
                    OutlinedButton(onClick = { scope.launch(Dispatchers.IO) { core.jobs.cancelar(j.id); refresh++ } }) { Text("cancelar") }
                }
            }
        }
    }
}

@Composable
fun ConfigPane(core: HugoCore) {
    val probeFluxo by core.probe.fluxoRelatorio.collectAsState()
    val baixando by core.models.baixando.collectAsState()
    var token by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }
    var srv by remember { mutableStateOf(core.github.servidor) }
    var repo by remember { mutableStateOf(core.github.repoProprio) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("hardware detectado automaticamente:", style = MaterialTheme.typography.titleSmall)
        Text(core.probe.resumoTexto(), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(onClick = {
            scope.launch(Dispatchers.IO) { core.probe.coletarERegistrar() }
        }) { Text("recapturar telemetria") }

        Text("integração GitHub:", style = MaterialTheme.typography.titleSmall)
        OutlinedTextField(value = token, onValueChange = { token = it }, singleLine = true,
            label = { Text("token PAT (escopo repo)") })
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = {
                scope.launch(Dispatchers.IO) { msg = core.github.conectar(token.trim()); token = "" }
            }) { Text("conectar") }
            OutlinedButton(onClick = {
                scope.launch(Dispatchers.IO) {
                    val repos = core.github.listarRepos()
                    msg = if (repos.isEmpty()) "nenhum repositório" else repos.take(15).joinToString("\n")
                }
            }) { Text("listar repositórios") }
        }
        core.github.usuarioAtual()?.let { Text("usuário: $it", style = MaterialTheme.typography.bodyMedium) }
        OutlinedTextField(value = repo, onValueChange = { repo = it }, singleLine = true,
            label = { Text("repositório do Hugo AI (owner/repo)") })
        OutlinedTextField(value = srv, onValueChange = { srv = it }, singleLine = true,
            label = { Text("servidor api-gateway (https://vps:porta)") })
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = {
                core.github.repoProprio = repo
                core.github.servidor = srv
                msg = "configuração salva"
            }) { Text("salvar") }
        }
        if (msg.isNotBlank()) Text(msg, style = MaterialTheme.typography.bodySmall)

        Text("modelos (download retomável, sem limite):", style = MaterialTheme.typography.titleSmall)
        LazyColumn(Modifier.fillMaxSize()) {
            items(core.models.catalogo) { m ->
                val est = core.models.estados[m.id]
                val prog = baixando[m.id]
                Column(Modifier.padding(vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${m.nome} [${m.classe}]", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "%.2f GB · %s%s".format(
                                    m.bytesEstimados / 1e9,
                                    est?.mensagem ?: "?",
                                    if (prog != null) " · baixando ${(prog * 100).toInt()}%" else ""),
                                style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(enabled = prog == null,
                            onClick = { scope.launch(Dispatchers.IO) { core.models.baixar(m) } }) { Text("baixar") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Placeholder(nome: String) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("$nome", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            "Entrada do módulo disponível. Implementação completa nas próximas etapas do ROADMAP " +
                "(Assistente: etapa 5 · Estúdio Criativo: etapa 6 · Inteligência Musical: etapa 6). " +
                "O estado detalhado está em PROJECT_STATE.md.",
            style = MaterialTheme.typography.bodyLarge)
    }
}
