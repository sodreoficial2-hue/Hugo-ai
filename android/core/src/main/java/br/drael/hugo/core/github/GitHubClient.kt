package br.drael.hugo.core.github

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Integração GitHub REST (token no Android Keystore). Só usa permissões que o dono
 * concedeu explicitamente; nada é concedido pelo agente a si próprio.
 */
class GitHubClient(private val ctx: Context) {
    private val prefs = EncryptedSharedPreferences.create(
        ctx, "hugo_credenciais",
        MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
    )

    var servidor: String
        get() = prefs.getString("servidor", "") ?: ""
        set(v) { prefs.edit().putString("servidor", v.removeSuffix("/")).apply() }

    var repoProprio: String
        get() = prefs.getString("repo_proprio", "hugo-ai") ?: "hugo-ai"
        set(v) { prefs.edit().putString("repo_proprio", v).apply() }

    fun conectar(token: String): String {
        val corpo = apiGet("/user", tokenOverride = token) ?: return "sem resposta da API"
        val nome = try { JSONObject(corpo).optString("login") } catch (e: Exception) { "" }
        if (nome.isBlank()) return "token inválido: $corpo"
        prefs.edit().putString("token", token).putString("usuario", nome).apply()
        return "conectado como $nome"
    }

    fun desconectar() = prefs.edit().remove("token").remove("usuario").apply()

    fun conectado(): Boolean = (prefs.getString("token", "") ?: "").isNotBlank()
    fun usuarioAtual(): String? = prefs.getString("usuario", null)

    fun listarRepos(): List<String> {
        val corpo = apiGet("/user/repos?per_page=100&sort=updated") ?: return emptyList()
        val arr = JSONArray(corpo)
        return (0 until arr.length()).map { arr.getJSONObject(it).optString("full_name") }
    }

    fun criarRepo(nome: String, privado: Boolean): String {
        val req = JSONObject().put("name", nome).put("private", privado)
        val corpo = apiPost("/user/repos", req.toString()) ?: return "falha ao criar repositório"
        return try { JSONObject(corpo).optString("html_url") } catch (e: Exception) { corpo }
    }

    fun lerArquivo(repo: String, caminho: String, ref: String = "main"): String? {
        val enc = URLEncoder.encode(caminho, "UTF-8")
        val corpo = apiGet("/repos/$repo/contents/$enc?ref=$ref") ?: return null
        return try {
            val j = JSONObject(corpo)
            if (j.optString("encoding") == "base64") android.util.Base64.decode(j.optString("content"), 0).toString()
            else null
        } catch (e: Exception) { null }
    }

    /** POST contents: cria/atualiza arquivo na branch (criando a branch se preciso). */
    fun pushArquivo(repo: String, caminho: String, conteudo: String, msg: String, branch: String): String? {
        var sha: String? = null
        try {
            val enc = URLEncoder.encode(caminho, "UTF-8")
            val atual = apiGet("/repos/$repo/contents/$enc?ref=$branch")
            sha = JSONObject(atual ?: "{}").optString("sha").ifBlank { null }
        } catch (e: Exception) { /* branch pode não existir ainda */ }
        val req = JSONObject()
            .put("message", msg)
            .put("content", android.util.Base64.encodeToString(conteudo.toByteArray(), 0))
            .put("branch", branch)
            .apply { if (sha != null) put("sha", sha) }
        val encC = URLEncoder.encode(caminho, "UTF-8")
        return apiPost("/repos/$repo/contents/$encC", req.toString())
    }

    fun abrirPullRequest(repo: String, head: String, base: String, titulo: String, corpo: String): String {
        val req = JSONObject().put("title", titulo).put("head", head).put("base", base).put("body", corpo)
        val r = apiPost("/repos/$repo/pulls", req.toString()) ?: return "falha ao abrir PR"
        return try { JSONObject(r).optString("html_url") } catch (e: Exception) { r }
    }

    fun numeroPullRequest(repo: String, branch: String): Int? {
        val corpo = apiGet("/repos/$repo/pulls?head=$branch&state=open&per_page=5") ?: return null
        return try { JSONArray(corpo).getJSONObject(0).optInt("number") } catch (e: Exception) { null }
    }

    fun mergePullRequest(repo: String, numero: Int): String {
        val r = apiPut("/repos/$repo/pulls/$numero/merge", JSONObject().put("merge_method", "merge").toString())
        return if (r == null || r.startsWith("HTTP")) (r ?: "falha") else "ok"
    }

    fun acoesUltimas(repo: String, ref: String): List<String> {
        val corpo = apiGet("/repos/$repo/actions/runs?branch=$ref&per_page=5") ?: return listOf("(nenhuma ação encontrada)")
        return try {
            val arr = JSONObject(corpo).optJSONArray("workflow_runs") ?: JSONArray()
            (0 until arr.length()).map { i ->
                val r = arr.getJSONObject(i)
                "${r.optString("name")} · ${r.optString("status")}/${r.optString("conclusion", "-")}"
            }.ifEmpty { listOf("(sem runs registrados)") }
        } catch (e: Exception) { listOf("erro: ${e.message}") }
    }

    // ---------- transporte ----------
    fun apiGet(caminho: String, tokenOverride: String? = null): String? = http("GET", caminho, tokenOverride, null)
    private fun apiPost(caminho: String, corpo: String): String? = http("POST", caminho, null, corpo)
    private fun apiPut(caminho: String, corpo: String): String? = http("PUT", caminho, null, corpo)

    private fun http(metodo: String, caminho: String, tokenOverride: String?, corpo: String?): String? {
        val token = tokenOverride ?: prefs.getString("token", "") ?: return null
        return try {
            val conn = URL("https://api.github.com$caminho").openConnection() as HttpURLConnection
            conn.requestMethod = metodos[metodo] ?: metodos.getValue("GET")
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "hugo-ai/0.1")
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            if (corpo != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json")
                conn.outputStream.use { it.write(corpo.toByteArray()) }
            }
            val codigo = conn.responseCode
            val stream = if (codigo in 200..299) conn.inputStream else conn.errorStream
            val texto = stream?.bufferedReader()?.readText().orEmpty()
            if (codigo in 200..299) texto else "HTTP $codigo: ${texto.take(200)}"
        } catch (e: Exception) { "erro: ${e.message}" }
    }

    companion object {
        private val metodos = mapOf("GET" to "GET", "POST" to "POST", "PUT" to "PUT", "DELETE" to "DELETE")
    }
}
