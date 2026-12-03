package br.drael.hugo.core

internal object ListaPendente {
    private val anuncio = Regex(
        """(?:^|[.!?\n]\s*)(?:(?:aqui|abaixo)\s+(?:estão|vão|seguem)|seguem|veja|confira|(?:as|os)\s+(?:principais|seguintes))\s+[^.!?:\n]{0,100}\b(?:dicas|passos|etapas|estratégias|sugestões|exemplos|recomendações|opções|maneiras|orientações)\b[^.!?:\n]{0,60}:$""",
        RegexOption.IGNORE_CASE
    )

    fun detectar(resposta: String, diagnostico: String): Boolean {
        if ("decode=0 " !in diagnostico || ("fim=EOG " !in diagnostico && "fim=limite " !in diagnostico)) return false
        return anuncio.containsMatchIn(resposta.trimEnd().trimEnd('*').trimEnd())
    }
}
