package dev.sentinel.android

import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.util.AtomicFile
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EventLoggerTest {
    private val keys = SoftwareKeys()
    private lateinit var context: Context
    private lateinit var logger: EventLogger
    private lateinit var legacyFile: File
    private lateinit var vaultFile: File
    private lateinit var destructionMarker: File
    private lateinit var vault: EncryptedVaultStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        logger = EventLogger(context, keys)
        legacyFile = File(context.filesDir, "sentinel-events.log")
        vaultFile = File(context.noBackupFilesDir, "sentinel-vault.bin")
        destructionMarker = File(context.noBackupFilesDir, "sentinel-vault-destroyed")
        vault = EncryptedVaultStore(context, keys)
        vault.destroy()
        legacyFile.delete()
        vaultFile.delete()
        destructionMarker.delete()
    }

    @After
    fun tearDown() {
        legacyFile.delete()
        vault.destroy()
        destructionMarker.delete()
    }

    private fun enroll() {
        assertTrue(VaultKeyManager(context, keys).initialize("123456".toCharArray()))
    }

    @Test fun lockClosesEnrolledJournalAndRejectsLateUnlock() = runBlocking {
        val gate = AppLockStore(context, keys)
        assertTrue(gate.configure("123456".toCharArray()))
        val owner = LockSession()
        val correct = "123456".toCharArray()
        assertEquals(AppLockStore.VerifyResult.Success, owner.unlock(correct, gate, logger))
        assertTrue(correct.all { it == '\u0000' })
        assertTrue(owner.logger(logger) === logger)
        assertFalse(logger.requiresPin())
        assertFalse(keys.contains(KeySlot.VAULT_PEPPER))

        enroll()
        logger.openPinJournal("123456".toCharArray()).use { it.append("CELL", "saved") }
        assertTrue(logger.requiresPin())
        val late = async(start = CoroutineStart.UNDISPATCHED) {
            owner.unlock("123456".toCharArray(), gate, logger)
        }
        owner.invalidate()
        assertEquals(AppLockStore.VerifyResult.StorageError, late.await())
        assertTrue(owner.logger(logger) === logger)
        assertThrows(java.io.IOException::class.java) { owner.logger(logger).snapshot() }

        assertEquals(AppLockStore.VerifyResult.Success, owner.unlock("123456".toCharArray(), gate, logger))
        val opened = owner.logger(logger)
        assertEquals("saved", opened.snapshot().single().message)
        owner.invalidate()
        assertThrows(IllegalStateException::class.java) { opened.snapshot() }
        assertTrue(owner.logger(logger) === logger)
    }

    @Test fun enrollmentRequiresConsentAndCorrectPinThenSurvivesRestart() = runBlocking {
        val gate = AppLockStore(context, keys)
        assertTrue(gate.configure("123456".toCharArray()))
        logger.append("CELL", "before")
        val owner = LockSession()
        assertEquals(AppLockStore.VerifyResult.Invalid,
            owner.unlock("654321".toCharArray(), gate, logger, enrollJournal = true))
        assertFalse(keys.contains(KeySlot.VAULT_PEPPER))
        assertFalse(logger.requiresPin())
        assertEquals(AppLockStore.VerifyResult.Success,
            owner.unlock("123456".toCharArray(), gate, logger, enrollJournal = true))
        assertTrue(logger.requiresPin())
        assertFalse(keys.contains(KeySlot.JOURNAL))
        owner.logger(logger).append("CELL", "after")
        owner.invalidate()
        val restarted = EventLogger(context, keys)
        assertEquals(AppLockStore.VerifyResult.Success,
            owner.unlock("123456".toCharArray(), gate, restarted))
        assertEquals(listOf("before", "after"), owner.logger(restarted).snapshot().map { it.message })
        owner.invalidate()
    }

    @Test fun failedWrapperWriteCannotBecomeAnImplicitMigrationOnRetry() {
        logger.append("CELL", "preserve")
        var attempts = 0
        val failingContext = object : ContextWrapper(context) {
            override fun getApplicationContext(): Context = this
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                val real = super.getSharedPreferences(name, mode)
                if (name != "sentinel_vault_key_wrap") return real
                return object : SharedPreferences by real {
                    override fun edit(): SharedPreferences.Editor {
                        val editor = real.edit()
                        return object : SharedPreferences.Editor by editor {
                            override fun commit(): Boolean {
                                // Model visible in-process changes followed by a failed disk write.
                                editor.apply()
                                attempts++
                                return false
                            }
                        }
                    }
                }
            }
        }
        repeat(2) {
            val pin = "123456".toCharArray()
            assertThrows(java.io.IOException::class.java) {
                EventLogger(failingContext, keys).enrollPinJournal(pin)
            }
            assertTrue(pin.all { it == '\u0000' })
            assertFalse(VaultKeyManager(context, keys).hasWrappingMetadata())
            assertFalse(logger.requiresPin())
            assertTrue(keys.contains(KeySlot.JOURNAL))
            assertEquals("preserve", logger.snapshot().single().message)
        }
        assertEquals(2, attempts)
        logger.enrollPinJournal("123456".toCharArray()).use {
            assertEquals("preserve", it.snapshot().single().message)
        }
    }

    @Test fun enrollmentResumesAfterWrapperCommitWithoutReplacingTheKey() {
        logger.append("CELL", "before")
        enroll()
        val original = keys.read(KeySlot.VAULT_PEPPER)
        logger.enrollPinJournal("123456".toCharArray()).use {
            assertEquals("before", it.snapshot().single().message)
        }
        assertTrue(original === keys.read(KeySlot.VAULT_PEPPER))
    }

    @Test fun emergencyLockStopsDiagnosticsWithoutLosingJournalOrKeys() = runBlocking {
        val gate = AppLockStore(context, keys)
        assertTrue(gate.configure("123456".toCharArray()))
        gate.setAutoLockEnabled(false)
        gate.setStopMicOnBackground(false)
        val owner = LockSession()
        assertEquals(AppLockStore.VerifyResult.Success,
            owner.unlock("123456".toCharArray(), gate, logger, enrollJournal = true))
        val journal = owner.logger(logger)
        journal.append("TEST", "keep")
        val pepper = keys.read(KeySlot.VAULT_PEPPER)
        val jobs = List(3) { kotlinx.coroutines.Job() }
        assertTrue(owner.capture.claim(jobs[0]))
        owner.cellRead = jobs[1]
        owner.externalLookup = jobs[2]
        owner.invalidate()
        assertTrue(gate.markManuallyLocked())
        assertTrue(jobs.all { it.isCancelled })
        assertThrows(IllegalStateException::class.java) { journal.snapshot() }
        assertFalse(destructionMarker.exists())
        assertTrue(pepper === keys.read(KeySlot.VAULT_PEPPER))
        val restarted = AppLockStore(context, keys)
        assertTrue(restarted.shouldLockOnLaunch)
        assertEquals(AppLockStore.VerifyResult.Success, owner.unlock("123456".toCharArray(), restarted, logger))
        assertEquals("keep", owner.logger(logger).snapshot().single().message)
        owner.invalidate()
    }

    @Test fun missingPepperCannotUnlockEvenWithValidAppPin() = runBlocking {
        val gate = AppLockStore(context, keys)
        assertTrue(gate.configure("123456".toCharArray()))
        enroll()
        logger.openPinJournal("123456".toCharArray()).close()
        keys.delete(KeySlot.VAULT_PEPPER)
        val owner = LockSession()
        val pin = "123456".toCharArray()
        assertEquals(AppLockStore.VerifyResult.StorageError, owner.unlock(pin, gate, logger))
        assertTrue(pin.all { it == '\u0000' })
        assertTrue(owner.logger(logger) === logger)
        assertFalse(keys.contains(KeySlot.VAULT_PEPPER))
    }

    @Test fun pinJournalSurvivesReopenWithoutLegacyFallback() {
        logger.append("CELL", "before")
        val before = logger.snapshot()
        enroll()
        val pin = "123456".toCharArray()
        val opened = logger.openPinJournal(pin)
        assertTrue(pin.all { it == '\u0000' })
        opened.use {
            assertEquals(before, it.snapshot())
            it.append("AUDIO", "after")
        }
        assertThrows(IllegalStateException::class.java) { opened.snapshot() }
        assertThrows(java.io.IOException::class.java) { logger.append("CELL", "stale") }
        assertThrows(java.io.IOException::class.java) { logger.snapshot() }
        assertThrows(java.io.IOException::class.java) { logger.destroyAllStoredData() }
        assertFalse(destructionMarker.exists())
        val restarted = EventLogger(context, keys)
        assertThrows(java.security.GeneralSecurityException::class.java) {
            restarted.openPinJournal("654321".toCharArray())
        }
        restarted.openPinJournal("123456".toCharArray()).use {
            assertEquals(listOf("before", "after"), it.snapshot().map { event -> event.message })
        }
        assertFalse(vaultFile.exists())
        assertFalse(keys.contains(KeySlot.JOURNAL))
    }

    @Test fun emptyJournalCanEnrollButMissingPinCiphertextCannotBeRecreated() {
        enroll()
        logger.openPinJournal("123456".toCharArray()).use {
            assertTrue(it.snapshot().isEmpty())
            val file = File(context.noBackupFilesDir, PinEncryptedVaultStore.VAULT_FILE)
            assertTrue(file.delete())
            assertThrows(java.io.IOException::class.java) { it.append("X", "lost") }
            assertFalse(file.exists())
        }
        assertThrows(java.io.IOException::class.java) { logger.openPinJournal("123456".toCharArray()) }
    }

    @Test fun failedLegacyRevocationBlocksLoginUntilBothCopiesAreReconciled() = runBlocking {
        assertTrue(AppLockStore(context, keys).configure("123456".toCharArray()))
        logger.append("CELL", "before migration")
        val original = logger.snapshot()
        val stuck = object : KeyStoreBridge by keys {
            override fun delete(slot: KeySlot) {
                check(slot == KeySlot.JOURNAL)
                // Provider returns normally but leaves the old key installed.
            }
        }
        val owner = LockSession()
        val base = EventLogger(context, stuck)
        assertEquals(AppLockStore.VerifyResult.StorageError, owner.unlock(
            "123456".toCharArray(), AppLockStore(context, stuck), base, enrollJournal = true
        ))
        assertTrue(base.requiresPin())
        assertThrows(java.io.IOException::class.java) { owner.logger(base).snapshot() }
        assertThrows(java.io.IOException::class.java) { logger.append("CELL", "stale write") }

        val restarted = EventLogger(context, keys)
        val gate = AppLockStore(context, keys)
        val retry = LockSession()
        assertEquals(AppLockStore.VerifyResult.Invalid, retry.unlock("654321".toCharArray(), gate, restarted))
        assertTrue(vault.containsCiphertext())
        assertTrue(keys.contains(KeySlot.JOURNAL))
        assertTrue(PinEncryptedVaultStore(context).containsCiphertext())

        assertEquals(AppLockStore.VerifyResult.Success, retry.unlock("123456".toCharArray(), gate, restarted))
        assertFalse(keys.contains(KeySlot.JOURNAL))
        assertFalse(vault.containsCiphertext())
        assertEquals(original, retry.logger(restarted).snapshot())
        retry.logger(restarted).append("CELL", "after recovery")
        retry.invalidate()
        EventLogger(context, keys).openPinJournal("123456".toCharArray()).use {
            assertEquals(listOf("before migration", "after recovery"), it.snapshot().map { event -> event.message })
        }
        assertFalse(keys.contains(KeySlot.JOURNAL))
    }

    @Test @Config(shadows = [FullDisk::class])
    fun diskFullDuringIntentPreservesLegacyUntilExplicitEnrollment() =
        retryAfterFullDisk("sentinel-vault-migration-started.bin", pending = false)

    @Test @Config(shadows = [FullDisk::class])
    fun diskFullDuringPinWriteRequiresAuthenticatedResume() =
        retryAfterFullDisk(PinEncryptedVaultStore.VAULT_FILE, pending = true)

    @Test @Config(shadows = [FullDisk::class])
    fun diskFullDuringManifestWritePreservesBothCopies() =
        retryAfterFullDisk("sentinel-vault-migration.bin", pending = true, pinWritten = true)

    private fun retryAfterFullDisk(name: String, pending: Boolean, pinWritten: Boolean = false) {
        logger.append("TEST", "before migration")
        val expected = logger.snapshot()
        val original = vaultFile.readBytes()
        val destination = File(context.noBackupFilesDir, name)
        val pin = "123456".toCharArray()
        FullDisk.expectFailure(destination) { logger.enrollPinJournal(pin).close() }
        assertTrue(pin.all { it == '\u0000' })
        assertFalse(destination.exists())
        assertTrue(original.contentEquals(vaultFile.readBytes()))
        assertTrue(keys.contains(KeySlot.JOURNAL))
        val pinFile = File(context.noBackupFilesDir, PinEncryptedVaultStore.VAULT_FILE)
        if (pinWritten) assertTrue(pinFile.length() > 0L) else assertFalse(pinFile.exists())
        val pepper = requireNotNull(keys.read(KeySlot.VAULT_PEPPER))
        val restarted = EventLogger(context, keys)
        assertEquals(pending, restarted.requiresPin())
        val resumed = if (pending) {
            assertThrows(java.io.IOException::class.java) { restarted.snapshot() }
            restarted.openPinJournal("123456".toCharArray())
        } else {
            assertEquals(expected, restarted.snapshot())
            restarted.enrollPinJournal("123456".toCharArray())
        }
        resumed.use { assertEquals(expected, it.snapshot()) }
        assertTrue(pepper === keys.read(KeySlot.VAULT_PEPPER))
        assertFalse(keys.contains(KeySlot.JOURNAL))
        assertFalse(vault.containsCiphertext())
    }

    @Test @Config(shadows = [FullDisk::class])
    fun diskFullDuringAppendKeepsTheLastCommittedJournalInBothFormats() {
        logger.append("TEST", "original")
        val expected = logger.snapshot()
        FullDisk.expectFailure(vaultFile) { logger.append("TEST", "failed") }
        val restarted = EventLogger(context, keys)
        assertEquals(expected, restarted.snapshot())
        val pinFile = File(context.noBackupFilesDir, PinEncryptedVaultStore.VAULT_FILE)
        restarted.enrollPinJournal("123456".toCharArray()).use {
            FullDisk.expectFailure(pinFile) { it.append("TEST", "failed") }
        }
        EventLogger(context, keys).openPinJournal("123456".toCharArray()).use {
            assertEquals(expected, it.snapshot())
            it.append("TEST", "retry")
            assertEquals(listOf("original", "retry"), it.snapshot().map { event -> event.message })
        }
    }

    @Test fun interruptedFirstIntentWriteResumesWithPin() =
        resumeInterruptedWrite("sentinel-vault-migration-started.bin", null)

    @Test fun interruptedFirstPinFileWriteResumesWithPin() =
        resumeInterruptedWrite(PinEncryptedVaultStore.VAULT_FILE, VaultMigrationCoordinator.Checkpoint.AFTER_INTENT_COMMIT)

    @Test fun interruptedFirstManifestWriteResumesWithPin() =
        resumeInterruptedWrite("sentinel-vault-migration.bin", VaultMigrationCoordinator.Checkpoint.AFTER_FIRST_PIN_VERIFICATION)

    private fun resumeInterruptedWrite(name: String, stopAt: VaultMigrationCoordinator.Checkpoint?) {
        logger.append("TEST", "before interruption")
        val original = logger.snapshot()
        enroll()
        if (stopAt != null) {
            VaultKeyManager(context, keys).unlock("123456".toCharArray()).use { active ->
                val coordinator = VaultMigrationCoordinator(context, vault) {
                    if (it == stopAt) throw java.io.IOException("Interrupted before write")
                }
                assertThrows(java.io.IOException::class.java) { coordinator.migrateToPin(active) }
            }
        }

        // Leave the real API 34 AtomicFile staging file without finishWrite or failWrite.
        val target = File(context.noBackupFilesDir, name)
        val temporary = File(target.path + ".new")
        AtomicFile(target).startWrite().use { it.write("SV".toByteArray()) }
        assertTrue(temporary.isFile)
        assertFalse(target.exists())
        val restarted = EventLogger(context, keys)
        assertTrue(restarted.requiresPin())
        assertThrows(java.io.IOException::class.java) { restarted.snapshot() }
        assertThrows(java.security.GeneralSecurityException::class.java) {
            restarted.openPinJournal("654321".toCharArray())
        }
        assertTrue(vaultFile.isFile)
        assertTrue(temporary.isFile)
        restarted.openPinJournal("123456".toCharArray()).use {
            assertEquals(original, it.snapshot())
        }
        assertTrue(target.isFile)
        assertFalse(temporary.exists())
        assertFalse(keys.contains(KeySlot.JOURNAL))
        assertFalse(vault.containsCiphertext())
    }

    @Test fun interruptedPinWriteResumesOnlyWithMatchingLegacyData() {
        legacyFile.writeText("1 [CELL] legacy")
        val before = logger.snapshot()
        enroll()
        VaultKeyManager(context, keys).unlock("123456".toCharArray()).use { active ->
            val interrupted = VaultMigrationCoordinator(context, vault) {
                if (it == VaultMigrationCoordinator.Checkpoint.AFTER_PIN_WRITE) throw java.io.IOException()
            }
            assertThrows(java.io.IOException::class.java) { interrupted.migrateToPin(active) }
        }
        assertThrows(java.io.IOException::class.java) { logger.snapshot() }
        val payload = requireNotNull(vault.read())
        val other = payload.copyOf().also { it[it.lastIndex] = 'X'.code.toByte() }
        vault.write(other)
        assertThrows(java.io.IOException::class.java) { logger.openPinJournal("123456".toCharArray()) }
        assertTrue(vaultFile.exists())
        vault.write(payload)
        EventLogger(context, keys).openPinJournal("123456".toCharArray()).use {
            assertEquals(before, it.snapshot())
        }
        assertFalse(legacyFile.exists())
    }

    @Test
    fun appendPersistsEncryptedJournalAndSnapshot() {
        logger.append("CELL", "Serving cell changed")

        val events = logger.snapshot()
        assertEquals(1, events.size)
        assertEquals("CELL", events.single().category)
        assertEquals("Serving cell changed", events.single().message)
        assertTrue(vault.containsCiphertext())
        assertFalse(String(vaultFile.readBytes(), Charsets.ISO_8859_1).contains("Serving cell changed"))
        assertFalse(legacyFile.exists())
    }

    @Test fun incompleteMarkerDeniesAccessAndPreservesOriginalFiles() {
        logger.append("TEST", "keep")
        val original = vaultFile.readBytes()
        legacyFile.writeText("legacy")
        for (bad in listOf("", "SENTINEL_DESTROYED", "SENTINEL_DESTROYED_V1!")) {
            destructionMarker.writeText(bad)
            assertFalse(logger.destroyAllStoredData())
            assertThrows(java.io.IOException::class.java) { logger.snapshot() }
            assertTrue(keys.contains(KeySlot.JOURNAL))
            assertTrue(original.contentEquals(vaultFile.readBytes()))
            assertEquals("legacy", legacyFile.readText())
        }
    }

    @Test
    @Config(shadows = [FullDisk::class])
    fun diskFullDuringDestructionMarkerPreservesJournalUntilExplicitRetry() {
        logger.append("TEST", "keep")
        val originalSnapshot = logger.snapshot()
        legacyFile.writeText("legacy")

        val originalCiphertext = vaultFile.readBytes()
        val originalKey = checkNotNull(keys.read(KeySlot.JOURNAL))

        FullDisk.expectFailure(destructionMarker) {
            logger.destroyAllStoredData()
        }

        assertFalse(VaultDestructionMarker(context).present)
        assertTrue(keys.read(KeySlot.JOURNAL) === originalKey)
        assertTrue(vaultFile.readBytes().contentEquals(originalCiphertext))
        assertEquals("legacy", legacyFile.readText())

        val restartedLogger = EventLogger(context, keys)
        assertEquals(originalSnapshot, restartedLogger.snapshot())
        assertFalse(VaultDestructionMarker(context).present)
        legacyFile.writeText("legacy")
        assertTrue(legacyFile.exists())

        assertTrue(restartedLogger.destroyAllStoredData())

        assertTrue(VaultDestructionMarker(context).isCommitted())
        assertFalse(vaultFile.exists())
        assertFalse(legacyFile.exists())
        assertFalse(keys.contains(KeySlot.JOURNAL))
        assertThrows(java.io.IOException::class.java) {
            restartedLogger.snapshot()
        }
    }

    @Test fun unconfirmedRevocationPreservesFilesUntilRetry() {
        logger.append("TEST", "keep")
        legacyFile.writeText("legacy")
        val original = vaultFile.readBytes()
        for (reportsPresent in listOf(true, false)) {
            val stuck = object : KeyStoreBridge by keys {
                override fun delete(slot: KeySlot) = Unit
                override fun contains(slot: KeySlot) = reportsPresent
            }
            assertFalse(EventLogger(context, stuck).destroyAllStoredData())
            assertTrue(keys.contains(KeySlot.JOURNAL))
            assertTrue(original.contentEquals(vaultFile.readBytes()))
            assertTrue(legacyFile.exists())
            assertThrows(java.io.IOException::class.java) { logger.snapshot() }
        }
        assertTrue(EventLogger(context, keys).destroyAllStoredData())
        assertFalse(keys.contains(KeySlot.JOURNAL))
        assertFalse(vaultFile.exists())
        assertFalse(legacyFile.exists())
        assertTrue(destructionMarker.exists())
    }

    @Test
    fun destroyAllStoredDataRevokesVaultAndRemovesLegacyJournal() {
        logger.append("SECURITY", "sensitive journal entry")
        legacyFile.writeText("1730000000000 [LEGACY] sensitive plaintext", Charsets.UTF_8)

        assertTrue(logger.destroyAllStoredData())

        assertFalse(vault.containsCiphertext())
        assertFalse(legacyFile.exists())
        assertTrue(destructionMarker.exists())
        assertThrows(java.io.IOException::class.java) { logger.snapshot() }
        assertThrows(java.io.IOException::class.java) { logger.append("TEST", "must not recreate vault") }
        assertThrows(java.io.IOException::class.java) { EventLogger(context, keys).snapshot() }
        assertFalse(vault.containsCiphertext())
        assertTrue(logger.destroyAllStoredData())
    }

    @Test
    fun migratesLegacyPlaintextOnlyAfterVaultVerification() {
        legacyFile.writeText(
            "1730000000000 [AUDIO] Measurement started\n" +
                "1730000001000 [CELL] Serving cell changed\n",
            Charsets.UTF_8
        )

        val events = logger.snapshot()

        assertEquals(2, events.size)
        assertEquals(1_730_000_000_000L, events[0].timestampMs)
        assertEquals("AUDIO", events[0].category)
        assertEquals("Serving cell changed", events[1].message)
        assertTrue(vault.containsCiphertext())
        assertFalse(legacyFile.exists())
        assertFalse(String(vaultFile.readBytes(), Charsets.ISO_8859_1).contains("Serving cell changed"))
    }

    @Test
    fun migrationKeepsNewestThousandEventsEvenBeyondFirstFourThousand() {
        legacyFile.bufferedWriter(Charsets.UTF_8).use { writer ->
            for (index in 1..5_001) {
                writer.appendLine("${1_730_000_000_000L + index} [LEGACY] event-$index")
            }
        }

        val events = logger.snapshot()

        assertEquals(1_000, events.size)
        assertEquals("event-4002", events.first().message)
        assertEquals("event-5001", events.last().message)
        assertEquals(events, EventLogger(context, keys).snapshot())
        assertFalse(legacyFile.exists())
        assertTrue(vault.containsCiphertext())
    }

    @Test
    fun truncationDoesNotSplitSupplementaryCharacters() {
        val prefix = "x".repeat(499)
        val category = "a".repeat(47)
        val logger = EventLogger(context, keys)
        logger.append(category + "🎧", prefix + "🎧")
        val item = logger.snapshot().last()
        assertEquals(prefix, item.message)
        assertEquals(category, item.category)
        logger.append("A", "b".repeat(498) + "🎧")
        assertTrue(logger.snapshot().last().message.endsWith("🎧"))
    }
}
