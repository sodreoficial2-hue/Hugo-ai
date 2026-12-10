package br.drael.hugo.core.diag

import br.drael.hugo.core.Anexo
import br.drael.hugo.core.engine.ProviderRegistry
import br.drael.hugo.core.settings.SettingsStore

object EnvioDiagnostico {
    private var efetivo = "nenhuma execução"
    private var provedor = "nenhum"
    private var modelo = "nenhum"
    private var anexos = "0"
    private var conexao = "sem tentativa"
    private var http: Int? = null
    private var resultado = "nenhuma solicitação"
    private val bloqueios = mutableListOf<String>()

    private fun idSeguro(id: String) = if (id in setOf("gemini","gemini-openai","groq","openrouter","cloudflare","nvidia","mistral","cerebras","huggingface")) id else "personalizado"
    @Synchronized fun iniciar(itens: List<Anexo>) {
        efetivo = "nenhuma execução"; provedor = "nenhum"; modelo = "nenhum"
        anexos = itens.size.toString() + " " + itens.map { it.mime.substringBefore('/').takeIf { t -> t in setOf("image","audio","video","application","text") } ?: "outro" }.joinToString()
        conexao = "sem tentativa"; http = null; bloqueios.clear(); resultado = "em andamento"
    }
    @Synchronized fun tentativa(id: String) {
        provedor = idSeguro(id); modelo = "nenhum"; conexao = "consultando catálogo"; http = null
    }
    @Synchronized fun codigo(code: Int) { http = code; conexao = "resposta HTTP recebida" }
    @Synchronized fun escolhido(id: String) { modelo = id; conexao = "solicitando geração"; http = null }
    @Synchronized fun bloqueio(motivo: String) { bloqueios.add(provedor + " — " + motivo); resultado = "bloqueado ou indisponível" }
    @Synchronized fun concluido(roda: String,id: String) { efetivo = roda; modelo = id; resultado = "resposta recebida" }
    @Synchronized fun relatorio(settings: SettingsStore): String = buildString {
        appendLine("Modo selecionado: " + settings.rotuloProcessamento(settings.modoProcessamento))
        appendLine("Modo utilizado na última resposta: " + efetivo)
        appendLine("Autorização de nuvem: " + when { settings.permiteNuvem -> "concedida"; settings.modoProcessamento == "local" -> "revogada"; else -> "aguardando confirmação" })
        val cadastrados = runCatching { ProviderRegistry(settings).todos().joinToString { idSeguro(it.id) + if(it.ativo) " ativo" else " inativo" } }.getOrDefault("erro de leitura")
        appendLine("Provedores cadastrados: " + cadastrados.ifBlank { "nenhum" })
        appendLine("Provedor: " + provedor + " · modelo: " + modelo)
        appendLine("Anexos: " + anexos)
        appendLine("Conexão: " + conexao + " · HTTP: " + (http ?: "indisponível"))
        appendLine("Bloqueio: " + bloqueios.joinToString(" | ").ifBlank { "nenhum registrado" })
        appendLine("Resultado: " + resultado)
    }
}
