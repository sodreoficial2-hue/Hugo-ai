@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package br.drael.hugo.ui

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import br.drael.hugo.core.HugoCore
import br.drael.hugo.core.Mensagem
import br.drael.hugo.core.models.ModelDef
import br.drael.hugo.core.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---------------------------------------------------------------------------
// Temas (claro/escuro + alto contraste) e escala de tipografia
// ---------------------------------------------------------------------------

private val AltoContrasteEscuro = darkColorScheme(
    background = Color(0xFF000000),
    surface = Color(0xFF000000),
    surfaceVariant = Color(0xFF1A1A1A),
    primary = Color(0xFFFFFF00),
    onPrimary = Color(0xFF000000),
    secondary = Color(0xFF00E5FF),
    onSecondary = Color(0xFF000000),
    tertiary = Color(0xFFFF9E80),
    error = Color(0xFFFF5252),
    onError = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    onSurface = Color(0xFFFFFFFF),
    outline = Color(0xFFFFFFFF),
)

private val AltoContrasteClaro = lightColorScheme(
    background = Color(0xFFFFFFFF),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE0E0E0),
    primary = Color(0xFF0000FF),
    onPrimary = Color(0xFFFFFFFF),
    secondary = Color(0xFF00695C),
    onSecondary = Color(0xFFFFFFFF),
    error = Color(0xFFB00020),
    onError = Color(0xFFFFFFFF),
    onBackground = Color(0xFF000000),
    onSurface = Color(0xFF000000),
    outline = Color(0xFF000000),
)

@Composable
fun HugoTheme(settings: SettingsStore, content: @Composable () -> Unit) {
    val colorScheme = when {
        settings.temaEscuro && settings.altoContraste -> AltoContrasteEscuro
        settings.temaEscuro -> darkColorScheme()
        settings.altoContraste -> AltoContrasteClaro
        else -> lightColorScheme()
    }
    val densidade = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(
            density = densidade.density,
            fontScale = densidade.fontScale * settings.escalaTexto
        )
    ) {
        MaterialTheme(colorScheme = colorScheme) { content() }
    }
}

// ---------------------------------------------------------------------------
// Navegação e tela principal
// ---------------------------------------------------------------------------

private data class Modulo(val nome: String, val icone: ImageVector)

private val MODULOS = listOf(
    Modulo("Chat", Icons.Filled.Chat),
    Modulo("Programação", Icons.Filled.Code),
    Modulo("Assistente", Icons.Filled.Smartphone),
    Modulo("Estúdio Criativo", Icons.Filled.Palette),
    Modulo("Inteligência Musical", Icons.Filled.MusicNote),
    Modulo("Memória", Icons.Filled.Memory),
    Modulo("Central de Tarefas", Icons.Filled.Checklist),
    Modulo("Autodesenvolvimento", Icons.Filled.AutoAwesome),
    Modulo("Configurações", Icons.Filled.Settings),
)

@Composable
fun MainScreen(core: HugoCore, activity: Activity) {
    val settings = remember { core.settings }
    var moduloNome by remember { mutableStateOf("Chat") }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    // Se houve falha registrada, mostra o diagnóstico automaticamente na abertura.
    val ctxApp = androidx.compose.ui.platform.LocalContext.current
    var mostrarDiag by remember {
        mutableStateOf(br.drael.hugo.core.diag.Diagnostico.haFalhaNova(ctxApp))
    }
    if (mostrarDiag) {
        JanelaDiagnostico(ctxApp) { mostrarDiag = false }
    }

    val estadoEnvio by settings.consentimento.collectAsState()
    HugoTheme(settings) {
        if (estadoEnvio.startsWith("pendente_")) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { settings.modoProcessamento = "local" },
                title = { Text("Autorizar envio à nuvem?") },
                text = { Text("O modo " + settings.rotuloProcessamento(settings.modoProcessamento) +
                    " permite enviar suas mensagens e anexos aos provedores ativos. O histórico segue sua configuração de privacidade. Para revogar, escolha Somente local.") },
                confirmButton = { Button(onClick = { settings.autorizarModo() }) { Text("Autorizar envio à nuvem") } },
                dismissButton = { OutlinedButton(onClick = { settings.modoProcessamento = "local" }) { Text("Usar somente local") } }
            )
        }
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet {
                    Text(
                        "HUGO AI",
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.padding(16.dp)
                    )
                    Text(
                        "módulos",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                    MODULOS.forEach { m ->
                        NavigationDrawerItem(
                            label = { Text(m.nome) },
                            icon = { Icon(m.icone, contentDescription = null) },
                            selected = m.nome == moduloNome,
                            onClick = {
                                moduloNome = m.nome
                                scope.launch { drawerState.close() }
                            },
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                }
            }
        ) {
            Scaffold(topBar = {
                TopAppBar(
                    title = { Text(if (moduloNome == "Chat") "HUGO AI" else moduloNome) },
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Filled.Menu, contentDescription = "Abrir menu de módulos")
                        }
                    }
                )
            }) { pad ->
                Box(Modifier.padding(pad).fillMaxSize()) {
                    when (moduloNome) {
                        "Chat", "Assistente" -> ChatPane(core, activity, settings)
                        "Programação" -> ProgramacaoPane(core)
                        "Autodesenvolvimento" -> AutoPane(core)
                        "Memória" -> MemoriaPane(core)
                        "Central de Tarefas" -> TarefasPane(core)
                        "Configurações" -> ConfigPane(core, settings)
                        else -> Placeholder(moduloNome)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Modo Chat
// ---------------------------------------------------------------------------

@Composable
fun ChatPane(core: HugoCore, activity: Activity, settings: SettingsStore) {
    val mensagens by core.chat.mensagens.collectAsState(initial = emptyList())
    val parcial by core.chat.parcial.collectAsState()
    val incompleta by core.chat.incompleta.collectAsState()
    val metrica by core.chat.metrica.collectAsState()
    val modos = br.drael.hugo.core.router.ModeloRouter.modos
    var modo by remember { mutableStateOf(settings.modoResposta) }
    var menu by remember { mutableStateOf(false) }
    val ocupado by core.chat.ocupado.collectAsState(initial = false)
    var texto by remember { mutableStateOf("") }
    var escutando by remember { mutableStateOf(false) }
    var attachment by remember { mutableStateOf<List<br.drael.hugo.core.Anexo>>(emptyList()) }
    var attachmentState by remember { mutableStateOf("") }
    var reading by remember { mutableStateOf(false) }
    val attachScope = rememberCoroutineScope()
    var pendentes by remember { mutableStateOf<List<android.net.Uri>>(emptyList()) }
    fun preparar(uris: List<android.net.Uri>) {
        if (reading || uris.isEmpty()) return
        reading = true
        pendentes = uris
        attachmentState = "Lendo anexos…"
        attachScope.launch {
            try {
                val novos = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    require(uris.size + attachment.size <= 8) { "Escolha até oito anexos." }
                    var total = attachment.sumOf { it.tamanho }
                    uris.map { uri ->
                        br.drael.hugo.core.LeitorAnexo.ler(activity.contentResolver,uri).also {
                            total += it.tamanho
                            require(total <= 16*1024*1024) { "Os anexos preparados excedem 16 MB." }
                        }
                    }
                }
                attachment = attachment + novos
                pendentes = emptyList()
                attachmentState = "${attachment.size} anexo(s) pronto(s) para envio."
            } catch (e: Exception) {
                attachmentState = when (e) {
                    is SecurityException -> "O Android negou acesso. Selecione novamente."
                    is java.io.FileNotFoundException -> "Arquivo indisponível no aplicativo de origem."
                    is android.graphics.ImageDecoder.DecodeException -> "Não foi possível decodificar a imagem."
                    is IllegalArgumentException -> when (e.message) {
                        "Documento Office antigo. Salve como DOCX, XLSX ou PDF.", "Arquivo vazio.",
                        "Escolha até oito anexos.", "Os anexos preparados excedem 16 MB.",
                        "Documento muito longo para análise integral.", "O documento não contém texto ou células legíveis.",
                        "Arquivo maior que 8 MB." -> e.message.orEmpty()
                        else -> "Formato de arquivo inválido."
                    }
                    else -> "Falha de leitura do arquivo."
                }
            } finally { reading = false }
        }
    }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()
    ) { uris -> if (uris.isNotEmpty()) preparar(uris) }
    val processamento by settings.processamento.collectAsState()
    val clipboardAnexo = androidx.compose.ui.platform.LocalClipboardManager.current
    val listState = rememberLazyListState()

    LaunchedEffect(mensagens.size) {
        if (mensagens.isNotEmpty()) listState.animateScrollToItem(mensagens.size - 1)
    }
    LaunchedEffect(escutando) { if (escutando) { delay(9000); escutando = false } }
    LaunchedEffect(mensagens.lastOrNull()?.texto) {
        val ultima = mensagens.lastOrNull() ?: return@LaunchedEffect
        if (!ultima.erro && ultima.autor == "assistente" && ultima.texto.length > 2) {
            core.voice.falar(ultima.texto)
        }
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                enabled = !ocupado,
                onClick = { core.chat.novaConversa() },
                modifier = Modifier.weight(1f).semantics { contentDescription = "Iniciar nova conversa" }
            ) { Text("＋ nova conversa") }
            OutlinedButton(
                onClick = { core.voice.alternarFala() },
                modifier = Modifier.semantics { contentDescription = "Ligar ou desligar a leitura das respostas em voz alta" }
            ) { Text(if (core.voice.falaAtiva) "voz: ligada" else "voz: desligada") }
        }

        Text("Processamento: " + settings.rotuloProcessamento(processamento))
        androidx.compose.foundation.layout.Box {
            OutlinedButton(onClick = { menu = true }) { Text("Desempenho: $modo") }
            androidx.compose.material3.DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                modos.forEach { opcao ->
                    androidx.compose.material3.DropdownMenuItem(text = { Text(opcao) }, onClick = {
                        modo = opcao
                        settings.modoResposta = opcao
                        menu = false
                    })
                }
            }
        }
        if (!ocupado && incompleta.isNotBlank()) {
            Text(incompleta)
            OutlinedButton(onClick = { core.chat.continuar() }) { Text("Continuar resposta") }
        }
        if (!ocupado && mensagens.lastOrNull()?.erro == true && mensagens.dropLast(1).lastOrNull()?.anexos?.isNotEmpty() == true) {
            OutlinedButton(onClick = { core.chat.repetirComAnexos() }) { Text("Reenviar pedido com os anexos") }
        }
        if (metrica.isNotBlank()) Text(metrica, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite })
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(mensagens) { m ->
                Column {
                    Bolha(m, restaurarFoto = if (ocupado || settings.modoProcessamento == "remoto") null else {
                        { core.chat.enviar("Restaure a foto original") }
                    })
                    if (m.origem.isNotBlank()) Text(m.origem, style = MaterialTheme.typography.bodySmall)
                    m.imagem?.let { GeneratedImage(it) }
                }
            }
            if (ocupado) item {
                Text(
                    parcial.ifBlank { "pensando…" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }

        // Área de composição integrada (estilo ChatGPT): campo acima dos botões,
        // cantos arredondados, botões alinhados (anexar | voz | enviar).
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            Column(
                Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = texto,
                    onValueChange = { texto = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Digite sua mensagem...") },
                    shape = RoundedCornerShape(18.dp),
                    minLines = 1,
                    maxLines = 6
                )
                if (attachmentState.isNotBlank()) Text(attachmentState)
                if (pendentes.isNotEmpty() && !reading) {
                    OutlinedButton(onClick = { preparar(pendentes) }) { Text("Tentar leitura novamente") }
                    OutlinedButton(onClick = { pendentes = emptyList(); attachmentState = "" }) { Text("Descartar seleção com falha") }
                }
                if (attachmentState.isNotBlank() || metrica.isNotBlank()) OutlinedButton(onClick = {
                    clipboardAnexo.setText(androidx.compose.ui.text.AnnotatedString(
                        "Processamento: " + settings.rotuloProcessamento(processamento) +
                        ". " + attachmentState + ". " + metrica))
                }) { Text("Copiar diagnóstico do envio") }
                attachment.forEach { a ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "📎 ${a.nome} · " +
                                (if (a.tamanho > 1048576) "%.1f MB".format(a.tamanho / 1048576.0)
                                else "${a.tamanho / 1024} KB") +
                                " · ${a.mime}",
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(onClick = { attachment = attachment - a }) { Text("remover") }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        onClick = {
                            pick.launch(
                                arrayOf(
                                    "image/*", "audio/*", "video/*", "application/pdf",
                                    "text/plain", "application/msword",
                                    "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                    "application/vnd.ms-excel",
                                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                                )
                            )
                        },
                        modifier = Modifier.semantics {
                            contentDescription = "Anexar imagem, documento, áudio ou vídeo"
                        }
                    ) { Text("＋ anexar") }
                    OutlinedButton(
                        onClick = {
                            if (escutando) core.voice.pararTranscricao()
                            else {
                                escutando = true
                                core.voice.iniciarTranscricao(activity) { t ->
                                    if (t.isNotBlank()) texto = t
                                    escutando = false
                                }
                            }
                        },
                        modifier = Modifier.semantics {
                            contentDescription = if (escutando) "Parar de escutar" else "Falar"
                        }
                    ) { Text(if (escutando) "⏹ parar" else "🎤 falar") }
                    Button(
                        onClick = {
                            if (ocupado) { core.chat.parar(); return@Button }
                            val t = texto.trim()
                            if ((t.isNotEmpty() || attachment.isNotEmpty()) && !reading && pendentes.isEmpty()) {
                                core.chat.enviar(t, attachment); texto = ""; attachment = emptyList(); attachmentState = ""
                            }
                        },
                        enabled = ocupado || (!reading && pendentes.isEmpty() && (texto.isNotBlank() || attachment.isNotEmpty())),
                        modifier = Modifier.semantics { contentDescription = if (ocupado) "Interromper" else "Enviar mensagem" }
                    ) { Text(if (ocupado) "Interromper" else "enviar") }
                }
            }
        }
    }
}

@Composable
private fun Bolha(m: Mensagem, restaurarFoto: (() -> Unit)?) {
    val usuario = m.autor == "usuario"
    val bg = if (usuario) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (usuario) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = if (usuario) Arrangement.End else Arrangement.Start
    ) {
        Surface(color = bg, shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(12.dp).fillMaxWidth(0.85f)) {
                Text(m.texto, style = MaterialTheme.typography.bodyLarge, color = fg)
                m.anexos.forEach { a ->
                    if (a.mime.startsWith("image/")) PreviaImagem(a, null, "Fotografia anexada: ${a.nome}")
                    Text(
                        "📎 ${a.nome}",
                        style = MaterialTheme.typography.labelMedium,
                        color = fg
                    )
                }
                m.arquivo?.let { arquivo ->
                    if (arquivo.mime.startsWith("image/")) {
                        PreviaImagem(null, arquivo, "Prévia da fotografia editada")
                        if (restaurarFoto != null) OutlinedButton(onClick = restaurarFoto) { Text("Voltar à foto original") }
                    }
                    AcoesArquivo(arquivo)
                }
                if (m.erro) {
                    Text(
                        "falha",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    OutlinedButton(
                        onClick = {
                            val d = br.drael.hugo.core.diag.Diagnostico.texto(ctx)
                            val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
                                as android.content.ClipboardManager
                            cm.setPrimaryClip(android.content.ClipData.newPlainText("diagnóstico", d))
                        },
                        modifier = Modifier.fillMaxWidth().height(56.dp)
                    ) { Text("Copiar diagnóstico", style = MaterialTheme.typography.bodyLarge) }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Modo Programação
// ---------------------------------------------------------------------------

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
        OutlinedButton(enabled = !ocupado && descricao.isNotBlank(), onClick = {
            core.chat.enviar("Ajude com esta tarefa de programação: " + descricao)
        }) { Text("Consultar no Chat") }
        val mensagens by core.chat.mensagens.collectAsState(initial = emptyList())
        mensagens.lastOrNull()?.takeIf { it.autor == "assistente" }?.let { Text(it.texto, maxLines = 8) }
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

// ---------------------------------------------------------------------------
// Autodesenvolvimento
// ---------------------------------------------------------------------------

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

// ---------------------------------------------------------------------------
// Memória
// ---------------------------------------------------------------------------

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

// ---------------------------------------------------------------------------
// Central de Tarefas
// ---------------------------------------------------------------------------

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

// ---------------------------------------------------------------------------
// Configurações
// ---------------------------------------------------------------------------

@Composable
fun ConfigPane(core: HugoCore, settings: SettingsStore) {
    val progresso by core.models.progresso.collectAsState()
    var modeloAberto by remember { mutableStateOf<ModelDef?>(null) }
    var msg by remember { mutableStateOf("") }
    var srv by remember { mutableStateOf(core.github.servidor) }
    var repo by remember { mutableStateOf(core.github.repoProprio) }
    var token by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    var temaEscuro by remember { mutableStateOf(settings.temaEscuro) }
    var altoContraste by remember { mutableStateOf(settings.altoContraste) }
    var escalaTexto by remember { mutableStateOf(settings.escalaTexto) }
    var tamanhoElementos by remember { mutableStateOf(settings.tamanhoElementos) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ProviderPane(core, settings)

        Text("Acessibilidade", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Tema escuro", modifier = Modifier.weight(1f))
            Switch(checked = temaEscuro, onCheckedChange = { temaEscuro = it; settings.temaEscuro = it })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Alto contraste", modifier = Modifier.weight(1f))
            Switch(checked = altoContraste, onCheckedChange = { altoContraste = it; settings.altoContraste = it })
        }
        Text("Tamanho do texto: ${(escalaTexto * 100).toInt()}%")
        Slider(value = escalaTexto, onValueChange = { escalaTexto = it; settings.escalaTexto = it },
            valueRange = 0.8f..1.6f)
        Text("Tamanho dos botões: ${(tamanhoElementos * 100).toInt()}%")
        Slider(value = tamanhoElementos, onValueChange = { tamanhoElementos = it; settings.tamanhoElementos = it },
            valueRange = 0.9f..1.5f)

        Text("Hardware detectado automaticamente", style = MaterialTheme.typography.titleMedium)
        Text(core.probe.resumoTexto(), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(onClick = {
            scope.launch(Dispatchers.IO) { core.probe.coletarERegistrar() }
        }) { Text("recapturar telemetria") }

        Text("Integração GitHub", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(value = token, onValueChange = { token = it }, singleLine = true,
            label = { Text("token PAT (escopo repo)") })
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = {
                scope.launch(Dispatchers.IO) { msg = core.github.conectar(token.trim()); token = "" }
            }) { Text("conectar") }
            OutlinedButton(onClick = {
                scope.launch(Dispatchers.IO) {
                    msg = core.github.listarRepos().take(15).joinToString("\n")
                }
            }) { Text("listar repositórios") }
        }
        core.github.usuarioAtual()?.let { Text("usuário: $it", style = MaterialTheme.typography.bodyMedium) }
        OutlinedTextField(value = repo, onValueChange = { repo = it }, singleLine = true,
            label = { Text("repositório do Hugo AI (owner/repo)") })
        OutlinedTextField(value = srv, onValueChange = { srv = it }, singleLine = true,
            label = { Text("servidor api-gateway (https://vps:porta)") })
        Button(onClick = {
            core.github.repoProprio = repo
            core.github.servidor = srv
            msg = "configuração salva"
        }) { Text("salvar GitHub") }

        if (msg.isNotBlank()) Text(msg, style = MaterialTheme.typography.bodySmall)

        Text("Modelos locais (download retomável)", style = MaterialTheme.typography.titleMedium)
        Text(
            "O download abre uma janela grande com o percentual, a velocidade e o tempo restante, " +
                "e continua em segundo plano se você minimizar.",
            style = MaterialTheme.typography.bodySmall
        )
        core.models.catalogo.forEach { m ->
            val est = core.models.estados[m.id]
            val prog = progresso[m.id]
            Column(Modifier.padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${m.nome} [${m.classe}]", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "${fmtBytes(m.bytesEstimados)} · ${est?.mensagem ?: "?"}",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                    OutlinedButton(
                        enabled = prog?.iniciado != true || prog?.concluido == true || prog?.erro?.isNotBlank() == true,
                        onClick = { modeloAberto = m; core.models.baixar(m) { ok, motivo ->
                            msg = if (ok) "download concluído e verificado" else "falhou: $motivo"
                            if (ok) {
                                // Ativa automaticamente, sem exigir nada do usuário.
                                core.models.prepararEAtivar(m.id)
                            }
                        } }
                    ) { Text("baixar") }
                }
            }
        }
    }

    // Janela de download acessível (abre automaticamente ao iniciar qualquer download).
    modeloAberto?.let { m ->
        val p = progresso[m.id]
        if (p != null) {
            JanelaDownload(
                modelo = m,
                p = p,
                aoMinimizar = { modeloAberto = null },
                aoPausar = { core.models.pausar(m.id) },
                aoRetomar = {
                    if (p.erro.isNotBlank()) { core.models.limparProgresso(m.id); core.models.baixar(m) }
                    else core.models.retomar(m.id)
                },
                aoCancelar = { core.models.cancelar(m.id) },
                aoFechar = { modeloAberto = null }
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Placeholder para módulos em etapas futuras
// ---------------------------------------------------------------------------

@Composable
private fun Placeholder(nome: String) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("$nome", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            "Entrada do módulo disponível. Implementação completa nas próximas etapas do ROADMAP " +
                "(Assistente: etapa 5 · Estúdio Criativo: etapa 6 · Inteligência Musical: etapa 6). " +
                "O estado detalhado está em PROJECT_STATE.md.",
            style = MaterialTheme.typography.bodyLarge
        )
    }
}
