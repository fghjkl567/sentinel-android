package dev.sentinel.android

import org.junit.Assert.*
import org.junit.Test

class CaptureOwnerTest {

    @Test
    fun cancellingDoesNotFreeTheRecorderBeforeCleanup() {
        val owner = CaptureOwner()
        val job = kotlinx.coroutines.Job()
        val child = kotlinx.coroutines.Job(job)
        assertTrue(owner.claim(job))
        owner.stop()
        assertTrue(job.isCancelled)
        assertFalse(owner.claim(kotlinx.coroutines.Job()))
        owner.release(job)
        val next = kotlinx.coroutines.Job()
        assertTrue(owner.claim(next))
        owner.release(job)
        assertSame(next, owner.current)
        assertTrue(child.isCancelled)
        next.complete()
        owner.release(next)
        assertNull(owner.current)
    }
}
