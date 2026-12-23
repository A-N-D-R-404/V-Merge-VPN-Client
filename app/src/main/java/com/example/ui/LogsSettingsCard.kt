package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.AppLogStore
import com.example.ui.theme.GhTheme
import kotlinx.coroutines.delay

@Composable
fun LogsSettingsCard(
    modifier: Modifier = Modifier
) {
    val colors = GhTheme.colors
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val logLines by AppLogStore.logs.collectAsStateWithLifecycle()

    var feedbackMessageRes by remember { mutableStateOf<Int?>(null) }
    val verticalScrollState = rememberScrollState()
    val horizontalScrollState = rememberScrollState()

    LaunchedEffect(feedbackMessageRes) {
        if (feedbackMessageRes != null) {
            delay(2_200L)
            feedbackMessageRes = null
        }
    }

    LaunchedEffect(logLines.size) {
        if (logLines.isNotEmpty()) {
            verticalScrollState.animateScrollTo(verticalScrollState.maxValue)
        }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
        modifier = modifier
            .fillMaxWidth()
            .testTag("logs_settings_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.settings_logs_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.textSecondary
            )

            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val fontScale = LocalDensity.current.fontScale
                val stackButtons = maxWidth < 280.dp || fontScale >= 1.25f

                val copyButton: @Composable (Modifier) -> Unit = { btnModifier ->
                    Button(
                        onClick = {
                            clipboardManager.setText(AnnotatedString(AppLogStore.asPlainText()))
                            feedbackMessageRes = R.string.settings_logs_copied
                        },
                        enabled = logLines.isNotEmpty(),
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.greenPrimary,
                            contentColor = colors.onAccent,
                            disabledContainerColor = colors.surfaceElevated,
                            disabledContentColor = colors.textSecondary
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = btnModifier
                            .heightIn(min = 48.dp)
                            .testTag("logs_copy_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_copy_logs),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                val clearButton: @Composable (Modifier) -> Unit = { btnModifier ->
                    OutlinedButton(
                        onClick = {
                            AppLogStore.clear(context)
                            feedbackMessageRes = R.string.settings_logs_cleared
                        },
                        enabled = logLines.isNotEmpty(),
                        shape = CircleShape,
                        border = BorderStroke(
                            1.dp,
                            if (logLines.isNotEmpty()) colors.red.copy(alpha = 0.55f) else colors.border
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = colors.surfaceElevated,
                            contentColor = colors.red,
                            disabledContentColor = colors.textSecondary
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = btnModifier
                            .heightIn(min = 48.dp)
                            .testTag("logs_clear_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_clear_logs),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                if (stackButtons) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        copyButton(Modifier.fillMaxWidth())
                        clearButton(Modifier.fillMaxWidth())
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        copyButton(Modifier.weight(1f))
                        clearButton(Modifier.weight(1f))
                    }
                }
            }

            feedbackMessageRes?.let { resId ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.greenSubtle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("logs_feedback_banner")
                ) {
                    Text(
                        text = stringResource(resId),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.greenText,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp, max = 340.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(colors.surfaceElevated)
                    .border(1.dp, colors.border, RoundedCornerShape(14.dp))
                    .padding(12.dp)
                    .testTag("logs_viewer_container")
            ) {
                if (logLines.isEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_logs_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.textSecondary,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .testTag("logs_empty_state")
                    )
                } else {
                    val combinedText = remember(logLines) {
                        logLines.joinToString("\n")
                    }
                    SelectionContainer {
                        Text(
                            text = combinedText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                lineHeight = 16.sp
                            ),
                            color = colors.textPrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(verticalScrollState)
                                .horizontalScroll(horizontalScrollState)
                                .testTag("logs_text_content")
                        )
                    }
                }
            }
        }
    }
}
