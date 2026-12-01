package com.navigationlocker.detection

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Una lectura de ubicación, independiente de Android para poder probarla. */
data class Fix(
    val timeMs: Long,
    val lat: Double,
    val lon: Double,
    val accuracyM: Float,
    /** null si la ubicación no trae velocidad (p. ej. ubicación por red). */
    val speedKmh: Float?,
)

enum class StillVerdict { STILL, MOVING, UNKNOWN }

/**
 * Reglas para decidir si el móvil está quieto. Las lecturas con precisión peor que
 * [maxAccuracyM] se ignoran: un GPS impreciso no puede demostrar que estamos parados.
 */
data class StillnessRules(
    /** Tiempo continuo que hay que observar quieto. */
    val windowMs: Long,
    /** Lecturas precisas mínimas dentro de la ventana. */
    val minFixes: Int,
    val maxAccuracyM: Float,
    /** Velocidad máxima que todavía cuenta como "quieto". */
    val stillSpeedKmh: Float,
    /** Desplazamiento máximo dentro de la ventana. */
    val maxDriftM: Float,
    /** Una sola lectura precisa por encima de esto = en movimiento. */
    val movingSpeedKmh: Float,
) {
    companion object {
        /** Falsa alarma: Android dice "vehículo" pero el móvil está sobre una mesa. */
        val FALSE_ALARM = StillnessRules(
            windowMs = 40_000, minFixes = 5, maxAccuracyM = 50f,
            stillSpeedKmh = 4f, maxDriftM = 40f, movingSpeedKmh = 12f,
        )

    }
}

/**
 * Ventana deslizante de lecturas precisas.
 *  - MOVING en cuanto una lectura precisa supera [StillnessRules.movingSpeedKmh] o el desplazamiento
 *    dentro de la ventana supera [StillnessRules.maxDriftM].
 *  - STILL solo cuando se ha observado quieto durante toda la ventana con suficientes lecturas.
 *  - UNKNOWN mientras no haya datos suficientes (quien lo use debe tratarlo como "no demostrado").
 */
class StillnessDetector(private val rules: StillnessRules) {
    private val fixes = ArrayList<Fix>()

    fun reset() = fixes.clear()

    fun add(fix: Fix): StillVerdict {
        if (fix.accuracyM > rules.maxAccuracyM) return evaluate()
        val speed = fix.speedKmh
        if (speed != null && speed >= rules.movingSpeedKmh) {
            fixes.clear()
            return StillVerdict.MOVING
        }
        fixes += fix
        // Ventana deslizante: descartamos lo que ya no hace falta para cubrir [windowMs].
        while (fixes.size > 1 && fixes[1].timeMs <= fix.timeMs - rules.windowMs) fixes.removeAt(0)
        return evaluate()
    }

    private fun evaluate(): StillVerdict {
        if (fixes.isEmpty()) return StillVerdict.UNKNOWN
        val anchor = fixes.first()
        val drift = fixes.maxOf { distanceM(anchor, it) }
        if (drift > rules.maxDriftM) {
            // Nos hemos desplazado: empezamos de nuevo desde la lectura más reciente.
            val last = fixes.last()
            fixes.clear()
            fixes += last
            return StillVerdict.MOVING
        }
        val span = fixes.last().timeMs - anchor.timeMs
        val maxSpeed = fixes.maxOf { it.speedKmh ?: 0f }
        return when {
            maxSpeed > rules.stillSpeedKmh -> StillVerdict.UNKNOWN
            fixes.size >= rules.minFixes && span >= rules.windowMs -> StillVerdict.STILL
            else -> StillVerdict.UNKNOWN
        }
    }

    companion object {
        /** Distancia en metros entre dos lecturas (fórmula del semiverseno). */
        fun distanceM(a: Fix, b: Fix): Double = distanceM(a.lat, a.lon, b.lat, b.lon)

        fun distanceM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6_371_000.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
            return 2 * r * asin(sqrt(h))
        }
    }
}
