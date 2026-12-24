package dev.sentinel.android

import android.os.Looper
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PrivacyViewModelTest {

    @Test
    fun refreshPermissionsUpdatesSnapshot() {
        var micGranted = false
        val viewModel = PrivacyViewModel {
            listOf(
                PrivacyInspector.Entry("android.permission.RECORD_AUDIO", "Microphone", requested = true, granted = micGranted),
                PrivacyInspector.Entry("android.permission.CAMERA", "Camera", requested = false, granted = false)
            )
        }

        assertEquals(2, viewModel.uiState.value.permissions.size)
        assertEquals(false, viewModel.uiState.value.permissions.first().granted)

        micGranted = true
        val refreshed = viewModel.refreshPermissions()
        assertEquals(true, refreshed.first().granted)
        assertEquals(true, viewModel.uiState.value.permissions.first().granted)
    }

    @Test
    fun loadJournalPopulatesEventsWhenUnlockedAndClearsWhenLocked() {
        val pending = CompletableDeferred<List<EventLogger.Event>>()
        val viewModel = PrivacyViewModel { emptyList() }
        val expected = listOf(EventLogger.Event(1000L, "CELL", "Snapshot updated"))

        viewModel.loadJournal(
            unlocked = true,
            isRussian = false,
            isSessionValid = { true },
            snapshot = { pending.await() }
        )
        idleMainLooper()
        assertTrue(viewModel.uiState.value.journalEvents.isEmpty())

        pending.complete(expected)
        idleMainLooper()
        assertEquals(expected, viewModel.uiState.value.journalEvents)

        viewModel.loadJournal(
            unlocked = false,
            isRussian = false,
            isSessionValid = { false },
            snapshot = { error("Should not read journal while locked") }
        )
        assertTrue(viewModel.uiState.value.journalEvents.isEmpty())
    }

    @Test
    fun loadJournalFailureReportsUnavailableWithoutClearingPermissions() {
        val permission = PrivacyInspector.Entry("android.permission.RECORD_AUDIO", "Microphone", requested = true, granted = true)
        val viewModel = PrivacyViewModel { listOf(permission) }

        viewModel.loadJournal(
            unlocked = true,
            isRussian = false,
            isSessionValid = { true },
            snapshot = { throw IllegalStateException("vault error") }
        )
        idleMainLooper()

        assertEquals(listOf(permission), viewModel.uiState.value.permissions)
        assertEquals("The encrypted journal is currently unavailable.", viewModel.uiState.value.journalStatus)
    }

    @Test
    fun recordEventUpdatesEventsAndStatusAndHandlesFailure() {
        val viewModel = PrivacyViewModel { emptyList() }
        val first = EventLogger.Event(1000L, "AUDIO", "Started")

        viewModel.recordEvent(
            unlocked = true,
            isRussian = true,
            isSessionValid = { true },
            appendAndSnapshot = { listOf(first) }
        )
        idleMainLooper()

        assertEquals(listOf(first), viewModel.uiState.value.journalEvents)
        assertEquals("Запись сохранена в зашифрованном журнале", viewModel.uiState.value.journalStatus)

        viewModel.recordEvent(
            unlocked = true,
            isRussian = false,
            isSessionValid = { true },
            appendAndSnapshot = { throw IllegalStateException("disk full") }
        )
        idleMainLooper()

        assertEquals(listOf(first), viewModel.uiState.value.journalEvents)
        assertEquals("Could not save the event to the journal.", viewModel.uiState.value.journalStatus)
    }

    @Test
    fun onLockedCancelsInFlightWorkClearsEventsAndDiscardsLateResults() {
        val loadPending = CompletableDeferred<List<EventLogger.Event>>()
        val appendPending = CompletableDeferred<List<EventLogger.Event>>()
        val permission = PrivacyInspector.Entry("android.permission.RECORD_AUDIO", "Microphone", requested = true, granted = true)
        val viewModel = PrivacyViewModel { listOf(permission) }

        val initial = listOf(EventLogger.Event(1L, "CELL", "Initial"))
        viewModel.recordEvent(
            unlocked = true,
            isRussian = false,
            isSessionValid = { true },
            appendAndSnapshot = { initial }
        )
        idleMainLooper()
        assertEquals(initial, viewModel.uiState.value.journalEvents)

        viewModel.loadJournal(
            unlocked = true,
            isRussian = false,
            isSessionValid = { true },
            snapshot = { loadPending.await() }
        )
        viewModel.recordEvent(
            unlocked = true,
            isRussian = false,
            isSessionValid = { true },
            appendAndSnapshot = { appendPending.await() }
        )
        idleMainLooper()

        viewModel.onLocked()
        idleMainLooper()

        assertTrue(viewModel.uiState.value.journalEvents.isEmpty())
        assertNull(viewModel.uiState.value.journalStatus)
        assertEquals(listOf(permission), viewModel.uiState.value.permissions)

        loadPending.complete(listOf(EventLogger.Event(2L, "CELL", "Late load")))
        appendPending.complete(listOf(EventLogger.Event(3L, "CELL", "Late append")))
        idleMainLooper()

        assertTrue(viewModel.uiState.value.journalEvents.isEmpty())
        assertNull(viewModel.uiState.value.journalStatus)
    }

    @Test
    fun staleSessionTicketDiscardsLateJournalResult() {
        val pending = CompletableDeferred<List<EventLogger.Event>>()
        var valid = true
        val viewModel = PrivacyViewModel { emptyList() }

        viewModel.recordEvent(
            unlocked = true,
            isRussian = false,
            isSessionValid = { valid },
            appendAndSnapshot = { pending.await() }
        )
        idleMainLooper()

        valid = false
        pending.complete(listOf(EventLogger.Event(42L, "NETWORK", "Late")))
        idleMainLooper()

        assertTrue(viewModel.uiState.value.journalEvents.isEmpty())
        assertNull(viewModel.uiState.value.journalStatus)
    }

    @Test
    fun serializedJournalOperationsKeepLatestAppendOverEarlierLoad() {
        val loadPending = CompletableDeferred<List<EventLogger.Event>>()
        val viewModel = PrivacyViewModel { emptyList() }
        val before = listOf(EventLogger.Event(1L, "CELL", "Old"))
        val after = before + EventLogger.Event(2L, "CELL", "New")

        viewModel.loadJournal(
            unlocked = true,
            isRussian = false,
            isSessionValid = { true },
            snapshot = { loadPending.await() }
        )
        viewModel.recordEvent(
            unlocked = true,
            isRussian = false,
            isSessionValid = { true },
            appendAndSnapshot = { after }
        )
        idleMainLooper()

        loadPending.complete(before)
        idleMainLooper()

        assertEquals(after, viewModel.uiState.value.journalEvents)
        assertEquals("Event saved to the encrypted journal", viewModel.uiState.value.journalStatus)
    }

    private fun idleMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }
}
