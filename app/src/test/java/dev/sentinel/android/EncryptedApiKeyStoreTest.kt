package dev.sentinel.android

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
        assertFalse(store.hasStoredCiphertext())

        val secrets = StoredApiKeys(
            openCellIdKey = "pk.super-secret-opencellid-12345",
            unwiredLabsToken = "pk.unwired-fallback-98765",
            mapProviderApiKey = "map-secret-xyz"
        )
        assertTrue(store.save(secrets))
        assertTrue(store.hasStoredCiphertext())

        // Verify ciphertext on disk never contains plaintext secrets
        val vaultFile = File(context.noBackupFilesDir, "sentinel-api-keys.bin")
        assertTrue(vaultFile.exists())
        val rawText = vaultFile.readBytes().toString(Charsets.ISO_8859_1)
        assertFalse(rawText.contains("super-secret-opencellid"))
        assertFalse(rawText.contains("unwired-fallback"))
        assertFalse(rawText.contains("map-secret-xyz"))

        // Simulate process restart with same KeyStoreBridge
        val restarted = EncryptedApiKeyStore(context, softwareKeys)
        assertEquals(secrets, restarted.load())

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
}
