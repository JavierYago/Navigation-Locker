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
    private const val SUMMARY_CHANNEL_ID = "trip_summary"
    const val DRIVING_ID = 1
    private const val SUMMARY_ID = 2
    const val TEXT_CONFIRMING = "Vehículo detectado: comprobando velocidad…"
    const val TEXT_DRIVING = "Conduciendo: apps que distraen bloqueadas"
    const val TEXT_WATCHING = "En espera: el móvil está quieto (GPS apagado)"
    const val TEXT_BLOCKER_DOWN = "⚠ El bloqueo está detenido. Abre Navigation Locker para reactivarlo"

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "Detección de conducción", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Aparece solo durante un trayecto"
            setShowBadge(false)
        }
        val summary = NotificationChannel(SUMMARY_CHANNEL_ID, "Resumen al terminar un trayecto", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Qué notificaciones se ocultaron mientras conducías"
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(listOf(channel, summary))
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

    /** Resumen de lo que se ocultó durante el trayecto. Tocarlo abre la primera app de la lista. */
    fun postTripSummary(context: Context, apps: List<String>, openIntent: Intent?) {
        val text = "Mientras conducías: ${apps.joinToString()}. Los mensajes siguen en cada app."
        val builder = NotificationCompat.Builder(context, SUMMARY_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_steering)
            .setContentTitle("Notificaciones ocultadas durante el trayecto")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
        openIntent?.let {
            builder.setContentIntent(
                PendingIntent.getActivity(context, 1, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
            )
        }
        runCatching { context.getSystemService(NotificationManager::class.java).notify(SUMMARY_ID, builder.build()) }
    }
}
