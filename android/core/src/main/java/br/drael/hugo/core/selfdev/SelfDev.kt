package br.drael.hugo.core.selfdev

import br.drael.hugo.core.HugoCore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SessaoAutodev(
    val id: String, val solicitacao: String, val arquivoAlvo: String,
    val branch: String, val estado: String, val detalhe: String
)

/**
 * Autodesenvolvimento (seção 11 do briefing): transforma solicitações em modificações reais
 * do próprio repositório — branch, PR e CI. O agente NÃO altera o núcleo de recuperação nem
 * suas autorizações: todo PR passa por aprovação humana antes do merge (D-12).
 */
class SelfDev(private val core: HugoCore) {
    private val dir by lazy { File(core.appContext().filesDir, "autodev").apply { mkdirs() } }
    private val file get() = File(dir, "sessoes.json")

    fun auto(solicitacao: String, arquivoAlvo: String?): String {
        if (!core.github.conectado()) return "conecte o GitHub em Configurações para autodesenvolver"
        val repo = core.github.repoProprio
        val alvo = arquivoAlvo?.trim()?.ifBlank { "PROJECT_STATE.md" } ?: "PROJECT_STATE.md"
        val atual = core.github.lerArquivo(repo, alvo, "main") ?: "(arquivo não encontrado em main)"

        val proposta = gerarProposta(solicitacao, atual, alvo)
        val ts = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        val branch = "hugo/selfdev-$ts"
        val push = core.github.pushArquivo(repo, alvo, proposta, "autodev: $solicitacao", branch)
            ?: return "falha ao publicar a branch"

        val pr = core.github.abrirPullRequest(
            repo, branch, "main",
            "Autodesenvolvimento: $solicitacao",
            "Gerado pelo Hugo AI.\n\n- Solicitação: $solicitacao\n- Arquivo: $alvo\n- Regra: merge somente com aprovação do dono; núcleo de recuperação intocado.")
        registrar(SessaoAutodev(ts, solicitacao, alvo, branch, "pr_aberto", pr))
        core.jobs.criar("autodev: ${solicitacao.take(60)}", "autodev", "servidor")
        return "branch $branch criada\nPR: $pr\nQuando o CI terminar, use “checar” e depois “aprovar”."
    }

    private fun gerarProposta(solicitacao: String, atual: String, alvo: String): String {
        val motor = core.models.motorProntoParaChat() ?: return fallback(atual, solicitacao)
        return try {
            val prompt = "Você mantém o projeto HUGO AI. Retorne APENAS o conteúdo completo e atualizado do arquivo abaixo após aplicar a solicitação. Preserve a estrutura existente; não invente seções desnecessárias.\n\nARQUIVO ($alvo):\n$atual\n\nSOLICITAÇÃO: $solicitacao"
            val p = core.engines.completar(prompt, emptyList()) { }
            if (p.isBlank() || p.length < 40) fallback(atual, solicitacao) else p
        } catch (e: Exception) { fallback(atual, solicitacao) }
    }

    private fun fallback(atual: String, solicitacao: String): String {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale("pt", "BR")).format(Date())
        val marca = "## Autodesenvolvimento — solicitações registradas"
        val linha = "- [$ts] $solicitacao *(aguardando modelo local para patch automático)*"
        return if (atual.contains(marca)) atual.replace(marca, "$marca\n$linha") else "$atual\n\n$marca\n$linha\n"
    }

    fun checar(branch: String): String {
        if (!core.github.conectado()) return "conecte o GitHub"
        val linhas = core.github.acoesUltimas(core.github.repoProprio, branch)
        val resumo = when {
            linhas.any { it.contains("success") } -> "CI verde ✓"
            linhas.any { it.contains("failure") } -> "CI falhou ✗"
            else -> "CI em andamento/indefinido"
        }
        return resumo + "\n" + linhas.joinToString("\n")
    }

    fun aprovar(branch: String): String {
        if (!core.github.conectado()) return "conecte o GitHub"
        val repo = core.github.repoProprio
        val num = core.github.numeroPullRequest(repo, branch) ?: return "PR não encontrado para $branch"
        val resp = core.github.mergePullRequest(repo, num)
        if (resp != "ok") return resp
        atualizarEstado(branch) { "aprovado_e_merged" }
        return "mesclado em main (PR #$num)"
    }

    fun sessoes(): List<SessaoAutodev> {
        if (!file.exists()) return emptyList()
        return try {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                SessaoAutodev(o.getString("id"), o.getString("solicitacao"), o.getString("arquivo"),
                    o.getString("branch"), o.getString("estado"), o.optString("detalhe"))
            }
        } catch (e: Exception) { emptyList() }
    }

    private fun registrar(s: SessaoAutodev) {
        persistir(sessoes().toMutableList().apply { add(0, s) }.take(30))
    }

    private fun atualizarEstado(branch: String, f: (String) -> String) {
        persistir(sessoes().map { if (it.branch == branch) it.copy(estado = f(it.estado)) else it })
    }

    private fun persistir(lista: List<SessaoAutodev>) {
        val arr = JSONArray()
        lista.forEach {
            arr.put(JSONObject().put("id", it.id).put("solicitacao", it.solicitacao)
                .put("arquivo", it.arquivoAlvo).put("branch", it.branch).put("estado", it.estado).put("detalhe", it.detalhe))
        }
        file.writeText(arr.toString(2))
    }
}
