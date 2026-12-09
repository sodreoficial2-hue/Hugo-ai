package br.drael.hugo.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import br.drael.hugo.core.HugoCore
import br.drael.hugo.core.engine.ProviderRegistry.ProvedorConfig
import br.drael.hugo.core.settings.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ProviderPane(core: HugoCore, settings: SettingsStore) {
    val registry = core.providers
    var entries by remember { mutableStateOf(registry.todos()) }
    var selected by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(settings.modoProcessamento) }
    var allowed by remember { mutableStateOf(settings.permiteNuvem) }
    var history by remember { mutableStateOf(settings.compartilharHistorico) }
    var pedirAutorizacao by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Text("Provedores de inteligência artificial", style = MaterialTheme.typography.titleLarge)
    Text("Somente modelos gratuitos. Saldo restante desconhecido.")
    OutlinedButton(onClick = { allowed = !allowed; settings.permiteNuvem = allowed }) {
        Text("Enviar pedidos e anexos selecionados à nuvem: " + if (allowed) "permitido" else "bloqueado")
    }
    OutlinedButton(onClick = { history = !history; settings.compartilharHistorico = history }) {
        Text("Compartilhar histórico recente: " + if (history) "sim" else "não")
    }
    for ((id, label) in mapOf("automatico" to "Automático", "local" to "Somente local", "remoto" to "Somente nuvem", "manual" to "Manual", "economia" to "Economia máxima")) {
        OutlinedButton(onClick = {
            mode = id
            settings.modoProcessamento = id
            // "Somente nuvem" exige autorização explícita de envio externo.
            // Se ainda não autorizada, pede confirmação acessível imediatamente.
            if (id == "remoto" && !allowed) pedirAutorizacao = true
        }) {
            Text(label + if (mode == id) " selecionado" else "")
        }
    }
    val builtin = registry.catalogo.filter { it.id in setOf("gemini","gemini-openai","openrouter","cloudflare","groq","cerebras","nvidia","mistral","huggingface") }
    val choices = builtin.map { it.id to it.nome } + entries.filter { e -> builtin.none { it.id == e.id } }.map { it.id to it.nome }
    choices.forEach { (id,name) -> OutlinedButton(onClick = { selected = id }) { Text(name) } }
    OutlinedButton(onClick = { selected = "custom-" + java.util.UUID.randomUUID() }) { Text("Adicionar provedor personalizado") }
    if (pedirAutorizacao) {
        AlertDialog(
            onDismissRequest = { pedirAutorizacao = false },
            title = { Text("Autorizar processamento em nuvem") },
            text = {
                Text(
                    "O modo \"Somente nuvem\" envia suas mensagens e anexos para os provedores externos " +
                        "gratuitos que você configurou. Deseja autorizar esse envio? " +
                        "Você pode revogar a qualquer momento em Configurações."
                )
            },
            confirmButton = {
                Button(onClick = {
                    allowed = true
                    settings.permiteNuvem = true
                    pedirAutorizacao = false
                }) { Text("Autorizar") }
            },
            dismissButton = {
                OutlinedButton(onClick = { pedirAutorizacao = false }) { Text("Agora não") }
            }
        )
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
            else OutlinedTextField(address, { if (address != it) secret = ""; address = it }, label = { Text("Endereço HTTPS da API") }, readOnly = preset != null)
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
                        val result = withContext(Dispatchers.IO) { registry.modelos(registry.normalize(p)) to registry.estadoConta(registry.normalize(p)) }
                        models = result.first
                        status = "Catálogo acessível. Modelos encontrados: " + models.size + ". " + result.second
                    } catch (e: Exception) { models = emptyList(); status = registry.diagnostic(e) }
                    finally { busy = false }
                }
            }) { Text("Testar conexão e atualizar modelos") }
            Text(status)
            OutlinedButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(
                "Hugo AI 0.1.23 · " + (preset?.nome ?: "Provedor cadastrado") + " · " + status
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
            if (selected.startsWith("custom")) Text("Catálogo compatível com OpenAI. A geração fica bloqueada enquanto o custo for desconhecido.")
            val filtered = models.filter { model.isBlank() || it.contains(model, ignoreCase = true) }
            filtered.take(12).forEach { id -> OutlinedButton(onClick = { model = id }) { Text(id) } }
        }
    }
}
