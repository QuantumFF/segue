package com.quantumff.segue.feature.login

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantumff.segue.core.designsystem.advanced.AdvancedOptionsEditor
import com.quantumff.segue.core.designsystem.advanced.CertificateReviewSheet
import com.quantumff.segue.core.designsystem.component.SegueIconButton
import com.quantumff.segue.core.designsystem.component.SegueTextButton
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.AdvancedOptions
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.merge

/** Login / server setup (DESIGN.md §4.11). Calls [onSignedIn] once the user may enter the app. */
@Composable
fun LoginScreen(
    onBackClick: () -> Unit,
    onSignedIn: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: LoginViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val serverUrl = rememberTextFieldState()
    val username = rememberTextFieldState()
    val password = rememberTextFieldState()

    val currentOnSignedIn by rememberUpdatedState(onSignedIn)
    LaunchedEffect(uiState.step) {
        if (uiState.step == LoginStep.Finished) currentOnSignedIn()
    }
    // Editing any field clears the previous error.
    LaunchedEffect(serverUrl, username, password) {
        merge(
            snapshotFlow { serverUrl.text.toString() }.drop(1),
            snapshotFlow { username.text.toString() }.drop(1),
            snapshotFlow { password.text.toString() }.drop(1),
        ).collect { viewModel.clearError() }
    }

    LoginScreen(
        uiState = uiState,
        serverUrl = serverUrl,
        username = username,
        password = password,
        onConnectClick = {
            viewModel.connect(serverUrl.text.toString(), username.text.toString(), password.text.toString())
        },
        onBackClick = onBackClick,
        onAdvancedChange = viewModel::setAdvancedOptions,
        onTrustSelfSignedChange = viewModel::setTrustSelfSigned,
        onReviewCertificateClick = viewModel::reviewCertificate,
        modifier = modifier,
    )

    val certificate = uiState.certificate
    if (certificate != null && uiState.reviewingCertificate) {
        CertificateReviewSheet(
            certificate = certificate,
            changed = uiState.error == LoginError.CertificateChanged,
            onTrustClick = viewModel::trustCertificate,
            onDismissRequest = viewModel::dismissCertificate,
        )
    }
}

/** One centered column, max width 400, 24 padding. */
@Composable
fun LoginScreen(
    uiState: LoginUiState,
    serverUrl: TextFieldState,
    username: TextFieldState,
    password: TextFieldState,
    onConnectClick: () -> Unit,
    onBackClick: () -> Unit,
    onAdvancedChange: (AdvancedOptions) -> Unit,
    onTrustSelfSignedChange: (Boolean) -> Unit,
    onReviewCertificateClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .imePadding(),
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .widthIn(max = SegueSizes.loginMaxWidth)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(SegueSpacing.xl),
        ) {
            Text(
                text = stringResource(R.string.feature_login_wordmark),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(SegueSpacing.xs))
            Text(
                text = stringResource(R.string.feature_login_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(SegueSpacing.xl))
            LoginForm(
                uiState = uiState,
                serverUrl = serverUrl,
                username = username,
                password = password,
                onConnectClick = onConnectClick,
                onAdvancedChange = onAdvancedChange,
                onTrustSelfSignedChange = onTrustSelfSignedChange,
                onReviewCertificateClick = onReviewCertificateClick,
            )
        }
        if (uiState.canGoBack && uiState.step == LoginStep.Form) {
            SegueIconButton(
                icon = SegueIcons.Back,
                contentDescription = stringResource(R.string.feature_login_back),
                onClick = onBackClick,
                modifier = Modifier.padding(SegueSpacing.xs),
            )
        }
    }
}

/** Android has no standard autofill hint for a server address, so the field declares a plain "url" hint. */
private val ServerUrlContentType = ContentType("url")

@Composable
private fun LoginForm(
    uiState: LoginUiState,
    serverUrl: TextFieldState,
    username: TextFieldState,
    password: TextFieldState,
    onConnectClick: () -> Unit,
    onAdvancedChange: (AdvancedOptions) -> Unit,
    onTrustSelfSignedChange: (Boolean) -> Unit,
    onReviewCertificateClick: () -> Unit,
) {
    val checking = uiState.step == LoginStep.Checking
    val error = uiState.error
    val message = error?.let { errorMessage(it, uiState.errorDetail) }
    val focus = remember { LoginField.entries.associateWith { FocusRequester() } }
    // A failed attempt puts focus on the field to fix, again when it repeats the last error. Runs
    // after the composition that re-enables the fields.
    val attempt = uiState.failedAttempts
    LaunchedEffect(error, checking, attempt) {
        // The legacy authentication hint and the certificate errors take no focus: the keyboard
        // would cover what they point at. Nor does a header error, which has no one field: the
        // section opens instead.
        val takesNoFocus = error == LoginError.TokenAuthUnsupported || error?.field == LoginField.Advanced ||
            uiState.certificate != null
        if (error != null && !takesNoFocus && !checking) {
            focus.getValue(error.field).requestFocus()
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(SegueSpacing.md)) {
        Column {
            OutlinedTextField(
                state = serverUrl,
                label = { Text(stringResource(R.string.feature_login_server_url)) },
                placeholder = { Text(stringResource(R.string.feature_login_server_url_placeholder)) },
                isError = error?.field == LoginField.Url,
                supportingText = message?.takeIf { error?.field == LoginField.Url }?.let { { ErrorText(it, attempt) } },
                enabled = !checking,
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Next,
                    autoCorrectEnabled = false,
                ),
                shape = SegueShapes.sm,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus.getValue(LoginField.Url))
                    .semantics { contentType = ServerUrlContentType },
            )
            if (uiState.certificate != null) {
                SegueTextButton(onClick = onReviewCertificateClick) {
                    Text(stringResource(R.string.feature_login_review_certificate))
                }
            }
        }
        OutlinedTextField(
            state = username,
            label = { Text(stringResource(R.string.feature_login_username)) },
            isError = error?.field == LoginField.Username,
            supportingText = message?.takeIf {
                error?.field == LoginField.Username
            }?.let { { ErrorText(it, attempt) } },
            enabled = !checking,
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next, autoCorrectEnabled = false),
            shape = SegueShapes.sm,
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focus.getValue(LoginField.Username))
                .semantics { contentType = ContentType.Username },
        )
        PasswordField(
            state = password,
            enabled = !checking,
            errorMessage = message?.takeIf { error?.field == LoginField.Password },
            attempt = attempt,
            onDone = onConnectClick,
            modifier = Modifier.focusRequester(focus.getValue(LoginField.Password)),
        )
        AdvancedSection(
            options = uiState.advanced,
            onOptionsChange = onAdvancedChange,
            serverAddress = serverUrl.text.toString(),
            trustSelfSigned = uiState.trustSelfSigned,
            onTrustSelfSignedChange = onTrustSelfSignedChange,
            enabled = !checking,
            errorMessage = message?.takeIf { error?.field == LoginField.Advanced },
            attempt = attempt,
        )
        Spacer(Modifier.height(SegueSpacing.xs))
        Button(
            onClick = onConnectClick,
            enabled = !checking,
            shape = SegueShapes.full,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = SegueSizes.touchTarget),
        ) {
            if (checking) {
                CircularProgressIndicator(
                    strokeWidth = SegueSizes.spinnerStroke,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(SegueSizes.spinner),
                )
                Spacer(Modifier.width(SegueSpacing.sm))
                Text(stringResource(R.string.feature_login_checking))
            } else {
                Text(stringResource(R.string.feature_login_connect))
            }
        }
    }
}

/** The collapsed "Advanced" section. Its header tells screen readers whether it is open. */
@Composable
private fun AdvancedSection(
    options: AdvancedOptions,
    onOptionsChange: (AdvancedOptions) -> Unit,
    serverAddress: String,
    trustSelfSigned: Boolean,
    onTrustSelfSignedChange: (Boolean) -> Unit,
    enabled: Boolean,
    errorMessage: String?,
    attempt: Int,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    // Opens on each blocked attempt, so the error under the header's field is in view.
    LaunchedEffect(errorMessage != null, attempt) {
        if (errorMessage != null) expanded = true
    }
    val state = stringResource(
        if (expanded) R.string.feature_login_advanced_expanded else R.string.feature_login_advanced_collapsed,
    )
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { expanded = !expanded }
                .semantics { stateDescription = state }
                .heightIn(min = SegueSizes.touchTarget),
        ) {
            Text(
                text = stringResource(R.string.feature_login_advanced),
                style = MaterialTheme.typography.labelLarge,
                color = SegueTheme.accentText,
                modifier = Modifier.weight(1f),
            )
            Icon(
                imageVector = if (expanded) SegueIcons.ChevronDown else SegueIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(SegueSizes.iconSmall),
            )
        }
        if (errorMessage != null) {
            ProvideTextStyle(MaterialTheme.typography.bodySmall.copy(color = MaterialTheme.colorScheme.error)) {
                ErrorText(errorMessage, attempt)
            }
        }
        if (expanded) {
            AdvancedOptionsEditor(
                options = options,
                onOptionsChange = onOptionsChange,
                serverAddress = serverAddress,
                trustSelfSigned = trustSelfSigned,
                onTrustSelfSignedChange = onTrustSelfSignedChange,
                enabled = enabled,
            )
        }
    }
}

@Composable
private fun PasswordField(
    state: TextFieldState,
    enabled: Boolean,
    errorMessage: String?,
    attempt: Int,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var visible by rememberSaveable { mutableStateOf(false) }
    OutlinedSecureTextField(
        state = state,
        label = { Text(stringResource(R.string.feature_login_password)) },
        isError = errorMessage != null,
        supportingText = errorMessage?.let { { ErrorText(it, attempt) } },
        enabled = enabled,
        textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        onKeyboardAction = { onDone() },
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) SegueIcons.Hidden else SegueIcons.Visible,
                    contentDescription = stringResource(
                        if (visible) R.string.feature_login_hide_password else R.string.feature_login_show_password,
                    ),
                    modifier = Modifier.size(SegueSizes.iconSmall),
                )
            }
        },
        shape = SegueShapes.sm,
        modifier = modifier
            .fillMaxWidth()
            .semantics { contentType = ContentType.Password },
    )
}

/**
 * A field's error, announced by screen readers when it appears. Each failed [attempt] shows it
 * afresh, so the same error repeated is announced again.
 */
@Composable
private fun ErrorText(message: String, attempt: Int) {
    key(attempt) {
        Text(message, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

@Composable
private fun errorMessage(error: LoginError, detail: String?): String {
    val base = stringResource(
        when (error) {
            LoginError.MissingUrl -> R.string.feature_login_error_missing_url
            LoginError.MissingUsername -> R.string.feature_login_error_missing_username
            LoginError.InvalidUrl -> R.string.feature_login_error_invalid_url
            LoginError.ServerNotFound -> R.string.feature_login_error_not_found
            LoginError.Unreachable -> R.string.feature_login_error_unreachable
            LoginError.Tls, LoginError.UntrustedCertificate -> R.string.feature_login_error_tls
            LoginError.CertificateChanged -> R.string.feature_login_error_certificate_changed
            LoginError.NotSubsonic -> R.string.feature_login_error_not_subsonic
            LoginError.ServerError -> R.string.feature_login_error_server
            LoginError.WrongCredentials -> R.string.feature_login_error_credentials
            LoginError.TokenAuthUnsupported -> R.string.feature_login_error_token_auth
            LoginError.InvalidHeaders -> R.string.feature_login_error_headers
        },
    )
    return if (detail != null) "$base ($detail)" else base
}

@PreviewSegueThemes
@Composable
private fun LoginScreenPreview() {
    SeguePreview {
        LoginScreen(
            uiState = LoginUiState(error = LoginError.WrongCredentials),
            serverUrl = TextFieldState("demo.navidrome.org"),
            username = TextFieldState("demo"),
            password = TextFieldState("wrong"),
            onConnectClick = {},
            onBackClick = {},
            onAdvancedChange = {},
            onTrustSelfSignedChange = {},
            onReviewCertificateClick = {},
        )
    }
}
