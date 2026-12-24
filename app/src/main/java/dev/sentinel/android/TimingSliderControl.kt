package dev.sentinel.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * Reusable slider control for timings/durations/cooldowns/delays:
 * - Fixed exact value (1..60s or 1..60m via Slider + fine -/+ buttons);
 * - Randomized range [min..max] (via Material 3 RangeSlider);
 * - Special zero mode (∞ Continuous / No pause / Immediate).
 */
@Composable
internal fun FlexibleTimingSlider(
    label: String,
    spec: FlexibleTimingSpec,
    zeroButtonLabelRu: String,
    zeroButtonLabelEn: String,
    zeroSummaryRu: String,
    zeroSummaryEn: String,
    onChange: (FlexibleTimingSpec) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    val norm = spec.normalized()
    val summary = norm.formatSummary(isRussian, zeroSummaryRu, zeroSummaryEn)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                StatusPill(
                    text = summary,
                    tone = when (norm.mode) {
                        TimingMode.RANDOM_RANGE -> StatusTone.WARN
                        TimingMode.SPECIAL_ZERO -> StatusTone.OK
                        TimingMode.FIXED -> StatusTone.NEUTRAL
                    }
                )
            }

            // Mode selector: Fixed | Random range | Special (∞ / 0)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TimingSegmentButton(
                    text = UiText.get(context, "Фикс", "Fixed"),
                    selected = norm.mode == TimingMode.FIXED,
                    onClick = { onChange(norm.copy(mode = TimingMode.FIXED)) },
                    modifier = Modifier.weight(1f)
                )
                TimingSegmentButton(
                    text = UiText.get(context, "От–До (ранд.)", "Range (rand)"),
                    selected = norm.mode == TimingMode.RANDOM_RANGE,
                    onClick = { onChange(norm.copy(mode = TimingMode.RANDOM_RANGE)) },
                    modifier = Modifier.weight(1.25f)
                )
                TimingSegmentButton(
                    text = if (isRussian) zeroButtonLabelRu else zeroButtonLabelEn,
                    selected = norm.mode == TimingMode.SPECIAL_ZERO,
                    onClick = { onChange(norm.copy(mode = TimingMode.SPECIAL_ZERO)) },
                    modifier = Modifier.weight(1f)
                )
            }

            if (norm.mode != TimingMode.SPECIAL_ZERO) {
                // Unit selector: Seconds (1..60) | Minutes (1..60)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TimingSegmentButton(
                        text = UiText.get(context, "Секунды (1–60)", "Seconds (1–60)"),
                        selected = norm.unit == TimingUnit.SECONDS,
                        onClick = { onChange(norm.copy(unit = TimingUnit.SECONDS)) },
                        modifier = Modifier.weight(1f)
                    )
                    TimingSegmentButton(
                        text = UiText.get(context, "Минуты (1–60)", "Minutes (1–60)"),
                        selected = norm.unit == TimingUnit.MINUTES,
                        onClick = { onChange(norm.copy(unit = TimingUnit.MINUTES)) },
                        modifier = Modifier.weight(1f)
                    )
                }

                val unitShort = norm.unit.shortLabel(isRussian)
                if (norm.mode == TimingMode.FIXED) {
                    Slider(
                        value = norm.safeFixed.toFloat(),
                        onValueChange = { v ->
                            onChange(norm.copy(fixedValue = v.roundToInt().coerceIn(1, 60)))
                        },
                        valueRange = 1f..60f,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { onChange(norm.copy(fixedValue = (norm.safeFixed - 1).coerceAtLeast(1))) },
                            enabled = norm.safeFixed > 1,
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Text("−1 $unitShort")
                        }
                        Text(
                            text = "${norm.safeFixed} $unitShort",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        OutlinedButton(
                            onClick = { onChange(norm.copy(fixedValue = (norm.safeFixed + 1).coerceAtMost(60))) },
                            enabled = norm.safeFixed < 60,
                            modifier = Modifier.heightIn(min = 40.dp)
                        ) {
                            Text("+1 $unitShort")
                        }
                    }
                } else {
                    RangeSlider(
                        value = norm.safeMin.toFloat()..norm.safeMax.toFloat(),
                        onValueChange = { range ->
                            val lo = range.start.roundToInt().coerceIn(1, 60)
                            val hi = range.endInclusive.roundToInt().coerceIn(lo, 60)
                            onChange(norm.copy(minValue = lo, maxValue = hi))
                        },
                        valueRange = 1f..60f,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = UiText.get(
                            context,
                            "Диапазон: от ${norm.safeMin} до ${norm.safeMax} $unitShort (случайный выбор при каждом срабатывании)",
                            "Range: ${norm.safeMin} to ${norm.safeMax} $unitShort (randomized on every trigger)"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun TimingSegmentButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.small,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
