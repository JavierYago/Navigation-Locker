package com.navigationlocker.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class TripStatsTest {

    private val zone = ZoneId.of("Europe/Madrid")
    private fun at(day: Int, hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private val now = at(day = 10, hour = 18)
    private val min = 60_000L

    @Test
    fun summaryCountsOnlyRealTripsOfTheLastWeek() {
        val trips = listOf(
            TripRecord(startMs = at(9, 8), endMs = at(9, 8, 30), blockedApps = mapOf("com.whatsapp" to 2)),
            TripRecord(startMs = at(9, 12), endMs = at(9, 12, 10), simulated = true, blockedApps = mapOf("x" to 5)),
            TripRecord(startMs = at(1, 8), endMs = at(1, 9)), // hace más de 7 días
        )
        val s = TripStats.summary(trips, fromMs = now - TripStats.WEEK_MS, nowMs = now)
        assertEquals(1, s.trips)
        assertEquals(30 * min, s.protectedMs)
        assertEquals(2, s.blockedAttempts)
        assertEquals(0, s.unlocks)
    }

    @Test
    fun protectedTimeStopsAtThePassengerUnlock() {
        val trip = TripRecord(
            startMs = at(10, 9), endMs = at(10, 10),
            unlockMethod = UnlockMethod.PASSENGER_PHONE, unlockAtMs = at(10, 9, 15),
        )
        assertEquals(15 * min, trip.protectedMs(now))
        assertEquals(60 * min, trip.durationMs(now))
        assertEquals(1, TripStats.summary(listOf(trip), 0, now).unlocks)
    }

    @Test
    fun ongoingTripCountsUntilNow() {
        val trip = TripRecord(startMs = now - 12 * min)
        assertEquals(12 * min, trip.durationMs(now))
        assertEquals(true, trip.isOngoing)
    }

    @Test
    fun blockedAttemptsAddUpAcrossApps() {
        val trip = TripRecord(startMs = 0, blockedApps = mapOf("a" to 2, "b" to 1))
        assertEquals(3, trip.blockedAttempts)
    }

    @Test
    fun durationsAreReadable() {
        assertEquals("45 s", TripStats.formatDuration(45_000))
        assertEquals("14 min", TripStats.formatDuration(14 * min))
        assertEquals("1 h 05 min", TripStats.formatDuration(65 * min))
    }

    @Test
    fun dayLabelsAreRelativeWhenRecent() {
        assertEquals("Hoy", TripStats.dayLabel(at(10, 7), now, zone))
        assertEquals("Ayer", TripStats.dayLabel(at(9, 23), now, zone))
        assertEquals("08:30", TripStats.timeLabel(at(10, 8, 30), zone))
    }

    @Test
    fun olderDaysShowWeekdayAndDate() {
        // 1 de diciembre de 2026 es martes.
        assertEquals("mar 1 dic", TripStats.dayLabel(at(1, 10), now, zone))
    }
}
