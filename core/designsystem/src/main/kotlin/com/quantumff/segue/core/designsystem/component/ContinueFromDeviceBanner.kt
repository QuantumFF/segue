package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.tabularNumbers

/** A newer server queue saved by another client (DESIGN.md §4.8). */
@Immutable
data class ContinueFromDeviceState(
    /** The other client's name, e.g. "Feishin". */
    val deviceName: String,
    /** What would resume: "Nude · Radiohead", with "2:31 · 5 min ago" where there is room. Already formatted. */
    val detail: String,
)

/**
 * "Continue from <device>" card for the top of the queue: radius `lg`,
 * `surfaceContainerHighest`, 16 padding, a `monitor-smartphone` icon, then Dismiss / Continue.
 */
@Composable
fun ContinueFromDeviceBanner(
    state: ContinueFromDeviceState,
    onContinueClick: () -> Unit,
    onDismissClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, SegueShapes.lg)
            .padding(SegueSpacing.lg),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DeviceIcon()
            Spacer(Modifier.width(SegueSpacing.md))
            Column(Modifier.weight(1f)) {
                Text(
                    text = continueFromText(state.deviceName),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = state.detail,
                    style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(SegueSpacing.md))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(SegueSpacing.sm, Alignment.End),
        ) {
            ContinueActions(onContinueClick, onDismissClick)
        }
    }
}

/**
 * The compact version, two lines beside its buttons, that docks above the mini player on app start, or replaces it
 * while the local queue is empty. With large text the buttons go under the message, which wraps.
 */
@Composable
fun ContinueFromDeviceBar(
    state: ContinueFromDeviceState,
    onContinueClick: () -> Unit,
    onDismissClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val largeText = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = SegueSizes.miniPlayer)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .padding(start = SegueSpacing.lg, end = SegueSpacing.sm)
            .padding(vertical = if (largeText) SegueSpacing.sm else SegueSpacing.none),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            DeviceIcon()
            Spacer(Modifier.width(SegueSpacing.md))
            Column(Modifier.weight(1f)) {
                Text(
                    text = continueFromText(state.deviceName),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = if (largeText) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (state.detail.isNotEmpty()) {
                    Text(
                        text = state.detail,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!largeText) ContinueActions(onContinueClick, onDismissClick)
        }
        if (largeText) {
            Row(Modifier.align(Alignment.End)) { ContinueActions(onContinueClick, onDismissClick) }
        }
    }
}

/** Continue is the one to press; Dismiss stays quiet. Their padding is tight, to leave the text its line. */
@Composable
private fun RowScope.ContinueActions(onContinueClick: () -> Unit, onDismissClick: () -> Unit) {
    TextButton(
        onClick = onDismissClick,
        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
        contentPadding = PaddingValues(horizontal = SegueSpacing.sm),
    ) {
        Text(stringResource(R.string.ds_dismiss))
    }
    Button(onClick = onContinueClick, contentPadding = PaddingValues(horizontal = SegueSpacing.lg)) {
        Text(stringResource(R.string.ds_continue))
    }
}

@Composable
private fun DeviceIcon() {
    Icon(
        imageVector = SegueIcons.OtherDevice,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(SegueSizes.icon),
    )
}

/** "Continue from **Feishin**": the device name in bold. */
@Composable
private fun continueFromText(deviceName: String): AnnotatedString {
    val full = stringResource(R.string.ds_continue_from, deviceName)
    val start = full.lastIndexOf(deviceName)
    return buildAnnotatedString {
        append(full)
        if (start >= 0) addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, start + deviceName.length)
    }
}

private val PreviewState =
    ContinueFromDeviceState(deviceName = "Feishin", detail = "Nude · Radiohead · 2:31 · 5 min ago")

@PreviewSegueThemes
@Composable
private fun ContinueFromDeviceBannerPreview() {
    SeguePreview {
        Column(Modifier.padding(SegueSpacing.lg), verticalArrangement = Arrangement.spacedBy(SegueSpacing.lg)) {
            ContinueFromDeviceBanner(state = PreviewState, onContinueClick = {}, onDismissClick = {})
            ContinueFromDeviceBar(state = PreviewState, onContinueClick = {}, onDismissClick = {})
        }
    }
}
