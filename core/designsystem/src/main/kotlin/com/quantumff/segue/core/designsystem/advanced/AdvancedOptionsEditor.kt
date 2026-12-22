package com.quantumff.segue.core.designsystem.advanced

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.model.AdvancedOptions
import kotlinx.collections.immutable.toImmutableList

/**
 * The settings of the Advanced section (DESIGN.md §4.11), for login and Settings › Servers. It adds
 * no horizontal padding: the caller places it.
 *
 * It holds no state. Each setting reads its part of [options] and reports a changed copy through
 * [onOptionsChange], and each lives in its own file with its own strings.
 *
 * [serverAddress] is the address as typed, which the warnings depend on.
 *
 * [trustSelfSigned] belongs to the screen, not to the account: it says to open the
 * [CertificateReviewSheet] by itself when a certificate is refused. When it turns off, the screen
 * must also drop [AdvancedOptions.pinnedCertificate].
 */
@Composable
fun AdvancedOptionsEditor(
    options: AdvancedOptions,
    onOptionsChange: (AdvancedOptions) -> Unit,
    serverAddress: String,
    trustSelfSigned: Boolean,
    onTrustSelfSignedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SegueSpacing.md)) {
        SelfSignedCertificateSetting(
            checked = trustSelfSigned,
            onCheckedChange = onTrustSelfSignedChange,
            pinned = options.pinnedCertificate,
            onStopTrustingClick = { onOptionsChange(options.copy(pinnedCertificate = null)) },
            enabled = enabled,
        )

        LegacyAuthSetting(
            checked = options.legacyAuth,
            onCheckedChange = { onOptionsChange(options.copy(legacyAuth = it)) },
            insecureAddress = serverAddress.trim().startsWith("http://", ignoreCase = true),
            enabled = enabled,
        )

        CustomHeadersSetting(
            headers = options.customHeaders,
            onHeadersChange = { onOptionsChange(options.copy(customHeaders = it.toImmutableList())) },
            enabled = enabled,
        )
    }
}
