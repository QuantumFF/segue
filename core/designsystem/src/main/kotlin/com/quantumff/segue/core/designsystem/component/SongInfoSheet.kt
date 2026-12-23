package com.quantumff.segue.core.designsystem.component

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.util.formatKiloHertz
import com.quantumff.segue.core.model.ReplayGain
import com.quantumff.segue.core.model.SongDetails
import com.quantumff.segue.core.model.SongTags
import java.util.Locale

/**
 * The details sheet behind every song menu's Info (DESIGN.md §5.7): the song, then its tags (album
 * artist, track, disc, year, genre and BPM) and its file (format, bit rate, sample rate, bit depth,
 * channels, size, ReplayGain and path), as far as they are known.
 *
 * @param title the song's title, or null when the library doesn't have it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongInfoSheet(
    title: String?,
    coverArtId: String?,
    details: SongDetails?,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = SegueShapes.sheetTop,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = SegueSizes.noElevation,
        dragHandle = { SheetDragHandle() },
        modifier = modifier,
    ) {
        SongInfoContent(title, coverArtId, details, Modifier.navigationBarsPadding())
    }
}

/** The body of a [SongInfoSheet]. The header stays fixed; the rows scroll when they don't fit. */
@Composable
internal fun SongInfoContent(
    title: String?,
    coverArtId: String?,
    details: SongDetails?,
    modifier: Modifier = Modifier,
) {
    val groups = listOf(
        stringResource(R.string.ds_info_tags) to tagRows(details?.tags),
        stringResource(R.string.ds_info_file) to fileRows(details),
    ).filter { (_, rows) -> rows.isNotEmpty() }
    val info = stringResource(R.string.ds_action_info)
    Column(modifier.fillMaxWidth()) {
        SheetHeader(
            ContextMenuHeader(title = title ?: info, subtitle = info.takeIf { title != null }, coverArtId = coverArtId),
        )
        HorizontalDivider(
            color = MaterialTheme.colorScheme.outlineVariant,
            modifier = Modifier.padding(horizontal = SegueSpacing.lg),
        )
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(vertical = SegueSpacing.sm),
        ) {
            if (groups.isEmpty()) {
                Text(
                    text = stringResource(R.string.ds_info_none),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(SegueSpacing.lg),
                )
            }
            SelectionContainer {
                Column(verticalArrangement = Arrangement.spacedBy(SegueSpacing.sm)) {
                    groups.forEach { (heading, rows) -> DetailGroup(heading, rows) }
                }
            }
        }
    }
}

@Composable
private fun DetailGroup(heading: String, rows: List<Pair<String, String>>) {
    Column {
        Text(
            text = heading,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .padding(horizontal = SegueSpacing.lg, vertical = SegueSpacing.sm)
                .semantics { heading() },
        )
        rows.forEach { (label, value) ->
            Column(Modifier.padding(horizontal = SegueSpacing.lg, vertical = SegueSpacing.sm)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun tagRows(tags: SongTags?): List<Pair<String, String>> {
    if (tags == null) return emptyList()
    return listOf(
        R.string.ds_info_album_artist to tags.albumArtist,
        R.string.ds_info_track to tags.track?.toString(),
        R.string.ds_info_disc to tags.discNumber?.toString(),
        R.string.ds_info_year to tags.year?.toString(),
        R.string.ds_info_genre to tags.genre,
        R.string.ds_info_bpm to tags.bpm?.toString(),
    ).mapNotNull { (label, value) -> value?.let { stringResource(label) to it } }
}

@Composable
private fun fileRows(details: SongDetails?): List<Pair<String, String>> {
    if (details == null) return emptyList()
    val context = LocalContext.current
    val resources = LocalResources.current
    val rows = mutableListOf<Pair<String, String>>()
    fun add(label: Int, value: String?) {
        if (value != null) rows += resources.getString(label) to value
    }
    add(R.string.ds_info_format, details.format)
    add(
        R.string.ds_info_bitrate,
        details.bitRateKbps?.let { resources.getString(R.string.ds_info_bitrate_value, it) },
    )
    add(
        R.string.ds_info_sample_rate,
        details.samplingRateHz?.let {
            resources.getString(R.string.ds_info_sample_rate_value, formatKiloHertz(it))
        },
    )
    add(R.string.ds_info_bit_depth, details.bitDepth?.toString())
    add(R.string.ds_info_channels, details.channelCount?.toString())
    add(R.string.ds_info_size, details.sizeBytes?.let { Formatter.formatFileSize(context, it) })
    details.replayGain?.let { gain -> addReplayGain(gain) { label, value -> add(label, value) } }
    add(R.string.ds_info_path, details.path)
    return rows
}

private inline fun addReplayGain(gain: ReplayGain, add: (Int, String?) -> Unit) {
    add(R.string.ds_info_track_gain, gain.trackGain?.let(::formatGain))
    add(R.string.ds_info_track_peak, gain.trackPeak?.let(::formatPeak))
    add(R.string.ds_info_album_gain, gain.albumGain?.let(::formatGain))
    add(R.string.ds_info_album_peak, gain.albumPeak?.let(::formatPeak))
}

private fun formatGain(db: Float): String = String.format(Locale.ROOT, "%+.2f dB", db)

private fun formatPeak(peak: Float): String = String.format(Locale.ROOT, "%.6f", peak)

@PreviewSegueThemes
@Composable
private fun SongInfoContentPreview() {
    SeguePreview {
        SongInfoContent(
            title = "Nude",
            coverArtId = null,
            details = SongDetails(
                tags = SongTags(
                    albumArtist = "Radiohead",
                    track = 3,
                    discNumber = 1,
                    year = 2007,
                    genre = "Alternative",
                    bpm = 125,
                ),
                format = "FLAC",
                bitRateKbps = 1_012,
                samplingRateHz = 44_100,
                bitDepth = 16,
                channelCount = 2,
                sizeBytes = 32_400_000,
                replayGain = ReplayGain(trackGain = -7.12f, trackPeak = 0.98f),
                path = "Radiohead/In Rainbows/03 - Nude.flac",
            ),
        )
    }
}
