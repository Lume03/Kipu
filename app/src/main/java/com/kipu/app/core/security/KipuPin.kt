package com.kipu.app.core.security

import android.content.Context
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec
import javax.inject.Inject
import javax.inject.Singleton

const val KIPU_PIN_LENGTH = 6

sealed interface PinVerification {
    data object Success : PinVerification
    /** Wrong PIN; [attemptsBeforeLockout] tries remain before a waiting period starts. */
    data class Wrong(val attemptsBeforeLockout: Int) : PinVerification
    data class LockedOut(val remainingMillis: Long) : PinVerification
    data object NotSet : PinVerification
}

/**
 * Kipu's own 6-digit unlock PIN, for phones without biometrics or a screen lock. It is a local,
 * per-device and per-owner credential: only a salted PBKDF2 hash is stored, and it is never synced.
 */
interface KipuPinCredentials {
    fun hasPin(ownerId: String): Boolean
    fun setPin(ownerId: String, pin: String)
    fun clear(ownerId: String)
    fun verify(ownerId: String, pin: String): PinVerification
    fun lockoutRemainingMillis(ownerId: String): Long
}

/** Used where no PIN storage is wired (tests, previews). */
object NoKipuPin : KipuPinCredentials {
    override fun hasPin(ownerId: String) = false
    override fun setPin(ownerId: String, pin: String) = Unit
    override fun clear(ownerId: String) = Unit
    override fun verify(ownerId: String, pin: String): PinVerification = PinVerification.NotSet
    override fun lockoutRemainingMillis(ownerId: String) = 0L
}

internal object PinHasher {
    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256

    fun newSalt(random: SecureRandom = SecureRandom()): ByteArray = ByteArray(16).also(random::nextBytes)

    fun hash(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, ITERATIONS, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    fun matches(pin: String, salt: ByteArray, expected: ByteArray): Boolean =
        MessageDigest.isEqual(hash(pin, salt), expected)
}

/** Five free attempts, then a wait that doubles every further five failures, capped at 15 minutes. */
internal object PinAttemptPolicy {
    const val FREE_ATTEMPTS = 5
    private const val BASE_LOCKOUT_MS = 30_000L
    private const val MAX_LOCKOUT_MS = 15 * 60_000L

    fun lockoutMillis(failedAttempts: Int): Long {
        if (failedAttempts < FREE_ATTEMPTS || failedAttempts % FREE_ATTEMPTS != 0) return 0L
        val step = failedAttempts / FREE_ATTEMPTS - 1
        return (BASE_LOCKOUT_MS shl step.coerceAtMost(10)).coerceAtMost(MAX_LOCKOUT_MS)
    }

    fun attemptsBeforeLockout(failedAttempts: Int): Int = FREE_ATTEMPTS - failedAttempts % FREE_ATTEMPTS

    fun isValidFormat(pin: String): Boolean = pin.length == KIPU_PIN_LENGTH && pin.all(Char::isDigit)

    /** Repeated digits or straight runs (000000, 123456, 987654) are the first guesses anyone tries. */
    fun isWeak(pin: String): Boolean {
        if (pin.toSet().size == 1) return true
        val steps = pin.zipWithNext { a, b -> b - a }.toSet()
        return steps == setOf(1) || steps == setOf(-1)
    }
}

@Singleton
class SharedPrefsKipuPinCredentials internal constructor(
    private val prefs: android.content.SharedPreferences,
    private val bootCount: () -> Int = { 0 },
    private val clock: () -> Long,
) : KipuPinCredentials {

    @Inject
    constructor(@ApplicationContext context: Context) : this(
        context.getSharedPreferences("kipu_local_pin", Context.MODE_PRIVATE),
        { android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.BOOT_COUNT, 0) },
        android.os.SystemClock::elapsedRealtime,
    )

    override fun hasPin(ownerId: String): Boolean = prefs.contains(key(ownerId, "hash"))

    override fun setPin(ownerId: String, pin: String) {
        require(PinAttemptPolicy.isValidFormat(pin)) { "PIN must be $KIPU_PIN_LENGTH digits" }
        val salt = PinHasher.newSalt()
        prefs.edit()
            .putString(key(ownerId, "salt"), salt.encode())
            .putString(key(ownerId, "hash"), PinHasher.hash(pin, salt).encode())
            .putInt(key(ownerId, "failed"), 0)
            .putLong(key(ownerId, "lockedUntil"), 0L)
            .remove(key(ownerId, "lockoutBoot"))
            .apply()
    }

    override fun clear(ownerId: String) {
        prefs.edit()
            .remove(key(ownerId, "salt"))
            .remove(key(ownerId, "hash"))
            .remove(key(ownerId, "failed"))
            .remove(key(ownerId, "lockedUntil"))
            .remove(key(ownerId, "lockoutBoot"))
            .apply()
    }

    override fun lockoutRemainingMillis(ownerId: String): Long {
        val deadline = prefs.getLong(key(ownerId, "lockedUntil"), 0L)
        if (deadline <= 0L) return 0L
        val bootKey = key(ownerId, "lockoutBoot")
        val now = clock()
        if (!prefs.contains(bootKey) || prefs.getInt(bootKey, -1) != bootCount()) {
            // A reboot or a legacy wall-clock deadline restarts the current waiting period.
            val wait = PinAttemptPolicy.lockoutMillis(prefs.getInt(key(ownerId, "failed"), 0))
            prefs.edit().putInt(bootKey, bootCount()).putLong(key(ownerId, "lockedUntil"), now + wait).apply()
            return wait
        }
        val remaining = (deadline - now).coerceAtLeast(0L)
        if (remaining == 0L) prefs.edit().putLong(key(ownerId, "lockedUntil"), 0L).remove(bootKey).apply()
        return remaining
    }

    override fun verify(ownerId: String, pin: String): PinVerification {
        val salt = prefs.getString(key(ownerId, "salt"), null)?.decode()
        val hash = prefs.getString(key(ownerId, "hash"), null)?.decode()
        if (salt == null || hash == null) return PinVerification.NotSet
        lockoutRemainingMillis(ownerId).takeIf { it > 0 }?.let { return PinVerification.LockedOut(it) }
        if (PinHasher.matches(pin, salt, hash)) {
            prefs.edit().putInt(key(ownerId, "failed"), 0).putLong(key(ownerId, "lockedUntil"), 0L).apply()
            return PinVerification.Success
        }
        val failed = prefs.getInt(key(ownerId, "failed"), 0) + 1
        val lockout = PinAttemptPolicy.lockoutMillis(failed)
        prefs.edit()
            .putInt(key(ownerId, "failed"), failed)
            .putLong(key(ownerId, "lockedUntil"), if (lockout > 0) clock() + lockout else 0L)
            .putInt(key(ownerId, "lockoutBoot"), bootCount())
            .apply()
        return if (lockout > 0) PinVerification.LockedOut(lockout)
        else PinVerification.Wrong(PinAttemptPolicy.attemptsBeforeLockout(failed))
    }

    private fun key(ownerId: String, field: String) = "$ownerId.$field"
    private fun ByteArray.encode() = Base64.encodeToString(this, Base64.NO_WRAP)
    private fun String.decode() = Base64.decode(this, Base64.NO_WRAP)
}
