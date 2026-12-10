package br.drael.hugo.core.diag

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Diagnóstico persistente do Hugo AI.
 *
 * Objetivo: nunca mais ficar sem saber a causa real de um encerramento.
 * Grava em arquivo local (sobrevive à reabertura) e no logcat:
 *  - exceções Kotlin com tipo, mensagem, stack trace e thread (registrarFalha);
 *  - motivo real do último encerramento anormal via ApplicationExitInfo;
 *  - estado do motor, modelo selecionado e memória no momento da falha.
 *
 * Nunca expõe chaves, senhas ou conteúdo de conversa.
 */
object Diagnostico {

    private const val ARQ_SAIDA = "diag_ultima_saida.txt"
    private const val ARQ_FALHA = "diag_ultima_falha.txt"
    private const val TAG = "HugoDiag"

    /** Estado do motor no momento da falha (preenchido pelo app antes de inferir). */
    @Volatile var estadoMotor: String = "não inicializado"

    /** Modelo em uso no momento da falha. */
    @Volatile var modeloSelecionado: String = "nenhum"
    /** Motivo concreto devolvido pelo motor (mensagem do proprio llama.cpp). */
    @Volatile var motivoMotor: String = ""

    /** Etapa de processamento em andamento. */
    @Volatile var etapaAtual: String = "ocioso"

    private fun agora(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

    private fun versao(ctx: Context): String {
        return try {
            val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            val nome = pi.versionName ?: "?"
            val codigo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                pi.longVersionCode else pi.versionCode.toLong()
            "$nome (código $codigo)"
        } catch (e: Throwable) {
            "desconhecida"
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

    /**
     * Registra uma falha com TODOS os detalhes disponíveis.
     * Chamado de qualquer ponto do código (inclusive de corrotinas) antes de
     * apresentar a mensagem ao usuário.
     */
    fun registrarFalha(ctx: Context, origem: String, t: Throwable) {
        val sb = StringWriter()
        val pw = PrintWriter(sb)
        pw.println("=== Falha registrada em $origem ===")
        pw.println("Data/hora: ${agora()}")
        pw.println("Versão do app: ${versao(ctx)}")
        pw.println("Tipo da exceção: ${t.javaClass.name}")
        pw.println("Mensagem: ${t.message ?: "(sem mensagem)"}")
        pw.println("Thread: ${Thread.currentThread().name}")
        pw.println("Etapa: $etapaAtual")
        pw.println("Modelo selecionado: $modeloSelecionado")
        pw.println("Estado do motor: $estadoMotor")
        pw.println("Memória livre: ${memoriaLivreMb(ctx)} MB")
        pw.println("Aparelho: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        pw.println("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
        var causa = t.cause
        var nivel = 1
        while (causa != null && nivel <= 3) {
            pw.println("Causa $nivel: ${causa.javaClass.name}: ${causa.message}")
            causa = causa.cause
            nivel++
        }
        pw.println("--- stack trace ---")
        t.printStackTrace(pw)
        pw.flush()
        val texto = sb.toString()
        try {
            File(ctx.filesDir, ARQ_FALHA).writeText(texto)
        } catch (e: Throwable) {
            // gravação nunca deve derrubar o app
        }
        Log.e(TAG, texto)
    }

    /** Lê a última saída anormal do processo (ApplicationExitInfo) e grava um resumo. */
    fun registrarUltimaSaida(ctx: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = am.getHistoricalProcessExitReasons(ctx.packageName, 0, 5)
                .firstOrNull { it.reason != ApplicationExitInfo.REASON_USER_REQUESTED }
                ?: return
            val motivo = when (info.reason) {
                ApplicationExitInfo.REASON_LOW_MEMORY ->
                    "MEMÓRIA INSUFICIENTE — o Android encerrou o processo (OOM)"
                ApplicationExitInfo.REASON_SIGNALED ->
                    "FALHA NATIVA — processo morto pelo sinal ${info.status} (provável crash no llama.cpp)"
                ApplicationExitInfo.REASON_CRASH ->
                    "EXCEÇÃO NÃO TRATADA no código Kotlin"
                ApplicationExitInfo.REASON_CRASH_NATIVE ->
                    "CRASH NATIVO (SIGSEGV/SIGABRT)"
                ApplicationExitInfo.REASON_ANR ->
                    "SEM RESPOSTA (ANR) — travamento da thread principal"
                else -> "encerramento inesperado (código ${info.reason})"
            }
            val texto = buildString {
                appendLine("Última saída anormal do Hugo AI:")
                appendLine("Data/hora: ${agora()}")
                appendLine("Motivo: $motivo")
                appendLine("Descrição do sistema: ${info.description ?: "(sem descrição)"}")
                appendLine("PSS: ${info.pss} KB · RSS: ${info.rss} KB")
                appendLine("Versão do app: ${versao(ctx)}")
                appendLine("Aparelho: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
                appendLine("Memória livre agora: ${memoriaLivreMb(ctx)} MB")
            }
            File(ctx.filesDir, ARQ_SAIDA).writeText(texto)
            Log.e(TAG, texto)
        } catch (e: Throwable) {
            Log.e(TAG, "não foi possível ler ApplicationExitInfo", e)
        }
    }

    fun ultimaSaida(ctx: Context): String {
        val f = File(ctx.filesDir, ARQ_SAIDA)
        return if (f.exists()) f.readText() else ""
    }

    fun ultimaFalha(ctx: Context): String {
        val f = File(ctx.filesDir, ARQ_FALHA)
        return if (f.exists()) f.readText() else ""
    }

    /** Há falha registrada que ainda não foi mostrada ao usuário? */
    fun haFalhaNova(ctx: Context): Boolean = try {
        val f = File(ctx.filesDir, ARQ_FALHA)
        f.exists() && f.length() > 0
    } catch (e: Throwable) {
        false
    }

    fun limpar(ctx: Context) {
        File(ctx.filesDir, ARQ_SAIDA).delete()
        File(ctx.filesDir, ARQ_FALHA).delete()
    }

    /**
     * Lista as pastas verificadas e os modelos realmente encontrados.
     * Somente leitura: não baixa, não move e não apaga nada.
     */
    private fun varreduraModelos(ctx: Context): String = buildString {
        val pastas = buildList {
            add(File(ctx.filesDir, "modelos"))
            add(File(ctx.filesDir, "models"))
            runCatching { ctx.getExternalFilesDir(null) }.getOrNull()?.let {
                add(it); add(File(it, "modelos")); add(File(it, "models"))
            }
            runCatching {
                android.os.Environment.getExternalStoragePublicDirectory(
                    android.os.Environment.DIRECTORY_DOWNLOADS
                )
            }.getOrNull()?.let { add(it) }
        }
        var total = 0
        for (dir in pastas) {
            val arquivos = runCatching { dir.listFiles() }.getOrNull()
            val modelos = arquivos?.filter {
                it.isFile && (it.name.endsWith(".gguf", true) || it.name.endsWith(".bin", true))
            } ?: emptyList()
            val situacao = when {
                !dir.exists() -> "pasta não existe"
                arquivos == null -> "sem permissão de leitura"
                else -> "${modelos.size} modelo(s)"
            }
            appendLine("Pasta ${dir.absolutePath} — $situacao")
            for (f in modelos.sortedByDescending { it.length() }.take(8)) {
                total++
                appendLine("  • ${f.name} — ${f.length() / (1024 * 1024)} MB")
            }
        }
        if (total == 0) appendLine("Nenhum arquivo .gguf/.bin encontrado nas pastas acima.")
    }

    /**
     * Diagnóstico completo, pronto para copiar e enviar.
     * Não inclui credenciais, chaves de API nem conteúdo de conversas.
     */
    fun texto(ctx: Context): String = buildString {
        appendLine("=== Diagnóstico Hugo AI ===")
        appendLine(EnvioDiagnostico.relatorio(br.drael.hugo.core.settings.SettingsStore(ctx)))
        appendLine("Data/hora: ${agora()}")
        appendLine("Versão do app: ${versao(ctx)}")
        appendLine("Aparelho: ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("ABI: ${Build.SUPPORTED_ABIS.joinToString()}")
        appendLine("Memória livre: ${memoriaLivreMb(ctx)} MB")
        appendLine("Etapa atual: $etapaAtual")
        appendLine("Modelo selecionado: $modeloSelecionado")
        appendLine("Estado do motor: $estadoMotor")
        val lib = runCatching { br.drael.hugo.core.engine.LlamaEngine.libPronta() }.getOrDefault(false)
        appendLine("Biblioteca nativa: ${if (lib) "carregada" else "NÃO carregada"}")
        if (!lib) {
            val erro = runCatching { br.drael.hugo.core.engine.LlamaEngine.Native.erroCarga }.getOrDefault("")
            if (erro.isNotBlank()) appendLine("Erro ao carregar a biblioteca: $erro")
        }
        val motor = runCatching { br.drael.hugo.core.engine.LlamaEngine() }.getOrNull()
        if (motor != null) {
            appendLine("Motor embutido: ${motor.versaoMotor()}")
            appendLine("ABI da biblioteca: ${motor.abi()}")
            val erroMotor = motor.ultimoErro
            if (erroMotor.isNotBlank()) appendLine("Último erro do motor: $erroMotor")
        }
        appendLine("Autoteste JNI: ${AutotesteJni.ultimoResultado}")
        appendLine("Autoteste de inferência: ${AutotesteInferencia.ultimoResultado}")
        if (motivoMotor.isNotBlank()) appendLine("Motivo do motor: $motivoMotor")

        appendLine()
        appendLine("--- MODELOS NO APARELHO ---")
        append(varreduraModelos(ctx))

        val falha = ultimaFalha(ctx)
        val saida = ultimaSaida(ctx)
        if (falha.isNotBlank()) {
            appendLine()
            appendLine("--- ÚLTIMA EXCEÇÃO (detalhada) ---")
            append(falha)
        }
        if (saida.isNotBlank()) {
            appendLine()
            appendLine("--- ÚLTIMO ENCERRAMENTO ANORMAL ---")
            append(saida)
        }
        if (falha.isBlank() && saida.isBlank()) {
            appendLine()
            appendLine("Nenhuma falha registrada desde a instalação.")
        }
    }
}
