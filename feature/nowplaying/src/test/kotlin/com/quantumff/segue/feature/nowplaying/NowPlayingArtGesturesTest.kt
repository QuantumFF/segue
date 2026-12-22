package com.quantumff.segue.feature.nowplaying

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.designsystem.theme.SegueThemeConfig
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

    private var timelineIndex by mutableIntStateOf(2)
    private var favorites = 0
    private val skips = mutableListOf<Int>()
    private var visiblePanels = emptySet<NowPlayingPanel>()
    private val haptics = mutableListOf<HapticFeedbackType>()

    @Test
    fun `a double-tap favorites and does not open Lyrics`() {
        show()

        doubleTapArt()
        compose.waitForIdle()

        assertThat(favorites).isEqualTo(1)
        assertThat(visiblePanels).isEmpty()
    }

    @Test
    fun `a single tap opens Lyrics once the double-tap timeout has passed`() {
        show()
        compose.mainClock.autoAdvance = false

        compose.onNodeWithTag(NOW_PLAYING_ART_TAG).performClick()
        compose.mainClock.advanceTimeBy(200)
        assertThat(visiblePanels).isEmpty()

        compose.mainClock.advanceTimeBy(300)
        assertThat(visiblePanels).containsExactly(NowPlayingPanel.Lyrics)
        assertThat(favorites).isEqualTo(0)
    }

    @Test
    fun `a long-press opens the menu`() {
        show()

        compose.onNodeWithTag(NOW_PLAYING_ART_TAG).performTouchInput { longClick() }

        compose.onNodeWithText("Speed").assertExists()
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
    fun `every double-tap ticks and pops a heart that goes away, also on a favorite`() {
        show(isStarred = true)
        assertHearts(0)

        compose.mainClock.autoAdvance = false
        repeat(2) { round ->
            doubleTapArt()
            compose.mainClock.advanceTimeBy(100)
            assertHearts(1)
            assertThat(haptics).hasSize(round + 1)

            compose.mainClock.advanceTimeBy(1_000)
            assertHearts(0)
        }
        assertThat(favorites).isEqualTo(2)
    }

    @Test
    fun `the heart grows as it appears`() {
        show()

        val (early, late) = heartWidths()

        assertThat(early).isLessThan(late)
    }

    @Test
    fun `with reduce motion the heart does not scale`() {
        show(reduceMotion = true)

        val (early, late) = heartWidths()

        assertThat(early).isEqualTo(late)
    }

    @Test
    fun `a heart still showing goes when the next track comes`() {
        show()
        compose.mainClock.autoAdvance = false
        doubleTapArt()
        compose.mainClock.advanceTimeBy(100)

        timelineIndex = 3
        compose.mainClock.advanceTimeBy(100)

        assertHearts(0)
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
        assertHearts(1)
        assertThat(haptics).hasSize(1)
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land-xhdpi")
    fun `a double-tap favorites in phone landscape`() = assertDoubleTapFavorites()

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-xhdpi")
    fun `a double-tap favorites with two panes`() = assertDoubleTapFavorites()

    @Test
    @Config(qualifiers = "w700dp-h840dp-port-xhdpi")
    fun `a double-tap favorites in tabletop posture`() =
        assertDoubleTapFavorites(Posture.Tabletop(hingeTop = 420.dp, hingeBottom = 420.dp))

    private fun assertDoubleTapFavorites(posture: Posture = Posture.Flat) {
        show(posture = posture)
        val before = visiblePanels

        doubleTapArt()
        compose.waitForIdle()

        assertThat(favorites).isEqualTo(1)
        assertThat(visiblePanels).isEqualTo(before)
    }

    private fun doubleTapArt() {
        compose.onNodeWithTag(NOW_PLAYING_ART_TAG).performTouchInput { doubleClick() }
    }

    private fun assertHearts(count: Int) {
        assertThat(compose.onAllNodesWithTag(FAVORITE_HEART_TAG).fetchSemanticsNodes()).hasSize(count)
    }

    /** How wide the heart is drawn just after a double-tap, and once it is fully in. */
    private fun heartWidths(): Pair<Float, Float> {
        compose.mainClock.autoAdvance = false
        doubleTapArt()
        compose.mainClock.advanceTimeBy(48)
        val early = heartWidth()
        compose.mainClock.advanceTimeBy(250)
        return early to heartWidth()
    }

    private fun heartWidth() = compose.onNodeWithTag(FAVORITE_HEART_TAG).fetchSemanticsNode().boundsInRoot.width

    private fun show(isStarred: Boolean = false, reduceMotion: Boolean = false, posture: Posture = Posture.Flat) {
        val actions = NowPlayingActions(
            onCollapse = {}, onPlayPause = {}, onPrevious = {}, onNext = {}, onSkipTo = { skips += it }, onSeek = {},
            onCycleRepeat = {}, onToggleFavorite = {}, onFavorite = { favorites++ }, onStartSleepTimer = {},
            onCancelSleepTimer = {}, onExtendSleepTimer = {}, onSetSpeed = {}, onInstantMix = {}, onAlbumClick = {},
            onArtistClick = {
            }, onSourceClick = {}, onAddToPlaylist = {}, onVisiblePanelsChange = { visiblePanels = it },
            onRetryLyrics = {
            }, onStepLyricsSize = {}, onRetryRelated = {}, onPlayRelated = {}, onPlayNext = {}, onAddToQueue = {},
            onSaveQueueAsPlaylist = {}, onClearQueue = {},
        )
        val haptic = object : HapticFeedback {
            override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                haptics += hapticFeedbackType
            }
        }
        compose.setContent {
            SegueTheme(SegueThemeConfig(reduceMotion = reduceMotion)) {
                CompositionLocalProvider(LocalHapticFeedback provides haptic) {
                    NowPlayingScreen(
                        state = PreviewState.copy(
                            track = PreviewState.track?.copy(isStarred = isStarred, timelineIndex = timelineIndex),
                            next = AdjacentArt(coverArtId = null, timelineIndex = timelineIndex + 1),
                        ),
                        positionMillis = { 0L },
                        lyrics = LyricsUiState.Loading,
                        activeLyricLine = { -1 },
                        related = RelatedUiState.Loading,
                        actions = actions,
                        queueContent = {},
                        posture = posture,
                    )
                }
            }
        }
        compose.waitForIdle()
    }
}
