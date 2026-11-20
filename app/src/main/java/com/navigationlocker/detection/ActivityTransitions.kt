package com.navigationlocker.detection

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.DetectedActivity
import com.navigationlocker.data.TripLog

/**
 * Pieza clave del ahorro de batería: en vez de tener el GPS encendido todo el día,
 * pedimos a Android que nos avise cuando detecte que entramos o salimos de un vehículo.
 * Esa detección usa el acelerómetro del "sensor hub", que ya está funcionando siempre.
 */
object ActivityTransitions {
    private const val TAG = "ActivityTransitions"
    const val ACTION = "com.navigationlocker.ACTIVITY_TRANSITION"

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACTIVITY_RECOGNITION) ==
            PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun register(context: Context) {
        if (!hasPermission(context)) {
            TripLog.log("⚠ Sin permiso de actividad física: no se detectarán vehículos")
            return
        }
        val transitions = listOf(
            ActivityTransition.ACTIVITY_TRANSITION_ENTER,
            ActivityTransition.ACTIVITY_TRANSITION_EXIT,
        ).map { type ->
            ActivityTransition.Builder()
                .setActivityType(DetectedActivity.IN_VEHICLE)
                .setActivityTransition(type)
                .build()
        }
        ActivityRecognition.getClient(context)
            .requestActivityTransitionUpdates(ActivityTransitionRequest(transitions), pendingIntent(context))
            .addOnFailureListener {
                Log.w(TAG, "No se pudo registrar la detección de vehículo", it)
                TripLog.log("⚠ No se pudo registrar la detección de vehículo: ${it.message}")
            }
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, ActivityTransitionReceiver::class.java).setAction(ACTION)
        // Play Services rellena los extras, así que en Android 12+ tiene que ser MUTABLE.
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
        return PendingIntent.getBroadcast(context, 0, intent, flags)
    }
}
