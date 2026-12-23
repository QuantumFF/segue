package com.quantumff.segue.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.quantumff.segue.core.designsystem.component.LocalShellContentPadding
import com.quantumff.segue.core.designsystem.component.SubScreenTopBar
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.theme.SegueAlpha
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme

/**
 * A settings screen (DESIGN.md §4.10): the title in `headlineSmall` heads the list and moves to the
 * bar once it scrolls away. Below it come the [content]'s groups, 16 apart, in a column no wider
 * than reads well on a tablet.
 */
@Composable
internal fun SettingsList(
    title: String,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    val bottom = LocalShellContentPadding.current.calculateBottomPadding()
    val titleScrolledAway by remember(state) { derivedStateOf { state.firstVisibleItemIndex > 0 } }
    Column(modifier.fillMaxSize()) {
        SubScreenTopBar(title = title, onBackClick = onBackClick, titleVisible = titleScrolledAway)
        LazyColumn(
            state = state,
            contentPadding = PaddingValues(bottom = bottom + SegueSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(SegueSpacing.lg),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "title", contentType = "title") { SettingsColumn { SettingsTitle(title) } }
            content()
        }
    }
}

/** Centers a settings group on a wide window, at most [MAX_WIDTH] wide. */
@Composable
internal fun SettingsColumn(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = MAX_WIDTH)
                .fillMaxWidth()
                .padding(horizontal = SegueSpacing.lg),
            content = content,
        )
    }
}

/** The large title at the top of a settings screen. */
@Composable
internal fun SettingsTitle(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .padding(top = SegueSpacing.xs)
            .semantics { heading() },
    )
}

/**
 * A group: its header, its rows in a [SettingsCard], and an optional [note] about them. What stands
 * outside the cards shares one left edge: theirs, and the screen's title's.
 */
@Composable
internal fun SettingsGroup(title: String, note: String? = null, rows: @Composable ColumnScope.() -> Unit) {
    SettingsColumn {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .padding(bottom = SegueSpacing.sm)
                .semantics { heading() },
        )
        SettingsCard(content = rows)
        if (note != null) {
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = SegueSpacing.sm),
            )
        }
    }
}

/**
 * A rounded card of rows (Symfonium). The hairline between two rows is the card showing through:
 * each row paints its own [settingsRowSurface].
 */
@Composable
internal fun SettingsCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        verticalArrangement = Arrangement.spacedBy(SegueSizes.hairline),
        content = content,
        modifier = modifier
            .fillMaxWidth()
            .clip(SegueShapes.lg)
            .settingsRowSurface()
            .background(MaterialTheme.colorScheme.outlineVariant),
    )
}

/** What a direct child of [SettingsCard] paints behind itself. */
@Composable
internal fun Modifier.settingsRowSurface(): Modifier = background(MaterialTheme.colorScheme.surfaceContainer)

/**
 * A row of a [SettingsCard]: 56 tall with one line, 72 with a [summary], more when the text needs it,
 * with everything centered on it. [status] is a last line in `primary`, such as "Active". Pass the
 * row's click or toggle as [modifier], and [EndIcon] as [trailing] when it opens something. Icon
 * buttons in [trailing] bring their own space: give them a smaller [endPadding].
 */
@Composable
internal fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    summary: String? = null,
    status: String? = null,
    icon: ImageVector? = null,
    active: Boolean = false,
    enabled: Boolean = true,
    endPadding: Dp = SegueSpacing.lg,
    trailing: (@Composable () -> Unit)? = null,
) {
    val alpha = if (enabled) 1f else SegueAlpha.DISABLED
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SegueSpacing.lg),
        modifier = Modifier
            .settingsRowSurface()
            .then(modifier)
            .fillMaxWidth()
            .heightIn(min = if (summary == null) ONE_LINE_ROW else TWO_LINE_ROW)
            .padding(start = SegueSpacing.lg, end = endPadding, top = SegueSpacing.md, bottom = SegueSpacing.md),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = with(MaterialTheme.colorScheme) {
                    if (active) primary else onSurfaceVariant
                }.copy(alpha = alpha),
                modifier = Modifier.size(SegueSizes.icon),
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SegueSpacing.xxs)) {
            val lines = title.breakableAtDots()
            Text(
                text = lines,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                // The break marks are for the eye only.
                modifier = if (lines == title) {
                    Modifier
                } else {
                    Modifier.clearAndSetSemantics { text = AnnotatedString(title) }
                },
            )
            if (summary != null) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                )
            }
            if (status != null) {
                Text(
                    text = status,
                    style = MaterialTheme.typography.labelMedium,
                    color = SegueTheme.accentText.copy(alpha = alpha),
                )
            }
        }
        trailing?.invoke()
    }
}

/** This with a break allowed after each dot in a word, so a long server name never splits mid-word. */
private fun String.breakableAtDots(): String = replace(DOT_IN_WORD, ".$ZERO_WIDTH_SPACE")

private val DOT_IN_WORD = Regex("\\.(?=\\w)")
private const val ZERO_WIDTH_SPACE = '\u200B'

/** A row that opens a screen or a picker: [summary] is its current value, and a chevron ends it. */
@Composable
internal fun LinkRow(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
) {
    SettingsRow(
        title = title,
        summary = summary,
        icon = icon,
        enabled = enabled,
        modifier = modifier.clickable(enabled = enabled, onClick = onClick),
        trailing = { EndIcon(enabled = enabled) },
    )
}

/** The muted icon at the end of a row that opens a screen or a picker. */
@Composable
internal fun EndIcon(icon: ImageVector = SegueIcons.ChevronRight, enabled: Boolean = true) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else SegueAlpha.DISABLED),
        modifier = Modifier.size(SegueSizes.iconSmall),
    )
}

private val MAX_WIDTH = 640.dp
private val ONE_LINE_ROW = 56.dp
private val TWO_LINE_ROW = 72.dp
