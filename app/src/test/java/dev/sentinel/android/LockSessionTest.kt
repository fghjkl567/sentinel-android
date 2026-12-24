package dev.sentinel.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockSessionTest {
    @Test fun lockingInvalidatesAllPendingResultsEvenAfterAnotherUnlock() {
        val session = LockSession()
        val cells = session.ticket()
        val journal = session.ticket()
        assertTrue(session.accepts(cells))
        session.invalidate()
        val next = session.ticket()
        assertFalse(session.accepts(cells))
        assertFalse(session.accepts(journal))
        assertTrue(session.accepts(next))
        session.invalidate()
        assertFalse(session.accepts(next))
        assertFalse(session.accepts(cells))
    }

    @Test fun recreatedScreenRejectsPreviousScreenWork() {
        assertFalse(LockSession().accepts(LockSession().ticket()))
    }
}
