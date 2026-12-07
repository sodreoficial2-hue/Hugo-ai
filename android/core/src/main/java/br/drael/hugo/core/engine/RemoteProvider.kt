package br.drael.hugo.core.engine

import br.drael.hugo.core.settings.SettingsStore
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

/**
 * Provedor remoto autorizado, compatível com a API OpenAI (chat/completions).
 * A lógica HTTP é reutilizável por qualquer provedor via [chamar], o que permite
 * à rede de provedores (ProviderRegistry) tentar vários serviços com failover.
 * Nada aqui é simulado.
 */
class RemoteProvider(private val settings: SettingsStore) {

    data class Resultado(val texto: String, val modelo: String, val origem: String = "remoto")

    fun configurado(): Boolean =
        settings.provedorUrl.isNotBlank() && settings.provedorChave.isNotBlank() &&
            settings.provedorModelo.isNotBlank()

    fun completar(
        prompt: String,
        contexto: List<String>,
        historico: List<Pair<String, String>>
    ): Resultado =
        chamar(settings.provedorUrl, settings.provedorChave, settings.provedorModelo, prompt, contexto, historico)

    companion object {
        internal fun gemini(p: ProviderRegistry.ProvedorConfig, model: String, prompt: String,
            history: List<Pair<String,String>>, file: Pair<String,String>?, cancelled: () -> Boolean,
            update: (String) -> Unit): Resultado {
            check(CloudCatalog.freeGemma(model))
            val base = CloudCatalog.base("gemini", p.url)
            val conn = URI("$base/models/$model:streamGenerateContent?alt=sse").toURL().openConnection() as HttpURLConnection
            val text = StringBuilder()
            var reason = ""
            try {
                conn.instanceFollowRedirects = false
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.connectTimeout = 8000
                conn.readTimeout = 30000
                conn.setRequestProperty("Content-Type","application/json")
                conn.setRequestProperty("x-goog-api-key",p.chave)
                val turns = JSONArray()
                for ((role, msg) in history) turns.put(JSONObject().put("role", if (role == "assistant") "model" else "user")
                    .put("parts", JSONArray().put(JSONObject().put("text",msg))))
                val parts = JSONArray().put(JSONObject().put("text",prompt))
                file?.let { parts.put(JSONObject().put("inlineData",JSONObject().put("mimeType",it.first).put("data",it.second))) }
                turns.put(JSONObject().put("role","user").put("parts",parts))
                conn.outputStream.use { it.write(JSONObject().put("contents",turns).toString().toByteArray()) }
                check(conn.responseCode in 200..299) { "Gemini HTTP " + conn.responseCode }
                var last = 0L
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    while (!cancelled()) {
                        val line = reader.readLine() ?: break
                        if (!line.startsWith("data:")) continue
                        val candidate = JSONObject(line.substringAfter(':').trim()).optJSONArray("candidates")?.optJSONObject(0) ?: continue
                        val chunks = candidate.optJSONObject("content")?.optJSONArray("parts")
                        for (i in 0 until (chunks?.length() ?: 0)) {
                            val chunk = chunks!!.getJSONObject(i)
                            if (!chunk.optBoolean("thought")) text.append(chunk.optString("text"))
                        }
                        if (candidate.has("finishReason")) reason = candidate.optString("finishReason")
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (now - last > 100) { update(text.toString()); last = now }
                    }
                }
            } catch (e: Exception) { if (text.isEmpty()) throw e }
            finally { conn.disconnect() }
            check(text.isNotEmpty()) { "Gemini encerrou sem resposta." }
            update(text.toString())
            if (reason != "STOP") text.append("\n\nResposta interrompida.")
            return Resultado(text.toString(), model)
        }

        /** Chamada OpenAI-compatível a um provedor arbitrário. Lança exceção em falha/limite. */
        fun chamar(
            urlBase: String,
            chave: String,
            modelo: String,
            prompt: String,
            contexto: List<String>,
            historico: List<Pair<String, String>>,
            arquivo: Pair<String,String>? = null,
            cancelado: () -> Boolean = { false },
            parcial: (String) -> Unit = {}
        ): Resultado {
            require(CloudCatalog.base("openrouter", urlBase) == "https://openrouter.ai/api/v1" && modelo.endsWith(":free"))
            val conn = URI("https://openrouter.ai/api/v1/chat/completions").toURL().openConnection() as HttpURLConnection
            try {
            conn.instanceFollowRedirects = false
            conn.requestMethod = "POST"
            conn.connectTimeout = 30_000
            conn.readTimeout = 120_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            if (chave.isNotBlank()) conn.setRequestProperty("Authorization", "Bearer $chave")

            val msgs = JSONArray()
            contexto.forEach { msgs.put(JSONObject().put("role", "system").put("content", it)) }
            historico.forEach { (role, content) ->
                msgs.put(JSONObject().put("role", role).put("content", content))
            }
            val content: Any = if (arquivo == null) prompt else {
                val data = "data:" + arquivo.first + ";base64," + arquivo.second
                val part = if (arquivo.first.startsWith("image/")) JSONObject().put("type", "image_url")
                    .put("image_url", JSONObject().put("url", data))
                else JSONObject().put("type", "file").put("file", JSONObject().put("filename", "documento.pdf").put("file_data", data))
                JSONArray().put(JSONObject().put("type", "text").put("text", prompt)).put(part)
            }
            msgs.put(JSONObject().put("role", "user").put("content", content))

            val body = JSONObject()
                .put("model", modelo)
                .put("messages", msgs)
                .put("stream", true)
                .put("provider", JSONObject().put("max_price", JSONObject().put("prompt", 0).put("completion", 0)))
                .put("temperature", 0.7)
                .put("max_tokens", 1200)

            conn.outputStream.use { it.write(body.toString().toByteArray()) }

            val code = conn.responseCode
            if (code !in 200..299) {
                error("HTTP $code")
            }
            val text = StringBuilder()
            var finish = ""
            var last = 0L
            try {
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                while (!cancelado()) {
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val data = line.removePrefix("data:").trim()
                    if (data == "[DONE]") break
                    val event = JSONObject(data)
                    if (event.has("error")) break
                    val choice = event.optJSONArray("choices")?.optJSONObject(0) ?: continue
                    val delta = choice.optJSONObject("delta")
                    if (delta != null && !delta.isNull("content")) text.append(delta.optString("content"))
                    if (!choice.isNull("finish_reason")) finish = choice.optString("finish_reason")
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (now - last >= 100) { parcial(text.toString()); last = now }
                }
            }
            } catch (e: java.io.IOException) { if (text.isEmpty()) throw e }
            check(text.isNotEmpty()) { "O provedor encerrou sem texto." }
            parcial(text.toString())
            if (finish != "stop") text.append("\n\nResposta interrompida.")
            return Resultado(text.toString(), modelo)
            } finally { conn.disconnect() }
        }
    }
}
