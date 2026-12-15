package com.navigationlocker.data

import com.navigationlocker.detection.CarDevices
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class DrivePhase {
    /** Sin vehículo: GPS apagado, solo escucha el sensor de actividad. */
    IDLE,

    /** Android cree que vamos en un vehículo; el GPS confirma la velocidad. */
    CONFIRMING,

    /** Trayecto confirmado: las apps que distraen se bloquean. */
    DRIVING,
}

enum class UnlockMethod {
    /** Reto en el propio móvil (~20 s): parado o en marcha, pero nunca con el Bluetooth del coche conectado. */
    CHALLENGE,

    /** Código aprobado desde el móvil de un pasajero: vale en marcha, incluso para el móvil del conductor. */
    PASSENGER_PHONE,
}

data class DriveStatus(
    val phase: DrivePhase = DrivePhase.IDLE,
    val speedKmh: Float = 0f,
    val simulated: Boolean = false,
    val passengerUnlocked: Boolean = false,
    /** Cómo se desbloqueó (para el historial). */
    val unlockMethod: UnlockMethod? = null,
    val carConnected: Boolean = false,
    val protectionEnabled: Boolean = true,
) {
    val isBlocking: Boolean
        get() = protectionEnabled && phase == DrivePhase.DRIVING && !passengerUnlocked
}

/** Estado único en memoria que comparten el servicio de detección, el bloqueador y la UI. */
object DrivingStateStore {
    private val _status = MutableStateFlow(DriveStatus())
    val status: StateFlow<DriveStatus> = _status.asStateFlow()
    val current: DriveStatus get() = _status.value

    /** Lo que dice la detección real; se conserva durante una simulación para restaurarlo después. */
    private var detectedPhase = DrivePhase.IDLE
    private var detectedSpeed = 0f

    fun init() {
        _status.update {
            it.copy(
                protectionEnabled = Prefs.protectionEnabled,
                carConnected = CarDevices.isCarConnected(),
            )
        }
    }

    /** No se puede desactivar la protección en mitad de un trayecto bloqueado. */
    fun setProtectionEnabled(enabled: Boolean) {
        if (!enabled && current.isBlocking) return
        Prefs.protectionEnabled = enabled
        _status.update { it.copy(protectionEnabled = enabled) }
    }

    fun onDetectedPhase(phase: DrivePhase) {
        if (phase != detectedPhase) {
            TripLog.log("Fase: $detectedPhase -> $phase" + if (current.simulated) " (en segundo plano: simulación activa)" else "")
        }
        detectedPhase = phase
        if (phase == DrivePhase.IDLE) detectedSpeed = 0f
        _status.update { s ->
            when {
                s.simulated -> s
                phase == DrivePhase.IDLE ->
                    s.copy(phase = phase, speedKmh = 0f, passengerUnlocked = false, unlockMethod = null)
                else -> s.copy(phase = phase)
            }
        }
    }

    fun onSpeed(kmh: Float) {
        detectedSpeed = kmh
        _status.update { if (it.simulated) it else it.copy(speedKmh = kmh) }
    }

    /** Prueba de bloqueo. Permitida salvo durante un trayecto real confirmado. */
    fun startSimulation() {
        if (detectedPhase == DrivePhase.DRIVING || current.simulated) return
        TripLog.log("Simulación iniciada")
        _status.update {
            it.copy(
                phase = DrivePhase.DRIVING, speedKmh = 62f, simulated = true, passengerUnlocked = false, unlockMethod = null,
            )
        }
    }

    fun stopSimulation() {
        if (!current.simulated) return
        TripLog.log("Simulación terminada")
        _status.update {
            it.copy(
                phase = detectedPhase, speedKmh = detectedSpeed, simulated = false, passengerUnlocked = false, unlockMethod = null,
            )
        }
    }

    /**
     * Desbloqueo para el resto del trayecto.
     *  - [UnlockMethod.CHALLENGE]: se niega con el Bluetooth del coche conectado (probable conductor).
     *  - [UnlockMethod.PASSENGER_PHONE]: siempre permitido (lo aprueba otra persona desde su móvil).
     */
    fun unlockForPassenger(method: UnlockMethod): Boolean {
        var unlocked = false
        var reason = ""
        _status.update {
            when {
                method == UnlockMethod.CHALLENGE && it.carConnected -> {
                    reason = "Bluetooth del coche conectado"
                    it
                }
                else -> {
                    unlocked = true
                    it.copy(passengerUnlocked = true, unlockMethod = method)
                }
            }
        }
        TripLog.log(
            if (unlocked) {
                "Desbloqueado (" + when (method) {
                    UnlockMethod.CHALLENGE -> "reto de pasajero, a ${current.speedKmh.toInt()} km/h"
                    UnlockMethod.PASSENGER_PHONE -> "aprobado desde el móvil de un pasajero"
                } + ")"
            }
            else "Desbloqueo DENEGADO: $reason",
        )
        return unlocked
    }

    /** Si el móvil se CONECTA al coche a mitad de trayecto, se vuelve a bloquear (solo en ese momento). */
    fun setCarConnected(connected: Boolean) {
        val wasConnected = current.carConnected
        if (connected != wasConnected) TripLog.log(if (connected) "Bluetooth del coche CONECTADO" else "Bluetooth del coche desconectado")
        _status.update {
            it.copy(
                carConnected = connected,
                passengerUnlocked = it.passengerUnlocked && !(connected && !wasConnected),
            )
        }
    }
}
