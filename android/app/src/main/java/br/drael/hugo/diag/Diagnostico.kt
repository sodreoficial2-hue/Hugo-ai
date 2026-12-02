package br.drael.hugo.diag

import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

object Diagnostico {

    private const val ARQ = "diag_ultima_saida.txt"

    /** Lê a última saída anormal do processo e grava um resumo legível. */
    fun registrarUltimaSaida(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 3)
                .firstOrNull { it.reason != ApplicationExitInfo.REASON_USER_REQUESTED }
                ?: return
            val motivo = when (info.reason) {
                ApplicationExitInfo.REASON_LOW_MEMORY -> "MEMÓRIA INSUFICIENTE (OOM) — o Android encerrou o processo"
                ApplicationExitInfo.REASON_SIGNALED -> "FALHA NATIVA (sinal ${info.status}) — provável crash no llama.cpp"
                ApplicationExitInfo.REASON_CRASH -> "EXCEÇÃO NÃO TRATADA no código Kotlin"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH NATIVO (SIGSEGV/SIGABRT)"
                ApplicationExitInfo.REASON_ANR -> "SEM RESPOSTA (ANR) — travamento da thread principal"
                else -> "encerramento inesperado (código ${info.reason})"
            }
            val texto = buildString {
                appendLine("Última saída anormal do Hugo AI:")
                appendLine("Motivo: $motivo")
                appendLine("Descrição: ${info.description ?: "sem descrição"}")
                appendLine("PSS no momento: ${info.pss} KB · RSS: ${info.rss} KB")
                appendLine("Aparelho: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
            }
            File(ctx.filesDir, ARQ).writeText(texto)
        } catch (e: Throwable) {
            // Diagnóstico nunca deve derrubar o app.
        }
    }

    /** Texto do último diagnóstico, ou vazio se não houve falha. */
    fun ultimaSaida(ctx: Context): String {
        val f = File(ctx.filesDir, ARQ)
        return if (f.exists()) f.readText() else ""
    }

    /** Diagnóstico completo, pronto para copiar e enviar ao desenvolvedor. */
    fun texto(ctx: Context): String = buildString {
        appendLine("=== Diagnóstico Hugo AI ===")
        appendLine("Aparelho: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
        appendLine("Memória livre: ${memoriaLivreMb(ctx)} MB")
        val lib = runCatching { br.drael.hugo.core.engine.LlamaEngine.libPronta() }.getOrDefault(false)
        appendLine("Biblioteca nativa: ${if (lib) "carregada" else "NÃO carregada"}")
        val ult = ultimaSaida(ctx)
        if (ult.isNotBlank()) {
            appendLine()
            append(ult)
        } else {
            appendLine("Nenhuma falha registrada desde a última abertura.")
        }
    }

    private fun memoriaLivreMb(ctx: Context): Long = try {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        mi.availMem / (1024 * 1024)
    } catch (e: Throwable) {
        -1L
    }

    fun limpar(ctx: Context) {
        File(ctx.filesDir, ARQ).delete()
    }

    /** Registra uma falha nova com tipo, mensagem e stack trace completos.
     *  Salva em filesDir/ultima_falha.txt e no logcat.
     */
    fun registrarFalha(origem: String, throwable: Throwable) {
        val sb = StringWriter()
        val pw = PrintWriter(sb)
        pw.println("=== Falha em: $origem ===")
        pw.println("Tipo: ${throwable::javaClass.name}")
        pw.println("Mensagem: ${throwable.message}")
        pw.println("Thread: ${Thread.currentThread().name}")
        pw.println("Build: ${Build.VERSION.SDK_INT} (${Build.MODEL})")
        pw.println("========================================")
        throwable.printStackTrace(pw)
        pw.flush()
        val log = sb.toString()

        try {
            val f = File(ctx.filesDir, "ultima_falha.txt")
            f.writeText(log)
            Log.e("HugoDiagnostico", log)
        } catch (e: Exception) {
            Log.e("HugoDiagnostico", "Falha ao salvar diagnóstico", e)
        }
    }
}
