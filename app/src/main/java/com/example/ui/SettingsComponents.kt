package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.example.R
import com.example.data.InstalledAppInfo
import com.example.data.PinSecurityManager
import com.example.ui.theme.GhTheme
import com.example.xray.ServerLatencyTester

@Composable
internal fun HyperOsGroupedCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = GhTheme.colors
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surface,
        tonalElevation = 0.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            content = content
        )
    }
}

@Composable
internal fun HyperOsSubSectionLabel(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = GhTheme.colors.textSecondary,
        modifier = modifier.padding(horizontal = 6.dp, vertical = 4.dp)
    )
}

@Composable
internal fun SectionHeaderRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    iconTint: Color = GhTheme.colors.greenPrimary
) {
    val colors = GhTheme.colors
    val cardShape = RoundedCornerShape(22.dp)
    Surface(
        shape = cardShape,
        color = colors.surface,
        tonalElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(cardShape)
            .clickable(onClick = onToggle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (expanded) iconTint.copy(alpha = 0.18f)
                        else colors.surfaceElevated
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (expanded) iconTint else colors.textSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textEmphasis,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = stringResource(
                        if (expanded) R.string.cd_collapse_section else R.string.cd_expand_section
                    ),
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
internal fun RadioOptionCard(
    title: String,
    description: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = GhTheme.colors
    val cardShape = RoundedCornerShape(18.dp)
    Surface(
        shape = cardShape,
        color = if (selected) colors.greenSubtle.copy(alpha = 0.65f) else colors.surface,
        tonalElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(cardShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                    ),
                    color = if (selected) colors.greenText else colors.textEmphasis
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
            }
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) colors.greenPrimary else colors.surfaceElevated
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = colors.onAccent,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun SwitchOptionCard(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    switchTag: String? = null
) {
    val colors = GhTheme.colors
    val cardShape = RoundedCornerShape(18.dp)
    Surface(
        shape = cardShape,
        color = colors.surface,
        tonalElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(cardShape)
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textEmphasis
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                modifier = if (switchTag != null) Modifier.testTag(switchTag) else Modifier,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colors.onAccent,
                    checkedTrackColor = colors.greenPrimary,
                    uncheckedThumbColor = colors.surface,
                    uncheckedTrackColor = colors.surfaceHover,
                    uncheckedBorderColor = Color.Transparent
                )
            )
        }
    }
}

@Composable
internal fun ExcludedCountryRow(
    countryCode: String,
    countryName: String,
    checked: Boolean,
    onToggle: () -> Unit
) {
    val colors = GhTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clickable(onClick = onToggle)
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .testTag("excluded_country_$countryCode"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = null,
            colors = CheckboxDefaults.colors(
                checkedColor = colors.greenPrimary,
                uncheckedColor = colors.textSecondary,
                checkmarkColor = colors.onAccent
            )
        )
        Text(
            text = countryName,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.textEmphasis,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Surface(
            shape = CircleShape,
            color = colors.surfaceElevated
        ) {
            Text(
                text = countryCode,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ConcurrentTestingCard(
    currentCount: Int,
    onSelectCount: (Int) -> Unit
) {
    val colors = GhTheme.colors
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.settings_testing_concurrency_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textEmphasis
                )
                Text(
                    text = stringResource(R.string.settings_testing_concurrency_desc),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textSecondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = colors.surfaceElevated
                ) {
                    IconButton(
                        onClick = {
                            if (currentCount > ServerLatencyTester.MIN_CONCURRENT_TESTS) {
                                onSelectCount(currentCount - 1)
                            }
                        },
                        enabled = currentCount > ServerLatencyTester.MIN_CONCURRENT_TESTS,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("concurrency_decrease_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Remove,
                            contentDescription = stringResource(R.string.cd_decrease_concurrency),
                            tint = if (currentCount > ServerLatencyTester.MIN_CONCURRENT_TESTS) {
                                colors.textEmphasis
                            } else {
                                colors.textSecondary.copy(alpha = 0.4f)
                            }
                        )
                    }
                }

                Text(
                    text = currentCount.toString(),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = colors.greenText,
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .testTag("concurrency_value_text")
                )

                Surface(
                    shape = CircleShape,
                    color = colors.surfaceElevated
                ) {
                    IconButton(
                        onClick = {
                            if (currentCount < ServerLatencyTester.MAX_CONCURRENT_TESTS) {
                                onSelectCount(currentCount + 1)
                            }
                        },
                        enabled = currentCount < ServerLatencyTester.MAX_CONCURRENT_TESTS,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("concurrency_increase_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = stringResource(R.string.cd_increase_concurrency),
                            tint = if (currentCount < ServerLatencyTester.MAX_CONCURRENT_TESTS) {
                                colors.textEmphasis
                            } else {
                                colors.textSecondary.copy(alpha = 0.4f)
                            }
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ServerLatencyTester.CONCURRENT_TEST_PRESETS.forEach { preset ->
                    val selected = currentCount == preset
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectCount(preset) },
                        modifier = Modifier.testTag("concurrency_preset_$preset"),
                        label = {
                            Text(
                                text = preset.toString(),
                                style = MaterialTheme.typography.labelLarge
                            )
                        },
                        shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.greenSubtle,
                            selectedLabelColor = colors.greenText,
                            containerColor = colors.surfaceElevated,
                            labelColor = colors.textPrimary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = Color.Transparent,
                            selectedBorderColor = Color.Transparent
                        )
                    )
                }
            }
        }
    }
}

@Composable
internal fun InstalledAppRow(
    app: InstalledAppInfo,
    checked: Boolean,
    onToggle: () -> Unit
) {
    val colors = GhTheme.colors
    val iconBitmap = remember(app.packageName, app.icon) {
        app.icon?.let { drawable ->
            runCatching { drawable.toBitmap(width = 72, height = 72).asImageBitmap() }.getOrNull()
        }
    }
    val rowShape = RoundedCornerShape(18.dp)

    Surface(
        shape = rowShape,
        color = if (checked) colors.greenSubtle.copy(alpha = 0.6f) else colors.surface,
        tonalElevation = 0.dp,
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(rowShape)
            .clickable(onClick = onToggle)
            .testTag("app_item_${app.packageName}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = null,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Android,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(36.dp)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = app.label,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textEmphasis,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = app.packageName,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Checkbox(
                checked = checked,
                onCheckedChange = null,
                colors = CheckboxDefaults.colors(
                    checkedColor = colors.greenPrimary,
                    uncheckedColor = colors.textSecondary,
                    checkmarkColor = colors.onAccent
                )
            )
        }
    }
}

@Composable
internal fun PinSetupOrChangeDialog(
    isChanging: Boolean,
    onDismiss: () -> Unit,
    onSave: (currentPin: String, newPin: String) -> Boolean
) {
    val colors = GhTheme.colors
    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var errorRes by remember { mutableStateOf<Int?>(null) }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.greenPrimary,
        unfocusedBorderColor = Color.Transparent,
        focusedContainerColor = colors.surfaceElevated,
        unfocusedContainerColor = colors.surfaceElevated,
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        containerColor = colors.surface,
        title = {
            Text(
                text = stringResource(
                    if (isChanging) R.string.pin_dialog_change_title else R.string.pin_dialog_set_title
                ),
                style = MaterialTheme.typography.titleLarge,
                color = colors.textEmphasis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isChanging) {
                    OutlinedTextField(
                        value = currentPin,
                        onValueChange = { input ->
                            currentPin = input.filter { it.isDigit() }.take(PinSecurityManager.MAX_PIN_LENGTH)
                            errorRes = null
                        },
                        label = { Text(text = stringResource(R.string.pin_field_current)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        colors = textFieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pin_current_input")
                    )
                }

                OutlinedTextField(
                    value = newPin,
                    onValueChange = { input ->
                        newPin = input.filter { it.isDigit() }.take(PinSecurityManager.MAX_PIN_LENGTH)
                        errorRes = null
                    },
                    label = { Text(text = stringResource(R.string.pin_field_new)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors = textFieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pin_new_input")
                )

                OutlinedTextField(
                    value = confirmPin,
                    onValueChange = { input ->
                        confirmPin = input.filter { it.isDigit() }.take(PinSecurityManager.MAX_PIN_LENGTH)
                        errorRes = null
                    },
                    label = { Text(text = stringResource(R.string.pin_field_confirm)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors = textFieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pin_confirm_input")
                )

                errorRes?.let { resId ->
                    Text(
                        text = stringResource(resId),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.red,
                        modifier = Modifier.testTag("pin_dialog_error")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        !PinSecurityManager.isValidPinFormat(newPin) ->
                            errorRes = R.string.pin_error_format
                        newPin != confirmPin ->
                            errorRes = R.string.pin_error_mismatch
                        else -> {
                            val ok = onSave(currentPin, newPin)
                            if (ok) {
                                onDismiss()
                            } else {
                                errorRes = R.string.pin_error_wrong_current
                            }
                        }
                    }
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.greenPrimary,
                    contentColor = colors.onAccent
                ),
                modifier = Modifier.testTag("pin_dialog_save_button")
            ) {
                Text(text = stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel), color = colors.textSecondary)
            }
        }
    )
}

@Composable
internal fun PinRemoveDialog(
    onDismiss: () -> Unit,
    onConfirmRemove: (String) -> Boolean
) {
    val colors = GhTheme.colors
    var currentPin by remember { mutableStateOf("") }
    var showError by remember { mutableStateOf(false) }

    val textFieldColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = colors.greenPrimary,
        unfocusedBorderColor = Color.Transparent,
        focusedContainerColor = colors.surfaceElevated,
        unfocusedContainerColor = colors.surfaceElevated,
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(26.dp),
        containerColor = colors.surface,
        title = {
            Text(
                text = stringResource(R.string.pin_dialog_remove_title),
                style = MaterialTheme.typography.titleLarge,
                color = colors.textEmphasis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = currentPin,
                    onValueChange = { input ->
                        currentPin = input.filter { it.isDigit() }.take(PinSecurityManager.MAX_PIN_LENGTH)
                        showError = false
                    },
                    label = { Text(text = stringResource(R.string.pin_field_current)) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    colors = textFieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pin_remove_current_input")
                )
                if (showError) {
                    Text(
                        text = stringResource(R.string.pin_error_wrong_current),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.red
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val ok = onConfirmRemove(currentPin)
                    if (ok) {
                        onDismiss()
                    } else {
                        showError = true
                    }
                },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.redButton,
                    contentColor = colors.onError
                ),
                modifier = Modifier.testTag("pin_dialog_confirm_remove_button")
            ) {
                Text(text = stringResource(R.string.action_remove_pin))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel), color = colors.textSecondary)
            }
        }
    )
}