package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.PinSecurityManager
import com.example.ui.theme.GhTheme

@Composable
fun PinLockScreen(
    isTileConnectPrompt: Boolean = false,
    biometricEnabled: Boolean = false,
    onBiometricClick: () -> Unit = {},
    onSubmitPin: (String) -> Boolean,
    modifier: Modifier = Modifier
) {
    val colors = GhTheme.colors
    var enteredPin by rememberSaveable { mutableStateOf("") }
    var showError by rememberSaveable { mutableStateOf(false) }
    var biometricPromptedOnce by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(biometricEnabled) {
        if (biometricEnabled && !biometricPromptedOnce) {
            biometricPromptedOnce = true
            onBiometricClick()
        }
    }

    val attemptUnlock: () -> Unit = {
        if (PinSecurityManager.isValidPinFormat(enteredPin)) {
            val unlocked = onSubmitPin(enteredPin)
            if (unlocked) {
                showError = false
            } else {
                showError = true
                enteredPin = ""
            }
        }
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("pin_lock_screen"),
        color = colors.background
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 24.dp, vertical = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            val isCompactHeight = maxHeight < 680.dp
            val widthKeyCap = (maxWidth - 28.dp) / 3f
            val keySize = minOf(if (isCompactHeight) 56.dp else 70.dp, widthKeyCap).coerceAtLeast(48.dp)
            Column(
                modifier = Modifier
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 10.dp else 18.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = colors.blueAccent.copy(alpha = 0.14f),
                    modifier = Modifier.size(if (isCompactHeight) 48.dp else 64.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = stringResource(R.string.pin_lock_title),
                            tint = colors.blueAccent,
                            modifier = Modifier.size(if (isCompactHeight) 24.dp else 30.dp)
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.pin_lock_title),
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.textEmphasis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(
                            if (isTileConnectPrompt) R.string.pin_lock_subtitle_tile
                            else R.string.pin_lock_subtitle_app
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        textAlign = TextAlign.Center
                    )
                }

                PinDotsRow(
                    length = enteredPin.length,
                    isError = showError
                )

                AnimatedVisibility(visible = showError) {
                    Text(
                        text = stringResource(R.string.pin_lock_error_wrong),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.red,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.testTag("pin_lock_error_text")
                    )
                }

                val appendDigit: (String) -> Unit = { digit ->
                    if (enteredPin.length < PinSecurityManager.MAX_PIN_LENGTH) {
                        enteredPin += digit
                        showError = false
                    }
                }

                val keyRows = listOf(
                    listOf("1", "2", "3"),
                    listOf("4", "5", "6"),
                    listOf("7", "8", "9")
                )

                Column(
                    verticalArrangement = Arrangement.spacedBy(if (isCompactHeight) 8.dp else 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    keyRows.forEach { rowDigits ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            rowDigits.forEach { digit ->
                                PinDigitKey(
                                    label = digit,
                                    onClick = { appendDigit(digit) },
                                    keySize = keySize,
                                    modifier = Modifier.testTag("pin_key_$digit")
                                )
                            }
                        }
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (biometricEnabled) {
                            Button(
                                onClick = onBiometricClick,
                                shape = CircleShape,
                                contentPadding = PaddingValues(0.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = colors.blueAccent.copy(alpha = 0.14f),
                                    contentColor = colors.blueAccent
                                ),
                                modifier = Modifier
                                    .size(keySize)
                                    .minimumInteractiveComponentSize()
                                    .testTag("pin_key_biometric")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Fingerprint,
                                    contentDescription = stringResource(R.string.cd_biometric_unlock),
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        } else {
                            Spacer(modifier = Modifier.size(keySize))
                        }
                        PinDigitKey(
                            label = "0",
                            onClick = { appendDigit("0") },
                            keySize = keySize,
                            modifier = Modifier.testTag("pin_key_0")
                        )
                        Button(
                            onClick = {
                                if (enteredPin.isNotEmpty()) {
                                    enteredPin = enteredPin.dropLast(1)
                                    showError = false
                                }
                            },
                            enabled = enteredPin.isNotEmpty(),
                            shape = CircleShape,
                            contentPadding = PaddingValues(0.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = colors.surface,
                                contentColor = colors.textEmphasis,
                                disabledContainerColor = colors.surface.copy(alpha = 0.55f),
                                disabledContentColor = colors.textSecondary
                            ),
                            modifier = Modifier
                                .size(keySize)
                                .minimumInteractiveComponentSize()
                                .testTag("pin_key_backspace")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Backspace,
                                contentDescription = stringResource(R.string.cd_backspace),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                Button(
                    onClick = attemptUnlock,
                    enabled = PinSecurityManager.isValidPinFormat(enteredPin),
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.greenPrimary,
                        contentColor = colors.onAccent,
                        disabledContainerColor = colors.surfaceElevated,
                        disabledContentColor = colors.textSecondary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 52.dp)
                        .testTag("pin_unlock_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_unlock),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PinDotsRow(
    length: Int,
    isError: Boolean
) {
    val colors = GhTheme.colors
    val dotCount = maxOf(PinSecurityManager.MIN_PIN_LENGTH, length.coerceAtMost(PinSecurityManager.MAX_PIN_LENGTH))
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .padding(vertical = 4.dp)
            .testTag("pin_dots_row")
    ) {
        for (i in 0 until dotCount) {
            val filled = i < length
            val fillColor = when {
                isError -> colors.red
                filled -> colors.greenPrimary
                else -> colors.surfaceElevated
            }
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(fillColor)
            )
        }
    }
}

@Composable
private fun PinDigitKey(
    label: String,
    onClick: () -> Unit,
    keySize: Dp,
    modifier: Modifier = Modifier
) {
    val colors = GhTheme.colors
    Button(
        onClick = onClick,
        shape = CircleShape,
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.surface,
            contentColor = colors.textEmphasis
        ),
        modifier = modifier
            .size(keySize)
            .minimumInteractiveComponentSize()
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
            maxLines = 1,
            softWrap = false
        )
    }
}