package com.navigationlocker.detection

import org.junit.Assert.assertEquals
import org.junit.Test

class StillnessDetectorTest {

    /** Reglas estrictas (ventana corta y precisión exigente) para probar el detector a fondo. */
    private val strict = StillnessRules(
        windowMs = 20_000, minFixes = 6, maxAccuracyM = 25f,
        stillSpeedKmh = 2f, maxDriftM = 12f, movingSpeedKmh = 6f,
    )

    private val lat = 40.4168
    private val lon = -3.7038

    /** Desplaza [meters] hacia el norte (1 grado de latitud ≈ 111.195 km). */
    private fun north(meters: Double) = lat + meters / 111_195.0

    private fun fix(t: Long, metersNorth: Double = 0.0, acc: Float = 5f, speed: Float? = 0f) =
        Fix(timeMs = t, lat = north(metersNorth), lon = lon, accuracyM = acc, speedKmh = speed)

    @Test
    fun stoppedCarIsStillAfterTheFullWindow() {
        val d = StillnessDetector(strict)
        var last = StillVerdict.UNKNOWN
        for (i in 0..10) last = d.add(fix(t = i * 2_000L, metersNorth = (i % 2) * 1.5))
        assertEquals(StillVerdict.STILL, last)
    }

    @Test
    fun notStillBeforeTheWindowIsCovered() {
        val d = StillnessDetector(strict)
        var last = StillVerdict.UNKNOWN
        // 8 lecturas en 14 s: suficientes lecturas, pero no los 20 s exigidos.
        for (i in 0..7) last = d.add(fix(t = i * 2_000L))
        assertEquals(StillVerdict.UNKNOWN, last)
    }

    @Test
    fun oneFastPreciseFixMeansMoving() {
        val d = StillnessDetector(strict)
        for (i in 0..10) d.add(fix(t = i * 2_000L))
        assertEquals(StillVerdict.MOVING, d.add(fix(t = 22_000, speed = 15f)))
    }

    @Test
    fun movingRestartsTheWindow() {
        val d = StillnessDetector(strict)
        d.add(fix(t = 0, speed = 30f))
        var last = StillVerdict.UNKNOWN
        for (i in 1..5) last = d.add(fix(t = i * 2_000L))
        // Tras moverse, hacen falta otros 20 s completos.
        assertEquals(StillVerdict.UNKNOWN, last)
    }

    @Test
    fun imprecisionCannotProveStopped() {
        val d = StillnessDetector(strict)
        var last = StillVerdict.UNKNOWN
        // Todas las lecturas con 60 m de error: se ignoran y nunca se demuestra la parada.
        for (i in 0..30) last = d.add(fix(t = i * 2_000L, acc = 60f))
        assertEquals(StillVerdict.UNKNOWN, last)
    }

    @Test
    fun slowCreepWithoutSpeedIsDetectedByDrift() {
        val d = StillnessDetector(strict)
        var sawMoving = false
        // Avanza 2 m cada 2 s sin dato de velocidad (atasco): el desplazamiento acumulado lo delata.
        for (i in 0..15) if (d.add(fix(t = i * 2_000L, metersNorth = i * 2.0, speed = null)) == StillVerdict.MOVING) sawMoving = true
        assertEquals(true, sawMoving)
    }

    @Test
    fun walkingSpeedIsNotStill() {
        val d = StillnessDetector(strict)
        var last = StillVerdict.UNKNOWN
        for (i in 0..12) last = d.add(fix(t = i * 2_000L, speed = 4f))
        assertEquals(StillVerdict.UNKNOWN, last)
    }

    @Test
    fun phoneOnADeskIsAFalseAlarmAfter40Seconds() {
        val d = StillnessDetector(StillnessRules.FALSE_ALARM)
        var last = StillVerdict.UNKNOWN
        // Lecturas reales del diario: 0 km/h con 6-25 m de precisión, cada 5 s.
        for (i in 0..8) last = d.add(fix(t = i * 5_000L, metersNorth = (i % 3) * 4.0, acc = 6f + i * 2))
        assertEquals(StillVerdict.STILL, last)
    }

    @Test
    fun distanceIsRoughlyCorrect() {
        val meters = StillnessDetector.distanceM(lat, lon, north(100.0), lon)
        assertEquals(100.0, meters, 0.5)
    }
}
