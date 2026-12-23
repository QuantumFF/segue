package com.quantumff.segue.core.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A hero page whose hero folds to the title bar, as a playlist's does in edit mode, keeps its place. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w411dp-h914dp-xhdpi")
class HeroFoldTest {
    @get:Rule
    val compose = createComposeRule()

    private val list = LazyListState()
    private var showHero by mutableStateOf(true)

    @Test
    fun `folding puts the list right under the bar, and coming back restores the place`() {
        show()
        scrollTo(0, 40)
        val before = top(0)

        showHero = false
        assertThat(top(0)).isEqualTo(SegueSizes.topBar)

        showHero = true
        assertThat(top(0)).isEqualTo(before)
    }

    @Test
    fun `rows past the hero don't move either way`() {
        show()
        scrollTo(10, 30)
        val before = top(12)

        showHero = false
        assertThat(top(12)).isEqualTo(before)
        showHero = true
        assertThat(top(12)).isEqualTo(before)
    }

    @Test
    fun `back at the top after folding further down, the first row stays under the bar`() {
        show()
        scrollTo(10, 0)
        showHero = false
        scrollTo(0, 0)
        assertThat(top(0)).isEqualTo(SegueSizes.topBar)

        showHero = true

        assertThat(top(0)).isEqualTo(SegueSizes.topBar)
    }

    private fun top(row: Int) = compose.onNodeWithText("row $row").getUnclippedBoundsInRoot().top

    private fun scrollTo(index: Int, offset: Int) {
        compose.waitForIdle()
        compose.runOnUiThread { runBlocking { list.scrollToItem(index, offset) } }
    }

    private fun show() = compose.setContent {
        SegueTheme {
            HeroDetailLayout(
                hero = HeroHeaderState("Playlist", "Cedar Explore", null, "59 songs", null),
                onBackClick = {},
                listState = list,
                showHero = showHero,
            ) {
                items(ROWS, key = { it }) { Box(Modifier.fillMaxWidth().height(56.dp)) { Text("row $it") } }
            }
        }
    }

    private companion object {
        const val ROWS = 40
    }
}
