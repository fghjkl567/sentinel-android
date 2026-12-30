package dev.sentinel.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

// The cover's mint accent needs a deeper counterpart on light surfaces.
internal val sentinelLight = lightColorScheme(
    primary = Color(0xFF006859), onPrimary = Color.White,
    primaryContainer = Color(0xFFAFF4E3), onPrimaryContainer = Color(0xFF003C34),
    secondary = Color(0xFF305D69), onSecondary = Color.White,
    secondaryContainer = Color(0xFFCDE9EE), onSecondaryContainer = Color(0xFF102F39),
    background = Color(0xFFF3F8F8), onBackground = Color(0xFF0B1621),
    surface = Color(0xFFF3F8F8), onSurface = Color(0xFF0B1621),
    surfaceVariant = Color(0xFFD9E8EA), onSurfaceVariant = Color(0xFF314F59),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFEEF5F5),
    surfaceContainer = Color(0xFFE8F2F3), surfaceContainerHigh = Color(0xFFE2EFF0),
    surfaceContainerHighest = Color(0xFFDDEBED),
    outline = Color(0xFF506E78), outlineVariant = Color(0xFFABC4C9)
)

internal val sentinelDark = darkColorScheme(
    primary = Color(0xFF65E6CB), onPrimary = Color(0xFF062E29),
    primaryContainer = Color(0xFF105649), onPrimaryContainer = Color(0xFFAFF4E3),
    secondary = Color(0xFFA2C9CA), onSecondary = Color(0xFF0D1D28),
    secondaryContainer = Color(0xFF254854), onSecondaryContainer = Color(0xFFD9F2F2),
    background = Color(0xFF0B1621), onBackground = Color(0xFFF3F8F8),
    surface = Color(0xFF0B1621), onSurface = Color(0xFFF3F8F8),
    surfaceVariant = Color(0xFF223F4B), onSurfaceVariant = Color(0xFFBCD5DA),
    surfaceContainerLowest = Color(0xFF09141E), surfaceContainerLow = Color(0xFF0D1D28),
    surfaceContainer = Color(0xFF102431), surfaceContainerHigh = Color(0xFF132B36),
    surfaceContainerHighest = Color(0xFF172E39),
    outline = Color(0xFF83A6AE), outlineVariant = Color(0xFF365867)
)

internal val sentinelAmoledCobaltDark = darkColorScheme(
    primary = Color(0xFF78C6FF), onPrimary = Color(0xFF002442),
    primaryContainer = Color(0xFF0E3C6E), onPrimaryContainer = Color(0xFFD1EAFF),
    secondary = Color(0xFF8AB8E6), onSecondary = Color(0xFF061F38),
    secondaryContainer = Color(0xFF153252), onSecondaryContainer = Color(0xFFD6E9FF),
    tertiary = Color(0xFF5CF2D4), onTertiary = Color(0xFF002921),
    background = Color(0xFF000000), onBackground = Color(0xFFF0F6FF),
    surface = Color(0xFF000000), onSurface = Color(0xFFF0F6FF),
    surfaceVariant = Color(0xFF142642), onSurfaceVariant = Color(0xFFC2D7F0),
    surfaceContainerLowest = Color(0xFF000000), surfaceContainerLow = Color(0xFF060C17),
    surfaceContainer = Color(0xFF0B1424), surfaceContainerHigh = Color(0xFF101D33),
    surfaceContainerHighest = Color(0xFF152540),
    outline = Color(0xFF7C9CC4), outlineVariant = Color(0xFF263F63),
    error = Color(0xFFFF8E85), onError = Color(0xFF3A0605)
)

internal val sentinelAmoledDark = darkColorScheme(
    primary = Color(0xFF5CF2D4), onPrimary = Color(0xFF002820),
    primaryContainer = Color(0xFF0C4D40), onPrimaryContainer = Color(0xFFB7FCEB),
    secondary = Color(0xFF8CC9E8), onSecondary = Color(0xFF052230),
    secondaryContainer = Color(0xFF16394A), onSecondaryContainer = Color(0xFFD6F0FC),
    tertiary = Color(0xFF7BE8A6), onTertiary = Color(0xFF042914),
    background = Color(0xFF000000), onBackground = Color(0xFFF2F9F9),
    surface = Color(0xFF000000), onSurface = Color(0xFFF2F9F9),
    surfaceVariant = Color(0xFF18262C), onSurfaceVariant = Color(0xFFC0D8DD),
    surfaceContainerLowest = Color(0xFF000000), surfaceContainerLow = Color(0xFF080C0E),
    surfaceContainer = Color(0xFF0E1417), surfaceContainerHigh = Color(0xFF131B1F),
    surfaceContainerHighest = Color(0xFF172126),
    outline = Color(0xFF7EA1AA), outlineVariant = Color(0xFF2B3D45),
    error = Color(0xFFFF8A80), onError = Color(0xFF370005)
)

internal val sentinelCobaltLight = lightColorScheme(
    primary = Color(0xFF144D8A), onPrimary = Color.White,
    primaryContainer = Color(0xFFD2E4FF), onPrimaryContainer = Color(0xFF072245),
    secondary = Color(0xFF395470), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD8E6F5), onSecondaryContainer = Color(0xFF132A42),
    tertiary = Color(0xFF0E685C), onTertiary = Color.White,
    background = Color(0xFFF4F7FC), onBackground = Color(0xFF0D1829),
    surface = Color(0xFFF4F7FC), onSurface = Color(0xFF0D1829),
    surfaceVariant = Color(0xFFDCE5F2), onSurfaceVariant = Color(0xFF2E425C),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFEEF3FA),
    surfaceContainer = Color(0xFFE7EFF8), surfaceContainerHigh = Color(0xFFE0EAF5),
    surfaceContainerHighest = Color(0xFFD8E3F0),
    outline = Color(0xFF546982), outlineVariant = Color(0xFFB3C3D6),
    error = Color(0xFFB01F18), onError = Color.White
)

internal val sentinelCobaltDark = darkColorScheme(
    primary = Color(0xFF82C2FF), onPrimary = Color(0xFF062547),
    primaryContainer = Color(0xFF144273), onPrimaryContainer = Color(0xFFD2E8FF),
    secondary = Color(0xFFA8C4E0), onSecondary = Color(0xFF0F2338),
    secondaryContainer = Color(0xFF223B54), onSecondaryContainer = Color(0xFFDCEBFA),
    tertiary = Color(0xFF78E2C8), onTertiary = Color(0xFF052B23),
    background = Color(0xFF0A1220), onBackground = Color(0xFFEFF5FC),
    surface = Color(0xFF0A1220), onSurface = Color(0xFFEFF5FC),
    surfaceVariant = Color(0xFF20344F), onSurfaceVariant = Color(0xFFBDD0E6),
    surfaceContainerLowest = Color(0xFF070D17), surfaceContainerLow = Color(0xFF0F1A2B),
    surfaceContainer = Color(0xFF142236), surfaceContainerHigh = Color(0xFF192940),
    surfaceContainerHighest = Color(0xFF1E314A),
    outline = Color(0xFF849DB8), outlineVariant = Color(0xFF334B69),
    error = Color(0xFFFF8F87), onError = Color(0xFF3B0605)
)

internal val sentinelAmberLight = lightColorScheme(
    primary = Color(0xFF804600), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDFB5), onPrimaryContainer = Color(0xFF361A00),
    secondary = Color(0xFF614C34), onSecondary = Color.White,
    secondaryContainer = Color(0xFFEFE0CF), onSecondaryContainer = Color(0xFF2C1D0D),
    tertiary = Color(0xFF216655), onTertiary = Color.White,
    background = Color(0xFFFAF7F2), onBackground = Color(0xFF1C1610),
    surface = Color(0xFFFAF7F2), onSurface = Color(0xFF1C1610),
    surfaceVariant = Color(0xFFECE4D8), onSurfaceVariant = Color(0xFF473B2E),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF5EFE6),
    surfaceContainer = Color(0xFFF0E9DE), surfaceContainerHigh = Color(0xFFECE3D6),
    surfaceContainerHighest = Color(0xFFE8DFD1),
    outline = Color(0xFF6E5E4E), outlineVariant = Color(0xFFC7B9A7),
    error = Color(0xFFAE2019), onError = Color.White
)

internal val sentinelAmberDark = darkColorScheme(
    primary = Color(0xFFFFC163), onPrimary = Color(0xFF331B00),
    primaryContainer = Color(0xFF693E00), onPrimaryContainer = Color(0xFFFFE2B8),
    secondary = Color(0xFFD6BE9E), onSecondary = Color(0xFF261A0B),
    secondaryContainer = Color(0xFF453624), onSecondaryContainer = Color(0xFFF2E2CC),
    tertiary = Color(0xFF7BE0C3), onTertiary = Color(0xFF062C23),
    background = Color(0xFF12100E), onBackground = Color(0xFFF7F2EB),
    surface = Color(0xFF12100E), onSurface = Color(0xFFF7F2EB),
    surfaceVariant = Color(0xFF332C24), onSurfaceVariant = Color(0xFFD4C5B4),
    surfaceContainerLowest = Color(0xFF0C0A09), surfaceContainerLow = Color(0xFF191613),
    surfaceContainer = Color(0xFF211D18), surfaceContainerHigh = Color(0xFF28231D),
    surfaceContainerHighest = Color(0xFF2F2922),
    outline = Color(0xFFA39382), outlineVariant = Color(0xFF4D4236),
    error = Color(0xFFFF948A), onError = Color(0xFF3B0805)
)

internal val sentinelRoseLight = lightColorScheme(
    primary = Color(0xFF981658), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFD6E8), onPrimaryContainer = Color(0xFF3E0020),
    secondary = Color(0xFF6E3350), onSecondary = Color.White,
    secondaryContainer = Color(0xFFF5DCE6), onSecondaryContainer = Color(0xFF2F1120),
    tertiary = Color(0xFF7A2D66), onTertiary = Color.White,
    background = Color(0xFFFFF7FA), onBackground = Color(0xFF230C18),
    surface = Color(0xFFFFF7FA), onSurface = Color(0xFF230C18),
    surfaceVariant = Color(0xFFF0D6E2), onSurfaceVariant = Color(0xFF52293D),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFDF0F5),
    surfaceContainer = Color(0xFFF8E8F0), surfaceContainerHigh = Color(0xFFF5E1EB),
    surfaceContainerHighest = Color(0xFFF2DCE6),
    outline = Color(0xFF7C4F64), outlineVariant = Color(0xFFD4AFC0),
    error = Color(0xFFA51924), onError = Color.White
)

internal val sentinelRoseDark = darkColorScheme(
    primary = Color(0xFFFF8DC7), onPrimary = Color(0xFF470026),
    primaryContainer = Color(0xFF731344), onPrimaryContainer = Color(0xFFFFD9EB),
    secondary = Color(0xFFE5B2C9), onSecondary = Color(0xFF361325),
    secondaryContainer = Color(0xFF4F263B), onSecondaryContainer = Color(0xFFFADAE8),
    tertiary = Color(0xFFF0A6FF), onTertiary = Color(0xFF3A0847),
    background = Color(0xFF14090F), onBackground = Color(0xFFFCEFF5),
    surface = Color(0xFF14090F), onSurface = Color(0xFFFCEFF5),
    surfaceVariant = Color(0xFF351C2B), onSurfaceVariant = Color(0xFFDEC0CF),
    surfaceContainerLowest = Color(0xFF0E050A), surfaceContainerLow = Color(0xFF1B0D15),
    surfaceContainer = Color(0xFF21111B), surfaceContainerHigh = Color(0xFF261420),
    surfaceContainerHighest = Color(0xFF2C1824),
    outline = Color(0xFFB5889E), outlineVariant = Color(0xFF573647),
    error = Color(0xFFFF9494), onError = Color(0xFF420408)
)

internal val sentinelSunshineLight = lightColorScheme(
    primary = Color(0xFF6B5000), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE67D), onPrimaryContainer = Color(0xFF241900),
    secondary = Color(0xFF5E4E1B), onSecondary = Color.White,
    secondaryContainer = Color(0xFFF2E4B3), onSecondaryContainer = Color(0xFF211B05),
    tertiary = Color(0xFF385E2B), onTertiary = Color.White,
    background = Color(0xFFFFFDF2), onBackground = Color(0xFF1F1A07),
    surface = Color(0xFFFFFDF2), onSurface = Color(0xFF1F1A07),
    surfaceVariant = Color(0xFFEFE6C4), onSurfaceVariant = Color(0xFF49401E),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFAF6E6),
    surfaceContainer = Color(0xFFF7F2DD), surfaceContainerHigh = Color(0xFFF4EED4),
    surfaceContainerHighest = Color(0xFFF2EACC),
    outline = Color(0xFF726536), outlineVariant = Color(0xFFCFC393),
    error = Color(0xFFA81E17), onError = Color.White
)

internal val sentinelSunshineDark = darkColorScheme(
    primary = Color(0xFFFFE047), onPrimary = Color(0xFF241C00),
    primaryContainer = Color(0xFF574300), onPrimaryContainer = Color(0xFFFFF0A6),
    secondary = Color(0xFFE2CF7D), onSecondary = Color(0xFF251F04),
    secondaryContainer = Color(0xFF453C19), onSecondaryContainer = Color(0xFFF5E8B3),
    tertiary = Color(0xFFA4E88B), onTertiary = Color(0xFF0E2B05),
    background = Color(0xFF121006), onBackground = Color(0xFFFAF6E3),
    surface = Color(0xFF121006), onSurface = Color(0xFFFAF6E3),
    surfaceVariant = Color(0xFF332C15), onSurfaceVariant = Color(0xFFDDD2A4),
    surfaceContainerLowest = Color(0xFF0B0903), surfaceContainerLow = Color(0xFF19160A),
    surfaceContainer = Color(0xFF201C0D), surfaceContainerHigh = Color(0xFF252010),
    surfaceContainerHighest = Color(0xFF2A2512),
    outline = Color(0xFFABA06E), outlineVariant = Color(0xFF4F4624),
    error = Color(0xFFFF948A), onError = Color(0xFF3B0805)
)

internal val sentinelHackerLight = lightColorScheme(
    primary = Color(0xFF00662A), onPrimary = Color.White,
    primaryContainer = Color(0xFFA9F5BF), onPrimaryContainer = Color(0xFF00260D),
    secondary = Color(0xFF1F5B37), onSecondary = Color.White,
    secondaryContainer = Color(0xFFCBEAD3), onSecondaryContainer = Color(0xFF082914),
    tertiary = Color(0xFF00615A), onTertiary = Color.White,
    background = Color(0xFFF2FBF4), onBackground = Color(0xFF051A0C),
    surface = Color(0xFFF2FBF4), onSurface = Color(0xFF051A0C),
    surfaceVariant = Color(0xFFCCE8D2), onSurfaceVariant = Color(0xFF1F472B),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFEAF7ED),
    surfaceContainer = Color(0xFFE2F3E6), surfaceContainerHigh = Color(0xFFDBF0DF),
    surfaceContainerHighest = Color(0xFFD4EDD9),
    outline = Color(0xFF437050), outlineVariant = Color(0xFF9AC4A5),
    error = Color(0xFFA61C1C), onError = Color.White
)

internal val sentinelHackerDark = darkColorScheme(
    primary = Color(0xFF39FF6E), onPrimary = Color(0xFF00290C),
    primaryContainer = Color(0xFF07471C), onPrimaryContainer = Color(0xFFA8FFC0),
    secondary = Color(0xFF7EE89C), onSecondary = Color(0xFF00290E),
    secondaryContainer = Color(0xFF133B20), onSecondaryContainer = Color(0xFFC2F7D1),
    tertiary = Color(0xFF4DFFDE), onTertiary = Color(0xFF002921),
    background = Color(0xFF000000), onBackground = Color(0xFFD8FFE3),
    surface = Color(0xFF000000), onSurface = Color(0xFFD8FFE3),
    surfaceVariant = Color(0xFF112919), onSurfaceVariant = Color(0xFF8FD4A3),
    surfaceContainerLowest = Color(0xFF000000), surfaceContainerLow = Color(0xFF040D07),
    surfaceContainer = Color(0xFF07140B), surfaceContainerHigh = Color(0xFF0B1B10),
    surfaceContainerHighest = Color(0xFF0E2114),
    outline = Color(0xFF4D9E65), outlineVariant = Color(0xFF1E4D2D),
    error = Color(0xFFFF8080), onError = Color(0xFF3B0000)
)

internal val sentinelShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

internal enum class SentinelThemeMode(val prefValue: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    fun label(isRussian: Boolean): String = when (this) {
        SYSTEM -> if (isRussian) "Авто" else "System"
        LIGHT -> if (isRussian) "Светлая" else "Light"
        DARK -> if (isRussian) "Тёмная" else "Dark"
    }

    companion object {
        fun fromPref(value: String?): SentinelThemeMode =
            entries.firstOrNull { it.prefValue == value } ?: SYSTEM
    }
}

internal enum class SentinelPalette(
    val prefValue: String,
    val swatchDark: Color,
    val swatchLight: Color
) {
    AMOLED_COBALT("amoled_cobalt", Color(0xFF78C6FF), Color(0xFF060C17)),
    EMERALD("emerald", Color(0xFF65E6CB), Color(0xFF006859)),
    AMOLED("amoled", Color(0xFF5CF2D4), Color(0xFF000000)),
    COBALT("cobalt", Color(0xFF82C2FF), Color(0xFF144D8A)),
    AMBER("amber", Color(0xFFFFC163), Color(0xFF804600)),
    ROSE("rose", Color(0xFFFF8DC7), Color(0xFF981658)),
    SUNSHINE("sunshine", Color(0xFFFFE047), Color(0xFF6B5000)),
    HACKER_MATRIX("hacker_matrix", Color(0xFF39FF6E), Color(0xFF000000));

    fun label(isRussian: Boolean): String = when (this) {
        AMOLED_COBALT -> if (isRussian) "AMOLED Кобальт" else "AMOLED Cobalt"
        EMERALD -> if (isRussian) "Изумруд" else "Emerald"
        AMOLED -> "AMOLED"
        COBALT -> if (isRussian) "Кобальт" else "Cobalt"
        AMBER -> if (isRussian) "Янтарь" else "Amber"
        ROSE -> if (isRussian) "Розовая" else "Rose"
        SUNSHINE -> if (isRussian) "Жёлтая" else "Sunshine"
        HACKER_MATRIX -> if (isRussian) "Хакерская" else "Hacker Matrix"
    }

    fun subtitle(isRussian: Boolean): String = when (this) {
        AMOLED_COBALT -> if (isRussian) "Чёрный OLED + кобальт" else "Pure OLED + cobalt"
        EMERALD -> if (isRussian) "Фирменный Sentinel" else "Signature Sentinel"
        AMOLED -> if (isRussian) "Чистый чёрный + мята" else "Pure OLED + mint"
        COBALT -> if (isRussian) "Тактический синий" else "Tactical slate blue"
        AMBER -> if (isRussian) "Тёплый сигнал" else "Warm amber signal"
        ROSE -> if (isRussian) "Нежная розовая" else "Soft feminine rose"
        SUNSHINE -> if (isRussian) "Солнечная жёлтая" else "Bright warm yellow"
        HACKER_MATRIX -> if (isRussian) "Чёрный терминал + неон" else "Terminal black + neon"
    }

    companion object {
        fun fromPref(value: String?): SentinelPalette =
            entries.firstOrNull { it.prefValue == value } ?: AMOLED_COBALT
    }
}

internal fun sentinelColorScheme(palette: SentinelPalette, darkTheme: Boolean): ColorScheme = when (palette) {
    SentinelPalette.AMOLED_COBALT -> if (darkTheme) sentinelAmoledCobaltDark else sentinelCobaltLight
    SentinelPalette.EMERALD -> if (darkTheme) sentinelDark else sentinelLight
    SentinelPalette.AMOLED -> if (darkTheme) sentinelAmoledDark else sentinelLight
    SentinelPalette.COBALT -> if (darkTheme) sentinelCobaltDark else sentinelCobaltLight
    SentinelPalette.AMBER -> if (darkTheme) sentinelAmberDark else sentinelAmberLight
    SentinelPalette.ROSE -> if (darkTheme) sentinelRoseDark else sentinelRoseLight
    SentinelPalette.SUNSHINE -> if (darkTheme) sentinelSunshineDark else sentinelSunshineLight
    SentinelPalette.HACKER_MATRIX -> if (darkTheme) sentinelHackerDark else sentinelHackerLight
}

internal enum class StatusTone { OK, WARN, ALERT, NEUTRAL }

@Composable
internal fun StatusPill(
    text: String,
    tone: StatusTone = StatusTone.NEUTRAL,
    modifier: Modifier = Modifier
) {
    val container = when (tone) {
        StatusTone.OK -> MaterialTheme.colorScheme.primaryContainer
        StatusTone.WARN -> MaterialTheme.colorScheme.secondaryContainer
        StatusTone.ALERT -> MaterialTheme.colorScheme.errorContainer
        StatusTone.NEUTRAL -> MaterialTheme.colorScheme.surfaceVariant
    }
    val content = when (tone) {
        StatusTone.OK -> MaterialTheme.colorScheme.onPrimaryContainer
        StatusTone.WARN -> MaterialTheme.colorScheme.onSecondaryContainer
        StatusTone.ALERT -> MaterialTheme.colorScheme.onErrorContainer
        StatusTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val dot = when (tone) {
        StatusTone.OK -> MaterialTheme.colorScheme.primary
        StatusTone.WARN -> MaterialTheme.colorScheme.secondary
        StatusTone.ALERT -> MaterialTheme.colorScheme.error
        StatusTone.NEUTRAL -> MaterialTheme.colorScheme.outline
    }
    Surface(
        modifier = modifier,
        color = container,
        shape = RoundedCornerShape(999.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun BentoTile(
    title: String,
    metric: String,
    subtitle: String,
    tone: StatusTone,
    onClick: () -> Unit,
    helpTopicId: String? = null,
    modifier: Modifier = Modifier
) {
    val accent = when (tone) {
        StatusTone.OK -> MaterialTheme.colorScheme.primary
        StatusTone.WARN -> MaterialTheme.colorScheme.secondary
        StatusTone.ALERT -> MaterialTheme.colorScheme.error
        StatusTone.NEUTRAL -> MaterialTheme.colorScheme.outline
    }
    Surface(
        modifier = modifier
            .heightIn(min = 104.dp)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Box(Modifier.size(8.dp).clip(CircleShape).background(accent))
                if (helpTopicId != null) {
                    HelpIconButton(topicId = helpTopicId, compact = true)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = metric,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

internal enum class SentinelTab {
    OVERVIEW,
    AUDIO,
    NETWORK,
    JOURNAL,
    SETTINGS
}

@Composable
internal fun SentinelTabIcon(
    tab: SentinelTab,
    selected: Boolean,
    modifier: Modifier = Modifier
) {
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier = modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = if (selected) w * 0.11f else w * 0.09f, cap = StrokeCap.Round)
        when (tab) {
            SentinelTab.OVERVIEW -> {
                val gap = w * 0.12f
                val cell = (w - gap * 3f) / 2f
                val r = CornerRadius(w * 0.12f, w * 0.12f)
                drawRoundRect(color, Offset(gap, gap), Size(cell, cell), r, style = stroke)
                drawRoundRect(color, Offset(gap * 2 + cell, gap), Size(cell, cell), r, style = stroke)
                drawRoundRect(color, Offset(gap, gap * 2 + cell), Size(cell, cell), r, style = stroke)
                drawRoundRect(color, Offset(gap * 2 + cell, gap * 2 + cell), Size(cell, cell), r, style = stroke)
            }
            SentinelTab.AUDIO -> {
                val xs = floatArrayOf(0.16f, 0.33f, 0.50f, 0.67f, 0.84f)
                val hs = floatArrayOf(0.28f, 0.56f, 0.82f, 0.48f, 0.30f)
                for (i in xs.indices) {
                    val x = w * xs[i]
                    val half = h * hs[i] * 0.5f
                    drawLine(color, Offset(x, h * 0.5f - half), Offset(x, h * 0.5f + half), strokeWidth = stroke.width, cap = StrokeCap.Round)
                }
            }
            SentinelTab.NETWORK -> {
                val cx = w * 0.5f
                val cy = h * 0.5f
                drawCircle(color, radius = w * 0.40f, center = Offset(cx, cy), style = stroke)
                drawCircle(color, radius = w * 0.21f, center = Offset(cx, cy), style = stroke)
                drawCircle(color, radius = w * 0.07f, center = Offset(cx, cy))
                drawLine(color, Offset(cx, cy), Offset(cx + w * 0.28f, cy - h * 0.28f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            SentinelTab.JOURNAL -> {
                val r = CornerRadius(w * 0.14f, w * 0.14f)
                drawRoundRect(color, Offset(w * 0.18f, h * 0.10f), Size(w * 0.64f, h * 0.80f), r, style = stroke)
                drawLine(color, Offset(w * 0.32f, h * 0.34f), Offset(w * 0.68f, h * 0.34f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.32f, h * 0.52f), Offset(w * 0.68f, h * 0.52f), strokeWidth = stroke.width, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.32f, h * 0.70f), Offset(w * 0.56f, h * 0.70f), strokeWidth = stroke.width, cap = StrokeCap.Round)
            }
            SentinelTab.SETTINGS -> {
                val path = Path().apply {
                    moveTo(w * 0.5f, h * 0.10f)
                    lineTo(w * 0.84f, h * 0.24f)
                    lineTo(w * 0.84f, h * 0.54f)
                    quadraticTo(w * 0.84f, h * 0.78f, w * 0.5f, h * 0.92f)
                    quadraticTo(w * 0.16f, h * 0.78f, w * 0.16f, h * 0.54f)
                    lineTo(w * 0.16f, h * 0.24f)
                    close()
                }
                drawPath(path, color = color, style = stroke)
                drawCircle(color, radius = w * 0.09f, center = Offset(w * 0.5f, h * 0.50f))
            }
        }
    }
}

@Composable
internal fun <T> SentinelDropdownButton(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedText = options.firstOrNull { it.first == selected }?.second ?: ""
    Box(modifier = modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) {
            Text(
                text = if (selectedText.isNotEmpty()) "$label: $selectedText ▾" else "$label ▾",
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            for ((value, optionLabel) in options) {
                val isSelected = value == selected
                DropdownMenuItem(
                    text = {
                        Text(
                            text = if (isSelected) "✓ $optionLabel" else optionLabel,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelect(value)
                    }
                )
            }
        }
    }
}

@Composable
internal fun ReorderableCardSlot(
    showControls: Boolean,
    title: String,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    movableTargets: List<ReorderableTab> = emptyList(),
    onMoveToTab: (ReorderableTab) -> Unit = {},
    isCollapsed: Boolean = false,
    onToggleCollapse: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    var moveMenuOpen by remember { mutableStateOf(false) }

    val renderBody: @Composable () -> Unit = {
        if (isCollapsed && onToggleCollapse != null) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(onClick = onToggleCollapse)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = UiText.get(context, "Свёрнуто · нажмите, чтобы развернуть", "Collapsed · tap to expand"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    CardCollapseButton(
                        collapsed = true,
                        onClick = onToggleCollapse
                    )
                }
            }
        } else {
            CompositionLocalProvider(LocalCardCollapseToggle provides onToggleCollapse) {
                content()
            }
        }
    }

    if (!showControls) {
        Box(modifier = modifier.fillMaxWidth()) {
            renderBody()
        }
        return
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (onToggleCollapse != null) {
                    OutlinedButton(
                        onClick = onToggleCollapse,
                        modifier = Modifier.heightIn(min = 40.dp)
                    ) {
                        Text(if (isCollapsed) "▾" else "▴")
                    }
                }
                if (movableTargets.isNotEmpty()) {
                    Box {
                        OutlinedButton(
                            onClick = { moveMenuOpen = true },
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Text("⇄")
                        }
                        DropdownMenu(
                            expanded = moveMenuOpen,
                            onDismissRequest = { moveMenuOpen = false }
                        ) {
                            for (target in movableTargets) {
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            UiText.get(
                                                context,
                                                "В «${target.label(true)}»",
                                                "Move to ${target.label(false)}"
                                            )
                                        )
                                    },
                                    onClick = {
                                        moveMenuOpen = false
                                        onMoveToTab(target)
                                    }
                                )
                            }
                        }
                    }
                }
                OutlinedButton(
                    onClick = onMoveUp,
                    enabled = canMoveUp,
                    modifier = Modifier.heightIn(min = 40.dp)
                ) {
                    Text("↑")
                }
                OutlinedButton(
                    onClick = onMoveDown,
                    enabled = canMoveDown,
                    modifier = Modifier.heightIn(min = 40.dp)
                ) {
                    Text("↓")
                }
            }
        }
        renderBody()
    }
}

@Composable
internal fun TabSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    OutlinedTextField(
        value = query,
        onValueChange = { raw ->
            val sanitized = if (query.isEmpty() && raw.isBlank()) "" else raw.take(128)
            onQueryChange(sanitized)
        },
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        shape = MaterialTheme.shapes.large,
        placeholder = {
            Text(
                text = placeholder,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        trailingIcon = if (query.isNotBlank()) {
            {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.semantics {
                        contentDescription = UiText.get(context, "Очистить поиск", "Clear search")
                    }
                ) {
                    Text("✕")
                }
            }
        } else null
    )
}

@Composable
internal fun TabSearchFeedbackSection(
    query: String,
    currentTabHasMatches: Boolean,
    otherTabHits: List<CrossTabSearchHit>,
    onClearQuery: () -> Unit,
    onSelectOtherHit: (CrossTabSearchHit) -> Unit,
    modifier: Modifier = Modifier
) {
    if (query.isBlank()) return
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    if (!currentTabHasMatches || otherTabHits.isNotEmpty()) {
        Card(modifier = modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!currentTabHasMatches) {
                    Text(
                        text = UiText.get(
                            context,
                            "В этом разделе ничего не найдено по «${query.trim()}».",
                            "No matches in this tab for \"${query.trim()}\"."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (otherTabHits.isNotEmpty()) {
                    Text(
                        text = UiText.get(context, "Найдено в других разделах:", "Found in other tabs:"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    for (hit in otherTabHits) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .clickable { onSelectOtherHit(hit) },
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = CardOrderConfig.cardTitle(hit.tab, hit.cardId, isRussian),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = hit.tab.label(isRussian),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "→",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
                if (!currentTabHasMatches) {
                    OutlinedButton(
                        onClick = onClearQuery,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                    ) {
                        Text(UiText.get(context, "Сбросить поиск", "Clear search"))
                    }
                }
            }
        }
    }
}

@Composable
internal fun SentinelHeading(modifier: Modifier = Modifier) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (LocalDensity.current.fontScale <= 1.3f) {
            Icon(
                painterResource(R.drawable.sentinel_shield),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        }
        Text(
            "SENTINEL",
            modifier = modifier.semantics { heading() },
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
        )
    }
}
