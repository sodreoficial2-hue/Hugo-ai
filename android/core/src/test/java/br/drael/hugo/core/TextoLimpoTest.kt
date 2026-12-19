package br.drael.hugo.core

import org.junit.Assert.assertEquals
import org.junit.Test

class TextoLimpoTest {
    @Test fun tiraMarcacaoMantendoOTexto() {
        val md = """
            ## Receita de bolo
            **Ingredientes** e *dicas*:
            - 2 ovos
            * 1 xícara de `farinha`
            1. Misture tudo.
            > Veja [o site](https://exemplo.com).
            ---
            | Item | Preço |
            |------|------:|
            | Ovo  | 1,00  |
            ```kotlin
            val nome_do_arquivo = 5 * 3
            ```
        """.trimIndent()
        assertEquals("""
            Receita de bolo
            Ingredientes e dicas:
            2 ovos
            1 xícara de farinha
            1. Misture tudo.
            Veja o site.

            Item; Preço
            Ovo; 1,00
            val nome_do_arquivo = 5 * 3
        """.trimIndent(), TextoLimpo.limpar(md))
    }

    @Test fun limpaTextoParcialAindaSemFechar() {
        assertEquals("Isto é importante", TextoLimpo.limpar("Isto é **importante"))
    }
}
