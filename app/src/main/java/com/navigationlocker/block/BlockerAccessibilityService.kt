package com.navigationlocker.block

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import com.navigationlocker.data.DrivingStateStore
import com.navigationlocker.data.TripHistory
import com.navigationlocker.data.TripLog
import com.navigationlocker.detection.ActivityTransitions
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Detecta qué app pasa a primer plano y, si estamos conduciendo y no está permitida,
 * la tapa con la capa de bloqueo. No consulta nada de forma periódica: solo reacciona
 * a eventos que Android ya genera, así que no tiene coste de batería apreciable.
 */
class BlockerAccessibilityService : AccessibilityService(), BlockActions {

    companion object {
        private val _running = MutableStateFlow(false)

        /**
         * true mientras el servicio está realmente conectado. Puede estar "activado" en Ajustes
         * pero muerto: p. ej. Xiaomi lo mata al cerrar la app desde Recientes y Android no lo
         * vuelve a arrancar hasta que se desactiva y reactiva.
         */
        val running: StateFlow<Boolean> = _running.asStateFlow()
    }

    private val scope = MainScope()
    private lateinit var overlay: BlockOverlay
    private var foregroundApp: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        overlay = BlockOverlay(this, this)
        _running.value = true
        TripLog.log("Servicio de bloqueo conectado")
        // El sistema arranca este servicio al encender el móvil: buen momento para reactivar la detección.
        ActivityTransitions.register(this)
        AllowList.invalidate()
        // Al empezar a conducir con WhatsApp ya abierto se bloquea al momento;
        // al terminar el trayecto (o desbloquear como pasajero) se quita la capa.
        scope.launch {
            DrivingStateStore.status
                .map { it.isBlocking }
                .distinctUntilChanged()
                .collect { update() }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // Eventos de nuestra propia capa, del teclado o de la barra de notificaciones:
        // aparecen encima de la app real, no la sustituyen. Nuestras pantallas reales
        // (MainActivity) sí cuentan: al abrir la app desde una app bloqueada, la capa se quita.
        if (pkg == packageName && !isOwnActivity(event)) return
        if (AllowList.isOverlay(this, pkg)) return
        foregroundApp = pkg
        update()
    }

    /** Las ventanas de nuestras Activities traen su nombre de clase; la capa no. */
    private fun isOwnActivity(event: AccessibilityEvent): Boolean =
        event.className?.toString()?.startsWith("$packageName.ui.") == true

    private fun update() {
        val pkg = foregroundApp
        val mustBlock = pkg != null && DrivingStateStore.current.isBlocking && !AllowList.isAllowed(this, pkg)
        if (mustBlock) {
            if (!overlay.isShowing) {
                TripLog.log("BLOQUEADA: $pkg")
                pkg?.let { TripHistory.onBlockedApp(it) }
            }
            overlay.show()
        } else {
            if (overlay.isShowing) TripLog.log("Bloqueo retirado (app=$pkg, bloqueando=${DrivingStateStore.current.isBlocking})")
            overlay.hide()
        }
    }

    // --- Acciones de la pantalla de bloqueo ---

    override fun dial() = launch(Intent(Intent.ACTION_DIAL))

    override fun emergency() = launch(Intent(Intent.ACTION_DIAL, Uri.parse("tel:112")))

    override fun openApp(pkg: String) {
        packageManager.getLaunchIntentForPackage(pkg)?.let(::launch)
    }

    override fun goHome() {
        overlay.hide()
        performGlobalAction(GLOBAL_ACTION_HOME)
    }

    private fun launch(intent: Intent) {
        // Abrimos la app permitida directamente mientras la capa sigue visible (así ningún fabricante
        // lo considera un arranque "en segundo plano"). No usar GLOBAL_ACTION_HOME aquí: llega
        // unos milisegundos después y taparía la app recién abierta.
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            overlay.hide()
        } catch (e: Exception) {
            Log.w("Blocker", "No se pudo abrir $intent", e)
            TripLog.log("⚠ No se pudo abrir ${intent.`package` ?: intent.action}: ${e.message}")
        }
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        TripLog.log("⚠ Servicio de bloqueo desconectado")
        _running.value = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        _running.value = false
        scope.cancel()
        if (::overlay.isInitialized) overlay.hide()
        super.onDestroy()
    }
}
