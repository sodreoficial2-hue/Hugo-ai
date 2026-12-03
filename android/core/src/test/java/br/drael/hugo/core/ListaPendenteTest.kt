package br.drael.hugo.core

import org.junit.Assert.*
import org.junit.Test

class ListaPendenteTest {
    private val fim = "prompt=31 decode=0 tokens=54 fim=EOG caracteres=177"
    @Test fun reconheceCasoDoRealme() {
        assertTrue(ListaPendente.detectar("Use perguntas claras. Aqui estão algumas dicas:", fim))
        assertTrue(ListaPendente.detectar("Seguem os passos:", fim.replace("EOG","limite")))
    }
    @Test fun preservaConclusaoECancelamento() {
        assertFalse(ListaPendente.detectar("Aqui estão algumas dicas:\n1. Seja breve.", fim))
        assertFalse(ListaPendente.detectar("Brasília", fim))
        assertFalse(ListaPendente.detectar("Aqui estão algumas dicas:", fim.replace("EOG","cancelado")))
        assertFalse(ListaPendente.detectar("Aqui estão algumas dicas:", fim.replace("decode=0","decode=-1")))
    }
}
