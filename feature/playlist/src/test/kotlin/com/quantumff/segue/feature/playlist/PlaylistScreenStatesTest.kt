package com.quantumff.segue.feature.playlist

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Playlist detail when it could not load. */
@RunWith(RobolectricTestRunner::class)
class PlaylistScreenStatesTest {
    @get:Rule
    val compose = createComposeRule()

    private var retries = 0

    @Test
    fun `a failed load with nothing cached offers Retry under a back bar`() {
        show(PlaylistUiState(loadState = LoadState.Failed))

        compose.onNodeWithText("Couldn’t load this playlist").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back").assertIsDisplayed()
        compose.onNodeWithContentDescription("Play").assertDoesNotExist()
        compose.onNodeWithText("Retry").performClick()

        assertThat(retries).isEqualTo(1)
    }

    private fun show(state: PlaylistUiState) {
        compose.setContent {
            SegueTheme {
                PlaylistScreenContent(
                    uiState = state,
                    onBackClick = {},
                    onPlayClick = {},
                    onShuffleClick = {},
                    onTrackClick = {},
                    onTrackAction = { _, _, _ -> },
                    onTrackSwipe = { _, _ -> },
                    onPlaylistAction = {},
                    onEditClick = {},
                    onCancelEditClick = {},
                    onSaveClick = {},
                    onEditBack = {},
                    onKeepEditingClick = {},
                    onMove = { _, _ -> },
                    onRemoveEntry = {},
                    onRename = {},
                    onDelete = {},
                    onRetryClick = { retries++ },
                    onMessageDismiss = {},
                )
            }
        }
    }
}
