package dev.sentinel.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class EventLoggerTest {
    private lateinit var context: Context
    private lateinit var logger: EventLogger
    private lateinit var legacyFile: File
    private lateinit var vaultFile: File
    private lateinit var destructionMarker: File
    private lateinit var vault: EncryptedVaultStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        logger = EventLogger(context)
        legacyFile = File(context.filesDir, "sentinel-events.log")
        vaultFile = File(context.noBackupFilesDir, "sentinel-vault.bin")
        destructionMarker = File(context.noBackupFilesDir, "sentinel-vault-destroyed")
        vault = EncryptedVaultStore(context)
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
        assertThrows(java.io.IOException::class.java) { EventLogger(context).snapshot() }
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
        assertEquals(events, EventLogger(context).snapshot())
        assertFalse(legacyFile.exists())
        assertTrue(vault.containsCiphertext())
    }

    @Test
    fun truncationDoesNotSplitSupplementaryCharacters() {
        val prefix = "x".repeat(499)
        val category = "a".repeat(47)
        val logger = EventLogger(context)
        logger.append(category + "🎧", prefix + "🎧")
        val item = logger.snapshot().last()
        assertEquals(prefix, item.message)
        assertEquals(category, item.category)
        logger.append("A", "b".repeat(498) + "🎧")
        assertTrue(logger.snapshot().last().message.endsWith("🎧"))
    }
}
