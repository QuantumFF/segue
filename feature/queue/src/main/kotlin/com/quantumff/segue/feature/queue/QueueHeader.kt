package com.quantumff.segue.feature.queue

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.quantumff.segue.core.designsystem.component.InlineSpinner
import com.quantumff.segue.core.designsystem.component.SegueIconButton
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.theme.SegueBaseColors
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.tabularNumbers
import java.util.Date

/** What the queue header can ask for: upload, download, and the download's confirmation. */
@Immutable
data class QueueHeaderActions(
    val onUpload: () -> Unit = {},
    val onDownload: () -> Unit = {},
    val onConfirmDownload: () -> Unit = {},
    val onCancelDownload: () -> Unit = {},
)

internal fun QueueViewModel.headerActions() = QueueHeaderActions(
    onUpload = ::uploadQueue,
    onDownload = ::downloadQueue,
    onConfirmDownload = ::confirmDownload,
    onCancelDownload = ::cancelDownload,
)

/**
 * The row above the queue (DESIGN.md §4.8): "3 of 11" over the queue's total time and when it ends,
 * then jump to the current track (only while it is off-screen), upload and download. Save as playlist
 * and Clear queue are in Now Playing's ⋮ menu. The download's dialog draws in the app's own colors, as
 * the queue sits on Now Playing's art.
 */
@Composable
internal fun QueueHeader(
    state: QueueUiState,
    actions: QueueHeaderActions,
    endsAtMillis: Long?,
    showJumpToCurrent: Boolean,
    onJumpToCurrent: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = SegueSizes.touchTarget)
            // No end padding: the buttons stand over the rows' ⋮ and drag handles.
            .padding(start = SegueSpacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) {},
        ) {
            if (state.trackCount > 0) {
                Text(
                    text = stringResource(R.string.feature_queue_place, state.currentPlace, state.trackCount),
                    style = MaterialTheme.typography.titleSmall.tabularNumbers(),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = queueTimes(state.totalMillis, endsAtMillis),
                    style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (showJumpToCurrent) {
            SegueIconButton(
                icon = SegueIcons.ScrollToCurrent,
                contentDescription = stringResource(R.string.feature_queue_scroll_to_current),
                onClick = onJumpToCurrent,
            )
        }
        TransferButton(
            icon = SegueIcons.UploadQueue,
            label = stringResource(R.string.feature_queue_upload),
            onClick = actions.onUpload,
            enabled = state.trackCount > 0 && !state.isTransferring,
            isRunning = state.transfer == QueueTransfer.Upload,
        )
        TransferButton(
            icon = SegueIcons.DownloadQueue,
            label = stringResource(R.string.feature_queue_download),
            onClick = actions.onDownload,
            enabled = !state.isTransferring,
            isRunning = state.transfer == QueueTransfer.Download,
        )
    }
    state.downloadConfirmation?.let {
        SegueBaseColors {
            DownloadQueueDialog(it, onConfirm = actions.onConfirmDownload, onDismiss = actions.onCancelDownload)
        }
    }
}

/** "48 min · ends 21:40", or "48 min" alone while the queue has no end. The clock is the device's, 12 or 24 hour. */
@Composable
private fun queueTimes(totalMillis: Long, endsAtMillis: Long?): String {
    val minutes = ((totalMillis + MILLIS_PER_MINUTE / 2) / MILLIS_PER_MINUTE).coerceAtLeast(1).toInt()
    val hours = minutes / MINUTES_PER_HOUR
    val total = if (hours > 0) {
        stringResource(R.string.feature_queue_hours_minutes, hours, minutes % MINUTES_PER_HOUR)
    } else {
        stringResource(R.string.feature_queue_minutes, minutes)
    }
    if (endsAtMillis == null) return total
    val clock = DateFormat.getTimeFormat(LocalContext.current).format(Date(endsAtMillis))
    return stringResource(R.string.feature_queue_times, total, clock)
}

private const val MILLIS_PER_MINUTE = 60_000L
private const val MINUTES_PER_HOUR = 60

/** Upload or Download: its icon gives way to an inline spinner while its own transfer runs. */
@Composable
private fun TransferButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean,
    isRunning: Boolean,
) {
    if (!isRunning) {
        SegueIconButton(icon = icon, contentDescription = label, onClick = onClick, enabled = enabled)
        return
    }
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(SegueSizes.touchTarget)
            .semantics { contentDescription = label },
    ) {
        InlineSpinner()
    }
}

@Composable
private fun DownloadQueueDialog(confirmation: DownloadConfirmation, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = SegueShapes.xl,
        title = { Text(stringResource(R.string.feature_queue_download_title)) },
        text = {
            Text(
                pluralStringResource(
                    R.plurals.feature_queue_download_message,
                    confirmation.trackCount,
                    confirmation.trackCount,
                    confirmation.deviceName,
                ),
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(stringResource(R.string.feature_queue_download_confirm)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.feature_queue_cancel)) } },
    )
}
