package com.navigationlocker.detection

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity
import com.navigationlocker.data.TripLog

class ActivityTransitionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!ActivityTransitionResult.hasResult(intent)) return
        val result = ActivityTransitionResult.extractResult(intent) ?: return
        val last = result.transitionEvents.lastOrNull { it.activityType == DetectedActivity.IN_VEHICLE } ?: return

        if (last.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER) {
            TripLog.log("Android: ENTRANDO en vehículo")
            DrivingMonitorService.send(context, DrivingMonitorService.ACTION_VEHICLE_ENTER)
        } else {
            TripLog.log("Android: SALIENDO del vehículo (servicio activo=${DrivingMonitorService.isRunning})")
            // Si el servicio no está activo no hay nada que apagar: no lo arrancamos solo para pararlo.
            if (DrivingMonitorService.isRunning) {
                DrivingMonitorService.send(context, DrivingMonitorService.ACTION_VEHICLE_EXIT)
            }
        }
    }
}
