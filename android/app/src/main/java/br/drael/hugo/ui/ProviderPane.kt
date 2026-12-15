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
    val builtin = registry.catalogo.filter { it.id in setOf("omniroute","gemini","gemini-openai","openrouter","cloudflare","groq","cerebras","nvidia","mistral","huggingface","sambanova","pollinations") }
    Text("Para cadastrar: escolha um provedor, toque em \"Abrir site para criar chave gratuita\", copie a chave no site, volte e toque em \"Colar chave, salvar e testar\". O resultado é lido em voz alta.")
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
        val links = androidx.compose.ui.platform.LocalUriHandler.current
        val id = registry.normalize(entry()).id
        val confirma = registry.exigeConfirmacao(id)
        fun colarSalvarTestar() {
            val copiada = clipboard.getText()?.text?.trim().orEmpty()
            status = when {
                copiada.isBlank() -> "A área de transferência está vazia. Copie a chave no site e toque de novo."
                selected == "cloudflare" && account.isBlank() -> "Preencha antes o identificador da conta do Cloudflare."
                else -> ""
            }
            if (status.isNotEmpty()) { core.voice.falar(status); return }
            secret = copiada
            busy = true
            status = "Salvando e testando a chave."
            scope.launch {
                status = try {
                    save()
                    if (confirma) registry.confirmar(id, copiada)
                    val r = withContext(Dispatchers.IO) { registry.verificar(entry()) }
                    models = r.modelos
                    "Chave salva. " + r.descricao
                } catch (e: Exception) { "Falha ao salvar ou testar: " + registry.diagnostic(e) }
                finally { busy = false }
                core.voice.falar(status)
            }
        }
        Column {
            preset?.let { Text(it.notas) }
            chavesGratuitas[selected]?.let { site ->
                Button(onClick = { links.openUri(site) }) { Text("Abrir site para criar chave gratuita") }
            }
            if (preset?.exigeChave != false) Button(enabled = !busy, onClick = ::colarSalvarTestar) {
                Text(if (confirma) "Colar chave, confirmar que é do plano gratuito, salvar e testar" else "Colar chave, salvar e testar")
            }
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
            Text(status, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            OutlinedButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(
                "Hugo AI 0.1.32 · " + (preset?.nome ?: "Provedor cadastrado") + " · " + status
            )) }) { Text("Copiar diagnóstico de conexão") }
            if (confirma) {
                Text("Este provedor não informa o preço pela API. Use só chave de conta gratuita, sem cartão cadastrado; a confirmação fica salva para esta chave.")
                OutlinedButton(enabled = secret.isNotBlank(), onClick = {
                    status = runCatching { registry.confirmar(id, secret.trim()); "Plano gratuito confirmado para esta chave." }
                        .getOrElse { "Falha no armazenamento seguro" }
                }) { Text("Confirmo que esta chave é de plano gratuito, sem cobrança") }
            }
            OutlinedButton(onClick = { model = "" }) { Text("Escolher modelo automaticamente") }
            if (selected == "cloudflare") Text("O identificador da conta aparece no painel do Cloudflare, em Workers AI. Crie o token com o modelo \"Workers AI\". O Cloudflare gera e edita imagens.")
            if (selected == "omniroute") Text("Endereço do seu OmniRoute, ex.: http://192.168.0.10:20128/v1 (rede local) ou https://seu-servidor/v1. Use a chave criada em Dashboard → API Keys. Quando ativo, responde primeiro às conversas; imagens, programação e anexos vão antes para as IAs especializadas.")
            if (selected.startsWith("custom")) Text("Catálogo compatível com OpenAI. A geração fica bloqueada enquanto o custo for desconhecido.")
            val filtered = models.filter { model.isBlank() || it.contains(model, ignoreCase = true) }
            filtered.take(12).forEach { id -> OutlinedButton(onClick = { model = id }) { Text(id) } }
        }
    }
}

/** Páginas oficiais onde se cria a chave gratuita de cada provedor. */
private val chavesGratuitas = mapOf(
    "gemini" to "https://aistudio.google.com/apikey",
    "gemini-openai" to "https://aistudio.google.com/apikey",
    "openrouter" to "https://openrouter.ai/settings/keys",
    "groq" to "https://console.groq.com/keys",
    "cerebras" to "https://cloud.cerebras.ai",
    "nvidia" to "https://build.nvidia.com/settings/api-keys",
    "mistral" to "https://console.mistral.ai/api-keys",
    "huggingface" to "https://huggingface.co/settings/tokens",
    "sambanova" to "https://cloud.sambanova.ai/apis",
    "cloudflare" to "https://dash.cloudflare.com/profile/api-tokens",
)
