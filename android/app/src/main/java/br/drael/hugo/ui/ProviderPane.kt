package br.drael.hugo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import br.drael.hugo.core.HugoCore
import br.drael.hugo.core.engine.ProviderRegistry.ProvedorConfig
import br.drael.hugo.core.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ProviderPane(core: HugoCore, settings: SettingsStore) {
    val registry = core.providers
    var entries by remember { mutableStateOf(registry.todos()) }
    var selected by remember { mutableStateOf("") }
    val mode by settings.processamento.collectAsState()
    var history by remember { mutableStateOf(settings.compartilharHistorico) }
    val scope = rememberCoroutineScope()
    Text("Provedores de inteligência artificial", style = MaterialTheme.typography.titleLarge)
    Text("Somente modelos gratuitos. Saldo restante desconhecido.")
    OutlinedButton(onClick = { history = !history; settings.compartilharHistorico = history }) {
        Text("Compartilhar histórico recente: " + if (history) "sim" else "não")
    }
    for (id in listOf("automatico","local","remoto")) {
        OutlinedButton(onClick = { settings.modoProcessamento = id }) {
            Text(settings.rotuloProcessamento(id) + if (mode == id) " selecionado" else "")
        }
    }
    val builtin = registry.catalogo.filter { it.id in setOf("omniroute","gemini","gemini-openai","openrouter","cloudflare","groq","cerebras","nvidia","mistral","huggingface") }
    val choices = builtin.map { it.id to it.nome } + entries.filter { e -> builtin.none { it.id == e.id } }.map { it.id to it.nome }
    choices.forEach { (id,name) -> OutlinedButton(onClick = { selected = id }) { Text(name) } }
    OutlinedButton(onClick = { selected = "custom-" + java.util.UUID.randomUUID() }) { Text("Adicionar provedor personalizado") }
    var todosStatus by remember { mutableStateOf("") }
    var testandoTodos by remember { mutableStateOf(false) }
    OutlinedButton(enabled = !testandoTodos && entries.isNotEmpty(), onClick = {
        testandoTodos = true
        todosStatus = "Consultando catálogos."
        val cadastrados = entries.toList()
        scope.launch {
            try {
                todosStatus = withContext(Dispatchers.IO) {
                    kotlinx.coroutines.coroutineScope {
                        cadastrados.map { provedor ->
                            async { provedor.nome + ": " + registry.verificar(provedor).descricao }
                        }.awaitAll().joinToString("\n\n")
                    }
                }
            } finally { testandoTodos = false }
        }
    }) { Text("Testar todos os provedores") }
    if (todosStatus.isNotBlank()) {
        Text(todosStatus, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        OutlinedButton(onClick = { core.voice.falar(todosStatus) }) { Text("Ler resultados dos provedores") }
    }
    if (selected.isEmpty()) return
    key(selected) {
        val preset = builtin.find { it.id == selected }
        val old = entries.find { it.id == selected } ?: entries.firstOrNull { registry.normalize(it).id == selected }
        var name by remember { mutableStateOf(old?.nome ?: preset?.nome ?: "Personalizado") }
        var address by remember { mutableStateOf(old?.url ?: preset?.urlBase.orEmpty()) }
        var account by remember { mutableStateOf(address.substringAfter("/accounts/", "").substringBefore("/").replace("ACCOUNT_ID","")) }
        var secret by remember { mutableStateOf(old?.chave.orEmpty()) }
        var model by remember { mutableStateOf(old?.modelo.orEmpty()) }
        var active by remember { mutableStateOf(old?.ativo ?: true) }
        var status by remember { mutableStateOf("Conexão ainda não testada") }
        var models by remember { mutableStateOf(emptyList<String>()) }
        var busy by remember { mutableStateOf(false) }
        fun entry() = ProvedorConfig(selected, name.trim(),
            if (selected == "cloudflare") "https://api.cloudflare.com/client/v4/accounts/" + account.trim() + "/ai" else address.trim(),
            model.trim(), secret.trim(), active, old?.prioridade ?: entries.size)
        fun save() {
            val next = entries.filter { it.id != selected && it.id != old?.id } + entry()
            settings.provedoresJson = registry.montarJson(next)
            entries = next
        }
        val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
        Column {
            OutlinedTextField(name, { name = it }, label = { Text("Nome do provedor") }, readOnly = preset != null)
            if (selected == "cloudflare") OutlinedTextField(account, { account = it }, label = { Text("Identificador da conta") })
            else OutlinedTextField(address, { if (address != it) secret = ""; address = it }, label = { Text("Endereço HTTPS da API") }, readOnly = preset != null && selected != "omniroute")
            OutlinedTextField(secret, { secret = it }, label = { Text("Chave da API") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation())
            OutlinedTextField(model, { model = it }, label = { Text("Modelo ou vazio para automático") })
            OutlinedButton(onClick = { active = !active }) { Text(if (active) "Ativo. Desativar" else "Desativado. Ativar") }
            Button(onClick = { status = try { save(); if (mode == "manual") settings.manual = selected; "Configuração salva" } catch (e: Exception) { "Falha no armazenamento seguro" } }) { Text("Salvar provedor") }
            OutlinedButton(onClick = { secret = ""; status = try { save(); "Chave excluída" } catch (e: Exception) { "Falha ao excluir chave" } }) { Text("Excluir chave") }
            OutlinedButton(enabled = !busy, onClick = {
                busy = true
                val p = entry()
                scope.launch {
                    try {
                        val result = withContext(Dispatchers.IO) { registry.verificar(p) }
                        models = result.modelos
                        status = result.descricao
                    } catch (e: Exception) { models = emptyList(); status = registry.diagnostic(e) }
                    finally { busy = false }
                }
            }) { Text("Testar conexão e atualizar modelos") }
            Text(status)
            OutlinedButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(
                "Hugo AI 0.1.31 · " + (preset?.nome ?: "Provedor cadastrado") + " · " + status
            )) }) { Text("Copiar diagnóstico de conexão") }
            if (registry.normalize(entry()).id == "groq") {
                Text("O Groq lista modelos sem informar o plano de cobrança. Confira a organização desta chave no painel Groq antes de liberar a geração.")
                val links = androidx.compose.ui.platform.LocalUriHandler.current
                OutlinedButton(onClick = { links.openUri("https://console.groq.com/settings/billing") }) { Text("Conferir meu plano no Groq") }
                OutlinedButton(enabled = secret.isNotBlank(), onClick = {
                    registry.confirmGroq(secret.trim())
                    status = "Plano Free confirmado por você para esta chave por 15 minutos."
                }) { Text("Verifiquei que esta chave pertence ao plano Free sem cobrança") }
            }
            OutlinedButton(onClick = { model = "" }) { Text("Escolher modelo automaticamente") }
            if (selected == "cloudflare") Text("Inferência exige comprovação do plano Workers Free pela API da conta. Sem comprovação, o envio é bloqueado.")
            if (selected == "omniroute") Text("Endereço do seu OmniRoute, ex.: http://192.168.0.10:20128/v1 (rede local) ou https://seu-servidor/v1. Use a chave criada em Dashboard → API Keys. Quando ativo, é tentado antes dos demais provedores.")
            if (selected.startsWith("custom")) Text("Catálogo compatível com OpenAI. A geração fica bloqueada enquanto o custo for desconhecido.")
            val filtered = models.filter { model.isBlank() || it.contains(model, ignoreCase = true) }
            filtered.take(12).forEach { id -> OutlinedButton(onClick = { model = id }) { Text(id) } }
        }
    }
}
