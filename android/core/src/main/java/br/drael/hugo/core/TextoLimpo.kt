package br.drael.hugo.core

/**
 * Tira a formatação Markdown das respostas das IAs (asteriscos, cerquilhas, crases,
 * tabelas): na tela e no TalkBack ela aparecia como símbolos soltos no meio do texto.
 * Funciona linha a linha, então serve também para o texto parcial durante a escrita.
 */
object TextoLimpo {
    private val cerca = Regex("^\\s*(```|~~~).*$")
    private val titulo = Regex("^\\s{0,3}#{1,6}\\s+")
    private val citacao = Regex("^\\s*>+\\s?")
    private val marcador = Regex("^(\\s*)[-*+•]\\s+")
    private val linhaDivisoria = Regex("^\\s*([-*_=]\\s*){3,}$")
    private val separadorTabela = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$")
    private val imagem = Regex("!\\[([^\\]]*)]\\([^)]*\\)")
    private val link = Regex("\\[([^\\]]+)]\\([^)]*\\)")
    private val negrito = Regex("(\\*\\*|__)(.+?)\\1")
    private val italico = Regex("(?<![\\w*])\\*(?!\\s)(.+?)(?<!\\s)\\*(?![\\w*])|(?<!\\w)_(?!\\s)(.+?)(?<!\\s)_(?!\\w)")
    private val riscado = Regex("~~(.+?)~~")
    private val crase = Regex("`([^`]*)`")

    fun limpar(texto: String): String = texto.lines().mapNotNull { original ->
        var l = original
        if (linhaDivisoria.matches(l)) return@mapNotNull ""
        if (cerca.matches(l) || separadorTabela.matches(l)) return@mapNotNull null
        l = l.replace(titulo, "").replace(citacao, "").replace(marcador, "$1")
        if (l.trimStart().startsWith("|")) l = l.trim().trim('|').split("|").joinToString("; ") { it.trim() }
        l = l.replace(imagem, "$1").replace(link, "$1").replace(negrito, "$2").replace(riscado, "$1")
            .replace(italico) { it.groupValues[1].ifEmpty { it.groupValues[2] } }
            .replace(crase, "$1")
        // Sobras de marcação ainda não fechada durante a escrita.
        l.replace("**", "").replace("__", "").replace("```", "")
    }.joinToString("\n").replace(Regex("\n{3,}"), "\n\n")
}
