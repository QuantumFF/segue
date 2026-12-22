package com.quantumff.segue.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.quantumff.segue.core.designsystem.advanced.AdvancedOptionsEditor
import com.quantumff.segue.core.designsystem.component.LocalShellContentPadding
import com.quantumff.segue.core.designsystem.component.SubScreenTopBar
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.model.AdvancedOptions

/** A server's Advanced editor, in place of the Settings list (DESIGN.md §4.10). Stateless. */
@Composable
internal fun AdvancedOptionsScreen(
    editor: AdvancedEditor,
    onBackClick: () -> Unit,
    onOptionsChange: (AdvancedOptions) -> Unit,
    onTrustSelfSignedChange: (Boolean) -> Unit,
    onReviewCertificateClick: () -> Unit,
    onSaveClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bottom = LocalShellContentPadding.current.calculateBottomPadding()
    Column(modifier.fillMaxSize().imePadding()) {
        SubScreenTopBar(title = stringResource(R.string.feature_settings_advanced), onBackClick = onBackClick)
        Column(
            verticalArrangement = Arrangement.spacedBy(SegueSpacing.md),
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .widthIn(max = SegueSizes.loginMaxWidth)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SegueSpacing.lg)
                .padding(top = SegueSpacing.sm, bottom = bottom + SegueSpacing.lg),
        ) {
            Column {
                Text(
                    text = editor.server.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(
                        R.string.feature_settings_server_summary,
                        editor.server.username,
                        editor.server.baseUrl,
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AdvancedOptionsEditor(
                options = editor.options,
                onOptionsChange = onOptionsChange,
                serverAddress = editor.server.baseUrl,
                trustSelfSigned = editor.trustSelfSigned,
                onTrustSelfSignedChange = onTrustSelfSignedChange,
                enabled = !editor.checking,
            )
            Spacer(Modifier.height(SegueSpacing.xs))
            // Above the button, where the user is looking after pressing it.
            editor.error?.let { error ->
                Column {
                    // Each failed check shows it afresh, so the same error is announced again.
                    key(editor.failedAttempts) {
                        Text(
                            text = errorMessage(error, editor.errorDetail),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    if (editor.certificate != null) {
                        TextButton(onClick = onReviewCertificateClick) {
                            Text(stringResource(R.string.feature_settings_advanced_review_certificate))
                        }
                    }
                }
            }
            Button(
                onClick = onSaveClick,
                enabled = !editor.checking,
                shape = SegueShapes.full,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = SegueSizes.touchTarget),
            ) {
                if (editor.checking) {
                    CircularProgressIndicator(
                        strokeWidth = SegueSizes.spinnerStroke,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(SegueSizes.spinner),
                    )
                    Spacer(Modifier.width(SegueSpacing.sm))
                    Text(stringResource(R.string.feature_settings_advanced_checking))
                } else {
                    Text(stringResource(R.string.feature_settings_advanced_save))
                }
            }
        }
    }
}

@Composable
private fun errorMessage(error: AdvancedError, detail: String?): String {
    val base = stringResource(
        when (error) {
            AdvancedError.ServerNotFound -> R.string.feature_settings_advanced_error_not_found
            AdvancedError.Unreachable -> R.string.feature_settings_advanced_error_unreachable
            AdvancedError.Tls, AdvancedError.UntrustedCertificate -> R.string.feature_settings_advanced_error_tls
            AdvancedError.CertificateChanged -> R.string.feature_settings_advanced_error_certificate_changed
            AdvancedError.NotSubsonic -> R.string.feature_settings_advanced_error_not_subsonic
            AdvancedError.ServerError -> R.string.feature_settings_advanced_error_server
            AdvancedError.WrongCredentials -> R.string.feature_settings_advanced_error_credentials
            AdvancedError.TokenAuthUnsupported -> R.string.feature_settings_advanced_error_token_auth
            AdvancedError.InvalidHeaders -> R.string.feature_settings_advanced_error_headers
            AdvancedError.SignedOut -> R.string.feature_settings_advanced_error_signed_out
        },
    )
    return if (detail != null) "$base ($detail)" else base
}
