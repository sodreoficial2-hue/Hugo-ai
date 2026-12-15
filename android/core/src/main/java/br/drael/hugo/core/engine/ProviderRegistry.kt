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
        Catalogo("omniroute", "OmniRoute (roteador próprio)", "http://192.168.0.10:20128/v1", "auto", true,
            "Servidor OmniRoute do dono; prioridade nas conversas, reserva para programação e anexos, fora de imagens."),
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
        Catalogo("pollinations", "Pollinations (imagens, sem chave)", "https://image.pollinations.ai", "", false,
            "Já cadastrado. Gera imagens a partir de texto sem conta; um pedido a cada 45 segundos, com logotipo pequeno."),
    )

    /** Não exige chave, então já vem cadastrado e ativo (o dono pode desativar). */
    private val pollinations = ProvedorConfig("pollinations", "Pollinations (imagens, sem chave)",
        "https://image.pollinations.ai", "", "", true, 1000)

    fun todos(): List<ProvedorConfig> = cadastrados().let { lista ->
        if (lista.any { it.id == "pollinations" }) lista else lista + pollinations
    }

    private fun cadastrados(): List<ProvedorConfig> {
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

    /** Provedores cujo catálogo não informa preço: o dono confirma uma vez que a chave é de plano gratuito. */
    fun exigeConfirmacao(id: String) = id == "cloudflare" || id in CloudCatalog.compatible
    fun confirmar(id: String, key: String) = settings.confirmarPlanoGratuito(id, CloudCatalog.chave(key))
    private fun verified(p: ProvedorConfig) = exigeConfirmacao(p.id) && p.chave.isNotBlank() &&
        runCatching { CloudCatalog.chave(p.chave) }.getOrNull() == settings.planoGratuitoConfirmado(p.id)
    fun normalize(p: ProvedorConfig): ProvedorConfig {
        val id = CloudCatalog.known(p.url) ?: return p
        if (!p.id.startsWith("custom") && p.id != id) return p
        return p.copy(id = id, nome = catalogo.first { it.id == id }.nome, url = CloudCatalog.compatible.getValue(id))
    }
    fun diagnostic(e: Exception) = CloudCatalog.diagnostic(e)
    fun configurados() = todos().filter { it.ativo && it.url.isNotBlank() }
    fun estadoConta(p: ProvedorConfig) = CloudCatalog.accountStatus(p)
    data class Verificacao(val modelos: List<String>, val descricao: String)

    fun verificar(p: ProvedorConfig): Verificacao {
        var http: Int? = null
        val id = normalize(p).id
        if (id == "pollinations") return Verificacao(emptyList(), "Sem chave. Gera imagens a partir de texto, " +
            "um pedido a cada 45 segundos, com logotipo pequeno. Nenhuma inferência foi executada neste teste.")
        if (p.chave.isBlank()) return Verificacao(emptyList(), "Credencial cadastrada: não. Catálogo não consultado.")
        if (id == "omniroute") return try {
            val ids = CloudCatalog.omniModels(p) { http = it }
            Verificacao(ids, "Credencial cadastrada: sim. OmniRoute respondeu, HTTP $http. Modelos: ${ids.size}. " +
                "Custo e franquia são controlados pelo próprio OmniRoute.")
        } catch (e: Exception) {
            Verificacao(emptyList(), "OmniRoute não respondeu. " + (http?.let { "HTTP $it. " } ?: "") + diagnostic(e))
        }
        return try {
            val config = normalize(p).copy(chave = CloudCatalog.chave(p.chave))
            val catalogo = CloudCatalog.list(config, verifyAccount = config.id == "cloudflare", onStatus = { http = it }, registrar = false)
            val gratuitos = catalogo.filter { it.free || verified(config) }
            val visao = gratuitos.count { "image" in it.inputs && "text" in it.outputs }
            val geracao = gratuitos.count { "text" in it.inputs && "image" in it.outputs }
            val edicao = gratuitos.count { "image" in it.inputs && "image" in it.outputs }
            val franquia = if (id == "cloudflare") (if (gratuitos.isEmpty()) "Plano Workers Free não comprovado ou sem modelo suportado." else "Workers Free comprovado. Franquia restante desconhecida.")
                else "A franquia restante não foi confirmada."
            Verificacao(catalogo.map { it.id }, "Credencial cadastrada: sim. Catálogo consultado, HTTP $http. " +
                "Modelos: ${catalogo.size}. Gratuitos confirmados no catálogo: ${gratuitos.size}; " +
                "texto: ${gratuitos.count { "text" in it.inputs && "text" in it.outputs }}; análise visual: $visao; geração: $geracao; edição: $edicao. " +
                "$franquia Nenhuma inferência foi executada neste teste de conexão.")
        } catch (e: Exception) {
            val motivo = if (id == "groq" && e is CloudCatalog.HttpFailure && e.code == 401)
                "Groq recusou a credencial. Revise a chave do Groq; se estiver expirada ou revogada, substitua-a nas configurações."
            else diagnostic(e)
            Verificacao(emptyList(), "Credencial cadastrada: sim. Catálogo não confirmado. " +
                (http?.let { "HTTP $it. " } ?: "") + motivo)
        }
    }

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
        val coding = Regex("código|programação|programa|kotlin|python|javascript|depur|\\bbug\\b|script|\\bapp\\b|aplicativo", RegexOption.IGNORE_CASE).containsMatchIn(prompt)
        // OmniRoute só conversa: não gera imagem/vídeo e fica de reserva para programação e anexos.
        val especializado = coding || anexos.isNotEmpty()
        val provedores = configurados().filter { settings.modoProcessamento != "manual" || it.id == settings.manual }
            .filter { it.id != "pollinations" || output == "image" && anexos.isEmpty() }
            .filter { it.id != "omniroute" || output == "text" }
            .sortedBy { if (especializado) it.id == "omniroute" else it.id != "omniroute" }
        if (provedores.isEmpty()) {
            EnvioDiagnostico.bloqueio("Nenhum provedor ativo")
            error("Nenhum provedor remoto configurado e ativo")
        }
        val erros = mutableListOf<String>()
        for (entry in provedores.take(8)) {
            val pNormalizado = normalize(entry)
            EnvioDiagnostico.tentativa(pNormalizado.id)
            val p = pNormalizado
            if ((cooldown[p.id] ?: 0L) > android.os.SystemClock.elapsedRealtime()) {
                EnvioDiagnostico.bloqueio("Limite do provedor; aguarde")
                erros += p.nome + ": aguarde o limite de requisições"
                continue
            }
            try {
                check(!cancelado()) { "Interrompido" }
                check(settings.permiteNuvem) { "Envio à nuvem desativado" }
                if (p.id == "omniroute") {
                    check(p.chave.isNotBlank()) { "Credencial não cadastrada." }
                    val modelo = p.modelo.ifBlank { "auto" }
                    EnvioDiagnostico.escolhido(modelo)
                    val r = RemoteProvider.chamar(p.url, p.chave, modelo, prompt, contexto, historico, anexos, cancelado, parcial, output, omniroute = true)
                    check(!cancelado()) { "Interrompido" }
                    return Resultado(r.texto, r.modelo, p.nome, r.image)
                }
                if (p.id == "pollinations") {
                    EnvioDiagnostico.escolhido("pollinations")
                    val r = RemoteProvider.pollinations(prompt, cancelado)
                    check(!cancelado()) { "Interrompido" }
                    return Resultado(r.texto, r.modelo, p.nome, r.image)
                }
                check(p.id in CloudCatalog.compatible || p.id in setOf("gemini","gemini-openai","openrouter","cloudflare")) { "Custo da conta desconhecido. Inferência bloqueada." }
                val tipos = if (anexos.isEmpty()) setOf("text") else anexos.map { CloudCatalog.inputType(it.mime) }.toSet()
                if (p.id == "cloudflare" && anexos.size > (if (output == "image") 4 else 1)) error("Modelo incompatível com múltiplos anexos")
                check(p.chave.isNotBlank()) { "Credencial não cadastrada." }
                val pronto = p.copy(chave = CloudCatalog.chave(p.chave))
                val catalog = CloudCatalog.list(pronto, verifyAccount = true)
                val elegiveis = catalog.filter { it.free || verified(pronto) }
                val compativeis = elegiveis.count { it.inputs.containsAll(tipos) && output in it.outputs }
                EnvioDiagnostico.catalogo(output, catalog.size, elegiveis.size, compativeis)
                if (catalog.isEmpty()) throw CloudCatalog.Protocolo("Catálogo respondeu, mas não apresentou modelos.")
                if (settings.modoProcessamento == "manual" && p.modelo.isNotBlank() && catalog.none { it.id == p.modelo }) error("Modelo indisponível neste catálogo.")
                if (p.id == "cloudflare" && catalog.none { it.free } && !verified(pronto)) throw CloudCatalog.Protocolo("Cloudflare: plano Workers Free não comprovado pela API de assinaturas ou nenhum modelo suportado. Verifique o Account ID e as permissões do token.")
                if (catalog.none { it.free } && !verified(pronto)) error("Conexão disponível. Custo zero não confirmado para esta conta.")
                val modelos = catalog.filter { (it.free || verified(pronto)) && it.inputs.containsAll(tipos) && output in it.outputs }
                    .sortedByDescending { model ->
                        when {
                            coding && model.id.contains("coder", true) -> 3
                            p.id == "groq" && model.id == (if (coding || prompt.length > 500) "openai/gpt-oss-120b" else "openai/gpt-oss-20b") -> 4
                            prompt.length > 700 && model.id.contains("reason", true) -> 2
                            else -> 0
                        }
                    }
                val modelo = modelos.firstOrNull { p.modelo.isBlank() || it.id == p.modelo }
                    ?: modelos.firstOrNull { settings.modoProcessamento != "manual" }
                    ?: error("Nenhum modelo gratuito compatível")
                check(!cancelado()) { "Interrompido" }
                check(settings.permiteNuvem) { "Envio à nuvem desativado" }
                EnvioDiagnostico.escolhido(modelo.id)
                val r = when (p.id) {
                    "gemini" -> RemoteProvider.gemini(pronto, modelo.id, prompt, historico, anexos, cancelado, parcial)
                    "cloudflare" -> RemoteProvider.workers(pronto, modelo.id, prompt, historico, anexos, cancelado)
                    else -> RemoteProvider.chamar(pronto.url, pronto.chave, modelo.id, prompt, contexto, historico, anexos, cancelado, parcial, output, confirmado = verified(pronto))
                }
                check(!cancelado()) { "Interrompido" }
                return Resultado(r.texto, r.modelo, p.nome, r.image)
            } catch (e: Exception) {
                if (cancelado()) throw kotlinx.coroutines.CancellationException()
                val seguro = when (e) {
                    is CloudCatalog.HttpFailure -> if (p.id == "groq" && e.code == 401) "HTTP 401 — Groq recusou a chave cadastrada." else diagnostic(e)
                    is java.io.IOException -> diagnostic(e)
                    else -> e.message?.takeIf { it in setOf("Credencial não cadastrada.","Credencial ausente ou com caracteres inválidos.","Interrompido","Envio à nuvem desativado","Modelo incompatível com múltiplos anexos","Custo da conta desconhecido. Inferência bloqueada.","Modelo indisponível neste catálogo.","Conexão disponível. Custo zero não confirmado para esta conta.","Nenhum modelo gratuito compatível") } ?: "Falha no protocolo do provedor"
                }
                EnvioDiagnostico.bloqueio(seguro)
                // 402 é o limite por IP do Pollinations anônimo; 429 o dos demais.
                if (e is CloudCatalog.HttpFailure && e.code in setOf(402, 429)) cooldown[p.id] = android.os.SystemClock.elapsedRealtime() + 60000L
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


