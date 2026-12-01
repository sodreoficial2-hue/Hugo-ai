package br.drael.hugo.core.coding

import br.drael.hugo.core.HugoCore
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class TarefaDeCodigo(val id: String, val titulo: String, val estado: String, val detalhe: String)

/**
 * Modo Programação (v0.1): descrever → repositório real no GitHub com plano inicial;
 * servidor OpenHands (quando configurado) assume a execução das tarefas de código.
 * Chamar em thread de IO.
 */
class CodingService(private val core: HugoCore) {

    fun iniciar(descricao: String): String {
        if (descricao.isBlank()) return "descreva o que quer desenvolver"
        val slug = descricao.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').take(24).ifBlank { "projeto" }
        val nomeRepo = "hugo-$slug"
        val job = core.jobs.criar("programacao: ${descricao.take(60)}", "programacao", "servidor")

        val sb = StringBuilder()
        var repoUrl: String? = null
        if (core.github.conectado()) {
            val r = core.github.criarRepo(nomeRepo, privado = false)
            if (r.startsWith("http")) {
                repoUrl = r
                val agora = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale("pt", "BR")).format(Date())
                val plano = gerarPlano(descricao)
                core.github.pushArquivo(nomeRepo, "README.md",
                    "# ${nomeRepo}\n\nGerado pelo HUGO AI em $agora.\n\n## Solicitação\n\n$descricao\n\n## Estado\n- [ ] requisitos refinados\n- [ ] arquitetura definida\n- [ ] implementação\n- [ ] testes\n",
                    "hugo: esqueleto inicial", "main")
                core.github.pushArquivo(nomeRepo, "PLAN.md", plano, "hugo: plano v1", "main")
                core.github.pushArquivo(nomeRepo, ".gitignore", "*.iml\nbuild/\n.gradle/\n.DS_Store\nnode_modules/\n__pycache__/\ndist/\n", "hugo: gitignore", "main")
                sb.append("repositório criado: $repoUrl\nleia-me + plano inicial publicados.\n")
            } else sb.append("falha ao criar repositório: $r\n")
        } else {
            sb.append("GitHub não conectado (Configurações): tarefa guardada localmente.\n")
        }

        val srv = core.github.servidor
        if (srv.isNotBlank()) {
            val resp = httpPostJson("$srv/tasks", JSONObject()
                .put("titulo", descricao).put("repo", nomeRepo).put("job_id", job.id).toString(), null)
            sb.append("servidor: ${resp?.take(220)}\n")
            core.jobs.marcar(job.id, "aguardando_servidor", "plano_pronto")
        } else {
            core.jobs.marcar(job.id, "aguardando_servidor", "local")
            sb.append("servidor não configurado: configure a URL do api-gateway em Configurações para execução remota.\n")
        }
        sb.append("registro da tarefa preservado (retomável após queda).")
        return sb.toString()
    }

    private fun gerarPlano(descricao: String): String {
        val motor = core.models.motorProntoParaChat() ?: return templatePlano(descricao)
        return try {
            val prompt = "Você é arquiteto de software. Para a solicitação abaixo, retorne um PLANO.md curto em português: objetivo, stack, módulos, etapas numeradas, riscos. Solicitação: $descricao"
            val p = core.engines.completar(prompt, emptyList()) { }
            p.ifBlank { templatePlano(descricao) }
        } catch (e: Exception) { templatePlano(descricao) }
    }

    private fun templatePlano(d: String) = "# Plano (template inicial)\n\nSolicitação: $d\n\nEtapas:\n1. Refinar requisitos com o dono.\n2. Definir arquitetura e stack.\n3. Esqueleto do projeto.\n4. Implementação por módulo com testes.\n5. CI + publicação.\n"

    fun tarefas(): List<TarefaDeCodigo> =
        core.jobs.listar().filter { it.categoria == "programacao" }
            .map { TarefaDeCodigo(it.id.take(8), it.rotulo, it.estado, it.checkpoint ?: "") }

    private fun httpPostJson(url: String, corpo: String, token: String?): String? = try {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("User-Agent", "hugo-ai/0.1")
        token?.let { conn.setRequestProperty("X-HUGO-TOKEN", it) }
        conn.connectTimeout = 15_000; conn.readTimeout = 30_000
        conn.outputStream.use { it.write(corpo.toByteArray()) }
        val codigo = conn.responseCode
        val s = if (codigo in 200..299) conn.inputStream else conn.errorStream
        "HTTP $codigo ${s?.bufferedReader()?.readText()?.take(160) ?: ""}"
    } catch (e: Exception) { "erro: ${e.message}" }
}
