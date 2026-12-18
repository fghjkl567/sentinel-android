package dev.sentinel.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockTimeoutTest {
    @Test
    fun expiresAtBoundaryAndOnInvalidTimestamps() {
        assertFalse(AppLockStore.graceExpired(100L, 159L, 60L))
        assertTrue(AppLockStore.graceExpired(100L, 160L, 60L))
        assertTrue(AppLockStore.graceExpired(100L, 99L, 60L))
        assertTrue(AppLockStore.graceExpired(100L, 100L, 0L))
        assertTrue(AppLockStore.graceExpired(0L, 10L, 60L))
    }
}
