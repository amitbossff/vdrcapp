package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.compression.CompressionCalculator
import com.example.compression.QualityPreset
import com.example.compression.VideoCodec
import com.example.data.DefaultResolutionSetting
import com.example.data.SavedCompressionPreferences
import com.example.media.MediaAccessLevel
import com.example.recorder.ScreenRecordResolution
import com.example.recorder.ScreenRecordSizeRate
import com.example.recorder.ScreenRecorderCoordinator
import com.example.recorder.ScreenRecordingState
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsDrawerContent(
    prefs: SavedCompressionPreferences,
    historyCount: Int,
    totalBytesSaved: Long,
    onAutoCompressChange: (Boolean) -> Unit,
    onSelectCodec: (VideoCodec) -> Unit,
    onSelectQualityPreset: (QualityPreset) -> Unit,
    onCustomCrfChange: (Int) -> Unit,
    onCustomAudioBitrateChange: (Int) -> Unit,
    onSelectResolution: (DefaultResolutionSetting) -> Unit,
    onCustomTargetMbChange: (Float) -> Unit,
    onCopyMetadataChange: (Boolean) -> Unit,
    onRemoveAudioChange: (Boolean) -> Unit,
    onAudioVolumeChange: (Int) -> Unit,
    onResetAudioVolume: () -> Unit,
    onAutoSaveGalleryChange: (Boolean) -> Unit,
    mediaAccessLevel: MediaAccessLevel,
    isRecorderOverlayVisible: Boolean,
    recordingState: ScreenRecordingState,
    onToggleRecorderOverlay: (Boolean) -> Unit,
    onStartOrStopScreenRecording: () -> Unit,
    onSelectScreenRecordResolution: (ScreenRecordResolution) -> Unit,
    onSelectScreenRecordSizeRate: (ScreenRecordSizeRate) -> Unit,
    onAllowSingleAppRecordingChange: (Boolean) -> Unit,
    onLiveCompressWhileRecordingChange: (Boolean) -> Unit,
    onShowLiveCompressPercentChange: (Boolean) -> Unit,
    onRequestMediaPermission: () -> Unit,
    onOpenDefaultBrowserSettings: () -> Unit,
    onOpenManualCompress: () -> Unit,
    onOpenHistoryStudio: () -> Unit,
    onGoTasksHome: () -> Unit,
    onCloseDrawer: () -> Unit
) {
    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.background,
        drawerContentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.fillMaxWidth(0.88f)
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Drawer Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                        Text(
                            text = "Compression Settings",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    if (totalBytesSaved > 0L) {
                        Text(
                            text = "${CompressionCalculator.formatFileSize(totalBytesSaved)} saved across $historyCount videos",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    } else {
                        Text(
                            text = "All-in-one upload & compressor controls",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onCloseDrawer,
                    modifier = Modifier.testTag("close_drawer_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Close menu",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Scrollable Settings Body
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Master Auto Compress Video Toggle
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (prefs.autoCompressEnabled) Color(0xFF1A261B)
                    else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        width = if (prefs.autoCompressEnabled) 1.5.dp else 1.dp,
                        color = if (prefs.autoCompressEnabled) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onAutoCompressChange(!prefs.autoCompressEnabled) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto Compress Video",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (prefs.autoCompressEnabled) {
                                    "ON — Videos compress first, then attach automatically"
                                } else {
                                    "OFF — Original video attaches directly without compressing"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = prefs.autoCompressEnabled,
                            onCheckedChange = onAutoCompressChange,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = MaterialTheme.colorScheme.secondary
                            ),
                            modifier = Modifier.testTag("drawer_auto_compress_switch")
                        )
                    }
                }

                // Manual Compress Button directly below Auto Compress toggle
                Button(
                    onClick = onOpenManualCompress,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("drawer_manual_compress_button"),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = Color.White
                    )
                ) {
                    Icon(
                        imageVector = Icons.Filled.Compress,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Manual Compress",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                    )
                }

                // Compact Screen Recorder (with Live Concurrent Compression % in floating bubble)
                val isRecordingNow = recordingState is ScreenRecordingState.Recording
                val isFinalizingNow = recordingState is ScreenRecordingState.Finalizing
                val activeRecording = recordingState as? ScreenRecordingState.Recording
                val activeTimerText = activeRecording?.let {
                    ScreenRecorderCoordinator.formatTimer(it.elapsedSeconds)
                }
                val livePctText = when (recordingState) {
                    is ScreenRecordingState.Recording -> if (recordingState.liveCompressEnabled) " • ${recordingState.compressPercent}%" else ""
                    is ScreenRecordingState.Finalizing -> if (recordingState.liveCompressEnabled) " (${recordingState.compressPercent}%)" else ""
                    is ScreenRecordingState.CompressionDone -> " • 100%"
                    is ScreenRecordingState.Idle -> ""
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isRecordingNow) Color(0xFF2B1414) else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        width = if (isRecordingNow || isRecorderOverlayVisible) 1.5.dp else 1.dp,
                        color = if (isRecordingNow) MaterialTheme.colorScheme.primary
                        else if (isRecorderOverlayVisible) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleRecorderOverlay(!isRecorderOverlayVisible) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Screen Recorder (${prefs.screenRecordResolution.label})",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = when {
                                        isRecordingNow -> "Recording • $activeTimerText$livePctText"
                                        isFinalizingNow -> "Finalizing$livePctText..."
                                        recordingState is ScreenRecordingState.CompressionDone -> "Compressed & Saved (100%)"
                                        isRecorderOverlayVisible -> "Floating bubble ON • ${prefs.screenRecordSizeRate.label}"
                                        else -> "30fps • ${prefs.screenRecordSizeRate.label} • ScreenRecordings"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isRecordingNow) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = isRecorderOverlayVisible,
                                onCheckedChange = onToggleRecorderOverlay,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier.testTag("drawer_floating_recorder_switch")
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        DrawerToggleRow(
                            title = "Live Compress While Recording",
                            subtitle = if (prefs.liveCompressWhileRecording) {
                                "ON — Compresses live with recording (Original + Compressed)"
                            } else {
                                "OFF — Only records video (no live compression)"
                            },
                            checked = prefs.liveCompressWhileRecording,
                            enabled = !isRecordingNow && !isFinalizingNow,
                            testTagName = "drawer_live_compress_recording_switch",
                            onCheckedChange = onLiveCompressWhileRecordingChange
                        )

                        AnimatedVisibility(visible = prefs.liveCompressWhileRecording) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                DrawerToggleRow(
                                    title = "Show % Progress in Bubble",
                                    subtitle = if (prefs.showLiveCompressPercentInBubble) {
                                        "ON — Shows % progress badge in bubble"
                                    } else {
                                        "OFF — Shows green dot only while compressing"
                                    },
                                    checked = prefs.showLiveCompressPercentInBubble,
                                    testTagName = "drawer_show_live_pct_bubble_switch",
                                    onCheckedChange = onShowLiveCompressPercentChange
                                )
                            }
                        }

                        // Resolution Selector Chips: 240p | 360p (Default) | 480p
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ScreenRecordResolution.entries.forEach { resOption ->
                                val selected = prefs.screenRecordResolution == resOption
                                FilterChip(
                                    selected = selected,
                                    enabled = !isRecordingNow,
                                    onClick = { onSelectScreenRecordResolution(resOption) },
                                    label = {
                                        Text(
                                            text = if (resOption == ScreenRecordResolution.P360) "${resOption.label} ★" else resOption.label,
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = Color.White,
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        labelColor = MaterialTheme.colorScheme.onSurface
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("drawer_rec_res_${resOption.label}")
                                )
                            }
                        }

                        // Separate Size Rate (MB/min) 5-Button Selector (auto-syncs with resolution, manually overridable)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Size / Min (MB)",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = prefs.screenRecordSizeRate.label,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (isRecordingNow) 0.45f else 1f),
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                ScreenRecordSizeRate.entries.forEach { rateOption ->
                                    val selected = prefs.screenRecordSizeRate == rateOption
                                    val defaultTag = when (rateOption) {
                                        ScreenRecordSizeRate.MB_1_2 -> "240p"
                                        ScreenRecordSizeRate.MB_1_6 -> "360p"
                                        ScreenRecordSizeRate.MB_2_0 -> "480p"
                                        else -> "MB/m"
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) MaterialTheme.colorScheme.secondary
                                        else MaterialTheme.colorScheme.surfaceVariant,
                                        border = BorderStroke(
                                            width = if (selected) 1.5.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.secondary
                                            else MaterialTheme.colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .clickable(enabled = !isRecordingNow) {
                                                onSelectScreenRecordSizeRate(rateOption)
                                            }
                                            .testTag("drawer_rec_rate_${rateOption.shortLabel}")
                                    ) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center
                                        ) {
                                            Text(
                                                text = rateOption.shortLabel,
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1
                                            )
                                            Text(
                                                text = defaultTag,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (selected) Color.White.copy(alpha = 0.9f)
                                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        DrawerToggleRow(
                            title = "Always Entire Screen",
                            subtitle = if (!prefs.allowSingleAppRecording) {
                                "ON — locks popup directly to Entire screen (1-tap Start)"
                            } else {
                                "OFF — lets you choose single app or entire screen"
                            },
                            checked = !prefs.allowSingleAppRecording,
                            testTagName = "drawer_always_entire_screen_switch",
                            onCheckedChange = { entireOnly -> onAllowSingleAppRecordingChange(!entireOnly) }
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        DrawerToggleRow(
                            title = "Enable \"A Single App\"",
                            subtitle = if (prefs.allowSingleAppRecording) {
                                "ON — lets you pick one app or entire screen"
                            } else {
                                "OFF — disabled so Entire screen is pre-selected"
                            },
                            checked = prefs.allowSingleAppRecording,
                            testTagName = "drawer_allow_single_app_switch",
                            onCheckedChange = onAllowSingleAppRecordingChange
                        )

                        OutlinedButton(
                            onClick = onStartOrStopScreenRecording,
                            enabled = !isFinalizingNow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .testTag("drawer_start_stop_recording_button"),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isRecordingNow) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outline
                            )
                        ) {
                            Icon(
                                imageVector = if (isRecordingNow) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = when {
                                    isRecordingNow -> "Stop Recording ($activeTimerText$livePctText)"
                                    isFinalizingNow -> "Finalizing$livePctText..."
                                    else -> "Start Screen Recording"
                                },
                                color = if (isRecordingNow) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                    }
                }

                // 2. Compression Mode (Standard vs Ultra Saver)
                DrawerSectionCard(title = "Compression Mode") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        VideoCodec.entries.forEach { codec ->
                            val selected = prefs.codec == codec
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onSelectCodec(codec) }
                                    .testTag("drawer_mode_${codec.shortLabel}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = codec.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        if (selected) {
                                            Box(
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.secondary),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.Check,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = codec.subtitle,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. Quality Level
                DrawerSectionCard(title = "Quality Level") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        QualityPreset.entries.forEach { preset ->
                            val selected = prefs.qualityPreset == preset
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectQualityPreset(preset) },
                                label = {
                                    Text(
                                        text = if (preset == QualityPreset.BALANCED) "${preset.label} ★" else preset.label,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = Color.White,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    labelColor = MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.testTag("drawer_quality_${preset.name.lowercase()}")
                            )
                        }
                    }

                    AnimatedVisibility(visible = prefs.qualityPreset == QualityPreset.CUSTOM) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Compression Level",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = when {
                                        prefs.customCrf <= 21 -> "High Quality"
                                        prefs.customCrf <= 26 -> "Balanced"
                                        else -> "Max Saving"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            Slider(
                                value = prefs.customCrf.toFloat(),
                                onValueChange = { onCustomCrfChange(it.roundToInt()) },
                                valueRange = 18f..32f,
                                steps = 13,
                                colors = SliderDefaults.colors(
                                    thumbColor = MaterialTheme.colorScheme.primary,
                                    activeTrackColor = MaterialTheme.colorScheme.primary
                                )
                            )
                            if (!prefs.removeAudio) {
                                Text(
                                    text = "Audio Quality",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val audioOptions = listOf(
                                    48 to "Low",
                                    64 to "Standard",
                                    96 to "Medium",
                                    128 to "High",
                                    192 to "Ultra"
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    audioOptions.forEach { (kbps, label) ->
                                        FilterChip(
                                            selected = prefs.customAudioBitrateKbps == kbps,
                                            onClick = { onCustomAudioBitrateChange(kbps) },
                                            label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.secondary,
                                                selectedLabelColor = Color.White
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 4. Target Resolution
                DrawerSectionCard(title = "Output Resolution") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        DefaultResolutionSetting.entries.forEach { resOption ->
                            val selected = prefs.resolutionSetting == resOption
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectResolution(resOption) },
                                label = {
                                    Text(
                                        text = resOption.label,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.secondary,
                                    selectedLabelColor = Color.White,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    labelColor = MaterialTheme.colorScheme.onSurface
                                ),
                                modifier = Modifier.testTag("drawer_res_${resOption.name.lowercase()}")
                            )
                        }
                    }

                    AnimatedVisibility(visible = prefs.resolutionSetting == DefaultResolutionSetting.CUSTOM_SIZE) {
                        var mbInput by remember(prefs.customTargetMb) {
                            mutableStateOf(
                                if (prefs.customTargetMb % 1f == 0f) prefs.customTargetMb.toInt().toString()
                                else prefs.customTargetMb.toString()
                            )
                        }
                        OutlinedTextField(
                            value = mbInput,
                            onValueChange = { raw ->
                                val filtered = raw.filter { it.isDigit() || it == '.' }.take(5)
                                if (filtered.count { it == '.' } <= 1) {
                                    mbInput = filtered
                                    filtered.toFloatOrNull()?.let { mb ->
                                        if (mb >= 0.5f) onCustomTargetMbChange(mb)
                                    }
                                }
                            },
                            label = { Text("Target File Size (MB)") },
                            suffix = { Text("MB") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp)
                        )
                    }
                }

                // 5. Metadata, Audio & Gallery Save Switches
                DrawerSectionCard(title = "Video & Audio Controls") {
                    DrawerToggleRow(
                        title = "Copy Metadata",
                        subtitle = "Keep original date & video info",
                        checked = prefs.copyMetadata,
                        testTagName = "drawer_copy_metadata_switch",
                        onCheckedChange = onCopyMetadataChange
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DrawerToggleRow(
                        title = "Remove Audio",
                        subtitle = "Mute sound for extra small size",
                        checked = prefs.removeAudio,
                        testTagName = "drawer_remove_audio_switch",
                        onCheckedChange = onRemoveAudioChange
                    )

                    // Audio Volume Slider (0% - 300%)
                    val sliderEnabled = !prefs.removeAudio
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .alpha(if (sliderEnabled) 1f else 0.42f)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Audio Volume: ${prefs.audioVolumePercent}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            TextButton(
                                onClick = onResetAudioVolume,
                                enabled = sliderEnabled && prefs.audioVolumePercent != 100
                            ) {
                                Text("Reset", color = MaterialTheme.colorScheme.tertiary)
                            }
                        }
                        Slider(
                            value = prefs.audioVolumePercent.toFloat(),
                            onValueChange = { onAudioVolumeChange((it / 5f).roundToInt() * 5) },
                            valueRange = 0f..300f,
                            enabled = sliderEnabled,
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DrawerToggleRow(
                        title = "Save Copy to Gallery",
                        subtitle = "Also save compressed video in Movies",
                        checked = prefs.autoSaveToGallery,
                        testTagName = "drawer_auto_save_switch",
                        onCheckedChange = onAutoSaveGalleryChange
                    )
                }

                // 6. Media Permission Status
                DrawerSectionCard(title = "Gallery Access") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when (mediaAccessLevel) {
                                    MediaAccessLevel.FULL -> "Photos & Videos: Allowed"
                                    MediaAccessLevel.LIMITED -> "Photos & Videos: Limited"
                                    MediaAccessLevel.NONE -> "Photos & Videos: Not Allowed"
                                },
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = if (mediaAccessLevel == MediaAccessLevel.FULL) MaterialTheme.colorScheme.secondary
                                else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = when (mediaAccessLevel) {
                                    MediaAccessLevel.FULL -> "All videos & images load newest first"
                                    MediaAccessLevel.LIMITED -> "Tap below to allow more videos & images"
                                    MediaAccessLevel.NONE -> "Allow permission to load your gallery"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (mediaAccessLevel != MediaAccessLevel.FULL) {
                        OutlinedButton(
                            onClick = onRequestMediaPermission,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .testTag("drawer_grant_permission_button"),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PermMedia,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (mediaAccessLevel == MediaAccessLevel.LIMITED) "Allow More Media" else "Allow Photos & Videos",
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                // 7. Quick Navigation Shortcuts
                DrawerSectionCard(title = "Quick Tools") {
                    DrawerActionRow(
                        icon = Icons.Filled.Public,
                        title = "Set as Default Browser",
                        subtitle = "Open Telegram & web links directly in this app",
                        onClick = onOpenDefaultBrowserSettings
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DrawerActionRow(
                        icon = Icons.Filled.History,
                        title = "Compressed History ($historyCount)",
                        subtitle = "View, compare & share saved videos",
                        onClick = onOpenHistoryStudio
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DrawerActionRow(
                        icon = Icons.Filled.Home,
                        title = "Reload Tasks Page",
                        subtitle = "Return to earningxlifafa.com/tasks",
                        onClick = onGoTasksHome
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun DrawerSectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            content()
        }
    }
}

@Composable
private fun DrawerToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTagName: String,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f)
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier.testTag(testTagName)
        )
    }
}

@Composable
private fun DrawerActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
