package com.quantumff.segue.feature.nowplaying

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.Song
import com.quantumff.segue.core.testing.data.TestData
import com.quantumff.segue.feature.nowplaying.component.FAVORITE_HEART_TAG
import com.quantumff.segue.feature.nowplaying.component.NOW_PLAYING_ART_TAG
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The Now Playing art's gestures (DESIGN.md §4.7): tap, double-tap, long-press and swipe. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h891dp-port-xhdpi")
class NowPlayingArtGesturesTest {
    @get:Rule
    val compose = createComposeRule()

    private var song by mutableStateOf<Song?>(null)
    private val songsActedOn = mutableListOf<String>()
    private var favorites = 0
    private var playPauses = 0
    private var collapses = 0
    private val skips = mutableListOf<Int>()
    private var visiblePanels = emptySet<NowPlayingPanel>()
    private val haptics = mutableListOf<HapticFeedbackType>()

    @Test
    fun `a double-tap favorites and does not play or pause`() {
        show()

        compose.onNodeWithTag(NOW_PLAYING_ART_TAG).performTouchInput { doubleClick() }
        compose.waitForIdle()

        assertThat(favorites).isEqualTo(1)
        assertThat(playPauses).isEqualTo(0)
    }

    @Test
    fun `a single tap ticks and plays or pauses once the double-tap timeout has passed`() {
        show()
        compose.mainClock.autoAdvance = false

        compose.onNodeWithTag(NOW_PLAYING_ART_TAG).performClick()
        compose.mainClock.advanceTimeBy(200)
        assertThat(playPauses).isEqualTo(0)

        compose.mainClock.advanceTimeBy(300)
        assertThat(playPauses).isEqualTo(1)
        assertThat(haptics).hasSize(1)
        assertThat(visiblePanels).isEmpty()
        assertThat(favorites).isEqualTo(0)
    }

    @Test
    fun `the song's context sheet stays on its song when the next one starts`() {
        song = TestData.song("s-3", title = "Nude")
        show()
        compose.onNodeWithTag(NOW_PLAYING_ART_TAG).performTouchInput { longClick() }

        song = TestData.song("s-4", title = "Reckoner")
        compose.onNodeWithText("Play next").performClick()

        assertThat(songsActedOn).containsExactly("s-3")
    }

    @Test
    fun `a long-press on a song the library doesn't have opens the player's menu`() {
        show()

        compose.onNodeWithTag(NOW_PLAYING_ART_TAG).performTouchInput { longClick() }

        compose.onNodeWithText("Playback speed").assertExists()
        assertThat(favorites).isEqualTo(0)
    }

    @Test
    fun `a swipe skips`() {
        show()

        compose.onNodeWithTag(NOW_PLAYING_ART_TAG).performTouchInput { swipeLeft() }
        compose.waitForIdle()

        assertThat(skips).containsExactly(3)
        assertThat(favorites).isEqualTo(0)
    }

    @Test
    fun `a swipe down collapses and a swipe up opens Queue`() {
        show()

        compose.onNodeWithTag(NOW_PLAYING_ART_TAG).performTouchInput { swipeUp() }
        compose.waitForIdle()
        assertThat(visiblePanels).containsExactly(NowPlayingPanel.Queue)
        assertThat(collapses).isEqualTo(0)

        compose.onNodeWithText("Queue").performClick()
        compose.onNodeWithTag(NOW_PLAYING_ART_TAG).performTouchInput { swipeDown() }
        compose.waitForIdle()
        assertThat(collapses).isEqualTo(1)
        assertThat(playPauses).isEqualTo(0)
    }

    @Test
    fun `a slow drag down moves the player with the finger`() {
        show()
        val art = compose.onNodeWithTag(NOW_PLAYING_ART_TAG)
        val before = art.fetchSemanticsNode().positionInRoot.y

        // On the root, which stays put, and with a frame after each move, so the player has moved by the next.
        val finger = compose.onRoot()
        finger.performTouchInput { down(center) }
        repeat(10) {
            finger.performTouchInput { moveBy(Offset(0f, 40.dp.toPx()), delayMillis = 100) }
            compose.waitForIdle()
        }

        val moved = with(compose.density) { (art.fetchSemanticsNode().positionInRoot.y - before).toDp() }
        // All of the 400 but the touch slop.
        assertThat(moved.value).isGreaterThan(370f)
        finger.performTouchInput { up() }
        compose.waitForIdle()
        assertThat(collapses).isEqualTo(1)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun `the Favorite accessibility action does the same as a double-tap`() {
        show()
        compose.mainClock.autoAdvance = false

        compose.onNodeWithTag(NOW_PLAYING_ART_TAG).performCustomAccessibilityActionWithLabel("Favorite")
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(100)

        assertThat(favorites).isEqualTo(1)
        assertThat(compose.onAllNodesWithTag(FAVORITE_HEART_TAG).fetchSemanticsNodes()).hasSize(1)
        assertThat(haptics).hasSize(1)
    }

    private fun show() {
        val actions = NowPlayingActions(
            onCollapse = { collapses++ }, onPlayPause = { playPauses++ }, onPrevious = {}, onNext = {}, onSkipTo = {
                skips +=
                    it
            }, onSeek = {},
            onCycleRepeat = {}, onToggleFavorite = {}, onFavorite = { favorites++ }, onStartSleepTimer = {},
            onCancelSleepTimer = {}, onExtendSleepTimer = {}, onSetSpeed = {}, onInstantMix = {}, onAlbumClick = {},
            onArtistClick = {
            }, onSourceClick = {}, onAddToPlaylist = {}, onVisiblePanelsChange = { visiblePanels = it },
            onRetryLyrics = {
            }, onStepLyricsSize = {}, onRetryRelated = {}, onPlayRelated = {}, onSongAction = { on, _ ->
                songsActedOn += on.id
            }, onInfo = {}, onQueue = { _, _ -> },
            onSaveQueueAsPlaylist = {}, onSaveQueueToServer = {}, onLoadQueueFromServer = {}, onConfirmQueueLoad = {},
            onCancelQueueLoad = {}, onClearQueue = {},
        )
        val haptic = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                haptics += hapticFeedbackType
            }
        }
        compose.setContent {
            SegueTheme {
                CompositionLocalProvider(LocalHapticFeedback provides haptic) {
                    NowPlayingScreen(
                        state = PreviewState.copy(
                            isPlaying = true,
                            song = song,
                            track = PreviewState.track?.copy(isStarred = false, timelineIndex = 2),
                            next = AdjacentArt(coverArtId = null, timelineIndex = 3),
                        ),
                        positionMillis = { 0L },
                        lyrics = LyricsUiState.Loading,
                        activeLyricLine = { -1 },
                        related = RelatedUiState.Loading,
                        actions = actions,
                        queueContent = {},
                        posture = Posture.Flat,
                    )
                }
            }
        }
        compose.waitForIdle()
    }
}
