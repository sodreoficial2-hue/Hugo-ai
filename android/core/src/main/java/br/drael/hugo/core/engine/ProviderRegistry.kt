package br.drael.hugo.core.engine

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

    data class Resultado(val texto: String, val modelo: String, val provedor: String)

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
        Catalogo("openrouter", "OpenRouter (modelos gratuitos)", "https://openrouter.ai/api/v1",
            "meta-llama/llama-3.1-8b-instruct:free", true, "Roteia vários modelos; modelos :free sem custo."),
        Catalogo("groq", "Groq", "https://api.groq.com/openai/v1",
            "llama-3.3-70b-versatile", true, "Inferência muito rápida (LPU); cota gratuita generosa."),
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

    fun configurados(): List<ProvedorConfig> {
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
        return out.filter { it.ativo && it.url.isNotBlank() }.sortedBy { it.prioridade }
    }

    /** Tenta cada provedor em ordem; retorna o primeiro sucesso. Lança se todos falharem. */
    fun completar(
        prompt: String,
        contexto: List<String>,
        historico: List<Pair<String, String>>
    ): Resultado {
        val provedores = configurados()
        if (provedores.isEmpty()) throw Exception("nenhum provedor remoto configurado e ativo")
        val erros = mutableListOf<String>()
        for (p in provedores) {
            try {
                val r = RemoteProvider.chamar(p.url, p.chave, p.modelo, prompt, contexto, historico)
                return Resultado(r.texto, r.modelo, p.nome)
            } catch (e: Exception) {
                erros += "${p.nome}: ${e.message}"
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
