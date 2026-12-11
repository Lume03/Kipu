package com.kipu.app.core.security

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class KipuPinTest {
    private var now = 1_000_000L
    private val prefs = ApplicationProvider.getApplicationContext<Context>()
        .getSharedPreferences("kipu_local_pin_test", Context.MODE_PRIVATE)
        .also { it.edit().clear().commit() }
    private val store = SharedPrefsKipuPinCredentials(prefs) { now }
    private val owner = "a1000000-0000-4000-8000-000000000001"

    @Test fun `only a salted hash is stored and the right PIN unlocks`() {
        store.setPin(owner, "482915")
        assertTrue(store.hasPin(owner))
        assertFalse(prefs.all.values.any { it.toString().contains("482915") })
        assertEquals(PinVerification.Success, store.verify(owner, "482915"))
    }

    @Test fun `each owner has an independent PIN`() {
        store.setPin(owner, "482915")
        assertFalse(store.hasPin("other-owner"))
        assertEquals(PinVerification.NotSet, store.verify("other-owner", "482915"))
    }

    @Test fun `five wrong attempts start a 30 second wait that blocks even the right PIN`() {
        store.setPin(owner, "482915")
        repeat(4) { i -> assertEquals(PinVerification.Wrong(4 - i), store.verify(owner, "000001")) }
        assertEquals(PinVerification.LockedOut(30_000L), store.verify(owner, "000001"))
        assertTrue(store.verify(owner, "482915") is PinVerification.LockedOut)

        now += 30_000L
        assertEquals(PinVerification.Success, store.verify(owner, "482915"))
        assertEquals(PinVerification.Wrong(4), store.verify(owner, "000001"))
    }

    @Test fun `the wait doubles every further five failures and is capped`() {
        assertEquals(0L, PinAttemptPolicy.lockoutMillis(4))
        assertEquals(30_000L, PinAttemptPolicy.lockoutMillis(5))
        assertEquals(0L, PinAttemptPolicy.lockoutMillis(6))
        assertEquals(60_000L, PinAttemptPolicy.lockoutMillis(10))
        assertEquals(120_000L, PinAttemptPolicy.lockoutMillis(15))
        assertEquals(15 * 60_000L, PinAttemptPolicy.lockoutMillis(100))
    }

    @Test fun `clearing removes the PIN and its attempt counter`() {
        store.setPin(owner, "482915")
        store.verify(owner, "000001")
        store.clear(owner)
        assertFalse(store.hasPin(owner))
        assertTrue(prefs.all.keys.none { it.startsWith(owner) })
    }

    @Test fun `obvious PINs are weak and only six digits are valid`() {
        listOf("000000", "111111", "123456", "987654", "456789").forEach { assertTrue(it, PinAttemptPolicy.isWeak(it)) }
        listOf("482915", "135790", "112233").forEach { assertFalse(it, PinAttemptPolicy.isWeak(it)) }
        assertTrue(PinAttemptPolicy.isValidFormat("482915"))
        assertFalse(PinAttemptPolicy.isValidFormat("48291"))
        assertFalse(PinAttemptPolicy.isValidFormat("48291a"))
    }
    @Test fun `lockout survives process restart and reboot using monotonic time`() {
        var elapsed = 100_000L
        var boot = 1
        val first = SharedPrefsKipuPinCredentials(prefs, { boot }) { elapsed }
        first.setPin(owner, "482915")
        repeat(5) { first.verify(owner, "000001") }
        elapsed += 10_000
        val reopened = SharedPrefsKipuPinCredentials(prefs, { boot }) { elapsed }
        assertEquals(20_000L, reopened.lockoutRemainingMillis(owner))
        boot++
        elapsed = 1_000
        assertEquals(30_000L, reopened.lockoutRemainingMillis(owner))
        assertTrue(reopened.verify(owner, "482915") is PinVerification.LockedOut)
        elapsed += 30_000
        assertEquals(PinVerification.Success, reopened.verify(owner, "482915"))
    }
}
