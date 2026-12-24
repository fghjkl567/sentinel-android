package dev.sentinel.android

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun RoomCheckCard(
    report: RoomCheckReport,
    onJumpToStep: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CardHeadingRow(
                title = UiText.get(context, "Мастер «Проверка комнаты»", "Room Check wizard"),
                helpTopicId = "room_check"
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = MaterialTheme.shapes.medium
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = report.summary,
                        color = if (report.warningSteps > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge
                    )
                    Text(
                        text = UiText.get(
                            context,
                            "Сводка по 4 локальным проверкам помещения. Показывает наблюдаемые сигналы устройства, а не гарантию отсутствия скрытой аппаратуры.",
                            "Summary of 4 local room checks. Reflects device-observable signals, not proof of absence of concealed hardware."
                        ),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            for (step in report.steps) {
                val badge = when (step.status) {
                    RoomStepStatus.PASS -> "[OK]"
                    RoomStepStatus.WARN -> UiText.get(context, "[Внимание]", "[Warning]")
                    RoomStepStatus.PENDING -> UiText.get(context, "[Ожидание]", "[Pending]")
                }
                Text(
                    text = "$badge ${step.title}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (step.status == RoomStepStatus.WARN) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = step.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (step.status != RoomStepStatus.PASS) {
                    OutlinedButton(
                        onClick = { onJumpToStep(step.key) },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    ) {
                        Text(UiText.get(context, "Перейти к шагу", "Go to step"))
                    }
                }
            }
        }
    }
}
