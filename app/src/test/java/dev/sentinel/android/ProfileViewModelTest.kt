package dev.sentinel.android

import android.os.Looper
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProfileViewModelTest {

    @Test
    fun initialLoadPopulatesProfile() {
        val snapshot = CompletableDeferred<DeviceCapabilityProfile>()
        val expected = syntheticProfile(deviceName = "Sentinel Test Phone")

        val viewModel = ProfileViewModel { snapshot.await() }
        idleMainLooper()

        assertNull(viewModel.uiState.value.profile)
        assertTrue(viewModel.uiState.value.isRefreshing)
        assertFalse(viewModel.uiState.value.refreshFailed)

        snapshot.complete(expected)
        idleMainLooper()

        assertEquals(expected, viewModel.uiState.value.profile)
        assertFalse(viewModel.uiState.value.isRefreshing)
        assertFalse(viewModel.uiState.value.refreshFailed)
    }

    @Test
    fun initialFailureWithoutCachedProfileAndRetryRecovers() {
        val initialAttempt = CompletableDeferred<DeviceCapabilityProfile>()
        val retryAttempt = CompletableDeferred<DeviceCapabilityProfile>()
        val recoveredProfile = syntheticProfile(deviceName = "Recovered After Initial Failure")
        val calls = AtomicInteger(0)

        val viewModel = ProfileViewModel {
            when (calls.incrementAndGet()) {
                1 -> initialAttempt.await()
                else -> retryAttempt.await()
            }
        }
        idleMainLooper()

        assertEquals(1, calls.get())
        assertNull(viewModel.uiState.value.profile)
        assertTrue(viewModel.uiState.value.isRefreshing)
        assertFalse(viewModel.uiState.value.refreshFailed)

        initialAttempt.completeExceptionally(IllegalStateException("Synthetic initial failure"))
        idleMainLooper()

        assertNull(viewModel.uiState.value.profile)
        assertFalse(viewModel.uiState.value.isRefreshing)
        assertTrue(viewModel.uiState.value.refreshFailed)

        viewModel.refresh()
        idleMainLooper()

        assertEquals(2, calls.get())
        assertNull(viewModel.uiState.value.profile)
        assertTrue(viewModel.uiState.value.isRefreshing)

        retryAttempt.complete(recoveredProfile)
        idleMainLooper()

        assertEquals(2, calls.get())
        assertEquals(recoveredProfile, viewModel.uiState.value.profile)
        assertFalse(viewModel.uiState.value.isRefreshing)
        assertFalse(viewModel.uiState.value.refreshFailed)
    }

    @Test
    fun refreshFailureRetainsProfileAndRetryRecovers() {
        val initialProfile = syntheticProfile(deviceName = "Initial Device")
        val recoveredProfile = syntheticProfile(
            deviceName = "Recovered Device",
            microphonePermission = true
        )
        val failingAttempt = CompletableDeferred<DeviceCapabilityProfile>()
        val retryAttempt = CompletableDeferred<DeviceCapabilityProfile>()
        val calls = AtomicInteger(0)

        val viewModel = ProfileViewModel {
            when (calls.incrementAndGet()) {
                1 -> initialProfile
                2 -> failingAttempt.await()
                else -> retryAttempt.await()
            }
        }
        idleMainLooper()

        assertEquals(1, calls.get())
        assertEquals(initialProfile, viewModel.uiState.value.profile)
        assertFalse(viewModel.uiState.value.isRefreshing)
        assertFalse(viewModel.uiState.value.refreshFailed)

        viewModel.refresh()
        idleMainLooper()

        assertEquals(2, calls.get())
        assertEquals(initialProfile, viewModel.uiState.value.profile)
        assertTrue(viewModel.uiState.value.isRefreshing)

        failingAttempt.completeExceptionally(IllegalStateException("Synthetic inspection failure"))
        idleMainLooper()

        assertEquals(initialProfile, viewModel.uiState.value.profile)
        assertFalse(viewModel.uiState.value.isRefreshing)
        assertTrue(viewModel.uiState.value.refreshFailed)

        viewModel.refresh()
        idleMainLooper()

        assertEquals(3, calls.get())
        assertTrue(viewModel.uiState.value.isRefreshing)

        retryAttempt.complete(recoveredProfile)
        idleMainLooper()

        assertEquals(3, calls.get())
        assertEquals(recoveredProfile, viewModel.uiState.value.profile)
        assertFalse(viewModel.uiState.value.isRefreshing)
        assertFalse(viewModel.uiState.value.refreshFailed)
    }

    @Test
    fun duplicateRefreshWhilePendingIsIgnored() {
        val started = CompletableDeferred<Unit>()
        val pending = CompletableDeferred<DeviceCapabilityProfile>()
        val expected = syntheticProfile(deviceName = "Single Snapshot")
        val calls = AtomicInteger(0)

        val viewModel = ProfileViewModel {
            calls.incrementAndGet()
            started.complete(Unit)
            pending.await()
        }
        idleMainLooper()

        assertTrue(started.isCompleted)
        assertEquals(1, calls.get())
        assertTrue(viewModel.uiState.value.isRefreshing)

        viewModel.refresh()
        viewModel.refresh()
        idleMainLooper()

        assertEquals(1, calls.get())
        assertTrue(viewModel.uiState.value.isRefreshing)

        pending.complete(expected)
        idleMainLooper()

        assertEquals(1, calls.get())
        assertEquals(expected, viewModel.uiState.value.profile)
        assertFalse(viewModel.uiState.value.isRefreshing)
        assertFalse(viewModel.uiState.value.refreshFailed)
    }

    @Test
    fun permissionUpdatesWinOverLateSnapshot() {
        val initialProfile = syntheticProfile(
            deviceName = "Initial Device",
            microphonePermission = false,
            fineLocationPermission = false
        )
        val lateSnapshot = CompletableDeferred<DeviceCapabilityProfile>()
        val secondStarted = CompletableDeferred<Unit>()
        val calls = AtomicInteger(0)

        val viewModel = ProfileViewModel {
            when (calls.incrementAndGet()) {
                1 -> initialProfile
                2 -> {
                    secondStarted.complete(Unit)
                    lateSnapshot.await()
                }
                else -> syntheticProfile(
                    deviceName = "Updated Device",
                    microphonePermission = true,
                    fineLocationPermission = false
                )
            }
        }
        idleMainLooper()

        assertEquals(1, calls.get())
        assertEquals(initialProfile, viewModel.uiState.value.profile)
        assertFalse(viewModel.uiState.value.isRefreshing)

        viewModel.refresh()
        idleMainLooper()

        assertTrue(secondStarted.isCompleted)
        assertEquals(2, calls.get())
        assertTrue(viewModel.uiState.value.isRefreshing)

        viewModel.onPermissionsChanged(microphone = true, fineLocation = false)
        idleMainLooper()

        lateSnapshot.complete(
            syntheticProfile(
                deviceName = "Late Snapshot",
                microphonePermission = false,
                fineLocationPermission = true
            )
        )
        idleMainLooper()

        val profile = viewModel.uiState.value.profile
        assertNotNull(profile)
        assertTrue(profile!!.microphonePermission)
        assertFalse(profile.fineLocationPermission)
        assertFalse(viewModel.uiState.value.isRefreshing)
        assertFalse(viewModel.uiState.value.refreshFailed)
    }

    private fun idleMainLooper() {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    private fun syntheticProfile(
        deviceName: String = "Synthetic Device",
        microphonePermission: Boolean = false,
        fineLocationPermission: Boolean = false,
        androidKeystoreAvailable: Boolean = true
    ): DeviceCapabilityProfile = DeviceCapabilityProfile(
        androidVersion = "14",
        apiLevel = 34,
        deviceName = deviceName,
        hasTelephony = true,
        hasMicrophone = true,
        microphonePermission = microphonePermission,
        fineLocationPermission = fineLocationPermission,
        supportedSampleRates = listOf(44_100, 48_000),
        androidKeystoreAvailable = androidKeystoreAvailable
    )
}
