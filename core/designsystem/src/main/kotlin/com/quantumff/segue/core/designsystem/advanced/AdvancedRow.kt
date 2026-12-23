package com.quantumff.segue.core.designsystem.advanced

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.quantumff.segue.core.designsystem.theme.SegueAlpha
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing

/**
 * The title and [summary] of one setting in the [AdvancedOptionsEditor], with its switch as [trailing].
 * On login they stand at the column's edge. [inCard] they are laid out like every other settings row
 * (DESIGN.md §4.10), with [icon] before them. [modifier] is what toggles the row.
 */
@Composable
internal fun AdvancedRow(
    title: String,
    icon: ImageVector,
    inCard: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
    summary: @Composable () -> Unit,
) {
    val alpha = if (enabled) 1f else SegueAlpha.DISABLED
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SegueSpacing.lg),
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (inCard) {
                    Modifier
                        .heightIn(min = CARD_ROW)
                        .padding(horizontal = SegueSpacing.lg, vertical = SegueSpacing.md)
                } else {
                    Modifier
                        .heightIn(min = SegueSizes.touchTarget)
                        .padding(vertical = SegueSpacing.xs)
                },
            ),
    ) {
        if (inCard) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                modifier = Modifier.size(SegueSizes.icon),
            )
        }
        Column(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(if (inCard) SegueSpacing.xxs else SegueSpacing.xs),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
            )
            summary()
        }
        trailing?.invoke()
    }
}

/** Where the text of an [AdvancedRow] in a card starts: past its icon. */
internal val CardTextStart = SegueSpacing.lg + SegueSizes.icon + SegueSpacing.lg

/** A settings row with a summary. */
private val CARD_ROW = 72.dp
