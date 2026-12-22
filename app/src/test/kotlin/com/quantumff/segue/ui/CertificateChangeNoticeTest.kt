package com.quantumff.segue.ui

import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.data.repository.CertificateChange
import com.quantumff.segue.core.model.PinnedCertificate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CertificateChangeNoticeTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the notice names the server and Review leads to it`() {
        val reviewed = mutableListOf<String>()
        var announced = 0
        val change = CertificateChange("home", "Home", PinnedCertificate("key", "CN=a", "CN=a", 0, "cert"))
        compose.setContent {
            val hostState = remember { SnackbarHostState() }
            SnackbarHost(hostState)
            CertificateChangeNotice(change, hostState, onReview = { reviewed += it }, onAnnounce = { announced++ })
        }

        compose.onNodeWithText("The certificate for Home changed").assertExists()
        compose.onNodeWithText("Review").performClick()
        compose.waitForIdle()

        assertThat(reviewed).containsExactly("home")
        assertThat(announced).isEqualTo(1)
    }
}
