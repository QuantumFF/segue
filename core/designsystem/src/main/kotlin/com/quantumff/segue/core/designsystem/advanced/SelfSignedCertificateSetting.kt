package com.quantumff.segue.core.designsystem.advanced

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.component.SegueSwitch
import com.quantumff.segue.core.designsystem.component.SegueTextButton
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.theme.SegueAlpha
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.model.PinnedCertificate

/**
 * The "Trust self-signed certificate" switch, whose whole row toggles it, and below it the
 * [pinned] certificate with the button that drops it.
 */
@Composable
internal fun SelfSignedCertificateSetting(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    pinned: PinnedCertificate?,
    onStopTrustingClick: () -> Unit,
    enabled: Boolean,
    inCard: Boolean,
    modifier: Modifier = Modifier,
) {
    val alpha = if (enabled) 1f else SegueAlpha.DISABLED
    Column(modifier) {
        AdvancedRow(
            title = stringResource(R.string.ds_self_signed_title),
            icon = SegueIcons.Lock,
            inCard = inCard,
            enabled = enabled,
            modifier = Modifier.toggleable(
                value = checked,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
            trailing = { SegueSwitch(checked = checked, onCheckedChange = null, enabled = enabled) },
        ) {
            Text(
                text = stringResource(R.string.ds_self_signed_explanation),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
            )
        }
        if (pinned != null) {
            Column(
                verticalArrangement = Arrangement.spacedBy(SegueSpacing.sm),
                modifier = if (inCard) {
                    Modifier.padding(start = CardTextStart, end = SegueSpacing.lg, bottom = SegueSpacing.xs)
                } else {
                    Modifier.padding(top = SegueSpacing.sm)
                },
            ) {
                Text(
                    text = stringResource(R.string.ds_certificate_trusted),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                    modifier = Modifier.semantics { heading() },
                )
                CertificateDetails(pinned)
                SegueTextButton(
                    onClick = onStopTrustingClick,
                    enabled = enabled,
                    // Its own padding hangs outside, so its label lines up with the text above.
                    modifier = Modifier.offset(x = -SegueSpacing.md),
                ) {
                    Text(stringResource(R.string.ds_certificate_stop_trusting))
                }
            }
        }
    }
}
