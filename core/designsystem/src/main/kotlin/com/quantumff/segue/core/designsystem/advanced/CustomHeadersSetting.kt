package com.quantumff.segue.core.designsystem.advanced

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.quantumff.segue.core.designsystem.R
import com.quantumff.segue.core.designsystem.component.SegueIconButton
import com.quantumff.segue.core.designsystem.component.SegueTextButton
import com.quantumff.segue.core.designsystem.icon.SegueIcons
import com.quantumff.segue.core.designsystem.theme.SegueAlpha
import com.quantumff.segue.core.designsystem.theme.SegueShapes
import com.quantumff.segue.core.designsystem.theme.SegueSizes
import com.quantumff.segue.core.designsystem.theme.SegueSpacing
import com.quantumff.segue.core.designsystem.theme.SegueTheme
import com.quantumff.segue.core.model.CustomHeader
import com.quantumff.segue.core.model.HeaderNameError
import com.quantumff.segue.core.model.hasUnsendableValue
import com.quantumff.segue.core.model.nameError

/**
 * The custom headers list. Values are secrets: they are drawn and exposed to screen readers as
 * dots until revealed, the keyboard treats them as passwords, and nothing here is saved to
 * instance state.
 */
@Composable
internal fun CustomHeadersSetting(
    headers: List<CustomHeader>,
    onHeadersChange: (List<CustomHeader>) -> Unit,
    enabled: Boolean,
    inCard: Boolean,
    modifier: Modifier = Modifier,
) {
    val alpha = if (enabled) 1f else SegueAlpha.DISABLED
    // By position. Removing a row hides them all, so no value shows up in another row's place.
    var revealed by remember { mutableStateOf(emptySet<Int>()) }
    Column(modifier.fillMaxWidth()) {
        AdvancedRow(
            title = stringResource(R.string.ds_custom_headers_title),
            icon = SegueIcons.ListView,
            inCard = inCard,
            enabled = enabled,
        ) {
            Text(
                text = stringResource(R.string.ds_custom_headers_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
            )
        }
        Column(
            verticalArrangement = Arrangement.spacedBy(SegueSpacing.sm),
            // In a card the remove buttons bring their own space at the end.
            modifier = if (inCard) {
                Modifier.padding(start = SegueSpacing.lg, end = SegueSpacing.xs, bottom = SegueSpacing.xs)
            } else {
                Modifier
            },
        ) {
            headers.forEachIndexed { index, header ->
                HeaderRow(
                    header = header,
                    position = index + 1,
                    revealed = index in revealed,
                    onRevealChange = { revealed = if (it) revealed + index else revealed - index },
                    onChange = { changed -> onHeadersChange(headers.toMutableList().also { it[index] = changed }) },
                    onRemove = {
                        revealed = emptySet()
                        onHeadersChange(headers.filterIndexed { other, _ -> other != index })
                    },
                    enabled = enabled,
                )
            }
            SegueTextButton(
                onClick = { onHeadersChange(headers + CustomHeader("", "")) },
                enabled = enabled,
                // Its own padding hangs outside, so the icon lines up with the text or icon above.
                modifier = Modifier.offset(x = -SegueSpacing.md),
            ) {
                Box(
                    modifier = Modifier.width(if (inCard) SegueSizes.icon else SegueSizes.iconSmall),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(SegueIcons.Plus, contentDescription = null, modifier = Modifier.size(SegueSizes.iconSmall))
                }
                Spacer(Modifier.width(if (inCard) SegueSpacing.lg else SegueSpacing.sm))
                Text(stringResource(R.string.ds_custom_headers_add))
            }
        }
    }
}

/** A name field over a value field, with the button that removes both beside them. */
@Composable
private fun HeaderRow(
    header: CustomHeader,
    position: Int,
    revealed: Boolean,
    onRevealChange: (Boolean) -> Unit,
    onChange: (CustomHeader) -> Unit,
    onRemove: () -> Unit,
    enabled: Boolean,
) {
    // What the row's buttons call it, so a screen reader can tell the rows apart.
    val label = header.name.ifBlank { position.toString() }
    // A row not filled in yet isn't wrong.
    val nameError = header.nameError.takeUnless { header.name.isBlank() && header.value.isEmpty() }
    val valueError = header.hasUnsendableValue
    val colors = OutlinedTextFieldDefaults.colors(focusedLabelColor = SegueTheme.accentText)
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(SegueSpacing.xs)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SegueSpacing.xs)) {
            OutlinedTextField(
                value = header.name,
                onValueChange = { onChange(header.copy(name = it)) },
                label = { Text(stringResource(R.string.ds_custom_headers_name)) },
                isError = nameError != null,
                supportingText = nameError?.let { { Text(stringResource(it.message)) } },
                enabled = enabled,
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Next,
                ),
                shape = SegueShapes.sm,
                colors = colors,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = header.value,
                onValueChange = { onChange(header.copy(value = it)) },
                label = { Text(stringResource(R.string.ds_custom_headers_value)) },
                isError = valueError,
                supportingText = if (valueError) {
                    { Text(stringResource(R.string.ds_custom_headers_error_value)) }
                } else {
                    null
                },
                enabled = enabled,
                singleLine = true,
                visualTransformation = if (revealed) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Password,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Done,
                ),
                trailingIcon = {
                    SegueIconButton(
                        icon = if (revealed) SegueIcons.Hidden else SegueIcons.Visible,
                        contentDescription = stringResource(
                            if (revealed) {
                                R.string.ds_custom_headers_hide_value
                            } else {
                                R.string.ds_custom_headers_show_value
                            },
                            label,
                        ),
                        onClick = { onRevealChange(!revealed) },
                        enabled = enabled,
                    )
                },
                shape = SegueShapes.sm,
                colors = colors,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        SegueIconButton(
            icon = SegueIcons.Remove,
            contentDescription = stringResource(R.string.ds_custom_headers_remove, label),
            onClick = onRemove,
            enabled = enabled,
        )
    }
}

private val HeaderNameError.message: Int
    get() = when (this) {
        HeaderNameError.Missing -> R.string.ds_custom_headers_error_missing_name
        HeaderNameError.Invalid -> R.string.ds_custom_headers_error_invalid_name
        HeaderNameError.Reserved -> R.string.ds_custom_headers_error_reserved_name
    }
