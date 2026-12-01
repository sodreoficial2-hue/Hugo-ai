package br.drael.hugo.service

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Leitura de notificações autorizadas (sempre com opt-in explícito do dono). */
class HugoNotificationListener : NotificationListenerService() {
    companion object {
        val ultimas = ArrayDeque<String>()
        @Synchronized
        fun resumo(n: Int = 10): String = ultimas.takeLast(n).joinToString("\n").ifBlank { "(nenhuma)" }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val t = sbn.notification.extras.getString("android.title").orEmpty()
        val b = sbn.notification.extras.getString("android.text").orEmpty()
        synchronized(ultimas) {
            ultimas.addLast("${sbn.packageName} | $t | ${b.take(120)}")
            while (ultimas.size > 30) ultimas.removeFirst()
        }
    }
}
