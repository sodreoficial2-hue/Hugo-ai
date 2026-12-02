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
        /** Chamada OpenAI-compatível a um provedor arbitrário. Lança exceção em falha/limite. */
        fun chamar(
            urlBase: String,
            chave: String,
            modelo: String,
            prompt: String,
            contexto: List<String>,
            historico: List<Pair<String, String>>
        ): Resultado {
            val base = urlBase.trim().trimEnd('/')
            val endpoint = if (base.endsWith("/chat/completions")) base else "$base/v1/chat/completions"

            val conn = URI(endpoint).toURL().openConnection() as HttpURLConnection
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
            msgs.put(JSONObject().put("role", "user").put("content", prompt))

            val body = JSONObject()
                .put("model", modelo)
                .put("messages", msgs)
                .put("temperature", 0.7)
                .put("max_tokens", 1200)

            conn.outputStream.use { it.write(body.toString().toByteArray()) }

            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.readText() ?: "HTTP $code"
                throw Exception("HTTP $code: ${err.take(300)}")
            }

            val resp = conn.inputStream.bufferedReader().readText()
            val json = JSONObject(resp)
            val escolha = json.getJSONArray("choices").getJSONObject(0)
            val texto = escolha.getJSONObject("message").getString("content")
            val modeloUsado = json.optString("model", modelo)
            return Resultado(texto, modeloUsado)
        }
    }
}
