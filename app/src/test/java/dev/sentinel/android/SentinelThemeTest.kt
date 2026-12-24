package dev.sentinel.android

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class SentinelThemeTest {
    private fun contrast(a: Color, b: Color, minimum: Double) {
        val x = a.luminance()
        val y = b.luminance()
        val ratio = (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
        assertTrue("Contrast $ratio for $a against $b", ratio >= minimum)
    }

    @Test fun labelsControlsAndSpectrumRemainLegibleInBothThemes() {
        val schemes = SentinelPalette.entries.flatMap { palette ->
            listOf(
                sentinelColorScheme(palette, darkTheme = false),
                sentinelColorScheme(palette, darkTheme = true)
            )
        }
        for (palette in schemes) with(palette) {
            contrast(onPrimary, primary, 4.5)
            contrast(onSecondary, secondary, 4.5)
            contrast(onPrimaryContainer, primaryContainer, 4.5)
            contrast(onSecondaryContainer, secondaryContainer, 4.5)
            for (base in listOf(surface, surfaceContainerHighest, surfaceVariant)) {
                contrast(onSurface, base, 4.5)
                contrast(onSurfaceVariant, base, 4.5)
                contrast(primary, base, 4.5)
                contrast(outline, base, 3.0)
                contrast(error, base, 4.5)
            }
        }
    }

    @Test fun themeModeAndPaletteFallbackSafely() {
        org.junit.Assert.assertEquals(SentinelThemeMode.SYSTEM, SentinelThemeMode.fromPref(null))
        org.junit.Assert.assertEquals(SentinelThemeMode.DARK, SentinelThemeMode.fromPref("dark"))
        org.junit.Assert.assertEquals(SentinelPalette.AMOLED_COBALT, SentinelPalette.fromPref("unknown"))
        org.junit.Assert.assertEquals(SentinelPalette.AMOLED_COBALT, SentinelPalette.fromPref(null))
        org.junit.Assert.assertEquals(SentinelPalette.AMOLED, SentinelPalette.fromPref("amoled"))
        org.junit.Assert.assertEquals(SentinelPalette.ROSE, SentinelPalette.fromPref("rose"))
        org.junit.Assert.assertEquals(SentinelPalette.SUNSHINE, SentinelPalette.fromPref("sunshine"))
        org.junit.Assert.assertEquals(SentinelPalette.HACKER_MATRIX, SentinelPalette.fromPref("hacker_matrix"))
    }
}
