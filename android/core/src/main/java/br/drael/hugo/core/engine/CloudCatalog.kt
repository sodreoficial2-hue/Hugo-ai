package br.drael.hugo.core.engine

import org.json.JSONArray
import org.json.JSONObject
import br.drael.hugo.core.ImagemHibrida
import java.net.URI
import javax.net.ssl.HttpsURLConnection

internal data class CloudModel(val id: String, val inputs: Set<String>, val free: Boolean, val outputs: Set<String> = setOf("text"))

internal object CloudCatalog {
    const val WORKERS_VISION = "@cf/meta/llama-3.2-11b-vision-instruct"

    fun chave(raw: String): String {
        val valor = raw.trim().replace(Regex("^Bearer\\s+", RegexOption.IGNORE_CASE), "").trim().trim('"', '\'').trim()
        require(valor.isNotEmpty() && valor.none { it.isWhitespace() || it.isISOControl() }) { "Credencial ausente ou com caracteres inválidos." }
        return valor
    }

    class Protocolo(val motivo: String) : java.io.IOException(motivo)
    fun erroWorkers(code: Int?): String = when (code) {
        5004 -> "Cloudflare recusou a codificação do anexo (5004)."
        5016 -> "A conta precisa aceitar os termos do Llama Vision no Cloudflare (5016)."
        else -> "Cloudflare recusou a operação" + (code?.let { " (código $it)" } ?: "") + "."
    }

    fun codigoWorkers(dados: JSONObject?): Int? = dados?.optJSONArray("errors")?.optJSONObject(0)?.optInt("code")?.takeIf {it > 0}

    private fun strings(a: JSONArray?): Set<String> =
        (0 until (a?.length() ?: 0)).map { a!!.getString(it) }.toSet()

    internal fun zeroPrice(id: String, prices: Map<String,String>): Boolean =
        (id.endsWith(":free") || id == "openrouter/free") && "prompt" in prices && "completion" in prices &&
            prices.values.all { it.toBigDecimalOrNull()?.signum() == 0 }

    // Gemma 4: free input/output, no paid tier in the Google pricing sheet reviewed 2026-12-07.
    // A fixed expiry silently switched Gemini off on 2027-01-01; Google has no paid tier to fall into.
    internal fun freeGemma(id: String, now: Long = System.currentTimeMillis()) =
        id in setOf("gemma-4-31b-it", "gemma-4-26b-a4b-it") && now >= 1796601600000L

    /**
     * Modelos do Gemini com nível gratuito na API (sujeitos a limite de requisições
     * por minuto/dia). Só estes podem ser usados sem risco de cobrança automática.
     */
    internal fun freeGemini(id: String) =
        id in setOf("gemini-2.5-flash", "gemini-2.5-flash-lite")

    fun outputType(prompt: String): String {
        val command = prompt.trim().lowercase()
        if (Regex("""^(gere|gerar|crie|criar|desenhe|produza|edite|editar)\b.{0,35}\b(imagem|foto|ilustração|desenho)\b""").containsMatchIn(command) ||
            ImagemHibrida.pedido(prompt, false)) return "image"
        if (Regex("""^(gere|gerar|crie|criar|produza)\b.{0,35}\b(vídeo|video)\b""").containsMatchIn(command)) return "video"
        return "text"
    }

    fun inputType(mime: String?): String = when {
        mime == null -> "text"
        mime.startsWith("image/") -> "image"
        mime.startsWith("audio/") -> "audio"
        mime.startsWith("video/") -> "video"
        mime == "application/pdf" -> "file"
        mime.startsWith("text/") -> "text"
        mime in setOf(
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.ms-excel",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.oasis.opendocument.text",
            "application/vnd.oasis.opendocument.spreadsheet"
        ) -> "file"
        else -> "text"
    }

    val compatible = mapOf(
        "groq" to "https://api.groq.com/openai/v1",
        "mistral" to "https://api.mistral.ai/v1",
        "cerebras" to "https://api.cerebras.ai/v1",
        "nvidia" to "https://integrate.api.nvidia.com/v1",
        "huggingface" to "https://router.huggingface.co/v1",
        "sambanova" to "https://api.sambanova.ai/v1"
    )
    fun known(address: String) = compatible.entries.firstOrNull {
        it.value == address.trim().trimEnd('/').removeSuffix("/chat/completions").removeSuffix("/models")
    }?.key

    class HttpFailure(val code: Int, val workers: Int? = null): java.io.IOException("HTTP " + code)
    fun diagnostic(e: Exception): String = when (e) {
        is Protocolo -> e.motivo
        is HttpFailure -> if (e.workers != null) "HTTP " + e.code + " — " + erroWorkers(e.workers) else "HTTP " + e.code + " — " + when (e.code) {
            401 -> "Chave ausente, inválida ou expirada."
            403 -> "Acesso negado. Confira as permissões da chave ou as restrições da conta."
            404 -> "Endereço ou modelo indisponível."
            402 -> "O provedor exige créditos ou faturamento."
            429 -> "Limite de requisições ou de franquia atingido. Tente mais tarde."
            in 500..599 -> "Serviço temporariamente indisponível."
            else -> "O provedor recusou a solicitação."
        }
        is java.net.SocketTimeoutException -> "Tempo de conexão esgotado."
        is java.io.IOException -> "Falha de rede. Confira a internet e tente novamente."
        is org.json.JSONException -> "O serviço respondeu em formato de catálogo incompatível."
        is IllegalArgumentException -> "Endereço ou configuração do provedor inválidos."
        else -> "Não foi possível concluir a verificação."
    }

    /**
     * OmniRoute (roteador próprio do dono). HTTPS em qualquer host; HTTP só em rede
     * local/VPN (loopback, 10/8, 172.16/12, 192.168/16, 100.64/10 do Tailscale).
     */
    fun omniBase(address: String): String {
        val uri = URI(address.trim().trimEnd('/').removeSuffix("/chat/completions").removeSuffix("/models"))
        val host = uri.host.orEmpty()
        val privado = host == "localhost" || Regex("""^(127\.|10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.|100\.(6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.)""").containsMatchIn(host)
        require(host.isNotEmpty() && uri.userInfo == null && uri.query == null && uri.fragment == null &&
            (uri.scheme == "https" || uri.scheme == "http" && privado)) { "Configure um endereço HTTPS ou HTTP da rede local." }
        return uri.toString()
    }

    /** Lista os modelos do OmniRoute (GET /models). */
    fun omniModels(p: ProviderRegistry.ProvedorConfig, onStatus: (Int) -> Unit = {}): List<String> {
        val conn = URI(omniBase(p.url) + "/models").toURL().openConnection() as java.net.HttpURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 8000
            conn.readTimeout = 15000
            conn.setRequestProperty("Authorization", "Bearer " + chave(p.chave))
            onStatus(conn.responseCode)
            if (conn.responseCode != 200) throw HttpFailure(conn.responseCode)
            val rows = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).getJSONArray("data")
            return (0 until rows.length()).map { rows.getJSONObject(it).getString("id") }
        } finally { conn.disconnect() }
    }

    fun base(id: String, address: String): String {
        val uri = URI(address.trim().trimEnd('/').removeSuffix("/chat/completions").removeSuffix("/models"))
        require(uri.scheme == "https" && uri.host != null && uri.userInfo == null &&
            uri.query == null && uri.fragment == null) { "Configure um endereço HTTPS válido." }
        compatible[id]?.let { require(uri.toString() == it) }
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
        if (p.id != "openrouter") return "O catálogo não informa a franquia restante."
        check(p.chave.isNotBlank()) { "Cadastre a chave do OpenRouter." }
        val conn = URI(base(p.id,p.url) + "/key").toURL().openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("Authorization","Bearer " + p.chave)
            if (conn.responseCode != 200) throw HttpFailure(conn.responseCode)
            val data = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).getJSONObject("data")
            val usage = data.optDouble("usage_daily",Double.NaN)
            return if (usage.isFinite()) "Chave válida. Consumo diário informado: US$ " + usage +
                ". Franquia gratuita restante desconhecida." else "Chave válida. Franquia restante desconhecida."
        } finally { conn.disconnect() }
    }

    private fun pagina(p: ProviderRegistry.ProvedorConfig, url: String, onStatus: (Int) -> Unit): JSONObject {
        val conn = URI(url).toURL().openConnection() as HttpsURLConnection
        try {
            conn.instanceFollowRedirects = false
            conn.connectTimeout = 8000
            conn.readTimeout = 12000
            if (p.chave.isNotBlank()) {
                if (p.id == "gemini") conn.setRequestProperty("x-goog-api-key", chave(p.chave))
                else conn.setRequestProperty("Authorization", "Bearer " + chave(p.chave))
            }
            val status = conn.responseCode
            onStatus(status)
            if (status !in 200..299) throw HttpFailure(status)
            return try { JSONObject(conn.inputStream.bufferedReader().use { it.readText() }) }
            catch (_: org.json.JSONException) { throw Protocolo("Catálogo retornou JSON inválido.") }
        } finally { conn.disconnect() }
    }

    fun list(p: ProviderRegistry.ProvedorConfig, verifyAccount: Boolean = false, onStatus: (Int) -> Unit = {}, registrar: Boolean = verifyAccount): List<CloudModel> {
        val root = base(p.id, p.url)
        val url = when (p.id) {
            "cloudflare" -> root.removeSuffix("/v1") + "/models/search?per_page=100"
            "gemini" -> root + "/models?pageSize=1000"
            else -> root + "/models"
        }
        fun ler(endpoint: String) = pagina(p, endpoint) { status ->
            if (registrar) br.drael.hugo.core.diag.EnvioDiagnostico.codigo(status)
            onStatus(status)
        }
        val primeira = ler(url)
        val paginas = mutableListOf(primeira)
        if (p.id == "cloudflare") {
            val total = primeira.optJSONObject("result_info")?.optInt("total_pages",1) ?: 1
            for (n in 2..total.coerceAtMost(5)) paginas += ler(url + "&page=" + n)
        }
        if (p.id == "gemini") {
            repeat(4) {
                val token = paginas.last().optString("nextPageToken")
                if (token.isNotBlank()) paginas += ler(url + "&pageToken=" + java.net.URLEncoder.encode(token,"UTF-8"))
            }
        }
        val freeWorkers = p.id == "cloudflare" && verifyAccount && workersFree(root,chave(p.chave))
        return paginas.flatMap { json ->
            if (p.id == "cloudflare" && !json.optBoolean("success")) throw Protocolo(erroWorkers(codigoWorkers(json)))
            val rows = json.optJSONArray(when(p.id) { "gemini" -> "models"; "cloudflare" -> "result"; else -> "data" })
                ?: throw Protocolo("Catálogo respondeu sem a lista esperada de modelos.")
            (0 until rows.length()).mapNotNull { i ->
                val row = rows.optJSONObject(i) ?: return@mapNotNull null
                val id = if (p.id == "gemini" || p.id == "cloudflare") row.optString("name").removePrefix("models/") else row.optString("id")
                if (!id.matches(Regex("@?[A-Za-z0-9._:/-]{1,160}"))) return@mapNotNull null
                val price = row.optJSONObject("pricing")
                val free = p.id == "openrouter" && price != null &&
                    zeroPrice(id, price.keys().asSequence().associateWith { price.optString(it) })
                if (p.id == "gemini") {
                    val methods = strings(row.optJSONArray("supportedGenerationMethods"))
                    val canGenerate = methods.any { it == "generateContent" || it == "streamGenerateContent" }
                    val entradas = if (freeGemma(id) && canGenerate) setOf("text","image") else emptySet()
                    CloudModel(id, entradas, freeGemma(id) && canGenerate)
                }
                else if (p.id == "gemini-openai") CloudModel(id, if (freeGemma(id)) setOf("text","image") else emptySet(), freeGemma(id))
                else if (p.id == "groq" && id == "qwen/qwen3.8-27b") CloudModel(id, setOf("text","image"), false)
                else if (p.id in compatible) CloudModel(id, setOf("text"), false)
                else if (p.id == "cloudflare") {
                    val task = row.optJSONObject("task")?.optString("name").orEmpty()
                    val inputs = when {
                        id == WORKERS_VISION -> setOf("text", "image")
                        task.equals("Text Generation", true) -> setOf("text")
                        id == "@cf/openai/whisper" -> setOf("audio")
                        id == ImagemHibrida.FLUX1 -> setOf("text")
                        id == ImagemHibrida.FLUX2 -> setOf("text", "image")
                        else -> emptySet()
                    }
                    CloudModel(id,inputs,freeWorkers && inputs.isNotEmpty(), if (id in setOf(ImagemHibrida.FLUX1, ImagemHibrida.FLUX2)) setOf("image") else setOf("text"))
                } else {
                    val architecture = row.optJSONObject("architecture")
                    val inputs = strings(architecture?.optJSONArray("input_modalities"))
                    val outputs = strings(architecture?.optJSONArray("output_modalities"))
                    CloudModel(id, if (id == "openrouter/free") setOf("text","image") else inputs,
                        free, if (id == "openrouter/free") setOf("text") else outputs)
                }
            }
        }.distinctBy { it.id }
    }
}


