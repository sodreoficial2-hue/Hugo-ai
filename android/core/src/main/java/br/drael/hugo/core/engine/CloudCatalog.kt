package br.drael.hugo.core.engine

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import javax.net.ssl.HttpsURLConnection

internal data class CloudModel(val id: String, val inputs: Set<String>, val free: Boolean)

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

    fun base(id: String, address: String): String {
        val uri = URI(address.trim().trimEnd('/').removeSuffix("/chat/completions"))
        require(uri.scheme == "https" && uri.host != null && uri.userInfo == null &&
            uri.query == null && uri.fragment == null) { "Configure um endereço HTTPS válido." }
        when (id) {
            "openrouter" -> require(uri.toString() == "https://openrouter.ai/api/v1")
            "gemini" -> require(uri.toString() == "https://generativelanguage.googleapis.com/v1beta")
            "cloudflare" -> require(Regex("https://api[.]cloudflare[.]com/client/v4/accounts/[a-fA-F0-9]{32}/ai(?:/v1)?").matches(uri.toString()))
        }
        return uri.toString()
    }

    fun list(p: ProviderRegistry.ProvedorConfig): List<CloudModel> {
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
            (0 until rows.length()).map { i ->
                val row = rows.getJSONObject(i)
                val id = if (p.id == "gemini" || p.id == "cloudflare") row.getString("name").removePrefix("models/") else row.getString("id")
                val price = row.optJSONObject("pricing")
                val free = p.id == "openrouter" && price != null &&
                    zeroPrice(id, price.keys().asSequence().associateWith { price.optString(it) })
                if (p.id == "gemini") CloudModel(id, setOf("text","image"),
                    freeGemma(id) && "generateContent" in strings(row.optJSONArray("supportedGenerationMethods")))
                else CloudModel(id, strings(row.optJSONObject("architecture")?.optJSONArray("input_modalities")), free)
            }
        } finally { conn.disconnect() }
    }
}
