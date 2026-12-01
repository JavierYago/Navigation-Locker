package com.navigationlocker.block

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Aprobación del desbloqueo desde el móvil de un pasajero, sin internet ni emparejamiento:
 *
 *  1. El móvil bloqueado muestra un QR con un reto aleatorio que caduca en 2 minutos.
 *  2. El pasajero lo escanea con SU Navigation Locker, que calcula un código de 6 cifras.
 *  3. El pasajero teclea ese código en el móvil bloqueado, que lo comprueba.
 *
 * Límite honesto: la clave va dentro de la app, así que esto es una barrera de fricción
 * (hace falta un segundo móvil con la app, en el momento), no criptografía inquebrantable.
 * Cada reto solo vale una vez y se renueva tras [MAX_ATTEMPTS] intentos fallidos.
 */
object PassengerApproval {
    const val PREFIX = "NLOCK1"
    const val VALIDITY_MS = 2 * 60_000L
    const val MAX_ATTEMPTS = 5

    /** Margen por si la hora de los dos móviles no coincide exactamente. */
    private const val CLOCK_SKEW_MS = 60_000L
    private val KEY = "navigation-locker/passenger-approval/v1".toByteArray()
    private val NONCE = Regex("[0-9a-f]{20}")

    data class Challenge(val nonce: String, val expiresAtMs: Long) {
        fun toQrText(): String = "$PREFIX:$nonce:$expiresAtMs"
    }

    sealed interface ScanResult {
        data class Code(val code: String, val expiresAtMs: Long) : ScanResult
        data class Invalid(val reason: String) : ScanResult
    }

    fun newChallenge(nowMs: Long, random: SecureRandom = SecureRandom()): Challenge {
        val bytes = ByteArray(10).also(random::nextBytes)
        return Challenge(bytes.joinToString("") { "%02x".format(it) }, nowMs + VALIDITY_MS)
    }

    /** Lado del pasajero: a partir del texto del QR escaneado, el código que hay que teclear. */
    fun approve(qrText: String?, nowMs: Long): ScanResult {
        val parts = qrText?.trim()?.split(':') ?: return ScanResult.Invalid("No se ha leído ningún código.")
        if (parts.size != 3 || parts[0] != PREFIX) {
            return ScanResult.Invalid("Este QR no es de Navigation Locker.")
        }
        val nonce = parts[1]
        val expires = parts[2].toLongOrNull()
        if (!NONCE.matches(nonce) || expires == null) return ScanResult.Invalid("El QR está dañado. Genera uno nuevo.")
        if (expires < nowMs - CLOCK_SKEW_MS) return ScanResult.Invalid("Este QR ha caducado. Genera uno nuevo en el otro móvil.")
        if (expires > nowMs + VALIDITY_MS + CLOCK_SKEW_MS) {
            return ScanResult.Invalid("La hora de los dos móviles no coincide. Revisa que tengan la hora automática.")
        }
        return ScanResult.Code(codeFor(nonce, expires), expires)
    }

    /** Lado del móvil bloqueado: ¿el código tecleado corresponde a este reto y sigue vigente? */
    fun verify(challenge: Challenge, typed: String, nowMs: Long): Boolean {
        if (nowMs > challenge.expiresAtMs) return false
        val expected = codeFor(challenge.nonce, challenge.expiresAtMs).toByteArray()
        val given = typed.filter(Char::isDigit).toByteArray()
        return MessageDigest.isEqual(expected, given)
    }

    /** Código de 6 cifras derivado del reto (truncado dinámico como en HOTP, RFC 4226). */
    fun codeFor(nonce: String, expiresAtMs: Long): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(KEY, "HmacSHA256")) }
        val h = mac.doFinal("$PREFIX|$nonce|$expiresAtMs".toByteArray())
        val offset = h.last().toInt() and 0x0f
        val bin = ((h[offset].toInt() and 0x7f) shl 24) or
            ((h[offset + 1].toInt() and 0xff) shl 16) or
            ((h[offset + 2].toInt() and 0xff) shl 8) or
            (h[offset + 3].toInt() and 0xff)
        return (bin % 1_000_000).toString().padStart(6, '0')
    }
}
