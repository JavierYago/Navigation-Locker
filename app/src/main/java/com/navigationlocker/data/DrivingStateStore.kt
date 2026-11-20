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

data class DriveStatus(
    val phase: DrivePhase = DrivePhase.IDLE,
    val speedKmh: Float = 0f,
    val simulated: Boolean = false,
    val passengerUnlocked: Boolean = false,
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
        if (phase != current.phase) TripLog.log("Fase: ${current.phase} -> $phase" + if (current.simulated) " (ignorada: simulación activa)" else "")
        _status.update { s ->
            when {
                s.simulated -> s
                phase == DrivePhase.IDLE -> s.copy(phase = phase, speedKmh = 0f, passengerUnlocked = false)
                else -> s.copy(phase = phase)
            }
        }
    }

    fun onSpeed(kmh: Float) {
        _status.update { if (it.simulated) it else it.copy(speedKmh = kmh) }
    }

    fun startSimulation() {
        TripLog.log("Simulación iniciada")
        _status.update { it.copy(phase = DrivePhase.DRIVING, speedKmh = 62f, simulated = true, passengerUnlocked = false) }
    }

    fun stopSimulation() {
        if (current.simulated) TripLog.log("Simulación terminada")
        _status.update {
            if (!it.simulated) it
            else it.copy(phase = DrivePhase.IDLE, speedKmh = 0f, simulated = false, passengerUnlocked = false)
        }
    }

    /**
     * Desbloqueo de pasajero para el resto del trayecto.
     * Se niega si el móvil está conectado al coche: casi siempre es el del conductor.
     */
    fun unlockForPassenger(): Boolean {
        var unlocked = false
        _status.update {
            if (it.carConnected) {
                unlocked = false
                it
            } else {
                unlocked = true
                it.copy(passengerUnlocked = true)
            }
        }
        TripLog.log(if (unlocked) "Desbloqueado por pasajero" else "Desbloqueo de pasajero DENEGADO (Bluetooth del coche conectado)")
        return unlocked
    }

    /** Si el móvil se conecta al coche a mitad de trayecto, se vuelve a bloquear. */
    fun setCarConnected(connected: Boolean) {
        if (connected != current.carConnected) TripLog.log(if (connected) "Bluetooth del coche CONECTADO" else "Bluetooth del coche desconectado")
        _status.update { it.copy(carConnected = connected, passengerUnlocked = it.passengerUnlocked && !connected) }
    }
}
