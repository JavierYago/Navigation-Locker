package com.navigationlocker.block

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PassengerApprovalTest {

    private val now = 1_764_000_000_000L

    private fun codeOf(result: PassengerApproval.ScanResult): String =
        (result as PassengerApproval.ScanResult.Code).code

    @Test
    fun passengerCodeUnlocksTheChallenge() {
        val challenge = PassengerApproval.newChallenge(now)
        val code = codeOf(PassengerApproval.approve(challenge.toQrText(), now + 5_000))
        assertEquals(6, code.length)
        assertTrue(PassengerApproval.verify(challenge, code, now + 10_000))
    }

    @Test
    fun spacesInTheTypedCodeAreIgnored() {
        val challenge = PassengerApproval.newChallenge(now)
        val code = codeOf(PassengerApproval.approve(challenge.toQrText(), now))
        assertTrue(PassengerApproval.verify(challenge, code.chunked(3).joinToString(" "), now))
    }

    @Test
    fun wrongCodeIsRejected() {
        val challenge = PassengerApproval.newChallenge(now)
        val code = codeOf(PassengerApproval.approve(challenge.toQrText(), now))
        val wrong = ((code.toInt() + 1) % 1_000_000).toString().padStart(6, '0')
        assertFalse(PassengerApproval.verify(challenge, wrong, now))
    }

    @Test
    fun codeFromAnotherChallengeIsRejected() {
        val a = PassengerApproval.newChallenge(now)
        val b = PassengerApproval.newChallenge(now)
        val codeForB = codeOf(PassengerApproval.approve(b.toQrText(), now))
        assertFalse(PassengerApproval.verify(a, codeForB, now))
    }

    @Test
    fun expiredChallengeIsRejectedOnBothSides() {
        val challenge = PassengerApproval.newChallenge(now)
        val code = codeOf(PassengerApproval.approve(challenge.toQrText(), now))
        val later = challenge.expiresAtMs + 1
        assertFalse(PassengerApproval.verify(challenge, code, later))
        assertTrue(PassengerApproval.approve(challenge.toQrText(), later + 61_000) is PassengerApproval.ScanResult.Invalid)
    }

    @Test
    fun foreignOrDamagedQrIsRejected() {
        assertTrue(PassengerApproval.approve("https://example.com", now) is PassengerApproval.ScanResult.Invalid)
        assertTrue(PassengerApproval.approve("NLOCK1:zzzz:123", now) is PassengerApproval.ScanResult.Invalid)
        assertTrue(PassengerApproval.approve(null, now) is PassengerApproval.ScanResult.Invalid)
    }

    @Test
    fun qrFromTheFarFutureIsRejected() {
        // Reloj del otro móvil muy adelantado: no aceptamos retos que caducan dentro de horas.
        val challenge = PassengerApproval.newChallenge(now + 3_600_000)
        assertTrue(PassengerApproval.approve(challenge.toQrText(), now) is PassengerApproval.ScanResult.Invalid)
    }

    @Test
    fun codeIsDeterministicForTheSameChallenge() {
        assertEquals(
            PassengerApproval.codeFor("0123456789abcdef0123", 42L),
            PassengerApproval.codeFor("0123456789abcdef0123", 42L),
        )
    }
}
