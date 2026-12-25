package dev.sentinel.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun NearbyDeviceAuditCard(
    report: NearbyEnvironmentReport?,
    onScanPassive: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    var categoryFilter by remember { mutableStateOf<NearbyDeviceCategory?>(null) }

    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeadingRow(
                title = UiText.get(context, "Аудит устройств и телефонов рядом (пассивно)", "Nearby phones & devices audit (passive)"),
                helpTopicId = "nearby_devices",
                trailing = {
                    val count = report?.assessments?.size ?: 0
                    StatusPill(
                        text = UiText.get(context, "$count устр.", "$count dev"),
                        tone = if ((report?.trackerCount ?: 0) > 0 || (report?.weakWirelessCount ?: 0) > 0) StatusTone.WARN else StatusTone.NEUTRAL
                    )
                }
            )
            Text(
                NearbyEnvironmentReport.honestDisclaimer(isRussian),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onScanPassive,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            ) {
                Text(UiText.get(context, "Обновить пассивный срез устройств рядом", "Refresh passive nearby snapshot"))
            }
            if (report != null) {
                Text(
                    UiText.get(
                        context,
                        "Телефоны/планшеты: ${report.phoneCount} · С микрофоном: ${report.micBearingCount} · Трекеры: ${report.trackerCount} · Слабый Wi-Fi: ${report.weakWirelessCount}",
                        "Phones/tablets: ${report.phoneCount} · Mic-bearing: ${report.micBearingCount} · Trackers: ${report.trackerCount} · Weak Wi-Fi: ${report.weakWirelessCount}"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                SentinelDropdownButton(
                    label = UiText.get(context, "Фильтр по типу устройств", "Filter by device class"),
                    options = listOf(null to UiText.get(context, "Все устройства", "All devices")) +
                        NearbyDeviceCategory.entries.map { it to it.label(isRussian) },
                    selected = categoryFilter,
                    onSelect = { categoryFilter = it }
                )
                val visible = report.assessments.filter { categoryFilter == null || it.category == categoryFilter }
                if (visible.isEmpty()) {
                    Text(
                        UiText.get(context, "В кэше ОС нет устройств для выбранного фильтра.", "No cached OS sightings match the selected filter."),
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    for (item in visible.take(15)) {
                        val tone = when (item.exposureLevel) {
                            NearbyExposureLevel.ELEVATED -> StatusTone.ALERT
                            NearbyExposureLevel.MODERATE -> StatusTone.WARN
                            NearbyExposureLevel.LOW -> StatusTone.OK
                        }
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.small,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))
                        ) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${item.observation.displayName} · ${item.category.label(isRussian)}",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        modifier = Modifier.weight(1f)
                                    )
                                    StatusPill(
                                        text = item.estimatedDistanceMeters?.let { "~$it м" } ?: item.exposureLevel.name,
                                        tone = tone
                                    )
                                }
                                val factors = if (isRussian) item.riskFactorsRu else item.riskFactorsEn
                                for (f in factors) {
                                    Text("• $f", style = MaterialTheme.typography.bodySmall)
                                }
                                Text(
                                    if (isRussian) item.recommendationRu else item.recommendationEn,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
