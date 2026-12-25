package dev.sentinel.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.security.GeneralSecurityException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EncryptedApiKeyStoreTest {

    @Test
    fun keysAreEncryptedOnDiskSurviveRestartAndWipeCleanly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val softwareKeys = SoftwareKeys()
        val store = EncryptedApiKeyStore(context, softwareKeys)
        store.clear()

        assertEquals(StoredApiKeys(), store.load())
        assertEquals(ApiKeyLoadStatus.EMPTY, store.loadDetailed().status)
        assertFalse(store.hasStoredCiphertext())

        val secrets = StoredApiKeys(
            openCellIdKey = "pk.super-secret-opencellid-12345",
            unwiredLabsToken = "pk.unwired-fallback-98765",
            mapProviderApiKey = "map-secret-xyz"
        )
        assertTrue(store.save(secrets))
        assertTrue(store.hasStoredCiphertext())
        assertEquals(ApiKeyLoadStatus.LOADED, store.loadDetailed().status)

        // Verify ciphertext on disk never contains plaintext secrets
        val vaultFile = File(context.noBackupFilesDir, "sentinel-api-keys.bin")
        assertTrue(vaultFile.exists())
        val rawText = vaultFile.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(rawText.contains("super-secret-opencellid"))
        assertFalse(rawText.contains("unwired-fallback"))
        assertFalse(rawText.contains("map-secret-xyz"))

        // Simulate process restart / in-place APK update with same KeyStoreBridge
        val restarted = EncryptedApiKeyStore(context, softwareKeys)
        assertEquals(secrets, restarted.load())
        assertEquals(ApiKeyLoadStatus.LOADED, restarted.loadDetailed().status)

        // Clear removes file
        assertTrue(restarted.clear())
        assertFalse(restarted.hasStoredCiphertext())
        assertEquals(StoredApiKeys(), restarted.load())

        // Destroy revokes key and wipes file
        assertTrue(restarted.save(secrets))
        assertTrue(restarted.destroy())
        assertFalse(softwareKeys.contains(KeySlot.API_KEYS))
        assertFalse(restarted.hasStoredCiphertext())
    }

    @Test
    fun updateRefusesToClobberCiphertextWhenKeystoreKeyIsUnavailable() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val softwareKeys = SoftwareKeys()
        val store = EncryptedApiKeyStore(context, softwareKeys)
        store.clear()

        val secrets = StoredApiKeys(
            openCellIdKey = "pk.keep-me-safe",
            unwiredLabsToken = "ul.token"
        )
        assertTrue(store.save(secrets))

        // Simulate Android Keystore temporarily missing key (e.g. OEM update glitch)
        val unavailableKeys = SoftwareKeys()
        val afterUpdate = EncryptedApiKeyStore(context, unavailableKeys)
        val detailed = afterUpdate.loadDetailed()
        assertEquals(ApiKeyLoadStatus.KEYSTORE_UNAVAILABLE, detailed.status)
        assertEquals(StoredApiKeys(), detailed.keys)

        // Partial update MUST fail-safe and NOT overwrite ciphertext on disk
        assertFalse(afterUpdate.update { it.copy(mapProviderApiKey = "new-map-key") })
        assertTrue(afterUpdate.hasStoredCiphertext())

        // Original Keystore returns -> original secrets are still 100% intact!
        val recovered = EncryptedApiKeyStore(context, softwareKeys)
        assertEquals(secrets, recovered.load())
        assertEquals(ApiKeyLoadStatus.LOADED, recovered.loadDetailed().status)
    }

    @Test
    fun retentionStorePersistsUserConfigurableDefaultsAndFlags() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.getSharedPreferences(ApiKeyRetentionStore.FILE, Context.MODE_PRIVATE).edit().clear().commit()
        val store = ApiKeyRetentionStore(context)

        // Safe defaults: persist across updates ON, preserve on reset ON, clear RAM on lock ON
        val defaults = store.load()
        assertTrue(defaults.persistAcrossUpdates)
        assertTrue(defaults.preserveOnSettingsReset)
        assertTrue(defaults.clearFromRamOnLock)
        assertNull(defaults.lastEncryptedBackupEpochMs)

        // User customizes policy
        val custom = ApiKeyRetentionConfig(
            persistAcrossUpdates = false,
            preserveOnSettingsReset = false,
            clearFromRamOnLock = false,
            lastEncryptedBackupEpochMs = 1_750_000_000_000L
        )
        store.save(custom)
        assertEquals(custom, store.load())

        // Reset defaults restores flags while keeping informational backup timestamp
        val afterReset = store.resetDefaults()
        assertTrue(afterReset.persistAcrossUpdates)
        assertTrue(afterReset.preserveOnSettingsReset)
        assertTrue(afterReset.clearFromRamOnLock)
        assertEquals(1_750_000_000_000L, afterReset.lastEncryptedBackupEpochMs)
    }

    @Test
    fun portableEncryptedBackupRoundTripSurvivesFreshKeystoreAndRejectsWrongPassphrase() {
        val secrets = StoredApiKeys(
            openCellIdKey = "pk.portable-ocid-999",
            unwiredLabsToken = "pk.portable-unwired-888",
            mapProviderApiKey = "map.portable-777"
        )
        val passphrase = "correct-horse-battery".toCharArray()
        // Use 10,000 iterations in unit test for speed while testing exact PBKDF2-HMAC-SHA256 + AES-GCM path
        val blob = ApiKeyBackupCrypto.encrypt(secrets, passphrase.copyOf(), iterations = 10_000)

        // No plaintext leakage in exported .skeys blob
        val rawText = blob.toString(Charsets.ISO_8859_1)
        assertFalse(rawText.contains("portable-ocid-999"))
        assertFalse(rawText.contains("portable-unwired-888"))
        assertFalse(rawText.contains("portable-777"))

        // Decrypt with correct passphrase restores exact keys (no Keystore needed!)
        val restored = ApiKeyBackupCrypto.decrypt(blob, passphrase.copyOf())
        assertEquals(secrets, restored)

        // Wrong passphrase must throw GeneralSecurityException
        try {
            ApiKeyBackupCrypto.decrypt(blob, "wrong-passphrase".toCharArray())
            fail("Expected decryption to fail with wrong passphrase")
        } catch (_: GeneralSecurityException) {
            // expected
        }

        // Tampered ciphertext must fail authentication
        val tampered = blob.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()
        try {
            ApiKeyBackupCrypto.decrypt(tampered, passphrase.copyOf())
            fail("Expected GCM tag failure on tampered backup")
        } catch (_: GeneralSecurityException) {
            // expected
        }
    }

    @Test
    fun dynamicRetentionLambdaControlsCellularAndMapLockPersistence() {
        var persistEnabled = true
        var clearOnLock = false
        var stored = StoredApiKeys(
            openCellIdKey = "ocid-persist-1",
            unwiredLabsToken = "ul-persist-2",
            mapProviderApiKey = "map-persist-3"
        )
        val cellVm = CellularViewModel(
            readCells = { error("Not used in retention test") },
            lookupCell = { _, _ -> error("Not used in retention test") },
            clearLookupCache = {},
            shouldPersistApiKeys = { persistEnabled },
            shouldClearRamOnLock = { clearOnLock },
            loadSavedApiKeys = { stored },
            saveApiKeys = { stored = it }
        )
        val mapVm = MapLayerViewModel(
            fetchSingleFix = { null },
            shouldPersistApiKeys = { persistEnabled },
            shouldClearRamOnLock = { clearOnLock },
            loadSavedApiKeys = { stored },
            saveApiKeys = { stored = it }
        )

        // Initial load restores keys
        assertEquals("ocid-persist-1", cellVm.uiState.value.openCellIdKey)
        assertEquals("map-persist-3", mapVm.uiState.value.userProviderApiKey)

        // With clearOnLock = false, keys stay in RAM on lock
        cellVm.onLocked()
        mapVm.onLocked()
        assertEquals("ocid-persist-1", cellVm.uiState.value.openCellIdKey)
        assertEquals("map-persist-3", mapVm.uiState.value.userProviderApiKey)

        // With clearOnLock = true, keys are cleared from RAM on lock and reloaded on unlock
        clearOnLock = true
        cellVm.onLocked()
        mapVm.onLocked()
        assertEquals("", cellVm.uiState.value.openCellIdKey)
        assertEquals("", mapVm.uiState.value.userProviderApiKey)

        cellVm.reloadSavedApiKeys()
        mapVm.reloadSavedApiKey()
        assertEquals("ocid-persist-1", cellVm.uiState.value.openCellIdKey)
        assertEquals("map-persist-3", mapVm.uiState.value.userProviderApiKey)

        // With persistEnabled = false (RAM-only), edits do NOT write back to disk store
        persistEnabled = false
        cellVm.onOpenCellIdKeyChanged("ram-only-temp")
        assertEquals("ram-only-temp", cellVm.uiState.value.openCellIdKey)
        assertEquals("ocid-persist-1", stored.openCellIdKey)
    }
}
