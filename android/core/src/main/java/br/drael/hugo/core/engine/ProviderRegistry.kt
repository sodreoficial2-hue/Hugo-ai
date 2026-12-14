package br.drael.hugo.core.engine

import br.drael.hugo.core.diag.EnvioDiagnostico
import br.drael.hugo.core.Anexo
import br.drael.hugo.core.settings.SettingsStore
import org.json.JSONArray
import org.json.JSONObject

/**
 * Rede de inteligências artificiais gratuitas (Motor 2).
 *
 * Mantém um catálogo de provedores conhecidos com modalidades gratuitas e um
 * mecanismo de failover: tenta cada provedor configurado em ordem de prioridade
 * e, em falha/limite/indisponibilidade, passa automaticamente ao próximo.
 * Política de custo zero: só usa provedores que o usuário configurou e ativou.
 */
class ProviderRegistry(private val settings: SettingsStore) {

    data class Resultado(val texto: String, val modelo: String, val provedor: String, val image: String? = null)

    data class ProvedorConfig(
        val id: String,
        val nome: String,
        val url: String,
        val modelo: String,
        val chave: String,
        val ativo: Boolean,
        val prioridade: Int
    )

    /** Catálogo de provedores gratuitos conhecidos (para o assistente de configuração). */
    data class Catalogo(
        val id: String, val nome: String, val urlBase: String,
        val modeloPadrao: String, val exigeChave: Boolean, val notas: String
    )

    val catalogo = listOf(
        Catalogo("gemini", "Google Gemini", "https://generativelanguage.googleapis.com/v1beta", "", true, "Catálogo nativo do Gemini."),
        Catalogo("gemini-openai", "Google Gemini (compatível com OpenAI)", "https://generativelanguage.googleapis.com/v1beta/openai",
            "gemini-2.5-flash", true, "Mesma chave do Gemini; endpoint /openai. Nível gratuito com limite de requisições."),
        Catalogo("openrouter", "OpenRouter (modelos gratuitos)", "https://openrouter.ai/api/v1",
            "meta-llama/llama-3.1-8b-instruct:free", true, "Roteia vários modelos; modelos :free sem custo."),
        Catalogo("groq", "Groq", "https://api.groq.com/openai/v1",
            "llama-3.3-70b-versatile", true, "Inferência muito rápida (LPU); cota gratuita generosa."),
        Catalogo("huggingface","Hugging Face","https://router.huggingface.co/v1","",true,"Franquia dependente da conta."),
        Catalogo("sambanova", "SambaNova", "https://api.sambanova.ai/v1",
            "Meta-Llama-3.1-8B-Instruct", true, "Cota gratuita de teste."),
        Catalogo("cerebras", "Cerebras", "https://api.cerebras.ai/v1",
            "llama-3.3-70b", true, "Inferência rápida; cota gratuita."),
        Catalogo("nvidia", "NVIDIA NIM", "https://integrate.api.nvidia.com/v1",
            "meta/llama-3.1-8b-instruct", true, "Créditos experimentais gratuitos."),
        Catalogo("mistral", "Mistral AI", "https://api.mistral.ai/v1",
            "mistral-small-latest", true, "Cota gratuita para experimentação."),
        Catalogo("together", "Together AI", "https://api.together.xyz/v1",
            "meta-llama/Llama-3.3-70B-Instruct-Turbo", true, "Cota gratuita de teste."),
        Catalogo("fireworks", "Fireworks AI", "https://api.fireworks.ai/inference/v1",
            "accounts/fireworks/models/llama-v3p1-8b-instruct", true, "Cota gratuita."),
        Catalogo("cloudflare", "Cloudflare Workers AI", "https://api.cloudflare.com/client/v4/accounts/ACCOUNT_ID/ai/v1/chat/completions",
            "@cf/meta/llama-3.1-8b-instruct", true, "Exige Account ID + token; cota gratuita diária."),
    )

    fun todos(): List<ProvedorConfig> {
        val raw = settings.provedoresJson
        if (raw.isBlank()) {
            // Fallback legado: provedor único (configuração da v0.1.3+).
            return if (settings.provedorUrl.isNotBlank() && settings.provedorModelo.isNotBlank())
                listOf(
                    ProvedorConfig(
                        "custom", "Personalizado", settings.provedorUrl,
                        settings.provedorModelo, settings.provedorChave, true, 0
                    )
                )
            else emptyList()
        }
        val arr = JSONArray(raw)
        val out = mutableListOf<ProvedorConfig>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            out += ProvedorConfig(
                o.optString("id"), o.optString("nome"),
                o.optString("url"), o.optString("modelo"),
                o.optString("chave"), o.optBoolean("ativo", true),
                o.optInt("prioridade", i)
            )
        }
        return out.sortedBy { it.prioridade }
    }

    private val cooldown = java.util.concurrent.ConcurrentHashMap<String,Long>()

    private var verifiedKey = ""
    private var verifiedUntil = 0L
    @Synchronized fun confirmGroq(key: String) {
        verifiedKey = key
        verifiedUntil = android.os.SystemClock.elapsedRealtime() + 15 * 60_000L
    }
    @Synchronized private fun verified(p: ProvedorConfig) = p.id == "groq" && p.chave.isNotBlank() &&
        p.chave == verifiedKey && android.os.SystemClock.elapsedRealtime() < verifiedUntil
    fun normalize(p: ProvedorConfig): ProvedorConfig {
        val id = CloudCatalog.known(p.url) ?: return p
        if (!p.id.startsWith("custom") && p.id != id) return p
        return p.copy(id = id, nome = catalogo.first { it.id == id }.nome, url = CloudCatalog.compatible.getValue(id))
    }
    fun diagnostic(e: Exception) = CloudCatalog.diagnostic(e)
    fun configurados() = todos().filter { it.ativo && it.url.isNotBlank() }
    fun estadoConta(p: ProvedorConfig) = CloudCatalog.accountStatus(p)
    fun modelos(p: ProvedorConfig) = CloudCatalog.list(p).map { it.id }

    /** Tenta cada provedor em ordem; retorna o primeiro sucesso. Lança se todos falharem. */
    fun completar(
        prompt: String,
        contexto: List<String>,
        historico: List<Pair<String, String>>,
        anexos: List<Anexo> = emptyList(),
        cancelado: () -> Boolean = { false },
        output: String = CloudCatalog.outputType(prompt),
        parcial: (String) -> Unit = {}
    ): Resultado {
        val provedores = configurados().filter { settings.modoProcessamento != "manual" || it.id == settings.manual }
        if (provedores.isEmpty()) {
            EnvioDiagnostico.bloqueio("Nenhum provedor ativo")
            error("Nenhum provedor remoto configurado e ativo")
        }
        val erros = mutableListOf<String>()
        for (entry in provedores.take(8)) {
            val p = normalize(entry)
            EnvioDiagnostico.tentativa(p.id)
            if ((cooldown[p.id] ?: 0L) > android.os.SystemClock.elapsedRealtime()) {
                EnvioDiagnostico.bloqueio("Limite do provedor; aguarde")
                erros += p.nome + ": aguarde o limite de requisições"
                continue
            }
            try {
                check(!cancelado()) { "Interrompido" }
                check(settings.permiteNuvem) { "Envio à nuvem desativado" }
                check(p.id in CloudCatalog.compatible || p.id in setOf("gemini","gemini-openai","openrouter","cloudflare")) { "Custo da conta desconhecido. Inferência bloqueada." }
                val tipos = if (anexos.isEmpty()) setOf("text") else anexos.map { CloudCatalog.inputType(it.mime) }.toSet()
                if (p.id == "cloudflare" && anexos.size > (if (output == "image") 4 else 1)) error("Modelo incompatível com múltiplos anexos")
                val catalog = CloudCatalog.list(p, verifyAccount = true)
                if (output != "image" && p.modelo.isNotBlank() && catalog.none { it.id == p.modelo }) error("Modelo indisponível neste catálogo.")
                if (catalog.none { it.free } && !verified(p)) error("Conexão disponível. Custo zero não confirmado para esta conta.")
                val modelos = catalog.filter { (it.free || verified(p)) && it.inputs.containsAll(tipos) && output in it.outputs }
                    .sortedByDescending { model ->
                        val coding = Regex("código|programação|kotlin|python|depur", RegexOption.IGNORE_CASE).containsMatchIn(prompt)
                        when {
                            coding && model.id.contains("coder", true) -> 3
                            p.id == "groq" && model.id == (if (coding || prompt.length > 500) "openai/gpt-oss-120b" else "openai/gpt-oss-20b") -> 4
                            prompt.length > 700 && model.id.contains("reason", true) -> 2
                            else -> 0
                        }
                    }
                val modelo = modelos.firstOrNull { p.modelo.isBlank() || it.id == p.modelo }
                    ?: modelos.firstOrNull { (anexos.isNotEmpty() || output == "image") && settings.modoProcessamento != "manual" }
                    ?: error("Nenhum modelo gratuito compatível")
                check(!cancelado()) { "Interrompido" }
                check(settings.permiteNuvem) { "Envio à nuvem desativado" }
                EnvioDiagnostico.escolhido(modelo.id)
                val r = when (p.id) {
                    "gemini" -> RemoteProvider.gemini(p, modelo.id, prompt, historico, anexos, cancelado, parcial)
                    "cloudflare" -> RemoteProvider.workers(p, modelo.id, prompt, historico, anexos, cancelado)
                    else -> RemoteProvider.chamar(p.url, p.chave, modelo.id, prompt, contexto, historico, anexos, cancelado, parcial, output, groqVerified = verified(p))
                }
                check(!cancelado()) { "Interrompido" }
                return Resultado(r.texto, r.modelo, p.nome, r.image)
            } catch (e: Exception) {
                if (cancelado()) throw kotlinx.coroutines.CancellationException()
                val seguro = when (e) {
                    is CloudCatalog.HttpFailure, is java.io.IOException -> diagnostic(e)
                    else -> e.message?.takeIf { it in setOf("Interrompido","Envio à nuvem desativado","Modelo incompatível com múltiplos anexos","Custo da conta desconhecido. Inferência bloqueada.","Modelo indisponível neste catálogo.","Conexão disponível. Custo zero não confirmado para esta conta.","Nenhum modelo gratuito compatível") } ?: "Falha no protocolo do provedor"
                }
                EnvioDiagnostico.bloqueio(seguro)
                if (e.message?.contains("429") == true) cooldown[p.id] = android.os.SystemClock.elapsedRealtime() + 60000L
                erros += seguro
            }
        }
        throw Exception("todos os provedores falharam — " + erros.joinToString(" | "))
    }

    /** Helper para o assistente de configuração: monta o JSON de um provedor novo. */
    fun montarJson(provedores: List<ProvedorConfig>): String {
        val arr = JSONArray()
        provedores.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id).put("nome", p.nome)
                    .put("url", p.url).put("modelo", p.modelo)
                    .put("chave", p.chave).put("ativo", p.ativo)
                    .put("prioridade", p.prioridade)
            )
        }
        return arr.toString()
    }
}


