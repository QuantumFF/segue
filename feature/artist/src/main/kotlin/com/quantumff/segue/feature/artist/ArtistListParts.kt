package com.quantumff.segue.feature.artist

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.tabularNumbers

/**
 * The [count] line above an artist's full list, ending in its play buttons, as above the Library's lists. The
 * list's [order] follows the count where one line has room for both, and is always said to screen readers.
 */
@Composable
internal fun ListCountLine(count: String, margin: Dp, order: String? = null, actions: @Composable RowScope.() -> Unit) {
    val full = if (order == null) count else "$count · $order"
    val style = MaterialTheme.typography.labelMedium.tabularNumbers()
    val measurer = rememberTextMeasurer()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // The last button's icon, not its target, sits on the page's margin.
            .padding(start = margin, end = margin - ICON_BUTTON_INSET),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BoxWithConstraints(Modifier.weight(1f)) {
            val fits = remember(full, style, constraints.maxWidth, measurer) {
                measurer.measure(full, style, softWrap = false, maxLines = 1).size.width <= constraints.maxWidth
            }
            Text(
                text = if (fits) full else count,
                style = style,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = if (fits) Modifier else Modifier.semantics { contentDescription = full },
            )
        }
        actions()
    }
}

/** The space between an icon button's edge and its icon. */
private val ICON_BUTTON_INSET = (SegueSizes.touchTarget - SegueSizes.icon) / 2
