package com.quantumff.segue.core.designsystem.advanced

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.component.SegueSwitch
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.theme.SegueAlpha
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing

/**
 * The legacy authentication switch. The whole row toggles it, so screen readers read the title and
 * the warning with the switch. An [insecureAddress] (`http://`) gets the stronger warning.
 */
@Composable
internal fun LegacyAuthSetting(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    insecureAddress: Boolean,
    enabled: Boolean,
    inCard: Boolean,
    modifier: Modifier = Modifier,
) {
    val alpha = if (enabled) 1f else SegueAlpha.DISABLED
    val warningColor = with(MaterialTheme.colorScheme) { if (insecureAddress) error else onSurfaceVariant }
    AdvancedRow(
        title = stringResource(R.string.ds_legacy_auth_title),
        icon = SegueIcons.Account,
        inCard = inCard,
        enabled = enabled,
        modifier = modifier.toggleable(
            value = checked,
            enabled = enabled,
            role = Role.Switch,
            onValueChange = onCheckedChange,
        ),
        trailing = { SegueSwitch(checked = checked, onCheckedChange = null, enabled = enabled) },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(SegueSpacing.sm)) {
            if (insecureAddress) {
                Icon(
                    imageVector = SegueIcons.Error,
                    contentDescription = null,
                    tint = warningColor.copy(alpha = alpha),
                    modifier = Modifier.size(SegueSizes.iconSmall),
                )
            }
            Text(
                text = stringResource(
                    if (insecureAddress) R.string.ds_legacy_auth_warning_http else R.string.ds_legacy_auth_warning,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = warningColor.copy(alpha = alpha),
            )
        }
    }
}
