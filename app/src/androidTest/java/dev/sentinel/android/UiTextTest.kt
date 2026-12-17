package dev.sentinel.android

import android.content.Context
import android.content.res.Configuration
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Locale

@RunWith(AndroidJUnit4::class)
class UiTextTest {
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
