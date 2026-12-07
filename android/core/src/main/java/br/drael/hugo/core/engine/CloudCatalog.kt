package br.drael.hugo.core.engine

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import javax.net.ssl.HttpsURLConnection

internal data class CloudModel(val id: String, val inputs: Set<String>, val free: Boolean, val outputs: Set<String> = setOf("text"))

internal object CloudCatalog {
    private fun strings(a: JSONArray?): Set<String> =
        (0 until (a?.length() ?: 0)).map { a!!.getString(it) }.toSet()

    internal fun zeroPrice(id: String, prices: Map<String,String>): Boolean =
        id.endsWith(":free") && "prompt" in prices && "completion" in prices &&
            prices.values.all { it.toBigDecimalOrNull()?.signum() == 0 }

    // Gemma 4: free input/output, no paid tier in the Google pricing sheet reviewed 2026-12-07.
    // Expire the snapshot instead of silently trusting old prices indefinitely.
    internal fun freeGemma(id: String, now: Long = System.currentTimeMillis()) =
        id in setOf("gemma-4-31b-it", "gemma-4-26b-a4b-it") &&
            now in 1796601600000L until 1798761600000L

    /**
     * Modelos do Gemini com nível gratuito na API (sujeitos a limite de requisições
     * por minuto/dia). Só estes podem ser usados sem risco de cobrança automática.
     */
    internal fun freeGemini(id: String) =
        id in setOf("gemini-2.5-flash", "gemini-2.5-flash-lite")

    fun outputType(prompt: String): String {
        val command = prompt.trim().lowercase()
        if (Regex("""^(gere|gerar|crie|criar|desenhe|produza|edite|editar)\b.{0,35}\b(imagem|foto|ilustração|desenho)\b""").containsMatchIn(command)) return "image"
        if (Regex("""^(gere|gerar|crie|criar|produza)\b.{0,35}\b(vídeo|video)\b""").containsMatchIn(command)) return "video"
        return "text"
    }

    fun inputType(mime: String?): String = when {
        mime == null -> "text"
        mime.startsWith("image/") -> "image"
        mime.startsWith("audio/") -> "audio"
        mime.startsWith("video/") -> "video"
        mime == "application/pdf" -> "file"
        else -> error("Formato de anexo incompatível.")
    }

    fun base(id: String, address: String): String {
        val uri = URI(address.trim().trimEnd('/').removeSuffix("/chat/completions"))
        require(uri.scheme == "https" && uri.host != null && uri.userInfo == null &&
            uri.query == null && uri.fragment == null) { "Configure um endereço HTTPS válido." }
        when (id) {
            "openrouter" -> require(uri.toString() == "https://openrouter.ai/api/v1")
            "gemini" -> require(uri.toString() == "https://generativelanguage.googleapis.com/v1beta")
            "gemini-openai" -> require(uri.toString() == "https://generativelanguage.googleapis.com/v1beta/openai")
            "cloudflare" -> require(Regex("https://api[.]cloudflare[.]com/client/v4/accounts/[a-fA-F0-9]{32}/ai(?:/v1)?").matches(uri.toString()))
        }
        return uri.toString()
    }

    // An account name or a zone's Free plan does not establish Workers pricing.
    private fun workersFree(root: String, key: String): Boolean {
        val account = root.substringBefore("/ai")
        val conn = URI(account + "/subscriptions").toURL().openConnection() as HttpsURLConnection
        return try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("Authorization","Bearer " + key)
            if (conn.responseCode != 200) return false
            val data = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val rows = data.optJSONArray("result") ?: return false
            if (!data.optBoolean("success") || rows.length() != 1) return false
            val info = data.optJSONObject("result_info")
            if (info != null && (info.optInt("total_pages",1) > 1 || info.optInt("total_count",1) != 1)) return false
            val row = rows.getJSONObject(0)
            val plan = row.optJSONObject("rate_plan") ?: return false
            plan.optString("scope") == "account" && plan.optString("public_name").equals("Workers Free", true) &&
                row.optString("price").toBigDecimalOrNull()?.signum() == 0 &&
                !plan.optBoolean("externally_managed",true)
        } catch (e: Exception) { false }
        finally { conn.disconnect() }
    }

    fun accountStatus(p: ProviderRegistry.ProvedorConfig): String {
        if (p.id == "gemini" || p.id == "gemini-openai") {
            // Teste real e acessível: consulta o catálogo com a chave informada.
            // Nunca devolve nem registra a chave.
            check(p.chave.isNotBlank()) { "Cadastre a chave do Google Gemini." }
            val modelos = list(p, verifyAccount = true).filter { it.free }
            check(modelos.isNotEmpty()) {
                "A chave não foi aceita ou não há modelo gratuito disponível nesta conta."
            }
            return "Chave válida. Modelos gratuitos disponíveis: " +
                modelos.take(4).joinToString { it.id }
        }
        if (p.id != "openrouter") return "Franquia restante desconhecida."
        check(p.chave.isNotBlank()) { "Cadastre a chave do OpenRouter." }
        val conn = URI(base(p.id,p.url) + "/key").toURL().openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("Authorization","Bearer " + p.chave)
            check(conn.responseCode == 200) { "Chave não validada." }
            val data = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).getJSONObject("data")
            val usage = data.optDouble("usage_daily",Double.NaN)
            return if (usage.isFinite()) "Chave válida. Consumo diário informado: US$ " + usage +
                ". Franquia gratuita restante desconhecida." else "Chave válida. Franquia restante desconhecida."
        } finally { conn.disconnect() }
    }

    fun list(p: ProviderRegistry.ProvedorConfig, verifyAccount: Boolean = false): List<CloudModel> {
        val root = base(p.id, p.url)
        val url = when (p.id) {
            "cloudflare" -> root.removeSuffix("/v1") + "/models/search?per_page=100"
            "gemini" -> root + "/models?pageSize=1000"
            else -> root + "/models"
        }
        val conn = URI(url).toURL().openConnection() as HttpsURLConnection
        return try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 8000
            conn.readTimeout = 12000
            if (p.chave.isNotBlank()) {
                if (p.id == "gemini") conn.setRequestProperty("x-goog-api-key", p.chave)
                else conn.setRequestProperty("Authorization", "Bearer " + p.chave)
            }
            check(conn.responseCode in 200..299) { "Catálogo HTTP " + conn.responseCode }
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val rows = json.getJSONArray(when(p.id) { "gemini" -> "models"; "cloudflare" -> "result"; else -> "data" })
            val freeWorkers = p.id == "cloudflare" && verifyAccount && workersFree(root,p.chave)
            (0 until rows.length()).map { i ->
                val row = rows.getJSONObject(i)
                val id = if (p.id == "gemini" || p.id == "cloudflare") row.getString("name").removePrefix("models/") else row.getString("id")
                val price = row.optJSONObject("pricing")
                val free = p.id == "openrouter" && price != null &&
                    zeroPrice(id, price.keys().asSequence().associateWith { price.optString(it) })
                if (p.id == "gemini") CloudModel(id, setOf("text","image"),
                    freeGemma(id) && "generateContent" in strings(row.optJSONArray("supportedGenerationMethods")))
                else if (p.id == "gemini-openai") CloudModel(id, setOf("text","image"), freeGemini(id))
                else if (p.id == "cloudflare") {
                    val task = row.optJSONObject("task")?.optString("name").orEmpty()
                    val inputs = when {
                        task.equals("Text Generation", true) -> setOf("text")
                        id == "@cf/openai/whisper" -> setOf("audio")
                        id == "@cf/black-forest-labs/flux-1-schnell" -> setOf("text")
                        else -> emptySet()
                    }
                    CloudModel(id,inputs,freeWorkers && inputs.isNotEmpty(), if (id == "@cf/black-forest-labs/flux-1-schnell") setOf("image") else setOf("text"))
                } else CloudModel(id, strings(row.optJSONObject("architecture")?.optJSONArray("input_modalities")), free, strings(row.optJSONObject("architecture")?.optJSONArray("output_modalities")))
            }
        } finally { conn.disconnect() }
    }
}

