package com.navigationlocker.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Un trayecto: desde que se confirma que vas en coche hasta que termina.
 * Sin ubicaciones ni rutas: solo tiempos y recuentos.
 */
data class TripRecord(
    val startMs: Long,
    val endMs: Long? = null,
    /** Prueba de bloqueo (simulación): se muestra marcada y no cuenta en el resumen. */
    val simulated: Boolean = false,
    /** Paquete → veces que se intentó abrir esa app y se bloqueó. */
    val blockedApps: Map<String, Int> = emptyMap(),
    val hiddenNotifications: Int = 0,
    val unlockMethod: UnlockMethod? = null,
    val unlockAtMs: Long? = null,
    /** La app se cerró a mitad de trayecto (p. ej. el sistema la mató): el fin es aproximado. */
    val interrupted: Boolean = false,
    /** Último momento conocido del trayecto, para cerrarlo si la app muere. */
    val lastEventMs: Long = startMs,
) {
    val isOngoing: Boolean get() = endMs == null
    val blockedAttempts: Int get() = blockedApps.values.sum()

    fun durationMs(nowMs: Long): Long = ((endMs ?: nowMs) - startMs).coerceAtLeast(0)

    /** Tiempo con el bloqueo activo: hasta el desbloqueo de pasajero o hasta el final. */
    fun protectedMs(nowMs: Long): Long = ((unlockAtMs ?: endMs ?: nowMs) - startMs).coerceAtLeast(0)
}

data class TripSummary(
    val trips: Int,
    val protectedMs: Long,
    val blockedAttempts: Int,
    val unlocks: Int,
    val hiddenNotifications: Int,
)

object TripStats {
    const val WEEK_MS = 7L * 24 * 60 * 60 * 1_000

    /** Resumen de los trayectos reales (sin pruebas) que empezaron desde [fromMs]. */
    fun summary(trips: List<TripRecord>, fromMs: Long, nowMs: Long): TripSummary {
        val real = trips.filter { !it.simulated && it.startMs >= fromMs }
        return TripSummary(
            trips = real.size,
            protectedMs = real.sumOf { it.protectedMs(nowMs) },
            blockedAttempts = real.sumOf { it.blockedAttempts },
            unlocks = real.count { it.unlockMethod != null },
            hiddenNotifications = real.sumOf { it.hiddenNotifications },
        )
    }

    /** "45 s", "14 min", "1 h 05 min". */
    fun formatDuration(ms: Long): String {
        val totalSec = ms / 1_000
        val hours = totalSec / 3_600
        val minutes = (totalSec % 3_600) / 60
        return when {
            hours > 0 -> "$hours h %02d min".format(minutes)
            minutes > 0 -> "$minutes min"
            else -> "$totalSec s"
        }
    }

    private val SPANISH = Locale.forLanguageTag("es-ES")
    private val TIME = DateTimeFormatter.ofPattern("HH:mm", SPANISH)
    private val DAY = DateTimeFormatter.ofPattern("EEE d MMM", SPANISH)

    /** "Hoy", "Ayer" o "lun 24 nov". */
    fun dayLabel(ms: Long, nowMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val day = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
        return when (day) {
            today -> "Hoy"
            today.minusDays(1) -> "Ayer"
            else -> DAY.format(day).replace(".", "")
        }
    }

    fun timeLabel(ms: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        TIME.format(Instant.ofEpochMilli(ms).atZone(zone))
}
