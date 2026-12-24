package com.quantumff.segue.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.window.core.layout.WindowSizeClass
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.R
import com.quantumff.segue.core.data.snackbar.SnackbarAction
import com.quantumff.segue.core.data.snackbar.SnackbarText
import com.quantumff.segue.core.data.snackbar.Snackbars
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.PlaybackError
import com.quantumff.segue.core.model.PlaybackErrorKind
import com.quantumff.segue.core.model.RemoteQueueOffer
import com.quantumff.segue.feature.queue.QueueRemovals
import com.quantumff.segue.navigation.TopLevelDestination
import com.quantumff.segue.playback.ShellPlayerState
import kotlinx.coroutines.launch
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The shell without Hilt: feature screens are still stateless placeholders. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SegueAppShellTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val snackbars = Snackbars()

    private val volumeChanges = mutableListOf<Float>()

    private fun setShell(layout: ShellLayout, player: ShellPlayerState = testPlayer) {
        compose.setContent {
            SegueTheme {
                val appState = rememberSegueAppState(shellLayout = layout)
                TestShell(appState, player, snackbars, onVolumeChange = { volumeChanges += it })
            }
        }
    }

    /** "Nothing to play", the text of a play intent that queued nothing. */
    private val nothingToPlay = SnackbarText.of(R.string.player_nothing_to_play)

    /** The snackbar showing [text], as a screen reader finds it: announced as a live region. */
    private fun announced(text: String): SemanticsNodeInteraction = compose.onNode(
        hasAnyAncestor(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)) and hasText(text),
    )

    private fun tab(label: String): SemanticsNodeInteraction = compose.onNode(hasText(label) and hasClickAction())

    private fun assertShown(text: String) {
        compose.onAllNodes(hasText(text)).onFirst().assertExists()
    }

    @Test
    fun `each tab keeps its own back stack, Home included`() {
        setShell(ShellLayout.Compact)

        compose.onNodeWithText("Open a sample album").performClick()
        assertShown("Album sample-album")

        tab("Library").performClick()
        compose.onNodeWithText("Open a sample artist").performClick()
        assertShown("Artist sample-artist")

        tab("Home").performClick()
        assertShown("Album sample-album")

        tab("Library").performClick()
        assertShown("Artist sample-artist")
    }

    /** The tabs that were told they were re-selected at their root, in order. */
    private val reselected = mutableListOf<TopLevelDestination>()

    private fun setShellRecordingReselections() {
        compose.setContent {
            SegueTheme {
                val appState = rememberSegueAppState(shellLayout = layout)
                LaunchedEffect(Unit) {
                    TopLevelDestination.entries.forEach { tab ->
                        launch { appState.reselections(tab).collect { reselected += tab } }
                    }
                }
                TestShell(appState, snackbars = snackbars)
            }
        }
    }

    private var layout by mutableStateOf(ShellLayout.Compact)

    private fun assertReselected(vararg tabs: TopLevelDestination) {
        compose.runOnIdle { assertThat(reselected).containsExactly(*tabs).inOrder() }
    }

    @Test
    fun `tapping the current tab at its root in the bar reports it for that tab only`() {
        setShellRecordingReselections()

        tab("Home").performClick()
        assertReselected(TopLevelDestination.Home)

        tab("Library").performClick()
        assertReselected(TopLevelDestination.Home)

        tab("Library").performClick()
        assertReselected(TopLevelDestination.Home, TopLevelDestination.Library)
    }

    @Test
    fun `tapping the current tab away from its root only returns to the root, and a second tap reports it`() {
        setShellRecordingReselections()
        compose.onNodeWithText("Open a sample album").performClick()

        tab("Home").performClick()
        compose.onNodeWithText("Open a sample album").assertExists()
        assertReselected()

        tab("Home").performClick()
        assertReselected(TopLevelDestination.Home)
    }

    @Test
    fun `a screen keeps hearing its tab's taps after the layout changes`() {
        setShellRecordingReselections()
        compose.runOnIdle { layout = ShellLayout.Expanded }

        tab("Home").performClick()

        assertReselected(TopLevelDestination.Home)
    }

    @Test
    fun `back at another tab's root goes to Home`() {
        setShell(ShellLayout.Compact)

        tab("Library").performClick()
        compose.onNodeWithText("Open a sample artist").assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }

        compose.onNodeWithText("Open a sample album").assertExists()
    }

    @Test
    fun `Home's See all on playlists opens the Library and asks for the Playlists tab`() {
        setShell(ShellLayout.Compact)

        compose.onNodeWithText("See all playlists").performClick()

        compose.onNodeWithText("Library asked to show Playlists").assertExists()
        tab("Library").assertIsSelected()
    }

    @Test
    fun `Home's See all on genres opens the Library at its root and asks for the Genres tab`() {
        setShell(ShellLayout.Compact)
        tab("Library").performClick()
        compose.onNodeWithText("Open a sample artist").performClick()
        tab("Home").performClick()

        compose.onNodeWithText("See all genres").performClick()

        compose.onNodeWithText("Open a sample artist").assertExists()
        compose.onNodeWithText("Library asked to show Genres").assertExists()
        tab("Library").assertIsSelected()
    }

    private fun searchField(): SemanticsNodeInteraction = compose.onNode(hasSetTextAction())

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    }

    @Test
    fun `every switch to Search with an empty query focuses the field`() {
        setShell(ShellLayout.Compact)

        tab("Search").performClick()
        searchField().assertIsFocused()

        tab("Home").performClick()
        tab("Search").performClick()
        searchField().assertIsFocused()
    }

    @Test
    fun `back to Search leaves the field unfocused after a switch landed on the screen above it`() {
        setShell(ShellLayout.Compact)
        tab("Search").performClick()
        compose.onNodeWithText("Open a sample album from Search").performClick()
        tab("Home").performClick()
        tab("Search").performClick()
        assertShown("Album sample-album")

        back()

        searchField().assertIsNotFocused()
    }

    @Test
    fun `reselecting Search from a screen opened in it leaves the field unfocused, and a second tap focuses it`() {
        setShell(ShellLayout.Compact)
        tab("Search").performClick()
        compose.onNodeWithText("Open a sample album from Search").performClick()

        tab("Search").performClick()

        searchField().assertIsNotFocused()

        tab("Search").performClick()

        searchField().assertIsFocused()
    }

    @Test
    @Config(qualifiers = "w1000dp-h640dp")
    fun `the player bar's volume slider is labelled and sets the volume`() {
        setShell(ShellLayout.Expanded)

        compose.onNode(hasContentDescription("Volume"))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0.4f) }

        assertThat(volumeChanges.last()).isWithin(0.01f).of(0.4f)
    }

    @Test
    fun `a phone in landscape gets the rail and mini player, whatever its width`() {
        fun layoutOf(width: Int, height: Int) = WindowSizeClass(width, height).toShellLayout()

        assertThat(layoutOf(915, 411)).isEqualTo(ShellLayout.Medium)
        assertThat(layoutOf(915, 479)).isEqualTo(ShellLayout.Medium)
        assertThat(layoutOf(915, 480)).isEqualTo(ShellLayout.Expanded)
        assertThat(layoutOf(700, 411)).isEqualTo(ShellLayout.Medium)
        assertThat(layoutOf(411, 915)).isEqualTo(ShellLayout.Compact)
    }

    @Test
    fun `now playing hides the navigation chrome`() {
        setShell(ShellLayout.Compact)

        compose.onNodeWithText(TEST_TRACK).performClick()

        compose.onNodeWithText("Now playing").assertExists()
        tab("Search").assertDoesNotExist()
        compose.onNodeWithText(TEST_TRACK).assertDoesNotExist()
    }

    @Test
    fun `a playback error is announced over Now Playing, Now Playing's one host`() {
        val error = PlaybackError("s1", "Nude", PlaybackErrorKind.Network)
        setShell(ShellLayout.Compact, player = testPlayer.copy(playbackError = error))
        compose.onNodeWithText(TEST_TRACK).performClick()

        compose.onNodeWithText("Now playing").assertExists()
        compose.onAllNodes(
            hasAnyAncestor(SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)) and hasText("Retry"),
        )
            .assertCountEquals(1)
    }

    @Test
    fun `a message counts as shown once it has timed out`() {
        setShell(ShellLayout.Compact)
        compose.mainClock.autoAdvance = false

        snackbars.post(nothingToPlay)
        compose.mainClock.advanceTimeBy(SHORT_SNACKBAR_MILLIS / 2)
        assertThat(snackbars.current.value).isNotNull()

        compose.mainClock.advanceTimeBy(SHORT_SNACKBAR_MILLIS)
        assertThat(snackbars.current.value).isNull()
    }

    @Test
    fun `a message its poster takes back goes down at once`() {
        setShell(ShellLayout.Compact)
        val message = snackbars.post(nothingToPlay, SnackbarAction.undo {})
        announced("Nothing to play").assertExists()

        snackbars.onDismiss(message)

        announced("Nothing to play").assertDoesNotExist()
    }

    @Test
    fun `a queue removal's Undo outlives a panel change and collapsing Now Playing`() {
        var undone = false
        val removals = QueueRemovals(snackbars)
        compose.setContent {
            SegueTheme {
                val appState = rememberSegueAppState(shellLayout = ShellLayout.Compact)
                TestShell(appState, snackbars = snackbars, nowPlaying = {
                    PanelledNowPlaying(appState, onRemove = { removals.offerUndo("Nude") { undone = true } })
                })
            }
        }
        compose.onNodeWithText(TEST_TRACK).performClick()

        compose.onNodeWithText("Remove Nude").performClick()
        compose.onNodeWithText("Lyrics panel").performClick()
        compose.onNodeWithText("Remove Nude").assertDoesNotExist()
        announced("Removed Nude").assertExists()

        compose.onNodeWithText("Collapse").performClick()
        compose.onNodeWithText(TEST_TRACK).assertExists()
        announced("Removed Nude").assertExists()

        compose.onNodeWithText("Undo").performClick()
        compose.waitForIdle()
        assertThat(undone).isTrue()
    }

    private val offer = RemoteQueueOffer("Feishin", trackCount = 12, currentTitle = "Nude")

    @Test
    fun `a remote queue offer docks a continue bar above the mini player on any screen`() {
        setShell(ShellLayout.Compact, player = testPlayer.copy(remoteOffer = offer))

        assertShown("Continue from Feishin")
        compose.onNodeWithText(TEST_TRACK).assertExists()
        compose.onNodeWithText("Open a sample album").performClick()
        assertShown("Continue from Feishin")
    }

    @Test
    fun `with an empty queue the continue bar replaces the mini player`() {
        setShell(ShellLayout.Medium, player = ShellPlayerState(remoteOffer = offer))

        assertShown("Continue from Feishin")
        compose.onNodeWithText(TEST_TRACK).assertDoesNotExist()
    }

    private fun setExpandedShellShowingStart() {
        compose.setContent {
            SegueTheme {
                val appState = rememberSegueAppState(shellLayout = ShellLayout.Expanded)
                TestShell(appState, snackbars = snackbars, nowPlaying = { StartShowingNowPlaying(appState) })
            }
        }
    }

    @Test
    @Config(qualifiers = EXPANDED_WINDOW)
    fun `the player bar's Lyrics opens Now Playing on the Lyrics panel`() {
        setExpandedShellShowingStart()

        compose.onNodeWithContentDescription("Lyrics").performClick()

        compose.onNodeWithText("Now playing on Lyrics, menu closed").assertExists()
    }

    @Test
    @Config(qualifiers = EXPANDED_WINDOW)
    fun `the player bar's track opens Now Playing as before, even after Lyrics did`() {
        setExpandedShellShowingStart()
        compose.onNodeWithContentDescription("Lyrics").performClick()
        compose.onNodeWithText("Collapse").performClick()

        compose.onNodeWithText(TEST_TRACK).performClick()

        compose.onNodeWithText("Now playing on no panel, menu closed").assertExists()
    }
}

/** Wide enough for the whole player bar, ⋮ included. */
private const val EXPANDED_WINDOW = "w1280dp-h800dp-land"

/** A stand-in Now Playing that says which panel and menu it opened with. */
@Composable
private fun StartShowingNowPlaying(appState: SegueAppState) {
    if (!appState.isNowPlayingOpen) return
    val start = appState.nowPlayingStart
    val menu = if (start.openMenu) "open" else "closed"
    Column {
        Text("Now playing on ${start.panel ?: "no panel"}, menu $menu")
        TextButton(onClick = appState::closeNowPlaying) { Text("Collapse") }
    }
}

/**
 * A stand-in Now Playing with a Queue and a Lyrics panel, composing only the one shown, as the
 * phone layout does. The Queue panel's one row removes "Nude" through [onRemove].
 */
@Composable
private fun PanelledNowPlaying(appState: SegueAppState, onRemove: () -> Unit) {
    if (!appState.isNowPlayingOpen) return
    var lyrics by remember { mutableStateOf(false) }
    Column {
        Text("Now playing")
        TextButton(onClick = { lyrics = true }) { Text("Lyrics panel") }
        if (lyrics) Text("Lyrics") else TextButton(onClick = onRemove) { Text("Remove Nude") }
        TextButton(onClick = appState::closeNowPlaying) { Text("Collapse") }
    }
}

/** Material's short snackbar duration, without accessibility services asking for longer. */
private const val SHORT_SNACKBAR_MILLIS = 4_000L
