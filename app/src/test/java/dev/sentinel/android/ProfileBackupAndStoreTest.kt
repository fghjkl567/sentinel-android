package dev.sentinel.android

import androidx.test.core.app.ApplicationProvider
import java.security.GeneralSecurityException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProfileBackupAndStoreTest {

    @Test
    fun profileBackupCryptoEncryptsDecryptsAndRejectsWrongPassphraseOrTamper() {
        val hash = requireNotNull(TrustedWifiFingerprint.compute("LabWifi", "12:34:56:78:9a:bc"))
        val payload = SentinelProfileBackupPayload(
            activeProfileId = "indoor",
            customProfiles = listOf(
                AppEnvironmentProfileCatalog.INDOOR.copy(
                    id = "custom_77",
                    nameRu = "Студия",
                    nameEn = "Studio",
                    builtIn = false
                )
            ),
            autoProfileConfig = AutoProfileConfig(
                enabled = true,
                preferredUltrasonicNoise = AutoUltrasonicMaskingNoise.WHITE_NOISE,
                barkPolicy = AutoBarkPolicy.ALWAYS_ON,
                preserveManualReactionTuning = true,
                nightStartHour = 22,
                nightEndHour = 7,
                trustedWifiZones = listOf(TrustedWifiEntry(hash, TrustedWifiZone.OFFICE))
            ),
            beaconRules = listOf(BeaconRule(18_800.0, 150.0, BeaconAction.IGNORE))
        )

        val envelope = ProfileBackupCrypto.encrypt(
            payload = payload,
            passphrase = "strong-test-pass".toCharArray(),
            iterations = 10_000
        )
        // Must not leak plaintext payload strings into encrypted container
        val rawStr = String(envelope, Charsets.ISO_8859_1)
        assertFalse(rawStr.contains("SENTINEL_PROFILE_BACKUP_V1"))
        assertFalse(rawStr.contains("18800"))

        val decrypted = ProfileBackupCrypto.decrypt(envelope, "strong-test-pass".toCharArray())
        assertEquals("indoor", decrypted.activeProfileId)
        assertEquals(1, decrypted.customProfiles.size)
        assertEquals(AutoBarkPolicy.ALWAYS_ON, decrypted.autoProfileConfig.barkPolicy)
        assertTrue(decrypted.autoProfileConfig.preserveManualReactionTuning)
        assertEquals(1, decrypted.autoProfileConfig.trustedWifiZones.size)
        assertEquals(1, decrypted.beaconRules.size)

        // Wrong passphrase -> AEAD failure
        assertThrows(GeneralSecurityException::class.java) {
            ProfileBackupCrypto.decrypt(envelope, "wrong-test-pass".toCharArray())
        }

        // Tampered ciphertext -> AEAD failure
        val tampered = envelope.copyOf()
        tampered[tampered.lastIndex] = (tampered[tampered.lastIndex].toInt() xor 0xFF).toByte()
        assertThrows(GeneralSecurityException::class.java) {
            ProfileBackupCrypto.decrypt(tampered, "strong-test-pass".toCharArray())
        }

        // Short passphrase rejected
        assertThrows(IllegalArgumentException::class.java) {
            ProfileBackupCrypto.encrypt(payload, "short".toCharArray(), iterations = 10_000)
        }
    }

    @Test
    fun appProfileStorePersistsNewAutoProfileFieldsAndQuietShieldSnapshot() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = AppProfileStore(ctx)
        store.resetDefaults()

        val hash = requireNotNull(TrustedWifiFingerprint.compute("HomeTest", "aa:bb:cc:00:11:22"))
        val cfg = AutoProfileConfig(
            enabled = true,
            defenseLevel = AutoTriggerDefenseLevel.MAX_SHIELD,
            preferredUltrasonicNoise = AutoUltrasonicMaskingNoise.PINK_NOISE,
            barkPolicy = AutoBarkPolicy.ALWAYS_ON,
            preserveManualReactionTuning = true,
            adaptUltrasonicQualification = false,
            nightStartHour = 21,
            nightEndHour = 8,
            nightReactionMode = AutoNightReactionMode.QUIET_MASKING,
            pausedUntilEpochMs = 999_999L,
            trustedWifiZones = listOf(TrustedWifiEntry(hash, TrustedWifiZone.HOME))
        )
        store.saveAutoConfig(cfg)

        val loaded = store.loadAutoConfig()
        assertEquals(true, loaded.enabled)
        assertEquals(AutoTriggerDefenseLevel.MAX_SHIELD, loaded.defenseLevel)
        assertEquals(AutoUltrasonicMaskingNoise.PINK_NOISE, loaded.preferredUltrasonicNoise)
        assertEquals(AutoBarkPolicy.ALWAYS_ON, loaded.barkPolicy)
        assertEquals(true, loaded.preserveManualReactionTuning)
        assertEquals(false, loaded.adaptUltrasonicQualification)
        assertEquals(21, loaded.nightStartHour)
        assertEquals(8, loaded.nightEndHour)
        assertEquals(AutoNightReactionMode.QUIET_MASKING, loaded.nightReactionMode)
        assertEquals(999_999L, loaded.pausedUntilEpochMs)
        assertEquals(cfg.trustedWifiZones, loaded.trustedWifiZones)

        store.saveQuietShieldSnapshot(
            active = true,
            previousUsAction = SurveillanceReactionAction.MASKING_WHITE_NOISE,
            previousPeakAction = SurveillanceReactionAction.MASKING_SPEECH_NOISE,
            previousBarkEnabled = true,
            previousDefenseLevel = AutoTriggerDefenseLevel.MAX_SHIELD
        )
        assertTrue(store.isQuietShieldOverrideActive())
        assertEquals(SurveillanceReactionAction.MASKING_WHITE_NOISE, store.loadQuietShieldPrevUsAction())
        assertEquals(SurveillanceReactionAction.MASKING_SPEECH_NOISE, store.loadQuietShieldPrevPeakAction())
        assertTrue(store.loadQuietShieldPrevBarkEnabled())
        assertEquals(AutoTriggerDefenseLevel.MAX_SHIELD, store.loadQuietShieldPrevDefenseLevel())
    }
}
