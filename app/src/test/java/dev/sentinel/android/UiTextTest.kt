package dev.sentinel.android

import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UiTextTest {
    @Test
    fun microphonePromptsDistinguishMissingPermissionFromWaitingForSamples() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val en = base.createConfigurationContext(Configuration().apply { setLocale(Locale.ENGLISH) })
        assertTrue(UiText.audioReadout(en, false, false, null).startsWith("Allow microphone access"))
        assertTrue(UiText.audioReadout(en, true, false, null).startsWith("Start a measurement"))
        assertTrue(UiText.audioReadout(en, true, true, null).startsWith("Waiting"))
    }

    @Test
    fun silenceIsAReadingAndStoppedOrRevokedCaptureUsesTheLastLevel() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val ru = base.createConfigurationContext(Configuration().apply { setLocale(Locale("ru")) })
        val en = base.createConfigurationContext(Configuration().apply { setLocale(Locale.ENGLISH) })
        assertEquals("Уровень RMS · -120,0 dBFS", UiText.audioReadout(ru, true, true, -120.0))
        assertEquals("Последний уровень RMS · -32,5 dBFS", UiText.audioReadout(ru, true, false, -32.5))
        assertEquals("Last RMS level · -32.5 dBFS", UiText.audioReadout(en, false, true, -32.5))
    }

    @Test
    fun cellularAndOpenCellIdReadoutsSeparateLocalStateFromExternalLookup() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val ru = base.createConfigurationContext(Configuration().apply { setLocale(Locale("ru")) })
        val en = base.createConfigurationContext(Configuration().apply { setLocale(Locale.ENGLISH) })
        assertTrue(UiText.cellularReadout(ru, false, false, emptyList()).contains("Разрешите доступ"))
        assertTrue(UiText.cellularReadout(en, true, true, emptyList()).contains("Reading local"))
        assertTrue(UiText.cellularReadout(en, true, false, emptyList()).contains("Request a local snapshot"))
        assertFalse(UiText.cellularReadout(en, true, false, emptyList()).contains("Refresh cell information"))
        assertFalse(UiText.cellularReadout(ru, true, false, emptyList()).contains("Обновить сведения о сотах"))
        val serving = CellularDiagnostics.CellObservation("LTE", true, "id", -80, 1L, "250", "01", 10L, 20L, "LTE")
        val neighbor = CellularDiagnostics.CellObservation("LTE", false, "id2", Int.MAX_VALUE, 0L)
        assertEquals("Обслуживающих: 1 · обнаруженных: 1", UiText.cellularReadout(ru, true, false, listOf(serving, neighbor)))
        assertEquals("Serving: 1 · observed: 1", UiText.cellularReadout(en, true, false, listOf(serving, neighbor)))
        assertTrue(UiText.openCellIdReadiness(ru, null).contains("недоступна"))
        assertTrue(UiText.openCellIdReadiness(en, null).contains("unavailable"))
        assertTrue(UiText.openCellIdReadiness(ru, serving).contains("LTE"))
        assertTrue(UiText.openCellIdReadiness(en, serving).contains("stays local"))
        assertNull(UiText.openCellIdPayloadPreview(ru, null))
        assertEquals(
            "Будут отправлены поля: MCC=250, MNC=01, TAC/LAC=10, Cell ID=20, RAT=LTE + API-ключ.",
            UiText.openCellIdPayloadPreview(ru, serving)
        )
        assertEquals(
            "Fields to be sent: MCC=250, MNC=01, TAC/LAC=10, Cell ID=20, RAT=LTE + API key.",
            UiText.openCellIdPayloadPreview(en, serving)
        )
    }

    @Test
    fun protectionStatusDistinguishesAppAccessFromJournalEncryption() {
        val base = ApplicationProvider.getApplicationContext<Context>()
        val ru = base.createConfigurationContext(Configuration().apply { setLocale(Locale("ru")) })
        val en = base.createConfigurationContext(Configuration().apply { setLocale(Locale.ENGLISH) })
        assertTrue(UiText.appAccessStatus(ru, false).contains("без PIN"))
        assertTrue(UiText.appAccessStatus(en, true).contains("Sentinel interface"))
        assertTrue(UiText.journalEncryptionStatus(ru, false).contains("отдельно от PIN"))
        assertTrue(UiText.journalEncryptionStatus(en, false).contains("separate from the app-access PIN"))
        assertTrue(UiText.journalEncryptionStatus(ru, true).contains("PIN и Android Keystore"))
        assertTrue(UiText.journalEncryptionStatus(en, true).contains("cold start requires PIN"))
    }

    @Test
    fun localizedTextDoesNotRecurse() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val ru = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply { setLocale(Locale("ru")) }
        )
        val en = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply { setLocale(Locale.ENGLISH) }
        )
        assertTrue(UiText.isRussian(ru))
        assertFalse(UiText.isRussian(en))
        assertEquals("Основной вид", UiText.get(ru, "Основной вид"))
        assertEquals("Overview", UiText.get(en, "Основной вид"))
        assertEquals("Профиль", UiText.get(ru, "Профиль", "Profile"))
        assertEquals("Profile", UiText.get(en, "Профиль", "Profile"))
    }
}
