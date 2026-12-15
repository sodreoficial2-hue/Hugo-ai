package br.drael.hugo.core

import org.junit.Assert.*
import org.junit.Test

class ImagemPedidoTest {
    @Test fun reconheceFormasNaturaisDePedirImagem() {
        for (t in listOf("Gere uma imagem de um gato", "Me gera uma foto de praia", "Quero uma imagem de um farol",
            "Você pode criar um logotipo para minha loja?", "Imagine uma ilustração de um dragão"))
            assertTrue(t, ImagemHibrida.pedido(t, false))
        for (t in listOf("Quero saber como funcionam as imagens", "Explique geração de imagem", "Restaure esta foto"))
            assertFalse(t, ImagemHibrida.pedido(t, false))
        assertTrue(ImagemHibrida.pedido("Corrija os riscos desta foto antiga", true))
    }

    @Test fun restauracaoVaiParaAIaENaoParaOFiltroLocal() {
        assertNull(EditorImagem.selecionar("Corrija os riscos da foto antiga"))
        assertNull(EditorImagem.selecionar("Melhore a foto desfocada"))
        assertEquals(EditorImagem.Ajuste.BRILHO, EditorImagem.selecionar("Aumente o brilho da foto")?.ajuste)
    }

    @Test fun edicaoMantemProporcaoDaFoto() {
        assertEquals(1024 to 768, ImagemHibrida.dimensoes(4000, 3000))
        assertEquals(576 to 1024, ImagemHibrida.dimensoes(1080, 1920))
        assertEquals(1024 to 256, ImagemHibrida.dimensoes(5000, 100))
    }
}
