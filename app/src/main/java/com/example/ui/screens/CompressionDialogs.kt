package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.compression.CompressionCalculator
import com.example.compression.VideoMetadata
import kotlin.math.roundToInt

@Composable
fun CustomResolutionDialog(
    source: VideoMetadata,
    initialScalePercent: Int,
    onDismiss: () -> Unit,
    onApply: (width: Int, height: Int, scalePercent: Int) -> Unit
) {
    var scalePercent by remember { mutableFloatStateOf(initialScalePercent.toFloat().coerceIn(25f, 100f)) }
    val dims = CompressionCalculator.computeCustomDimensions(source, scalePercent.roundToInt())
    var widthText by remember(dims) { mutableStateOf(dims.first.toString()) }
    var heightText by remember(dims) { mutableStateOf(dims.second.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.dialog_custom_resolution_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Original: ${source.displayWidth} × ${source.displayHeight}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Scale: ${scalePercent.roundToInt()}%",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${widthText} × ${heightText}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }

                Slider(
                    value = scalePercent,
                    onValueChange = { scalePercent = it },
                    valueRange = 25f..100f,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.testTag("custom_resolution_slider")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = widthText,
                        onValueChange = { input ->
                            val clean = input.filter { it.isDigit() }.take(4)
                            widthText = clean
                            val w = clean.toIntOrNull()
                            if (w != null && w >= 64 && source.displayWidth > 0) {
                                val aspect = source.displayHeight.toDouble() / source.displayWidth.toDouble()
                                heightText = CompressionCalculator.roundToEven((w * aspect).roundToInt()).toString()
                            }
                        },
                        label = { Text("Width") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_width_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary
                        )
                    )
                    OutlinedTextField(
                        value = heightText,
                        onValueChange = { input ->
                            val clean = input.filter { it.isDigit() }.take(4)
                            heightText = clean
                            val h = clean.toIntOrNull()
                            if (h != null && h >= 64 && source.displayHeight > 0) {
                                val aspect = source.displayWidth.toDouble() / source.displayHeight.toDouble()
                                widthText = CompressionCalculator.roundToEven((h * aspect).roundToInt()).toString()
                            }
                        },
                        label = { Text("Height") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("custom_height_input"),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }

                Text(
                    text = "Dimensions adjust automatically to keep your video sharp and proportional.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val finalW = CompressionCalculator.roundToEven(
                        (widthText.toIntOrNull() ?: dims.first).coerceIn(128, source.displayWidth.coerceAtLeast(128))
                    )
                    val finalH = CompressionCalculator.roundToEven(
                        (heightText.toIntOrNull() ?: dims.second).coerceIn(128, source.displayHeight.coerceAtLeast(128))
                    )
                    onApply(finalW, finalH, scalePercent.roundToInt())
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.testTag("apply_custom_resolution_button")
            ) {
                Text(stringResource(R.string.action_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomFileSizeDialog(
    source: VideoMetadata,
    audioBitrateKbps: Int,
    initialTargetMb: Float,
    onDismiss: () -> Unit,
    onApply: (Float) -> Unit
) {
    var mbText by remember {
        mutableStateOf(
            if (initialTargetMb % 1f == 0f) initialTargetMb.toInt().toString()
            else initialTargetMb.toString()
        )
    }

    val parsedMb = mbText.toFloatOrNull()
    val durationSec = source.durationSeconds
    val estimatedVideoKbps = parsedMb?.let { mb ->
        (((mb * 0.96) * 8192.0) / durationSec - audioBitrateKbps).coerceAtLeast(120.0).roundToInt()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.dialog_custom_file_size_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Original size: ${CompressionCalculator.formatFileSize(source.fileSizeBytes)} • Duration: ${CompressionCalculator.formatDuration(source.durationMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = mbText,
                    onValueChange = { input ->
                        val filtered = input.filter { it.isDigit() || it == '.' }.take(6)
                        if (filtered.count { it == '.' } <= 1) mbText = filtered
                    },
                    label = { Text("Target file size (MB)") },
                    suffix = { Text("MB") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("custom_filesize_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary
                    )
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(5, 10, 15, 25, 50).forEach { presetMb ->
                        val selected = parsedMb != null && parsedMb.roundToInt() == presetMb
                        FilterChip(
                            selected = selected,
                            onClick = { mbText = presetMb.toString() },
                            label = { Text("$presetMb MB") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSurface
                            )
                        )
                    }
                }

                if (parsedMb != null && parsedMb > 0f) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Target output: ~${mbText} MB",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.secondary
                            )
                            Text(
                                text = "Quality adjusts automatically to fit your chosen file size.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val value = parsedMb?.coerceIn(0.5f, 4096f) ?: 10f
                    onApply(value)
                },
                enabled = parsedMb != null && parsedMb >= 0.5f,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier.testTag("apply_custom_filesize_button")
            ) {
                Text(stringResource(R.string.action_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}

@Composable
fun CompressionHelpDialog(
    hevcSupported: Boolean,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = stringResource(R.string.dialog_help_title),
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HelpBullet(
                    title = "Standard vs Ultra Saver Mode",
                    body = "Standard mode is fast and plays smoothly on every phone and app. Ultra Saver mode shrinks larger videos even further while preserving clarity."
                )
                HelpBullet(
                    title = "Smart Quality Presets",
                    body = "Choose Small Size for maximum storage savings, Balanced for the best mix of clarity and small size, or High Quality for near-original sharpness."
                )
                HelpBullet(
                    title = "Custom File Size & Resolution",
                    body = "Pick an exact target size in MB or choose a resolution preset to match your needs."
                )
                HelpBullet(
                    title = "4-Second Quick Preview",
                    body = "Tap Preview to test a short 4-second clip with your exact settings before compressing the entire video."
                )
                HelpBullet(
                    title = "Audio Controls",
                    body = "Boost quiet video sound up to 300% or remove audio completely to save extra space."
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

@Composable
private fun HelpBullet(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun TooltipInfoDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(text = title, style = MaterialTheme.typography.titleMedium)
        },
        text = {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close), color = MaterialTheme.colorScheme.primary)
            }
        }
    )
}
