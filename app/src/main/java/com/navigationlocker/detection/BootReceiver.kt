package com.navigationlocker.detection

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.navigationlocker.data.DrivingStateStore
import com.navigationlocker.data.Prefs

/**
 * Al arrancar el móvil o actualizar la app, Android olvida el registro de la detección de vehículo.
 * App.onCreate ya lo vuelve a registrar (se ejecuta al recibir este broadcast).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            // Tras reiniciar no hay ninguna conexión Bluetooth activa.
            Prefs.connectedDevices = emptySet()
            DrivingStateStore.setCarConnected(false)
        }
        ActivityTransitions.register(context)
    }
}
