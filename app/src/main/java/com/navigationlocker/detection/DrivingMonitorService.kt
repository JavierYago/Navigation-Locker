package com.navigationlocker.detection

import android.Manifest
import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.navigationlocker.block.BlockerAccessibilityService
import com.navigationlocker.data.DrivePhase
import com.navigationlocker.data.DrivingStateStore
import com.navigationlocker.data.TripLog
import kotlin.math.roundToInt

/**
 * Solo vive mientras hay un posible trayecto. Estrategia de batería:
 *
 *  1. CONFIRMING: Android dice "vehículo". Encendemos el GPS (cada 5 s) como mucho
 *     [CONFIRM_TIMEOUT_MS]. Si no vemos velocidad de coche, lo apagamos todo (era un falso positivo).
 *  2. DRIVING: trayecto confirmado. Pasamos a ubicación de bajo consumo (wifi/red móvil)
 *     cada [DRIVING_INTERVAL_MS], solo para saber cuándo nos hemos parado.
 *  3. Fin: cuando Android dice que hemos salido del vehículo y estamos parados (o llevamos
 *     mucho rato parados), paramos el servicio. GPS apagado y sin notificación.
 */
class DrivingMonitorService : Service() {

    companion object {
        private const val TAG = "DrivingMonitor"
        const val ACTION_VEHICLE_ENTER = "com.navigationlocker.VEHICLE_ENTER"
        const val ACTION_VEHICLE_EXIT = "com.navigationlocker.VEHICLE_EXIT"

        /** Velocidad a partir de la cual no puede ser alguien andando o corriendo. */
        private const val DRIVING_SPEED_KMH = 20f
        private const val CONFIRM_SAMPLES_NEEDED = 3
        private const val CONFIRM_INTERVAL_MS = 5_000L
        private const val CONFIRM_TIMEOUT_MS = 3 * 60_000L

        private const val DRIVING_INTERVAL_MS = 20_000L
        private const val STOPPED_SPEED_KMH = 8f
        private const val STOP_CHECK_INTERVAL_MS = 30_000L
        /** Tras "has salido del vehículo", parado este tiempo = fin del trayecto. */
        private const val END_AFTER_EXIT_MS = 60_000L
        /** Aunque Android no avise, parado este tiempo = fin (semáforos largos no cuentan). */
        private const val END_WITHOUT_EXIT_MS = 5 * 60_000L

        @Volatile
        var isRunning = false
            private set

        fun send(context: Context, action: String) {
            val intent = Intent(context, DrivingMonitorService::class.java).setAction(action)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                // Android 12+ puede rechazar el arranque en segundo plano si faltan permisos.
                Log.w(TAG, "No se pudo arrancar el servicio de detección", e)
                TripLog.log("⚠ El sistema impidió arrancar la detección: ${e.javaClass.simpleName} ${e.message}")
            }
        }
    }

    private enum class Mode { CONFIRM, DRIVING }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var fused: FusedLocationProviderClient
    private var mode: Mode? = null
    private var fastSamples = 0
    private var lastMovingAt = 0L
    private var vehicleExitAt: Long? = null
    private var previous: Location? = null

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            result.locations.forEach(::onLocation)
        }
    }

    private val confirmTimeout = Runnable {
        if (mode == Mode.CONFIRM) {
            finishTrip("en 3 min no se superaron $DRIVING_SPEED_KMH km/h (falso positivo)")
        }
    }

    private val stopCheck = object : Runnable {
        override fun run() {
            if (mode != Mode.DRIVING) return
            val now = SystemClock.elapsedRealtime()
            val stoppedFor = now - lastMovingAt
            val exitAt = vehicleExitAt
            val leftVehicle = exitAt != null && now - exitAt >= END_AFTER_EXIT_MS && stoppedFor >= END_AFTER_EXIT_MS
            if (leftVehicle || stoppedFor >= END_WITHOUT_EXIT_MS) {
                finishTrip(if (leftVehicle) "salida del vehículo y parado" else "parado más de 5 min")
            } else {
                handler.postDelayed(this, STOP_CHECK_INTERVAL_MS)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        fused = LocationServices.getFusedLocationProviderClient(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!enterForeground(Notifications.TEXT_CONFIRMING)) {
            stopSelf()
            return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_VEHICLE_EXIT -> {
                vehicleExitAt = SystemClock.elapsedRealtime()
                when (mode) {
                    Mode.CONFIRM, null -> finishTrip("Android dice que ya no vamos en vehículo")
                    Mode.DRIVING -> Unit // stopCheck decidirá cuando estemos parados
                }
            }
            else -> {
                vehicleExitAt = null
                if (mode == null) beginConfirm()
            }
        }
        return START_NOT_STICKY
    }

    private fun beginConfirm() {
        TripLog.log("Comprobando velocidad con GPS…")
        mode = Mode.CONFIRM
        fastSamples = 0
        previous = null
        DrivingStateStore.onDetectedPhase(DrivePhase.CONFIRMING)
        Notifications.update(this, Notifications.TEXT_CONFIRMING)
        requestUpdates(Priority.PRIORITY_HIGH_ACCURACY, CONFIRM_INTERVAL_MS)
        handler.postDelayed(confirmTimeout, CONFIRM_TIMEOUT_MS)
    }

    private fun beginDriving() {
        TripLog.log("✔ TRAYECTO CONFIRMADO: bloqueo activo (servicio de bloqueo funcionando=${BlockerAccessibilityService.running.value})")
        mode = Mode.DRIVING
        lastMovingAt = SystemClock.elapsedRealtime()
        handler.removeCallbacks(confirmTimeout)
        DrivingStateStore.onDetectedPhase(DrivePhase.DRIVING)
        // Si el sistema ha matado el servicio de bloqueo, al menos que el usuario lo sepa.
        val text = if (BlockerAccessibilityService.running.value) Notifications.TEXT_DRIVING else Notifications.TEXT_BLOCKER_DOWN
        Notifications.update(this, text)
        requestUpdates(Priority.PRIORITY_BALANCED_POWER_ACCURACY, DRIVING_INTERVAL_MS)
        handler.postDelayed(stopCheck, STOP_CHECK_INTERVAL_MS)
    }

    private fun onLocation(location: Location) {
        val kmh = speedKmh(location)
        DrivingStateStore.onSpeed(kmh)
        TripLog.log("GPS ${kmh.roundToInt()} km/h (precisión ${location.accuracy.roundToInt()} m, fase=$mode)")
        when (mode) {
            Mode.CONFIRM -> if (kmh >= DRIVING_SPEED_KMH && ++fastSamples >= CONFIRM_SAMPLES_NEEDED) beginDriving()
            Mode.DRIVING -> if (kmh >= STOPPED_SPEED_KMH) lastMovingAt = SystemClock.elapsedRealtime()
            null -> Unit
        }
    }

    /** Usa la velocidad del GPS si la hay; si no (ubicación por red), la calcula con la posición anterior. */
    private fun speedKmh(location: Location): Float {
        val prev = previous
        previous = location
        if (location.hasSpeed()) return location.speed * 3.6f
        if (prev == null) return 0f
        val seconds = (location.elapsedRealtimeNanos - prev.elapsedRealtimeNanos) / 1_000_000_000f
        if (seconds <= 0f) return 0f
        // Ignora el "salto" debido a la imprecisión de la ubicación por red.
        val meters = (location.distanceTo(prev) - location.accuracy - prev.accuracy).coerceAtLeast(0f)
        return meters / seconds * 3.6f
    }

    @SuppressLint("MissingPermission")
    private fun requestUpdates(priority: Int, intervalMs: Long) {
        fused.removeLocationUpdates(callback)
        if (!hasLocationPermission()) {
            finishTrip("sin permiso de ubicación")
            return
        }
        val request = LocationRequest.Builder(priority, intervalMs)
            .setMinUpdateIntervalMillis(intervalMs / 2)
            .build()
        fused.requestLocationUpdates(request, callback, Looper.getMainLooper())
    }

    private fun hasLocationPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun enterForeground(text: String): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        ServiceCompat.startForeground(this, Notifications.DRIVING_ID, Notifications.build(this, text), type)
        true
    } catch (e: Exception) {
        Log.w(TAG, "No se pudo pasar a primer plano", e)
        TripLog.log("⚠ No se pudo iniciar la detección en primer plano: ${e.javaClass.simpleName} ${e.message}")
        false
    }

    private fun finishTrip(reason: String) {
        TripLog.log("Fin de la detección: $reason. GPS apagado")
        mode = null
        handler.removeCallbacksAndMessages(null)
        fused.removeLocationUpdates(callback)
        DrivingStateStore.onDetectedPhase(DrivePhase.IDLE)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        fused.removeLocationUpdates(callback)
        if (mode != null) {
            TripLog.log("⚠ Servicio de detección cerrado por el sistema a mitad de trayecto")
            DrivingStateStore.onDetectedPhase(DrivePhase.IDLE)
        }
        isRunning = false
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
