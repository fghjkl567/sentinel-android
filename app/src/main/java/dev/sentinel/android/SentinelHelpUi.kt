package dev.sentinel.android

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * Compact circular '?' badge that opens a plain-language Russian/English explanation dialog
 * answering "What is this / Why / How to use / Important note".
 */
@Composable
internal fun HelpIconButton(
    topicId: String,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val isRussian = UiText.isRussian(context)
    var open by remember(topicId) { mutableStateOf(false) }
    val desc = UiText.get(context, "Справка: что это и зачем", "Help: what this does")
    val badgeSize = if (compact) 26.dp else 32.dp

    Surface(
        modifier = modifier
            .size(badgeSize)
            .clip(CircleShape)
            .clickable(role = Role.Button) { open = true }
            .semantics { contentDescription = desc },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.65f))
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = "?",
                style = if (compact) {
                    MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                } else {
                    MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                },
                color = MaterialTheme.colorScheme.primary
            )
        }
    }

    if (open) {
        val topic = remember(topicId, isRussian) { SentinelHelpCatalog.get(topicId, isRussian) }
        AlertDialog(
            onDismissRequest = { open = false },
            title = {
                Text(
                    text = topic.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HelpSectionBlock(
                        heading = UiText.get(context, "Что это простыми словами", "What it is"),
                        body = topic.whatItIs
                    )
                    HelpSectionBlock(
                        heading = UiText.get(context, "Зачем нужно", "Why it matters"),
                        body = topic.whyNeeded
                    )
                    HelpSectionBlock(
                        heading = UiText.get(context, "Как пользоваться", "How to use"),
                        body = topic.howToUse
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = UiText.get(context, "Важно знать", "Good to know"),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = topic.importantNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { open = false }) {
                    Text(UiText.get(context, "Понятно", "Got it"))
                }
            }
        )
    }
}

@Composable
private fun HelpSectionBlock(heading: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = heading,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Provided by [ReorderableCardSlot] so the card's heading row can offer a compact collapse/expand button
 * without duplicating titles or adding a heavy extra bar.
 */
internal val LocalCardCollapseToggle = staticCompositionLocalOf<(() -> Unit)?> { null }

/**
 * Compact circular collapse/expand chevron button matching [HelpIconButton]'s visual style.
 */
@Composable
internal fun CardCollapseButton(
    collapsed: Boolean,
    onClick: () -> Unit,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val desc = if (collapsed) {
        UiText.get(context, "Развернуть плитку", "Expand card")
    } else {
        UiText.get(context, "Свернуть плитку", "Collapse card")
    }
    val badgeSize = if (compact) 26.dp else 32.dp
    Surface(
        modifier = modifier
            .size(badgeSize)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = desc },
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            1.dp,
            if (collapsed) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)
            }
        )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = if (collapsed) "▾" else "▴",
                style = if (compact) {
                    MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold)
                } else {
                    MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                },
                color = if (collapsed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Standard card heading row with an aligned '?' help badge on the right (plus optional trailing pill
 * and a subtle collapse button when hosted inside a collapsible slot).
 */
@Composable
internal fun CardHeadingRow(
    title: String,
    helpTopicId: String,
    modifier: Modifier = Modifier,
    collapsible: Boolean = true,
    trailing: (@Composable () -> Unit)? = null
) {
    val collapseToggle = if (collapsible) LocalCardCollapseToggle.current else null
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).semantics { heading() }
            )
            HelpIconButton(topicId = helpTopicId)
            if (collapseToggle != null) {
                CardCollapseButton(collapsed = false, onClick = collapseToggle)
            }
        }
        if (trailing != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                trailing()
            }
        }
    }
}
