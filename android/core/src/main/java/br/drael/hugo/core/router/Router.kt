package br.drael.hugo.core.router

import br.drael.hugo.core.probe.HwProbe

data class Decisao(val alvo: String, val motivo: String)

/**
 * Modo automático (seção 6): decide local/remoto por critérios mensuráveis.
 * Local sempre priorizado quando satisfatório; cada decisão fica registrada na auditoria.
 */
class Router(private val probe: HwProbe) {

    private val palavrasVideo = listOf("vídeo", "video", "renderizar", "animação longa", "filme")
    private val palavrasPesar = listOf("compil", "treinar", "fine-tune", "fine-tuning", "gerar vídeo")

    fun decidir(tarefa: String): Decisao {
        val t = tarefa.lowercase()
        if (palavrasVideo.any { t.contains(it) })
            return Decisao("remoto", "classe de geração de vídeo exige GPU")
        if (palavrasPesar.any { t.contains(it) })
            return Decisao("remoto", "processamento intensivo (compilação/treino)")

        val r = probe.relatorio
        if (r != null) {
            if (t.length / 4 > 8000) return Decisao("remoto", "contexto acima do teto local (~8k tokens)")
            if (r.ramLivreMB < 1536) return Decisao("remoto", "RAM livre baixa (${r.ramLivreMB / 1024} GB)")
            if (r.bateriaNivel in 1..12 && r.bateriaTemperaturaC > 38.0)
                return Decisao("remoto", "bateria crítica durante tarefa longa")
        }
        return Decisao("local", "tarefa dentro das capacidades locais estimadas")
    }
}
