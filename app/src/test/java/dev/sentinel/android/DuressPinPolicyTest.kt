package dev.sentinel.android

import dev.sentinel.android.DuressPinPolicy.Trial
import dev.sentinel.android.DuressPinPolicy.Verifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.InvalidKeyException

class DuressPinPolicyTest {
    private val first = "012345"
    private val second = "987654321012"

    @Test fun setupRequiresConsentDistinctPinsAndBothConfirmations() {
        fun check(expected: Boolean, a: String = first, b: String = second,
                  repeatA: String = a, repeatB: String = b, consent: Boolean = true) {
            val buffers = listOf(a, repeatA, b, repeatB).map { it.toCharArray() }
            val result = DuressPinPolicy.validateSetup(
                buffers[0], buffers[1], buffers[2], buffers[3], consent
            )
            assertEquals(expected, result)
            assertTrue(buffers.all { chars -> chars.all { it == '\u0000' } })
        }
        check(true)
        check(false, consent = false)
        check(false, b = first)
        check(false, repeatA = second)
        check(false, repeatB = first)
        check(false, a = "12345")
        check(false, b = second + "3")
        check(false, b = "12345a")
    }

    private fun trial(value: String, primary: Verifier, duress: Verifier?, delay: Long = 0): Trial {
        val pin = value.toCharArray()
        val result = DuressPinPolicy.trial(pin, primary, duress, delay)
        assertTrue(pin.all { it == '\u0000' })
        return result
    }

    @Test fun enabledChecksBothAndDisabledCannotSelectDuress() {
        var calls = 0
        val normal = Verifier { calls++; it.contentEquals(first.toCharArray()) }
        val emergency = Verifier { calls++; it.contentEquals(second.toCharArray()) }
        assertEquals(Trial.PRIMARY, trial(first, normal, emergency))
        assertEquals(Trial.DURESS, trial(second, normal, emergency))
        assertEquals(Trial.INVALID, trial("000000", normal, emergency))
        assertEquals(6, calls)
        assertEquals(Trial.PRIMARY, trial(first, normal, null))
        assertEquals(Trial.INVALID, trial(second, normal, null))
        assertEquals(8, calls)
    }

    @Test fun invalidOrDelayedAttemptsSkipBothChecks() {
        val forbidden = Verifier { throw AssertionError("Unexpected verification") }
        assertEquals(Trial.RATE_LIMITED, trial(first, forbidden, forbidden, 1))
        assertEquals(Trial.RATE_LIMITED, trial(second, forbidden, forbidden, 1))
        assertEquals(Trial.UNAVAILABLE, trial(first, forbidden, forbidden, -1))
        assertEquals(Trial.INVALID, trial("", forbidden, forbidden))
    }

    @Test fun collisionsAndBrokenVerifiersNeverSelectEitherRoute() {
        val match = Verifier { true }
        assertEquals(Trial.UNAVAILABLE, trial(first, match, match))
        assertEquals(Trial.UNAVAILABLE, trial(first, match, Verifier { throw InvalidKeyException() }))
        assertEquals(Trial.UNAVAILABLE, trial(first, Verifier { error("Missing key") }, match))
    }
}
