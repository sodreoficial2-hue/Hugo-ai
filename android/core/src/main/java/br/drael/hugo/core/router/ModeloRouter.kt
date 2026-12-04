package br.drael.hugo.core.router

import java.text.Normalizer

object ModeloRouter {
    val modos = listOf("Automático", "Resposta rápida", "Máxima qualidade", "Econômico")
    data class Rota(val modelo: String, val limite: Int, val total: Int)
    private val complexa = Regex("""\b(analise|analisar|compare|comparar|depure|depurar|debug|implemente|implementar|algoritmo|arquitetura|demonstre|diagnostique|justifique|detalhad[oa]|passo a passo)\b""")
    fun escolher(pedido: String, modo: String): Rota {
        val texto = Normalizer.normalize(pedido.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("""\p{M}+"""), "")
        val qualidade = modo == "Máxima qualidade" || (modo == "Automático" &&
            (complexa.containsMatchIn(texto) || texto.length > 650 || texto.contains("```")))
        return if (qualidade) Rota("qwen3-4b-q4_k_m", 384, 1536)
        else Rota("qwen3-1-7b-q4_k_m", when (modo) {
            "Econômico" -> 64
            "Resposta rápida" -> 96
            else -> 192
        }, when (modo) {
            "Econômico" -> 256
            "Resposta rápida" -> 384
            else -> 768
        })
    }
}
