package br.drael.hugo.service

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Automação nativa do Android (API oficial): leitura de telas, eventos de janela e gesturas.
 * Uso sempre condicionado à Central de Permissões (etapa 5 completa).
 */
class HugoAccessibilityService : AccessibilityService() {
    companion object {
        var instancia: HugoAccessibilityService? = null
        var ultimaInteracaoEm = 0L
        var pacoteAtivo = ""
    }

    override fun onServiceConnected() { instancia = this }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        ultimaInteracaoEm = SystemClock.elapsedRealtime()
        event?.let {
            if (it.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
                pacoteAtivo = it.packageName?.toString() ?: ""
        }
    }

    override fun onInterrupt() {}

    fun capturarTelaTexto(): String {
        val raiz = rootInActiveWindow ?: return "(sem acesso à janela ativa)"
        val sb = StringBuilder()
        var n = 0
        fun visita(node: AccessibilityNodeInfo) {
            if (n >= 150) return
            node.text?.takeIf { it.isNotBlank() }?.let { sb.append(it).append("\n"); n++ }
            node.contentDescription?.takeIf { it.isNotBlank() }?.let { sb.append(it).append("\n") }
            for (i in 0 until node.childCount) {
                val c = node.getChild(i) ?: continue
                visita(c)
                c.recycle()
            }
        }
        visita(raiz)
        raiz.recycle()
        return sb.toString().ifBlank { "(tela sem texto acessível)" }.take(4000)
    }

    fun irParaHome(): Boolean = try { performGlobalAction(GLOBAL_ACTION_HOME) } catch (e: Exception) { false }
}
