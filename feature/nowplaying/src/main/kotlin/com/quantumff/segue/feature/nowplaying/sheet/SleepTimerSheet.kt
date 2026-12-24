package com.quantumff.segue.feature.nowplaying.sheet

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.quantumff.segue.core.designsystem.component.PickerHeading
import com.quantumff.segue.core.designsystem.component.PickerRow
import com.quantumff.segue.core.designsystem.component.SegueTextButton
import com.quantumff.segue.core.designsystem.component.SheetDragHandle
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.tabularNumbers
import com.quantumff.segue.core.model.SleepTimer
import com.quantumff.segue.feature.nowplaying.R
import com.quantumff.segue.feature.nowplaying.SLEEP_TIMER_EXTENSION_MINUTES
import com.quantumff.segue.feature.nowplaying.SleepTimerChoice
import com.quantumff.segue.feature.nowplaying.component.rememberMinuteClock
import com.quantumff.segue.feature.nowplaying.minutesLeft
import com.quantumff.segue.feature.nowplaying.sleepDuration
import java.util.Date
import kotlin.math.roundToInt

/**
 * Sleep timer (DESIGN.md §4.7 ⋮ menu): the running timer with +15 min and Cancel, then radio rows like the
 * Speed sheet's: Off, presets, end of song, end of album, and a custom length. Picking one starts it (or
 * replaces the running one) and closes; Off cancels.
 * The title stays fixed and the rest scrolls when it doesn't fit, such as in landscape.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SleepTimerSheet(
    active: SleepTimer?,
    onStart: (SleepTimerChoice) -> Unit,
    onCancel: () -> Unit,
    onDismissRequest: () -> Unit,
    onExtend: () -> Unit = {},
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = SegueShapes.sheetTop,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = SegueSizes.noElevation,
        dragHandle = { SheetDragHandle() },
    ) {
        SleepTimerContent(
            active = active,
            onStart = {
                onStart(it)
                onDismissRequest()
            },
            onCancel = {
                if (active != null) onCancel()
                onDismissRequest()
            },
            onExtend = {
                onExtend()
                onDismissRequest()
            },
            modifier = Modifier.navigationBarsPadding(),
        )
    }
}

@Composable
internal fun SleepTimerContent(
    active: SleepTimer?,
    onStart: (SleepTimerChoice) -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    onExtend: () -> Unit = {},
) {
    Column(modifier.fillMaxWidth()) {
        PickerHeading(stringResource(R.string.feature_nowplaying_sleep_title))
        // Only what's below the title scrolls, so the custom slider can be reached in a short window.
        Column(
            Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
        ) {
            if (active != null) ActiveTimer(active, onCancel, onExtend)
            // Custom only opens its slider, so it holds the selection until a timer starts.
            var customOpen by rememberSaveable { mutableStateOf(false) }
            PickerRow(
                label = stringResource(R.string.feature_nowplaying_sleep_off),
                selected = active == null && !customOpen,
                onClick = onCancel,
            )
            PRESET_MINUTES.forEach { minutes ->
                PickerRow(
                    label = durationLabel(minutes),
                    // A timer that ends at a time is the card above, which says when.
                    selected = false,
                    onClick = { onStart(SleepTimerChoice.Minutes(minutes)) },
                )
            }
            PickerRow(
                label = stringResource(R.string.feature_nowplaying_sleep_end_of_track),
                selected = active == SleepTimer.EndOfTrack && !customOpen,
                onClick = { onStart(SleepTimerChoice.EndOfTrack) },
            )
            PickerRow(
                label = stringResource(R.string.feature_nowplaying_sleep_end_of_album),
                selected = active == SleepTimer.EndOfAlbum && !customOpen,
                onClick = { onStart(SleepTimerChoice.EndOfAlbum) },
            )
            CustomTimer(
                open = customOpen,
                onToggle = { customOpen = !customOpen },
                onStart = { onStart(SleepTimerChoice.Minutes(it)) },
            )
            Spacer(Modifier.height(SegueSpacing.sm))
        }
    }
}

/** The running timer: when it pauses and how long is left, with +15 min and Cancel. */
@Composable
private fun ActiveTimer(active: SleepTimer, onCancel: () -> Unit, onExtend: () -> Unit) {
    val context = LocalContext.current
    val (title, subtitle) = when (active) {
        is SleepTimer.AtTime -> {
            // Refreshes once a minute while the sheet is open, in step with the top bar's chip.
            val now by rememberMinuteClock(alignedTo = active.endsAtMillis)
            val minutesLeft = active.minutesLeft(now)
            stringResource(
                R.string.feature_nowplaying_sleep_active_at,
                DateFormat.getTimeFormat(context).format(Date(active.endsAtMillis)),
            ) to stringResource(R.string.feature_nowplaying_sleep_active_remaining, durationLabel(minutesLeft))
        }

        SleepTimer.EndOfTrack -> stringResource(R.string.feature_nowplaying_sleep_active_end_of_track) to null

        SleepTimer.EndOfAlbum -> stringResource(R.string.feature_nowplaying_sleep_active_end_of_album) to null
    }
    // The text takes the full width and the actions sit below it, so both fit a phone held upright.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SegueSpacing.lg, vertical = SegueSpacing.sm)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest, SegueShapes.lg)
            .padding(start = SegueSpacing.lg, end = SegueSpacing.xs, top = SegueSpacing.sm, bottom = SegueSpacing.xs),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = SegueIcons.Timer,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(SegueSizes.iconSmall),
            )
            Spacer(Modifier.width(SegueSpacing.md))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.tabularNumbers(),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                subtitle?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall.tabularNumbers(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Row(Modifier.align(Alignment.End)) {
            SegueTextButton(onClick = onExtend) {
                Text(stringResource(R.string.feature_nowplaying_sleep_extend, SLEEP_TIMER_EXTENSION_MINUTES))
            }
            SegueTextButton(onClick = onCancel) {
                Text(stringResource(R.string.feature_nowplaying_sleep_cancel), color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** The Custom row and, while [open], a slider from 5 minutes to 3 hours in 5-minute steps, and Start. */
@Composable
private fun CustomTimer(open: Boolean, onToggle: () -> Unit, onStart: (Int) -> Unit) {
    val slider = rememberSliderState(
        value = DEFAULT_CUSTOM_MINUTES.toFloat(),
        steps = (CUSTOM_MAX - CUSTOM_MIN) / CUSTOM_STEP - 1,
        trackRange = CUSTOM_MIN.toFloat()..CUSTOM_MAX.toFloat(),
    )
    val minutes = slider.value
    // A screen reader reads the minutes, not the slider's percentage.
    val minutesDescription = stringResource(R.string.feature_nowplaying_sleep_minutes, minutes.roundToInt())
    Column {
        PickerRow(
            label = stringResource(R.string.feature_nowplaying_sleep_custom),
            selected = open,
            onClick = onToggle,
        )
        if (open) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SegueSpacing.lg),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Slider(
                    state = slider,
                    onValueChange = { slider.value = it },
                    modifier = Modifier
                        .weight(1f)
                        .semantics { stateDescription = minutesDescription },
                )
                Spacer(Modifier.width(SegueSpacing.md))
                Text(
                    text = durationLabel(minutes.roundToInt()),
                    style = MaterialTheme.typography.labelLarge.tabularNumbers(),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.width(CUSTOM_LABEL_WIDTH),
                )
                FilledTonalButton(onClick = { onStart(minutes.roundToInt()) }) {
                    Text(stringResource(R.string.feature_nowplaying_sleep_start))
                }
            }
        }
    }
}

/** "45 min", "1 h", "1 h 30 min", as the chip says it ([sleepDuration]). */
@Composable
private fun durationLabel(minutes: Int): String = sleepDuration(minutes).resolve(LocalResources.current)

private val PRESET_MINUTES = listOf(15, 30, 45, 60, 90)
private const val DEFAULT_CUSTOM_MINUTES = 20
private const val CUSTOM_MIN = 5
private const val CUSTOM_MAX = 180
private const val CUSTOM_STEP = 5
private val CUSTOM_LABEL_WIDTH = SegueSizes.touchTarget * 2

@PreviewSegueThemes
@Composable
private fun SleepTimerContentPreview() {
    SeguePreview {
        SleepTimerContent(active = SleepTimer.EndOfAlbum, onStart = {}, onCancel = {})
    }
}
