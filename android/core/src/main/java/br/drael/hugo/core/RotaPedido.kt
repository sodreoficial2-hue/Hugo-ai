package br.drael.hugo.core

internal data class RotaPedido(val local: Boolean, val nuvem: Boolean) {
    companion object {
        fun decidir(modo: String, autorizado: Boolean, requerMultimodal: Boolean) =
            RotaPedido(modo !in setOf("remoto","manual") && !requerMultimodal, modo != "local" && autorizado)
    }
}
