package com.quantumff.segue.core.designsystem.advanced

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.component.SegueSwitch
import com.quantumff.segue.core.designsystem.theme.SegueAlpha
import com.quantumff.segue.core.designsystem.theme.SegueSizes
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
) {
    val alpha = if (enabled) 1f else SegueAlpha.DISABLED
    Column(verticalArrangement = Arrangement.spacedBy(SegueSpacing.sm)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(SegueSpacing.lg),
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
                .heightIn(min = SegueSizes.touchTarget)
                .padding(vertical = SegueSpacing.xs),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SegueSpacing.xs)) {
                Text(
                    text = stringResource(R.string.ds_self_signed_title),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                )
                Text(
                    text = stringResource(R.string.ds_self_signed_explanation),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                )
            }
            SegueSwitch(checked = checked, onCheckedChange = null, enabled = enabled)
        }
        if (pinned != null) {
            Text(
                text = stringResource(R.string.ds_certificate_trusted),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                modifier = Modifier.semantics { heading() },
            )
            CertificateDetails(pinned)
            TextButton(onClick = onStopTrustingClick, enabled = enabled) {
                Text(stringResource(R.string.ds_certificate_stop_trusting))
            }
        }
    }
}
