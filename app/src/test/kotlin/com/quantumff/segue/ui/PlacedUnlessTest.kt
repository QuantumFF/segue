package com.quantumff.segue.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class PlacedUnlessTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun `hidden content draws nothing, and comes back without recomposing`() {
        var hidden by mutableStateOf(false)
        var compositions = 0
        compose.setContent {
            compositions++
            Text("Shell", Modifier.placedUnless { hidden })
        }
        compose.onNodeWithText("Shell").assertIsDisplayed()

        hidden = true
        compose.onNodeWithText("Shell").assertIsNotDisplayed()

        hidden = false
        compose.onNodeWithText("Shell").assertIsDisplayed()
        assertThat(compositions).isEqualTo(1)
    }
}
