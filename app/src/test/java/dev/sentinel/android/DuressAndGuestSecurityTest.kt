package dev.sentinel.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.sentinel.android.cell.CellRadioType
import dev.sentinel.android.cell.CellTower
import java.io.File
import javax.crypto.SecretKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [FullDisk::class])
class DuressAndGuestSecurityTest {
    private lateinit var context: Context
    private lateinit var keys: SoftwareKeys

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        keys = SoftwareKeys()
    }

    @Test
    fun duressSetupRequiresAcknowledgementNeverErasesOnSetupOrCheckAndGuestDoesNotDuplicateStorage() {
        val lock = AppLockStore(context, keys)
        assertTrue(lock.configure("123456".toCharArray()))

        val logger = EventLogger(context, keys)
        logger.append("AUDIT", "entry-before-setup")

        val store = DuressAndGuestPinStore(context, keys, lock)
        // Same PIN as primary or missing acknowledgement must fail without touching data.
        assertFalse(store.configureDuressPin("123456".toCharArray(), "123456".toCharArray(), "123456".toCharArray(), true))
        assertFalse(store.configureDuressPin("123456".toCharArray(), "654321".toCharArray(), "654321".toCharArray(), false))
        assertTrue(store.configureDuressPin("123456".toCharArray(), "654321".toCharArray(), "654321".toCharArray(), true))
        assertTrue(store.isDuressConfigured)

        // Setup and authenticate(duress) must NEVER erase vault data on their own.
        assertEquals(AuthRoute.Duress, store.authenticate("654321".toCharArray()))
        assertEquals(1, logger.snapshot().size)
        assertFalse(VaultDestructionMarker(context).present)

        // Configure distinct Guest PIN and verify no duplicate files are created in noBackupFilesDir.
        val filesBeforeGuest = context.noBackupFilesDir.listFiles()?.map { it.name }?.toSet().orEmpty()
        assertFalse(store.configureGuestPin("123456".toCharArray(), "654321".toCharArray(), "654321".toCharArray()))
        assertTrue(store.configureGuestPin("123456".toCharArray(), "111222".toCharArray(), "111222".toCharArray()))
        val guestRoute = store.authenticate("111222".toCharArray())
        assertTrue(guestRoute is AuthRoute.Guest)
        val scope = (guestRoute as AuthRoute.Guest).scope
        assertFalse(scope.vaultReadable)
        assertFalse(scope.apiKeysReadable)
        assertFalse(scope.cellDatabaseReadable)
        assertFalse(scope.exportsAllowed)
        assertTrue(scope.isSectionAllowed("profile"))
        assertFalse(scope.isSectionAllowed("journal"))
        val filesAfterGuest = context.noBackupFilesDir.listFiles()?.map { it.name }?.toSet().orEmpty()
        assertEquals("Guest PIN must never duplicate vault files", filesBeforeGuest, filesAfterGuest)

        // Primary PIN still unlocks normally.
        assertEquals(AuthRoute.Primary, store.authenticate("123456".toCharArray()))
        assertTrue(store.disableGuestPin("123456".toCharArray()))
        assertTrue(store.disableDuressPin("123456".toCharArray()))
        assertFalse(store.isGuestConfigured)
        assertFalse(store.isDuressConfigured)
    }

    @Test
    fun duressRevokesKeysBeforeCleanupHandlesInterruptedMigrationRepeatedActivationAndExplicitReset() {
        val lock = AppLockStore(context, keys)
        assertTrue(lock.configure("123456".toCharArray()))
        val legacyLogger = EventLogger(context, keys)
        legacyLogger.append("AUDIT", "secret-record")

        // Also seed API keys and encrypted cell cache.
        val apiStore = EncryptedApiKeyStore(context, keys)
        assertTrue(apiStore.save(StoredApiKeys(openCellIdKey = "ocid-secret")))
        val cacheStore = EncryptedCellCacheStore(context, keys)
        assertTrue(cacheStore.put(CellTower(250, 1, 10, 20L, CellRadioType.LTE, -80), 55.75, 37.61, 300, "beacondb"))

        // Simulate an interrupted migration where both legacy and PIN artifacts coexist on disk.
        val keyManager = VaultKeyManager(context, keys)
        assertTrue(keyManager.initialize("123456".toCharArray()))
        keyManager.unlock("123456".toCharArray()).use { session ->
            val legacyVault = EncryptedVaultStore(context, keys)
            val pinVault = PinEncryptedVaultStore(context)
            val coordinator = VaultMigrationCoordinator(context, legacyVault, pinVault) { cp ->
                if (cp == VaultMigrationCoordinator.Checkpoint.AFTER_PIN_WRITE) {
                    throw IllegalStateException("simulated-process-death")
                }
            }
            runCatching { coordinator.migrateToPin(session) }
        }

        // Execute Duress with an offline notifier (notification failure must NOT block erasure).
        val notifier = EmergencyContactNotifier(
            context = context,
            networkAvailable = { false }
        )
        notifier.saveConfig(enabled = true, recipient = "+10000000000", message = "Check in")

        val coordinator = DuressDestructionCoordinator(context, keys)
        val outcome = coordinator.executeDestruction(emergencyNotifier = notifier, isRussian = false)
        assertTrue(outcome.markerCommitted)
        assertTrue(outcome.keysRevoked)
        assertTrue(outcome.decryptBlockedVerified)
        assertTrue(outcome.filesCleaned)
        assertEquals(EmergencyDeliveryStatus.OFFLINE_NO_NETWORK, outcome.notificationResult?.status)

        // Repeated activation is idempotent and never removes the destruction marker.
        val second = coordinator.executeDestruction(emergencyNotifier = notifier, isRussian = true)
        assertTrue(second.fullyCleaned)
        assertTrue(VaultDestructionMarker(context).isCommitted())
        assertEquals(StartupRecoveryState.READY_FOR_EXPLICIT_RESET, coordinator.inspectStartupRecovery())

        // Explicit reset without confirmation must fail; with confirmation it clears marker for fresh setup.
        assertFalse(coordinator.confirmExplicitReset(userConfirmed = false))
        assertTrue(coordinator.confirmExplicitReset(userConfirmed = true))
        assertEquals(StartupRecoveryState.NORMAL, coordinator.inspectStartupRecovery())
        assertFalse(VaultDestructionMarker(context).present)
        assertFalse(AppLockStore(context, keys).isEnabled)

        // Fresh installation creates brand-new independent keys.
        val freshLock = AppLockStore(context, keys)
        assertTrue(freshLock.configure("987654".toCharArray()))
        val freshLogger = EventLogger(context, keys)
        assertTrue(freshLogger.snapshot().isEmpty())
    }

    @Test
    fun keyRevocationFailureHaltsFileCleanupUntilOfflineRecoverySucceeds() {
        val lock = AppLockStore(context, keys)
        assertTrue(lock.configure("123456".toCharArray()))
        EventLogger(context, keys).append("AUDIT", "protected")

        var blockDelete = true
        val flakyKeys = object : KeyStoreBridge {
            override fun read(slot: KeySlot): SecretKey? = keys.read(slot)
            override fun create(slot: KeySlot): SecretKey = keys.create(slot)
            override fun contains(slot: KeySlot): Boolean = keys.contains(slot)
            override fun delete(slot: KeySlot) {
                if (!blockDelete) keys.delete(slot)
            }
        }

        val coordinator = DuressDestructionCoordinator(context, flakyKeys)
        val failed = coordinator.executeDestruction()
        assertTrue(failed.markerCommitted)
        assertFalse(failed.keysRevoked)
        assertFalse(failed.filesCleaned)
        assertEquals(StartupRecoveryState.CLEANUP_REQUIRED, coordinator.inspectStartupRecovery())
        assertFalse("Reset must be refused before verified cleanup", coordinator.confirmExplicitReset(true))

        // Restore key deletion and resume offline startup recovery.
        blockDelete = false
        val resumed = coordinator.resumeCleanupOffline()
        assertTrue(resumed.fullyCleaned)
        assertEquals(StartupRecoveryState.READY_FOR_EXPLICIT_RESET, coordinator.inspectStartupRecovery())
    }

    @Test
    fun ambiguousMarkerBlocksStartupAndEnospcOnMarkerPreservesVaultUntilRetry() {
        val lock = AppLockStore(context, keys)
        assertTrue(lock.configure("123456".toCharArray()))
        val logger = EventLogger(context, keys)
        logger.append("AUDIT", "survives-enospc")

        val markerFile = File(context.noBackupFilesDir, "sentinel-vault-destroyed")
        // Simulate ENOSPC during marker commit: vault & keys stay untouched.
        FullDisk.expectFailure(markerFile) {
            VaultDestructionMarker(context).writeIfAbsent()
        }
        assertFalse(VaultDestructionMarker(context).present)
        assertEquals(1, logger.snapshot().size)

        // Simulate ambiguous partial sidecar (.new): startup recovery must report AMBIGUOUS_MARKER_BLOCKED.
        val sidecar = File(markerFile.path + ".new")
        sidecar.writeText("PARTIAL")
        val coordinator = DuressDestructionCoordinator(context, keys)
        assertEquals(StartupRecoveryState.AMBIGUOUS_MARKER_BLOCKED, coordinator.inspectStartupRecovery())
        assertFalse(coordinator.confirmExplicitReset(true))
        sidecar.delete()
    }

    @Test
    fun emergencyContactNotifierCoversDisabledInvalidOfflineFailedAndDispatchedStates() {
        var online = true
        var dispatchOk = true
        val notifier = EmergencyContactNotifier(
            context = context,
            networkAvailable = { online },
            clockMs = { 1_700_000_500_000L },
            dispatcher = { _, _ -> dispatchOk }
        )

        assertEquals(EmergencyDeliveryStatus.DISABLED, notifier.notifyIfEnabled(true).status)

        notifier.saveConfig(enabled = true, recipient = "", message = "")
        assertEquals(EmergencyDeliveryStatus.INVALID_CONFIG, notifier.notifyIfEnabled(false).status)

        notifier.saveConfig(enabled = true, recipient = "+15550100", message = "Help")
        online = false
        assertEquals(EmergencyDeliveryStatus.OFFLINE_NO_NETWORK, notifier.notifyIfEnabled(true).status)

        online = true
        dispatchOk = false
        assertEquals(EmergencyDeliveryStatus.FAILED, notifier.notifyIfEnabled(false).status)

        dispatchOk = true
        val ok = notifier.notifyIfEnabled(true)
        assertEquals(EmergencyDeliveryStatus.DISPATCHED, ok.status)
        assertNotNull(notifier.loadConfig().lastAttemptAtMs)
        assertTrue(EmergencyContactNotifier.honestDisclaimer(true).contains("невозможна"))
        assertTrue(EmergencyContactNotifier.honestDisclaimer(false).contains("cannot be promised"))
    }

    @Test
    fun eventLoggerRetentionPrunesByMaxAgeAndCountAndSupportsManualClear() {
        val logger = EventLogger(context, keys)
        logger.append("AUDIO", "first")
        logger.append("CELL", "second")
        logger.append("NET", "third")
        assertEquals(3, logger.snapshot().size)

        // Cap count to 2 entries
        val prunedByCount = logger.pruneRetention(maxEvents = 2, maxAgeMs = null)
        assertEquals(1, prunedByCount)
        assertEquals(listOf("second", "third"), logger.snapshot().map { it.message })

        // Prune everything older than a future horizon
        val futureNow = System.currentTimeMillis() + 10_000_000L
        val prunedByAge = logger.pruneRetention(maxEvents = 100, maxAgeMs = 1_000L, nowMs = futureNow)
        assertEquals(2, prunedByAge)
        assertTrue(logger.snapshot().isEmpty())

        // Manual clear
        logger.append("AUDIT", "temp")
        logger.clearEntries()
        assertTrue(logger.snapshot().isEmpty())
    }
}
