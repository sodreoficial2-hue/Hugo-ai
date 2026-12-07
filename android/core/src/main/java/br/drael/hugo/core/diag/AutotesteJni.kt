package br.drael.hugo.core.diag

import android.util.Log
import br.drael.hugo.core.engine.LlamaEngine

/**
 * Autoteste da ponte JNI.
 *
 * Invoca DE VERDADE os métodos nativos, sem precisar de modelo carregado. Existe porque
 * a v0.1.11 falhava com `UnsatisfiedLinkError` só quando o usuário enviava uma mensagem —
 * o build passava, o app abria, e a ligação Kotlin<->C++ nunca era exercitada.
 *
 * O resultado é escrito no logcat com o marcador [MARCADOR], o que permite ao CI
 * (emulador x86_64) exigir `jni=OK` antes de publicar qualquer versão.
 *
 * Nunca lança: devolve sempre uma linha legível.
 */
object AutotesteJni {

    const val MARCADOR = "HUGO_SELFTEST"

    /** Último resultado do autoteste, exibido no diagnóstico. */
    @Volatile var ultimoResultado: String = "não executado"

    fun executar(): String {
        val linha = try {
            if (!LlamaEngine.Native.libPronta()) {
                "jni=INDISPONIVEL biblioteca nativa nao carregou: ${LlamaEngine.Native.erroCarga}"
            } else {
                // 1) consulta de estado: prova que o simbolo nativo foi resolvido.
                val pronto = LlamaEngine.Native.nativoPronto()
                // 2) carga com caminho inexistente: DEVE devolver negativo, sem excecao.
                //    E aqui que a v0.1.11 estourava UnsatisfiedLinkError.
                val codigo = LlamaEngine.Native.nativoCarregar("/nao/existe/hugo-autoteste.gguf", 512)
                // 3) descarregamento e cancelamento tambem precisam existir.
                LlamaEngine.Native.nativoDescarregar()
                LlamaEngine.Native.nativoCancelar()
                // O erro acima foi PROPOSITAL (caminho inexistente). Apaga para que o
                // diagnóstico não mostre uma falha que nunca ocorreu de verdade.
                LlamaEngine.Native.nativoLimparErro()
                // 4) identidade do motor: distingue motor real de stub.
                val motor = LlamaEngine.Native.nativoVersaoMotor()
                val abi = LlamaEngine.Native.nativoAbi()
                // 5) o erro do teste acima NAO pode sobrar no diagnostico.
                //    O CI exige erroLimpo=true (ver startup-smoke.sh).
                val limpo = LlamaEngine.Native.nativoUltimoErro()
                "jni=OK pronto=$pronto cargaInexistente=$codigo motor=$motor abi=$abi erroLimpo=${limpo.isEmpty()}"
            }
        } catch (e: Throwable) {
            "jni=FALHOU ${e.javaClass.name}: ${e.message}"
        }
        ultimoResultado = linha
        Log.i(MARCADOR, linha)
        return linha
    }
}
