package com.quantumff.segue.core.designsystem.advanced

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.google.common.truth.Truth.assertThat
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.PinnedCertificate
import java.util.TimeZone
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-rUS-w360dp-h640dp")
class CertificateReviewSheetTest {
    @get:Rule
    val compose = createComposeRule()

    private var trusted = 0
    private var dismissed = 0

    private val certificate = PinnedCertificate(
        publicKeySha256 = "0011",
        subject = "CN=music.local",
        issuer = "CN=Home Authority,O=Home",
        // 2027-03-15 12:00 UTC.
        expiresAtEpochMillis = 1_805_112_000_000,
        certificateSha256 = "a1b2c3d4e5f60718",
    )

    @Test
    fun `the sheet shows what identifies the certificate`() {
        setSheet(changed = false)

        compose.onNodeWithText("Certificate not trusted").assertExists()
        compose.onNodeWithText("CN=music.local").assertExists()
        compose.onNodeWithText("CN=Home Authority,O=Home").assertExists()
        compose.onNodeWithText("March 15, 2027").assertExists()
        // As `openssl x509 -fingerprint -sha256` prints it.
        compose.onNodeWithText("A1:B2:C3:D4:E5:F6:07:18").assertExists()
    }

    @Test
    fun `a changed certificate is called out`() {
        setSheet(changed = true)

        compose.onNodeWithText("Certificate changed").assertExists()
        compose.onNodeWithText("Certificate not trusted").assertDoesNotExist()
    }

    @Test
    fun `trusting is the only thing that reports trust`() {
        setSheet(changed = false)

        compose.onNodeWithText("Cancel").performScrollTo().performClick()
        compose.waitForIdle()
        assertThat(trusted to dismissed).isEqualTo(0 to 1)

        compose.onNodeWithText("Trust this certificate").performScrollTo().performClick()
        assertThat(trusted).isEqualTo(1)
    }

    private fun setSheet(changed: Boolean) {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        compose.setContent {
            SegueTheme {
                CertificateReviewSheet(
                    certificate = certificate,
                    changed = changed,
                    onTrustClick = { trusted++ },
                    onDismissRequest = { dismissed++ },
                )
            }
        }
    }
}
