package dev.sentinel.android

import androidx.annotation.MainThread
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Owns Sentinel permission inspection state and local encrypted journal UI state across
 * configuration changes. Locking cancels in-flight journal I/O, clears loaded events from
 * memory, and discards any late results.
 */
internal class PrivacyViewModel(
    private val inspectPermissions: () -> List<PrivacyInspector.Entry>
) : ViewModel() {
    private val state = MutableStateFlow(PrivacyUiState(permissions = inspectPermissions()))
    val uiState: StateFlow<PrivacyUiState> = state.asStateFlow()

    private val journalMutex = Mutex()
    private var sessionToken = Any()
    private var loadJob: Job? = null
    private val appendJobs = mutableSetOf<Job>()

    @MainThread
    fun refreshPermissions(): List<PrivacyInspector.Entry> {
        val snapshot = inspectPermissions()
        state.value = state.value.copy(permissions = snapshot)
        return snapshot
    }

    @MainThread
    fun loadJournal(
        unlocked: Boolean,
        isRussian: Boolean,
        isSessionValid: () -> Boolean,
        snapshot: suspend () -> List<EventLogger.Event>
    ) {
        loadJob?.cancel()
        loadJob = null
        if (!unlocked) {
            state.value = state.value.copy(journalEvents = emptyList())
            return
        }
        val token = sessionToken
        loadJob = viewModelScope.launch {
            try {
                val events = journalMutex.withLock {
                    if (token !== sessionToken || !isSessionValid()) return@launch
                    snapshot()
                }
                if (token !== sessionToken || !isSessionValid()) return@launch
                state.value = state.value.copy(journalEvents = events)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (token !== sessionToken || !isSessionValid()) return@launch
                state.value = state.value.copy(
                    journalStatus = UiText.get(
                        isRussian,
                        "Зашифрованный журнал сейчас недоступен.",
                        "The encrypted journal is currently unavailable."
                    )
                )
            }
        }
    }

    @MainThread
    fun recordEvent(
        unlocked: Boolean,
        isRussian: Boolean,
        isSessionValid: () -> Boolean,
        appendAndSnapshot: suspend () -> List<EventLogger.Event>
    ) {
        if (!unlocked) return
        val token = sessionToken
        lateinit var job: Job
        job = viewModelScope.launch {
            try {
                val events = journalMutex.withLock {
                    if (token !== sessionToken || !isSessionValid()) return@launch
                    appendAndSnapshot()
                }
                if (token !== sessionToken || !isSessionValid()) return@launch
                state.value = state.value.copy(
                    journalEvents = events,
                    journalStatus = UiText.get(
                        isRussian,
                        "Запись сохранена в зашифрованном журнале",
                        "Event saved to the encrypted journal"
                    )
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (token !== sessionToken || !isSessionValid()) return@launch
                state.value = state.value.copy(
                    journalStatus = UiText.get(
                        isRussian,
                        "Не удалось сохранить событие в журнал.",
                        "Could not save the event to the journal."
                    )
                )
            }
        }
        appendJobs += job
        job.invokeOnCompletion { appendJobs -= job }
    }

    @MainThread
    fun clearJournal(
        unlocked: Boolean,
        isRussian: Boolean,
        isSessionValid: () -> Boolean,
        clearEntries: suspend () -> Unit
    ) {
        if (!unlocked) return
        val token = sessionToken
        lateinit var job: Job
        job = viewModelScope.launch {
            try {
                journalMutex.withLock {
                    if (token !== sessionToken || !isSessionValid()) return@launch
                    clearEntries()
                }
                if (token !== sessionToken || !isSessionValid()) return@launch
                state.value = state.value.copy(
                    journalEvents = emptyList(),
                    journalStatus = UiText.get(
                        isRussian,
                        "Записи журнала очищены (ключи и PIN сохранены).",
                        "Journal entries cleared (keys and PIN preserved)."
                    )
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                if (token !== sessionToken || !isSessionValid()) return@launch
                state.value = state.value.copy(
                    journalStatus = UiText.get(
                        isRussian,
                        "Не удалось очистить журнал.",
                        "Could not clear the journal."
                    )
                )
            }
        }
        appendJobs += job
        job.invokeOnCompletion { appendJobs -= job }
    }

    @MainThread
    fun onLocked() {
        sessionToken = Any()
        loadJob?.cancel()
        loadJob = null
        val active = appendJobs.toList()
        appendJobs.clear()
        active.forEach { it.cancel() }
        state.value = state.value.copy(
            journalEvents = emptyList(),
            journalStatus = null
        )
    }

    override fun onCleared() {
        sessionToken = Any()
        state.value = PrivacyUiState()
        super.onCleared()
    }
}
