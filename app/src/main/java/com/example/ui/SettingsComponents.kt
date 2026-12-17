package com.example.ui

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

@Composable
internal fun SectionHeaderRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = GhTheme.colors
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, if (expanded) colors.blueAccent.copy(alpha = 0.65f) else colors.border),
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onToggle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (expanded) colors.blueAccent else colors.textSecondary,
                modifier = Modifier.size(20.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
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
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = stringResource(
                    if (expanded) R.string.cd_collapse_section else R.string.cd_expand_section
                ),
                tint = colors.textSecondary,
                modifier = Modifier.size(22.dp)
            )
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
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) colors.greenSubtle else colors.surface,
        border = BorderStroke(1.dp, if (selected) colors.greenPrimary else colors.border),
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RadioButton(
                selected = selected,
                onClick = null,
                colors = RadioButtonDefaults.colors(
                    selectedColor = colors.greenPrimary,
                    unselectedColor = colors.textSecondary
                )
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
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
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, if (checked) colors.blueAccent.copy(alpha = 0.65f) else colors.border),
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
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
                    uncheckedThumbColor = colors.textSecondary,
                    uncheckedTrackColor = colors.surfaceElevated,
                    uncheckedBorderColor = colors.border
                )
            )
        }
    }
}

@Composable
internal fun MaterialYouColorWheelCard(
    customColorInt: Int?,
    onSelectColor: (Int) -> Unit,
    onResetToSystem: () -> Unit
) {
    val colors = GhTheme.colors
    val defaultSeedArgb = colors.greenPrimary.toArgb()

    var hue by remember {
        val hsv = FloatArray(3).also { AndroidColor.colorToHSV(customColorInt ?: defaultSeedArgb, it) }
        mutableFloatStateOf(hsv[0])
    }
    var saturation by remember {
        val hsv = FloatArray(3).also { AndroidColor.colorToHSV(customColorInt ?: defaultSeedArgb, it) }
        mutableFloatStateOf(if (customColorInt != null) hsv[1] else 0.7f)
    }
    var brightness by remember {
        val hsv = FloatArray(3).also { AndroidColor.colorToHSV(customColorInt ?: defaultSeedArgb, it) }
        mutableFloatStateOf(if (customColorInt != null) hsv[2].coerceIn(0.25f, 1f) else 0.92f)
    }
    var isInteracting by remember { mutableStateOf(false) }
    var lastEmittedArgb by remember { mutableStateOf<Int?>(customColorInt) }

    LaunchedEffect(customColorInt, defaultSeedArgb) {
        if (isInteracting) return@LaunchedEffect
        if (customColorInt == null) {
            val hsv = FloatArray(3).also { AndroidColor.colorToHSV(defaultSeedArgb, it) }
            hue = hsv[0]
            saturation = 0.7f
            brightness = 0.92f
            lastEmittedArgb = null
        } else if (customColorInt != lastEmittedArgb) {
            val hsv = FloatArray(3).also { AndroidColor.colorToHSV(customColorInt, it) }
            hue = hsv[0]
            saturation = hsv[1]
            brightness = hsv[2].coerceIn(0.25f, 1f)
            lastEmittedArgb = customColorInt
        }
    }

    val activePickedArgb = AndroidColor.HSVToColor(floatArrayOf(hue, saturation, brightness))
    val currentPreviewColor = if (isInteracting || customColorInt != null) {
        Color(activePickedArgb)
    } else {
        MaterialTheme.colorScheme.primary
    }
    val hexText = remember(currentPreviewColor) {
        String.format("#%06X", currentPreviewColor.toArgb() and 0xFFFFFF)
    }

    val latestBrightness by rememberUpdatedState(brightness)
    val latestOnSelectColor by rememberUpdatedState(onSelectColor)
    val wheelCd = stringResource(R.string.color_wheel_title)

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("theme_color_picker_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.settings_theme_colors_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.textEmphasis
                )
                Text(
                    text = stringResource(R.string.settings_theme_colors_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Canvas(
                    modifier = Modifier
                        .size(140.dp)
                        .semantics { contentDescription = wheelCd }
                        .testTag("color_wheel_canvas")
                        .pointerInput(Unit) {
                            fun updateHsvFromOffset(pos: Offset): Int {
                                val radius = min(size.width, size.height) / 2f
                                if (radius <= 0f) {
                                    return AndroidColor.HSVToColor(
                                        floatArrayOf(hue, saturation, latestBrightness)
                                    )
                                }
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val dx = pos.x - cx
                                val dy = pos.y - cy
                                val dist = hypot(dx, dy).coerceAtMost(radius)
                                val sat = (dist / radius).coerceIn(0f, 1f)
                                val rawAngle = (atan2(dy.toDouble(), dx.toDouble()) * 180.0 / PI).toFloat()
                                val h = (rawAngle + 360f) % 360f
                                hue = h
                                saturation = sat
                                return AndroidColor.HSVToColor(floatArrayOf(h, sat, latestBrightness))
                            }

                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                down.consume()
                                isInteracting = true
                                var lastNotifyTimeMs = android.os.SystemClock.uptimeMillis()
                                val startArgb = updateHsvFromOffset(down.position)
                                lastEmittedArgb = startArgb
                                latestOnSelectColor(startArgb)
                                var latestDragArgb = startArgb

                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: event.changes.firstOrNull()
                                            ?: break
                                        if (!change.pressed) {
                                            change.consume()
                                            break
                                        }
                                        change.consume()
                                        latestDragArgb = updateHsvFromOffset(change.position)
                                        val nowMs = android.os.SystemClock.uptimeMillis()
                                        if (latestDragArgb != lastEmittedArgb && nowMs - lastNotifyTimeMs >= 32L) {
                                            lastNotifyTimeMs = nowMs
                                            lastEmittedArgb = latestDragArgb
                                            latestOnSelectColor(latestDragArgb)
                                        }
                                    }
                                    if (latestDragArgb != lastEmittedArgb) {
                                        lastEmittedArgb = latestDragArgb
                                        latestOnSelectColor(latestDragArgb)
                                    }
                                } finally {
                                    isInteracting = false
                                }
                            }
                        }
                ) {
                    val radius = min(size.width, size.height) / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)

                    val hueColors = listOf(
                        Color.Red,
                        Color.Yellow,
                        Color.Green,
                        Color.Cyan,
                        Color.Blue,
                        Color.Magenta,
                        Color.Red
                    )
                    drawCircle(
                        brush = Brush.sweepGradient(hueColors, center = center),
                        radius = radius,
                        center = center
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White, Color.Transparent),
                            center = center,
                            radius = radius
                        ),
                        radius = radius,
                        center = center
                    )
                    if (brightness < 1f) {
                        drawCircle(
                            color = Color.Black.copy(alpha = (1f - brightness).coerceIn(0f, 0.75f)),
                            radius = radius,
                            center = center
                        )
                    }
                    drawCircle(
                        color = colors.border,
                        radius = radius,
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )

                    val angleRad = hue * (PI / 180.0)
                    val selectorDist = saturation * radius
                    val knobCenter = Offset(
                        x = center.x + (cos(angleRad) * selectorDist).toFloat(),
                        y = center.y + (sin(angleRad) * selectorDist).toFloat()
                    )
                    val knobColor = Color(
                        AndroidColor.HSVToColor(floatArrayOf(hue, saturation, brightness))
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 9.dp.toPx(),
                        center = knobCenter
                    )
                    drawCircle(
                        color = knobColor,
                        radius = 6.dp.toPx(),
                        center = knobCenter
                    )
                    drawCircle(
                        color = Color.Black.copy(alpha = 0.45f),
                        radius = 9.dp.toPx(),
                        center = knobCenter,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(currentPreviewColor)
                        )
                        Text(
                            text = if (isInteracting || customColorInt != null) {
                                hexText
                            } else {
                                stringResource(R.string.theme_status_system)
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.textEmphasis,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "${stringResource(R.string.color_wheel_brightness)}: ${(brightness * 100).toInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.textSecondary
                        )
                        var lastSliderEmitMs by remember { mutableStateOf(0L) }
                        Slider(
                            value = brightness,
                            onValueChange = { newVal ->
                                isInteracting = true
                                brightness = newVal
                                val argb = AndroidColor.HSVToColor(floatArrayOf(hue, saturation, newVal))
                                val nowMs = android.os.SystemClock.uptimeMillis()
                                if (argb != lastEmittedArgb && nowMs - lastSliderEmitMs >= 32L) {
                                    lastSliderEmitMs = nowMs
                                    lastEmittedArgb = argb
                                    latestOnSelectColor(argb)
                                }
                            },
                            onValueChangeFinished = {
                                val argb = AndroidColor.HSVToColor(floatArrayOf(hue, saturation, brightness))
                                if (argb != lastEmittedArgb) {
                                    lastEmittedArgb = argb
                                    latestOnSelectColor(argb)
                                }
                                isInteracting = false
                            },
                            valueRange = 0.25f..1f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("color_wheel_brightness_slider"),
                            colors = SliderDefaults.colors(
                                thumbColor = colors.greenPrimary,
                                activeTrackColor = colors.greenPrimary,
                                inactiveTrackColor = colors.surfaceElevated
                            )
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = onResetToSystem,
                enabled = customColorInt != null,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(
                    1.dp,
                    if (customColorInt != null) colors.greenPrimary else colors.border
                ),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = colors.surfaceElevated,
                    contentColor = colors.textEmphasis,
                    disabledContentColor = colors.textSecondary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("reset_system_color_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.theme_reset_system_color),
                    style = MaterialTheme.typography.labelLarge
                )
            }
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
            .padding(horizontal = 12.dp, vertical = 6.dp)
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
            shape = RoundedCornerShape(6.dp),
            color = colors.surfaceElevated,
            border = BorderStroke(1.dp, colors.border)
        ) {
            Text(
                text = countryCode,
                style = MaterialTheme.typography.labelSmall,
                color = colors.textSecondary,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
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
        shape = RoundedCornerShape(10.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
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
                    shape = RoundedCornerShape(8.dp),
                    color = colors.surfaceElevated,
                    border = BorderStroke(1.dp, colors.border)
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
                    shape = RoundedCornerShape(8.dp),
                    color = colors.surfaceElevated,
                    border = BorderStroke(1.dp, colors.border)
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
                        shape = RoundedCornerShape(8.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = colors.greenSubtle,
                            selectedLabelColor = colors.greenText,
                            containerColor = colors.surfaceElevated,
                            labelColor = colors.textPrimary
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = colors.border,
                            selectedBorderColor = colors.greenPrimary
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

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (checked) colors.greenSubtle.copy(alpha = 0.55f) else colors.surface,
        border = BorderStroke(1.dp, if (checked) colors.greenPrimary.copy(alpha = 0.7f) else colors.border),
        modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onToggle)
            .testTag("app_item_${app.packageName}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (iconBitmap != null) {
                Image(
                    bitmap = iconBitmap,
                    contentDescription = null,
                    modifier = Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Android,
                    contentDescription = null,
                    tint = colors.textSecondary,
                    modifier = Modifier.size(32.dp)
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
        focusedBorderColor = colors.blueAccent,
        unfocusedBorderColor = colors.border,
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary
    )

    AlertDialog(
        onDismissRequest = onDismiss,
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
        focusedBorderColor = colors.blueAccent,
        unfocusedBorderColor = colors.border,
        focusedTextColor = colors.textPrimary,
        unfocusedTextColor = colors.textPrimary
    )

    AlertDialog(
        onDismissRequest = onDismiss,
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