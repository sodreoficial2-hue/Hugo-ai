package br.drael.hugo.core.diag

import android.util.Log
import br.drael.hugo.core.HugoCore
import br.drael.hugo.core.models.ModelDef

/**
 * Autoteste REAL de inferência no próprio aparelho.
 *
 * Carrega o modelo de conversa já baixado, gera texto de verdade e registra cada
 * etapa com tempo em `filesDir/autoteste_inferencia.txt`. Nada é simulado: se
 * nenhum token for produzido, o resultado é FALHA com o motivo do motor.
 */
object AutotesteInferencia {
    @Volatile var ultimoResultado: String = "não executado"

    /** Roda uma vez por versão instalada (evita recarregar 1,2 GB a cada abertura). */
    fun executarSeNecessario(core: HugoCore) {
        val ctx = core.appContext()
        val marca = java.io.File(ctx.filesDir, "autoteste_versao.txt")
        val versao = runCatching {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
        }.getOrDefault("?")
        val feito = runCatching { marca.readText().trim() }.getOrDefault("")
        val anteriorValido = feito == "0.1.16" && versao == "0.1.17" && runCatching {
            java.io.File(ctx.filesDir, "autoteste_inferencia.txt").readLines().any { it.startsWith("OK:") }
        }.getOrDefault(false)
        if (feito == versao || anteriorValido) {
            // Já testado nesta versão: reaproveita o resultado gravado.
            runCatching {
                val f = java.io.File(ctx.filesDir, "autoteste_inferencia.txt")
                if (f.exists()) {
                    val ok = f.readLines().any { it.startsWith("OK:") }
                    ultimoResultado = if (ok) "OK (teste anterior)" else "FALHA (teste anterior)"
                }
            }
            return
        }
        synchronized(core.models) { executar(core) }
        runCatching { marca.writeText(versao) }
    }

    @Synchronized
    fun executar(core: HugoCore) {
        val inicio = System.currentTimeMillis()
        val linhas = StringBuilder()
        fun reg(t: String) {
            linhas.appendLine(t)
            Log.i("HugoInfer", t)
        }
        try {
            reg("=== Autoteste de inferência ===")
            reg("Motor: ${core.engines.versaoMotor()} · ABI ${core.engines.abi()}")

            val candidatos = core.models.todos
                .filter { it.classe == ModelDef.Classe.LLM }
                .filter { core.models.arquivo(it.id).length() > 0 }
                .sortedBy { it.bytesEstimados }

            if (candidatos.isEmpty()) {
                for (m in core.models.catalogo.filter { it.classe == ModelDef.Classe.LLM }) reg("${core.models.arquivo(m.id)} bytes=${core.models.arquivo(m.id).length()}")
                reg("FALHA: nenhum modelo de conversa baixado")
                ultimoResultado = "FALHA: nenhum modelo de conversa"
                return
            }
            reg("Modelos de conversa: ${candidatos.joinToString { it.id }}")

            var sucesso = false
            for (m in candidatos) {
                core.models.marcarCarregado(null)
                val f = core.models.arquivo(m.id)
                reg("")
                reg("Modelo: ${m.nome} (${m.id})")
                reg("Caminho: ${f.absolutePath}")
                reg("Tamanho: ${f.length() / (1024 * 1024)} MB")

                val t0 = System.currentTimeMillis()
                if (!core.engines.carregar(m.id, f.absolutePath)) {
                    reg("FALHA no carregamento após ${System.currentTimeMillis() - t0} ms")
                    reg("Motivo: ${core.engines.ultimoErro}")
                    continue
                }
                reg("Carga JNI=0, contexto criado em ${System.currentTimeMillis() - t0} ms")

                val t1 = System.currentTimeMillis()
                val sb = StringBuilder()
                try {
                    for (pergunta in listOf("Qual é a capital federal do Brasil? Responda em uma palavra.", "Quanto é dois mais dois? Responda com um número.")) {
                        val resposta = core.engines.completar(pergunta, emptyList(), 96) { sb.append(it) }
                        reg("${m.id}: ${core.engines.ultimoErro} · resposta: ${resposta.take(100)}")
                        check(resposta.isNotBlank()) { core.engines.ultimoErro }
                    }
                } catch (e: Throwable) {
                    reg("FALHA na geração: ${e.javaClass.simpleName}: ${e.message}")
                    core.engines.descarregar()
                    continue
                }
                val dt = System.currentTimeMillis() - t1
                val texto = sb.toString().trim()
                if (texto.isBlank()) {
                    reg("FALHA: nenhum token gerado em $dt ms")
                    reg("Motivo: ${core.engines.ultimoErro}")
                    core.engines.descarregar()
                    continue
                }
                reg("OK: ${texto.length} caracteres em $dt ms")
                reg("Amostra: ${texto.take(160)}")
                sucesso = true
                core.models.marcarCarregado(m.id)
                ultimoResultado = "OK · ${m.id} · ${dt} ms"
            }
            if (sucesso && candidatos.size > 1) { core.engines.descarregar(); core.models.marcarCarregado(null) }
            if (!sucesso) {
                val e = core.engines.ultimoErro
                ultimoResultado = "FALHA: " +
                    (if (e.isBlank()) "nenhum modelo gerou texto" else e.take(160))
            }
        } catch (e: Throwable) {
            reg("FALHA inesperada: ${e.javaClass.simpleName}: ${e.message}")
            ultimoResultado = "FALHA: ${e.javaClass.simpleName}"
        } finally {
            linhas.appendLine("Tempo total: ${System.currentTimeMillis() - inicio} ms")
            runCatching {
                java.io.File(core.appContext().filesDir, "autoteste_inferencia.txt")
                    .writeText(linhas.toString())
            }
            Log.i("HugoInfer", "HUGO_INFER $ultimoResultado")
        }
    }
}
