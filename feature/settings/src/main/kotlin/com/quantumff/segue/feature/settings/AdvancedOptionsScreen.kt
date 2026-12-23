package com.quantumff.segue.feature.settings

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.quantumff.segue.core.designsystem.advanced.AdvancedOptionsEditor
import com.quantumff.segue.core.designsystem.component.LocalShellContentPadding
import com.quantumff.segue.core.designsystem.component.SegueTextButton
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
    val title = stringResource(R.string.feature_settings_advanced)
    val scroll = rememberScrollState()
    var titleHeight by remember { mutableIntStateOf(0) }
    val titleScrolledAway by remember { derivedStateOf { titleHeight in 1..scroll.value } }
    Column(modifier.fillMaxSize().imePadding()) {
        SubScreenTopBar(title = title, onBackClick = onBackClick, titleVisible = titleScrolledAway)
        // Not a lazy list, which would drop a header field being typed in once it scrolls away.
        SettingsColumn(
            Modifier
                .verticalScroll(scroll)
                .padding(bottom = bottom + SegueSpacing.lg),
        ) {
            SettingsTitle(title, Modifier.onSizeChanged { titleHeight = it.height })
            Column(Modifier.padding(vertical = SegueSpacing.lg)) {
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
            SettingsCard {
                AdvancedOptionsEditor(
                    options = editor.options,
                    onOptionsChange = onOptionsChange,
                    serverAddress = editor.server.baseUrl,
                    trustSelfSigned = editor.trustSelfSigned,
                    onTrustSelfSignedChange = onTrustSelfSignedChange,
                    enabled = !editor.checking,
                    inCard = true,
                )
            }
            Spacer(Modifier.height(SegueSpacing.lg))
            // Above the button, where the user is looking after pressing it.
            editor.error?.let { error ->
                Column(Modifier.padding(bottom = SegueSpacing.md)) {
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
                        SegueTextButton(onClick = onReviewCertificateClick) {
                            Text(stringResource(R.string.feature_settings_advanced_review_certificate))
                        }
                    }
                }
            }
            SaveButton(editor, onSaveClick)
        }
    }
}

/** With nothing to save yet it is an outline whose label still reads, as in a playlist's edit mode. */
@Composable
private fun SaveButton(editor: AdvancedEditor, onClick: () -> Unit) {
    val nothingToSave = !editor.hasChanges && !editor.checking
    Button(
        onClick = onClick,
        enabled = editor.hasChanges && !editor.checking,
        shape = SegueShapes.full,
        colors = if (nothingToSave) {
            ButtonDefaults.buttonColors(
                disabledContainerColor = Color.Transparent,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            ButtonDefaults.buttonColors()
        },
        border = if (nothingToSave) BorderStroke(SegueSizes.hairline, MaterialTheme.colorScheme.outline) else null,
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
