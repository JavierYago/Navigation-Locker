package com.navigationlocker.block

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.navigationlocker.data.DrivingStateStore
import com.navigationlocker.data.TripHistory
import com.navigationlocker.data.TripLog
import com.navigationlocker.detection.Notifications
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Mientras se bloquea:
 *  - Retira de la barra las notificaciones de apps bloqueadas, para que no se pueda responder
 *    a un WhatsApp desde ahí. Los mensajes siguen en cada app; no se pierde nada.
 *  - Silencia sonido y vibración de las notificaciones (la misma señal que usa Android Auto).
 *    Las llamadas no se tocan.
 * Al terminar, publica un resumen ("Mientras conducías: WhatsApp (3)…").
 */
class NotificationGuardService : NotificationListenerService() {

    private val scope = MainScope()
    private var watchJob: Job? = null
    /** Paquete → número de notificaciones retiradas en este trayecto. */
    private val hidden = LinkedHashMap<String, Int>()
    private var guarding = false

    override fun onListenerConnected() {
        super.onListenerConnected()
        TripLog.log("Acceso a notificaciones conectado")
        watchJob?.cancel()
        watchJob = scope.launch {
            DrivingStateStore.status
                .map { it.isBlocking }
                .distinctUntilChanged()
                .collect { blocking -> if (blocking) startGuarding() else stopGuarding() }
        }
    }

    override fun onListenerDisconnected() {
        watchJob?.cancel()
        watchJob = null
        super.onListenerDisconnected()
    }

    private fun startGuarding() {
        if (guarding) return
        guarding = true
        runCatching { requestListenerHints(HINT_HOST_DISABLE_NOTIFICATION_EFFECTS) }
        val active = runCatching { activeNotifications }.getOrNull().orEmpty()
        active.forEach(::hideIfNeeded)
        TripLog.log("Notificaciones silenciadas (${hidden.values.sum()} retiradas al empezar)")
    }

    private fun stopGuarding() {
        if (!guarding) return
        guarding = false
        runCatching { requestListenerHints(0) }
        if (hidden.isNotEmpty()) {
            val labels = hidden.map { (pkg, count) -> "${label(pkg)} ($count)" }
            val firstApp = hidden.keys.first()
            Notifications.postTripSummary(this, labels, packageManager.getLaunchIntentForPackage(firstApp))
            TripLog.log("Resumen de notificaciones retiradas: ${labels.joinToString()}")
            hidden.clear()
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (guarding) hideIfNeeded(sbn)
    }

    private fun hideIfNeeded(sbn: StatusBarNotification) {
        val n = sbn.notification
        val hide = NotificationRules.shouldHide(
            pkg = sbn.packageName,
            ownPackage = packageName,
            appAllowed = AllowList.isAllowed(this, sbn.packageName),
            clearable = sbn.isClearable,
            ongoing = sbn.isOngoing,
            category = n.category,
        )
        if (!hide) return
        runCatching { cancelNotification(sbn.key) }
        // Los resúmenes de grupo no cuentan como mensaje.
        if (n.flags and Notification.FLAG_GROUP_SUMMARY == 0) {
            hidden[sbn.packageName] = (hidden[sbn.packageName] ?: 0) + 1
            TripHistory.onNotificationHidden()
        }
    }

    private fun label(pkg: String): String = runCatching {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    override fun onDestroy() {
        if (guarding) runCatching { requestListenerHints(0) }
        scope.cancel()
        super.onDestroy()
    }
}
