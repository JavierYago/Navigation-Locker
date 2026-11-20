package com.navigationlocker.detection

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.navigationlocker.R
import com.navigationlocker.ui.MainActivity

object Notifications {
    private const val CHANNEL_ID = "driving"
    const val DRIVING_ID = 1
    const val TEXT_CONFIRMING = "Vehículo detectado: comprobando velocidad…"
    const val TEXT_DRIVING = "Conduciendo: apps que distraen bloqueadas"
    const val TEXT_BLOCKER_DOWN = "⚠ El bloqueo está detenido. Abre Navigation Locker para reactivarlo"

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "Detección de conducción", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Aparece solo durante un trayecto"
            setShowBadge(false)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun build(context: Context, text: String): Notification {
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_steering)
            .setContentTitle("Navigation Locker")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    fun update(context: Context, text: String) {
        context.getSystemService(NotificationManager::class.java).notify(DRIVING_ID, build(context, text))
    }
}
