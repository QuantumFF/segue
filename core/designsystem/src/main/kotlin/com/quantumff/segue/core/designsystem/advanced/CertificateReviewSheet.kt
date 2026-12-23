package com.quantumff.segue.core.designsystem.advanced

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.component.SegueTextButton
import com.quantumff.segue.core.designsystem.component.SheetDragHandle
import com.quantumff.segue.core.designsystem.preview.PreviewSegueThemes
import com.quantumff.segue.core.designsystem.preview.SeguePreview
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.model.PinnedCertificate
import java.text.DateFormat
import java.util.Date
import java.util.Locale

/**
 * A refused certificate, for the user to check before trusting it (DESIGN.md §4.11). [changed]
 * means another one had been trusted for this server. Only the trust button reports
 * [onTrustClick]; Cancel, Back, a swipe down and the scrim report [onDismissRequest].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CertificateReviewSheet(
    certificate: PinnedCertificate,
    changed: Boolean,
    onTrustClick: () -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = SegueShapes.sheetTop,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = SegueSizes.noElevation,
        dragHandle = { SheetDragHandle() },
        modifier = modifier,
    ) {
        CertificateReviewContent(
            certificate = certificate,
            changed = changed,
            onTrustClick = onTrustClick,
            onCancelClick = onDismissRequest,
            modifier = Modifier.navigationBarsPadding(),
        )
    }
}

@Composable
private fun CertificateReviewContent(
    certificate: PinnedCertificate,
    changed: Boolean,
    onTrustClick: () -> Unit,
    onCancelClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(SegueSpacing.md),
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = SegueSpacing.lg)
            .padding(bottom = SegueSpacing.sm),
    ) {
        Text(
            text = stringResource(
                if (changed) R.string.ds_certificate_changed_title else R.string.ds_certificate_title,
            ),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = stringResource(
                if (changed) R.string.ds_certificate_changed_message else R.string.ds_certificate_message,
            ),
            style = MaterialTheme.typography.bodyMedium,
            color = with(MaterialTheme.colorScheme) { if (changed) error else onSurfaceVariant },
        )
        CertificateDetails(certificate)
        Button(
            onClick = onTrustClick,
            shape = SegueShapes.full,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = SegueSizes.touchTarget),
        ) {
            Text(stringResource(R.string.ds_certificate_trust))
        }
        SegueTextButton(
            onClick = onCancelClick,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = SegueSizes.touchTarget),
        ) {
            Text(stringResource(R.string.ds_certificate_cancel))
        }
    }
}

/** What identifies a certificate, selectable to copy a value and compare it elsewhere. */
@Composable
internal fun CertificateDetails(certificate: PinnedCertificate) {
    val locale = LocalConfiguration.current.locales[0]
    val expires = remember(certificate, locale) {
        DateFormat.getDateInstance(DateFormat.LONG, locale).format(Date(certificate.expiresAtEpochMillis))
    }
    val fingerprint = remember(certificate) {
        certificate.certificateSha256.uppercase(Locale.ROOT).chunked(2).joinToString(":")
    }
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(SegueSpacing.md)) {
            Detail(stringResource(R.string.ds_certificate_subject), certificate.subject)
            Detail(stringResource(R.string.ds_certificate_issuer), certificate.issuer)
            Detail(stringResource(R.string.ds_certificate_expires), expires)
            Detail(stringResource(R.string.ds_certificate_fingerprint), fingerprint, FontFamily.Monospace)
        }
    }
}

/** A label and its value, read together by screen readers. */
@Composable
private fun Detail(label: String, value: String, fontFamily: FontFamily? = null) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = fontFamily,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@PreviewSegueThemes
@Composable
private fun CertificateReviewPreview() {
    SeguePreview {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            CertificateReviewContent(
                certificate = PinnedCertificate(
                    publicKeySha256 = "",
                    subject = "CN=music.home",
                    issuer = "CN=music.home",
                    expiresAtEpochMillis = 1_805_112_000_000,
                    certificateSha256 = "a1b2c3d4".repeat(8),
                ),
                changed = false,
                onTrustClick = {},
                onCancelClick = {},
            )
        }
    }
}
