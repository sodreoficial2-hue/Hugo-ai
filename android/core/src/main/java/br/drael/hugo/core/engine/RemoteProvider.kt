package br.drael.hugo.core.engine

import br.drael.hugo.core.Anexo
import br.drael.hugo.core.ImagemHibrida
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

    data class Resultado(val texto: String, val modelo: String, val origem: String = "remoto", val image: String? = null)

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
        internal fun workers(p: ProviderRegistry.ProvedorConfig, model: String, prompt: String,
            history: List<Pair<String,String>>, anexos: List<Anexo>, cancelado: () -> Boolean): Resultado {
            require(model.matches(Regex("@[A-Za-z0-9_-]+/[A-Za-z0-9_-]+/[A-Za-z0-9._-]+")))
            val base = CloudCatalog.base("cloudflare",p.url).removeSuffix("/v1")
            val conn = URI("$base/run/$model").toURL().openConnection() as HttpURLConnection
            try {
                conn.instanceFollowRedirects = false
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.connectTimeout = 8000
                conn.readTimeout = 120_000 // FLUX com referências passa de 30 s
                conn.setRequestProperty("Authorization","Bearer " + CloudCatalog.chave(p.chave))
                if (model == ImagemHibrida.FLUX2) {
                    val boundary = "HugoAI-" + java.util.UUID.randomUUID()
                    conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
                    conn.setChunkedStreamingMode(16384)
                    conn.outputStream.use { ImagemHibrida.enviarFlux2(it, boundary, prompt, anexos, cancelado) }
                } else if (model == ImagemHibrida.FLUX1) {
                    conn.setRequestProperty("Content-Type","application/json")
                    conn.outputStream.use { it.write(JSONObject().put("prompt",prompt).toString().toByteArray()) }
                } else if (model == CloudCatalog.WORKERS_VISION) {
                    val anexo = anexos.singleOrNull()
                    val body = JSONObject().put("prompt", prompt)
                    if (anexo != null) {
                        require(anexo.mime in setOf("image/png","image/jpeg","image/webp"))
                        body.put("image", "data:${anexo.mime};base64,${anexo.base64}")
                    }
                    conn.setRequestProperty("Content-Type","application/json")
                    conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                } else if (anexos.isNotEmpty()) {
                    require(model == "@cf/openai/whisper" && anexos.any { it.mime.startsWith("audio/") })
                    val audio = anexos.first { it.mime.startsWith("audio/") }
                    conn.setRequestProperty("Content-Type","application/octet-stream")
                    conn.outputStream.use { it.write(android.util.Base64.decode(audio.base64,android.util.Base64.DEFAULT)) }
                } else {
                    val turns = JSONArray()
                    history.forEach { (role,msg) -> turns.put(JSONObject().put("role",role).put("content",msg)) }
                    turns.put(JSONObject().put("role","user").put("content",prompt))
                    conn.setRequestProperty("Content-Type","application/json")
                    conn.outputStream.use { it.write(JSONObject().put("messages",turns).toString().toByteArray()) }
                }
                val status = conn.responseCode
                br.drael.hugo.core.diag.EnvioDiagnostico.codigo(status)
                if (status !in 200..299) {
                    val detalhe = runCatching { conn.errorStream?.bufferedReader()?.use { reader ->
                        val buffer = CharArray(4096); val n = reader.read(buffer)
                        if (n > 0) CloudCatalog.codigoWorkers(JSONObject(String(buffer,0,n))) else null
                    } }.getOrNull()
                    throw CloudCatalog.HttpFailure(status, detalhe)
                }
                val tipo = conn.contentType?.substringBefore(';')?.trim()?.lowercase()
                if (model in setOf(ImagemHibrida.FLUX1, ImagemHibrida.FLUX2) &&
                    tipo in setOf("image/png", "image/jpeg", "image/webp", "application/octet-stream")) {
                    val bytes = java.io.ByteArrayOutputStream()
                    conn.inputStream.use { input ->
                        val buffer = ByteArray(16384)
                        while (true) {
                            if (cancelado()) throw kotlinx.coroutines.CancellationException()
                            val n = input.read(buffer)
                            if (n < 0) break
                            if (bytes.size() + n > 9_000_000) throw CloudCatalog.Protocolo("Imagem da Cloudflare excede o limite.")
                            bytes.write(buffer, 0, n)
                        }
                    }
                    if (bytes.size() == 0) throw CloudCatalog.Protocolo("Cloudflare devolveu imagem vazia.")
                    return Resultado("Imagem gerada.", model, image = android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP))
                }
                val data = JSONObject(conn.inputStream.bufferedReader().use { reader ->
                    val body = StringBuilder()
                    val buffer = CharArray(8192)
                    while (true) {
                        if (cancelado()) throw kotlinx.coroutines.CancellationException()
                        val n = reader.read(buffer)
                        if (n < 0) break
                        if (body.length + n > 12_100_000) throw java.io.IOException("Resposta acima do limite.")
                        body.append(buffer, 0, n)
                    }
                    body.toString()
                })
                if (!data.optBoolean("success")) throw CloudCatalog.Protocolo(CloudCatalog.erroWorkers(CloudCatalog.codigoWorkers(data)))
                if (model in setOf(ImagemHibrida.FLUX1, ImagemHibrida.FLUX2)) {
                    val image = data.getJSONObject("result").getString("image")
                    check(image.length in 1..12000000)
                    return Resultado("Imagem gerada.",model,image = image)
                }
                val text = data.getJSONObject("result").getString(if (model == "@cf/openai/whisper") "text" else "response")
                check(text.isNotBlank())
                return Resultado(text,model)
            } finally { conn.disconnect() }
        }

        internal fun gemini(p: ProviderRegistry.ProvedorConfig, model: String, prompt: String,
            history: List<Pair<String,String>>, anexos: List<Anexo>, cancelled: () -> Boolean,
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
                conn.setRequestProperty("x-goog-api-key", CloudCatalog.chave(p.chave))
                val turns = JSONArray()
                for ((role, msg) in history) turns.put(JSONObject().put("role", if (role == "assistant") "model" else "user")
                    .put("parts", JSONArray().put(JSONObject().put("text",msg))))
                val parts = JSONArray().put(JSONObject().put("text",prompt))
                anexos.forEach { a ->
                    parts.put(JSONObject().put("inlineData",JSONObject().put("mimeType",a.mime).put("data",a.base64)))
                }
                turns.put(JSONObject().put("role","user").put("parts",parts))
                conn.outputStream.use { it.write(JSONObject().put("contents",turns).toString().toByteArray()) }
                val status = conn.responseCode
                br.drael.hugo.core.diag.EnvioDiagnostico.codigo(status)
                if (status !in 200..299) throw CloudCatalog.HttpFailure(status)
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
                        val now = (System.nanoTime() / 1000000L)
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

        /** Pollinations, nível anônimo: só gera imagem a partir de texto (JPEG, 1 pedido a cada 45 s). */
        internal fun pollinations(prompt: String, cancelado: () -> Boolean,
            open: (URI) -> HttpURLConnection = { it.toURL().openConnection() as HttpURLConnection }): Resultado {
            val (w, h) = when (Regex("\\b(16:9|9:16|4:3|3:4)\\b").find(prompt)?.value) {
                "16:9" -> 1024 to 576; "9:16" -> 576 to 1024; "4:3" -> 864 to 648; "3:4" -> 648 to 864; else -> 768 to 768
            }
            val texto = java.net.URLEncoder.encode(prompt.take(1500), "UTF-8").replace("+", "%20")
            val conn = open(URI("https://image.pollinations.ai/prompt/$texto?width=$w&height=$h&seed=${(0..999_999).random()}"))
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 10_000
                conn.readTimeout = 120_000
                val status = conn.responseCode
                br.drael.hugo.core.diag.EnvioDiagnostico.codigo(status)
                if (status !in 200..299) throw CloudCatalog.HttpFailure(status)
                val bytes = java.io.ByteArrayOutputStream()
                conn.inputStream.use { input ->
                    val buffer = ByteArray(16384)
                    while (true) {
                        if (cancelado()) throw kotlinx.coroutines.CancellationException()
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (bytes.size() + n > 9_000_000) throw CloudCatalog.Protocolo("Imagem do Pollinations excede o limite.")
                        bytes.write(buffer, 0, n)
                    }
                }
                if (bytes.size() == 0) throw CloudCatalog.Protocolo("Pollinations devolveu imagem vazia.")
                return Resultado("Imagem gerada.", "pollinations", image = android.util.Base64.encodeToString(bytes.toByteArray(), android.util.Base64.NO_WRAP))
            } finally { conn.disconnect() }
        }

        /** Chamada OpenAI-compatível a um provedor arbitrário. Lança exceção em falha/limite. */
        fun chamar(
            urlBase: String,
            chave: String,
            modelo: String,
            prompt: String,
            contexto: List<String>,
            historico: List<Pair<String, String>>,
            anexos: List<Anexo> = emptyList(),
            cancelado: () -> Boolean = { false },
            parcial: (String) -> Unit = {},
            output: String = "text",
            open: (URI) -> HttpURLConnection = { it.toURL().openConnection() as HttpURLConnection },
            confirmado: Boolean = false,
            omniroute: Boolean = false
        ): Resultado {
            // Aceita o OpenRouter (modelos :free) e o endpoint compatível com OpenAI do
            // Google Gemini. O endereço é validado por CloudCatalog.base, que só admite
            // HTTPS em hosts conhecidos — nunca um servidor arbitrário.
            val compatGemini = urlBase.contains("generativelanguage.googleapis.com")
            // Groq, Mistral, Cerebras, NVIDIA, Hugging Face, SambaNova: plano gratuito confirmado pelo dono.
            val conhecido = CloudCatalog.known(urlBase)
            // OmniRoute: o próprio roteador do dono escolhe provedor e franquia.
            val base = if (omniroute) CloudCatalog.omniBase(urlBase)
                else CloudCatalog.base(conhecido ?: if (compatGemini) "gemini-openai" else "openrouter", urlBase)
            require(omniroute || if (conhecido != null) confirmado else if (compatGemini) CloudCatalog.freeGemma(modelo) else modelo.endsWith(":free") || modelo == "openrouter/free") {
                "Modelo sem franquia gratuita confirmada."
            }
            val conn = open(URI("$base/chat/completions"))
            try {
            conn.instanceFollowRedirects = false
            conn.requestMethod = "POST"
            conn.connectTimeout = if (omniroute) 5_000 else 10_000 // OmniRoute fora de casa não pode travar o chat
            conn.readTimeout = 120_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            if (chave.isNotBlank()) conn.setRequestProperty("Authorization", "Bearer " + CloudCatalog.chave(chave))

            val msgs = JSONArray()
            contexto.forEach { msgs.put(JSONObject().put("role", "system").put("content", it)) }
            historico.forEach { (role, content) ->
                msgs.put(JSONObject().put("role", role).put("content", content))
            }
            val content: Any = if (anexos.isEmpty()) prompt else {
                val arr = JSONArray().put(JSONObject().put("type", "text").put("text", prompt))
                anexos.forEach { a ->
                    val data = "data:" + a.mime + ";base64," + a.base64
                    val part = when (CloudCatalog.inputType(a.mime)) {
                        "image" -> JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", data))
                        "audio" -> JSONObject().put("type", "input_audio").put("input_audio", JSONObject()
                            .put("data", a.base64).put("format", if (a.mime == "audio/mpeg") "mp3" else "wav"))
                        "video" -> JSONObject().put("type", "video_url").put("video_url", JSONObject().put("url",data))
                        "file" -> JSONObject().put("type", "file").put("file", JSONObject().put("filename", a.nome).put("file_data", data))
                        else -> error("Formato incompatível.")
                    }
                    arr.put(part)
                }
                arr
            }
            msgs.put(JSONObject().put("role", "user").put("content", content))

            val body = JSONObject()
                .put("model", modelo)
                .put("messages", msgs)
                .put("stream", output == "text")
                .put("provider", JSONObject().put("max_price", JSONObject().put("prompt", 0).put("completion", 0)))
                .put("temperature", 0.7)
                .put("max_tokens", 1200)

            if (conhecido != null || compatGemini) body.remove("provider") // campo só do OpenRouter
            if (output == "image") body.put("modalities",JSONArray().put("image").put("text"))
            if (anexos.any { it.mime == "application/pdf" }) body.put("plugins",
                JSONArray().put(JSONObject().put("id","file-parser").put("pdf",JSONObject().put("engine","native"))))
            conn.outputStream.use { it.write(body.toString().toByteArray()) }

            val code = conn.responseCode
            br.drael.hugo.core.diag.EnvioDiagnostico.codigo(code)
            if (code !in 200..299) {
                throw CloudCatalog.HttpFailure(code)
            }
            if (output == "image") {
                val response = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                val message = response.getJSONArray("choices").getJSONObject(0).getJSONObject("message")
                val uri = message.getJSONArray("images").getJSONObject(0).getJSONObject("image_url").getString("url")
                require(uri.startsWith("data:image/") && uri.contains(";base64,") && uri.length <= 12000000)
                return Resultado("Imagem gerada.",modelo,image = uri.substringAfter(";base64,"))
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
                    val now = (System.nanoTime() / 1000000L)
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


