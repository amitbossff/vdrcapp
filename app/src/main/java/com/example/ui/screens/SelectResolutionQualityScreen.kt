package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.AspectRatio
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.SdStorage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.compression.CompressionCalculator
import com.example.compression.CompressionConfig
import com.example.compression.CompressionPlan
import com.example.compression.QualityPreset
import com.example.compression.ResolutionOption
import com.example.compression.VideoCodec
import com.example.ui.components.OriginalVideoPreviewDialog
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectResolutionQualityScreen(
    config: CompressionConfig,
    plan: CompressionPlan,
    thumbnail: Bitmap?,
    downscalePresets: List<ResolutionOption.Preset>,
    hevcSupported: Boolean,
    onNavigateBack: () -> Unit,
    onOutputFileNameChange: (String) -> Unit,
    onCopyMetadataChange: (Boolean) -> Unit,
    onRemoveAudioChange: (Boolean) -> Unit,
    onAudioVolumeChange: (Int) -> Unit,
    onResetAudioVolume: () -> Unit,
    onSelectCodec: (VideoCodec) -> Unit,
    onSelectQualityPreset: (QualityPreset) -> Unit,
    onCustomCrfChange: (Int) -> Unit,
    onCustomAudioBitrateChange: (Int) -> Unit,
    onSelectResolution: (ResolutionOption) -> Unit,
    onPreviewClick: () -> Unit,
    onCompressClick: () -> Unit
) {
    var showOriginalPlayer by remember { mutableStateOf(false) }
    var showHelpDialog by remember { mutableStateOf(false) }
    var showCustomResDialog by remember { mutableStateOf(false) }
    var showCustomSizeDialog by remember { mutableStateOf(false) }
    var tooltipDialog by remember { mutableStateOf<Pair<String, String>?>(null) }

    val source = config.source
    val currentRes = config.resolutionOption

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.title_select_resolution_quality),
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.testTag("back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_navigate_back)
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showHelpDialog = true },
                        modifier = Modifier.testTag("help_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.HelpOutline,
                            contentDescription = stringResource(R.string.cd_compression_help),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                    navigationIconContentColor = MaterialTheme.colorScheme.onBackground
                )
            )
        },
        bottomBar = {
            StickyBottomActionBar(
                onPreviewClick = onPreviewClick,
                onCompressClick = onCompressClick
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. Video Info Card (Top)
                item {
                    VideoInfoCard(
                        fileName = source.displayName,
                        fileSizeText = CompressionCalculator.formatFileSize(source.fileSizeBytes),
                        resolutionText = "${source.displayWidth} × ${source.displayHeight}",
                        durationText = CompressionCalculator.formatDuration(source.durationMs),
                        bitrateText = CompressionCalculator.formatBitrate(source.effectiveBitrateBps),
                        thumbnail = thumbnail,
                        onPlayClick = { showOriginalPlayer = true }
                    )
                }

                // 2. Output Settings Card
                item {
                    OutputSettingsCard(
                        outputFileName = config.outputFileName,
                        copyMetadata = config.copyMetadata,
                        removeAudio = config.removeAudio,
                        hasSourceAudio = source.hasAudio,
                        audioVolumePercent = config.audioVolumePercent,
                        onOutputFileNameChange = onOutputFileNameChange,
                        onCopyMetadataChange = onCopyMetadataChange,
                        onCopyMetadataTooltip = {
                            tooltipDialog = "Copy Metadata" to
                                "Keeps original video details such as date and orientation. Turn off to remove video details for privacy."
                        },
                        onRemoveAudioChange = onRemoveAudioChange,
                        onRemoveAudioTooltip = {
                            tooltipDialog = "Remove Audio" to
                                "Removes sound completely from the video to reduce file size further."
                        },
                        onAudioVolumeChange = onAudioVolumeChange,
                        onResetAudioVolume = onResetAudioVolume
                    )
                }

                // 3. Compression Mode & Quality Card
                item {
                    CodecAndQualityCard(
                        config = config,
                        plan = plan,
                        onSelectCodec = onSelectCodec,
                        onSelectQualityPreset = onSelectQualityPreset,
                        onCustomCrfChange = onCustomCrfChange,
                        onCustomAudioBitrateChange = onCustomAudioBitrateChange
                    )
                }

                // 4. "Select resolution" section header
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.section_select_resolution),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Output: ${plan.targetWidth} × ${plan.targetHeight}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }

                // Original Resolution
                item {
                    ResolutionOptionCard(
                        title = stringResource(R.string.label_original_resolution),
                        subtitle = "(${source.displayWidth} × ${source.displayHeight}) | ${stringResource(R.string.subtitle_original_resolution)}",
                        selected = currentRes is ResolutionOption.Original,
                        badge = null,
                        testTagName = "resolution_original",
                        onClick = { onSelectResolution(ResolutionOption.Original) }
                    )
                }

                // Custom Resolution
                item {
                    val customSubtitle = if (currentRes is ResolutionOption.Custom) {
                        "${currentRes.width} × ${currentRes.height} (${currentRes.scalePercent}% scale) • Tap to adjust"
                    } else {
                        stringResource(R.string.subtitle_custom_resolution)
                    }
                    ResolutionOptionCard(
                        title = stringResource(R.string.label_custom_resolution),
                        subtitle = customSubtitle,
                        selected = currentRes is ResolutionOption.Custom,
                        badge = if (currentRes is ResolutionOption.Custom) "${currentRes.scalePercent}%" else null,
                        testTagName = "resolution_custom",
                        onClick = { showCustomResDialog = true }
                    )
                }

                // Custom File Size
                item {
                    val customSizeSubtitle = if (currentRes is ResolutionOption.CustomFileSize) {
                        val mbLabel = if (currentRes.targetMb % 1f == 0f) "${currentRes.targetMb.toInt()} MB"
                        else "${currentRes.targetMb} MB"
                        "Target: $mbLabel • Tap to edit"
                    } else {
                        stringResource(R.string.subtitle_custom_file_size)
                    }
                    ResolutionOptionCard(
                        title = stringResource(R.string.label_custom_file_size),
                        subtitle = customSizeSubtitle,
                        selected = currentRes is ResolutionOption.CustomFileSize,
                        badge = if (currentRes is ResolutionOption.CustomFileSize) {
                            "${currentRes.targetMb.roundToInt()} MB"
                        } else "MB",
                        testTagName = "resolution_custom_size",
                        onClick = { showCustomSizeDialog = true }
                    )
                }

                // Dynamic Standard Downscale Presets (below original resolution)
                items(downscalePresets, key = { it.shortEdge }) { preset ->
                    val isSelected = currentRes is ResolutionOption.Preset &&
                        currentRes.shortEdge == preset.shortEdge
                    ResolutionOptionCard(
                        title = preset.label,
                        subtitle = "${preset.width} × ${preset.height}",
                        selected = isSelected,
                        badge = null,
                        testTagName = "resolution_preset_${preset.shortEdge}",
                        onClick = { onSelectResolution(preset) }
                    )
                }

                item { Spacer(modifier = Modifier.height(12.dp)) }
            }
        }
    }

    if (showOriginalPlayer) {
        OriginalVideoPreviewDialog(
            videoUri = source.uri,
            fileName = source.displayName,
            onDismiss = { showOriginalPlayer = false }
        )
    }

    if (showHelpDialog) {
        CompressionHelpDialog(
            hevcSupported = hevcSupported,
            onDismiss = { showHelpDialog = false }
        )
    }

    if (showCustomResDialog) {
        val initialPct = (currentRes as? ResolutionOption.Custom)?.scalePercent ?: 75
        CustomResolutionDialog(
            source = source,
            initialScalePercent = initialPct,
            onDismiss = { showCustomResDialog = false },
            onApply = { w, h, pct ->
                onSelectResolution(ResolutionOption.Custom(w, h, pct))
                showCustomResDialog = false
            }
        )
    }

    if (showCustomSizeDialog) {
        val initialMb = (currentRes as? ResolutionOption.CustomFileSize)?.targetMb
            ?: ((source.fileSizeBytes / (1024f * 1024f)) * 0.25f).coerceIn(2f, 25f)
        CustomFileSizeDialog(
            source = source,
            audioBitrateKbps = config.effectiveAudioBitrateKbps,
            initialTargetMb = initialMb,
            onDismiss = { showCustomSizeDialog = false },
            onApply = { targetMb ->
                onSelectResolution(ResolutionOption.CustomFileSize(targetMb))
                showCustomSizeDialog = false
            }
        )
    }

    tooltipDialog?.let { (title, message) ->
        TooltipInfoDialog(
            title = title,
            message = message,
            onDismiss = { tooltipDialog = null }
        )
    }
}

@Composable
private fun VideoInfoCard(
    fileName: String,
    fileSizeText: String,
    resolutionText: String,
    durationText: String,
    bitrateText: String,
    thumbnail: Bitmap?,
    onPlayClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Left: Square video thumbnail with centered circular Play button overlay
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(onClick = onPlayClick)
                    .testTag("play_original_button"),
                contentAlignment = Alignment.Center
            ) {
                if (thumbnail != null) {
                    Image(
                        bitmap = thumbnail.asImageBitmap(),
                        contentDescription = stringResource(R.string.cd_play_original_video),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Movie,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.30f))
                )
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = stringResource(R.string.cd_play_original_video),
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Right: File name, size icon + text, resolution icon + text
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = fileName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SdStorage,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = fileSizeText,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AspectRatio,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = resolutionText,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                Text(
                    text = "Duration $durationText",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun OutputSettingsCard(
    outputFileName: String,
    copyMetadata: Boolean,
    removeAudio: Boolean,
    hasSourceAudio: Boolean,
    audioVolumePercent: Int,
    onOutputFileNameChange: (String) -> Unit,
    onCopyMetadataChange: (Boolean) -> Unit,
    onCopyMetadataTooltip: () -> Unit,
    onRemoveAudioChange: (Boolean) -> Unit,
    onRemoveAudioTooltip: () -> Unit,
    onAudioVolumeChange: (Int) -> Unit,
    onResetAudioVolume: () -> Unit
) {
    val audioSliderEnabled = !removeAudio && hasSourceAudio
    val volumeSuffix = when {
        audioVolumePercent == 100 -> " ${stringResource(R.string.label_original_volume_suffix)}"
        audioVolumePercent == 0 -> " ${stringResource(R.string.label_muted_suffix)}"
        else -> ""
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = outputFileName,
                onValueChange = onOutputFileNameChange,
                label = { Text(stringResource(R.string.label_output_file_name)) },
                singleLine = true,
                suffix = {
                    Text(
                        text = ".mp4",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Edit,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedLabelColor = MaterialTheme.colorScheme.primary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("output_filename_input")
            )

            // Copy Metadata row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onCopyMetadataChange(!copyMetadata) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = copyMetadata,
                    onCheckedChange = onCopyMetadataChange,
                    colors = CheckboxDefaults.colors(
                        checkedColor = MaterialTheme.colorScheme.primary,
                        checkmarkColor = Color.White
                    ),
                    modifier = Modifier.testTag("copy_metadata_checkbox")
                )
                Text(
                    text = stringResource(R.string.label_copy_metadata),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onCopyMetadataTooltip,
                    modifier = Modifier.testTag("copy_metadata_help")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.HelpOutline,
                        contentDescription = "Copy metadata info",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Remove Audio row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = hasSourceAudio) { onRemoveAudioChange(!removeAudio) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = removeAudio,
                    enabled = hasSourceAudio,
                    onCheckedChange = onRemoveAudioChange,
                    colors = CheckboxDefaults.colors(
                        checkedColor = MaterialTheme.colorScheme.primary,
                        checkmarkColor = Color.White
                    ),
                    modifier = Modifier.testTag("remove_audio_checkbox")
                )
                Text(
                    text = if (hasSourceAudio) stringResource(R.string.label_remove_audio)
                    else "Remove Audio (No audio track)",
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (hasSourceAudio) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onRemoveAudioTooltip,
                    modifier = Modifier.testTag("remove_audio_help")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.HelpOutline,
                        contentDescription = "Remove audio info",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Audio Volume Control (0% to 300%)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .alpha(if (audioSliderEnabled) 1f else 0.42f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${stringResource(R.string.label_audio_volume)} ${audioVolumePercent}%$volumeSuffix",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    TextButton(
                        onClick = onResetAudioVolume,
                        enabled = audioSliderEnabled && audioVolumePercent != 100,
                        modifier = Modifier.testTag("reset_volume_button")
                    ) {
                        Text(
                            text = stringResource(R.string.action_reset),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }

                Slider(
                    value = audioVolumePercent.toFloat(),
                    onValueChange = { onAudioVolumeChange((it / 5f).roundToInt() * 5) },
                    valueRange = 0f..300f,
                    enabled = audioSliderEnabled,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary,
                        inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("audio_volume_slider")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("0%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("100%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("200%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("300%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CodecAndQualityCard(
    config: CompressionConfig,
    plan: CompressionPlan,
    onSelectCodec: (VideoCodec) -> Unit,
    onSelectQualityPreset: (QualityPreset) -> Unit,
    onCustomCrfChange: (Int) -> Unit,
    onCustomAudioBitrateChange: (Int) -> Unit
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
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.section_codec_quality),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            // Compression Mode Selector: Standard (Default) vs Ultra Saver
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                VideoCodec.entries.forEach { codec ->
                    val selected = config.codec == codec
                    Surface(
                        shape = RoundedCornerShape(12.dp),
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
                            .testTag("mode_${codec.shortLabel}")
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = codec.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (selected) {
                                    Box(
                                        modifier = Modifier
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.secondary),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                            }
                            Text(
                                text = codec.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Quality Presets (Small Size, Balanced, High Quality, Custom)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                QualityPreset.entries.forEach { preset ->
                    val selected = config.qualityPreset == preset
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
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = true,
                            selected = selected,
                            borderColor = MaterialTheme.colorScheme.outlineVariant,
                            selectedBorderColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.testTag("quality_preset_${preset.name.lowercase()}")
                    )
                }
            }

            // Custom Compression Level & Audio Quality Fine-Tuner
            AnimatedVisibility(visible = config.qualityPreset == QualityPreset.CUSTOM) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Compression Level",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = when {
                                config.customCrf <= 21 -> "High Quality"
                                config.customCrf <= 26 -> "Balanced"
                                else -> "Max Saving"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    Slider(
                        value = config.customCrf.toFloat(),
                        onValueChange = { onCustomCrfChange(it.roundToInt()) },
                        valueRange = 18f..32f,
                        steps = 13,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.testTag("custom_quality_slider")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Sharper", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Smaller Size", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }

                    if (!config.removeAudio && config.source.hasAudio) {
                        Text(
                            text = "Audio Quality",
                            style = MaterialTheme.typography.labelMedium,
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            audioOptions.forEach { (kbps, label) ->
                                val selected = config.customAudioBitrateKbps == kbps
                                FilterChip(
                                    selected = selected,
                                    onClick = { onCustomAudioBitrateChange(kbps) },
                                    label = { Text(label) },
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

            // Live Estimated Output Banner
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Estimated size: ~${CompressionCalculator.formatFileSize(plan.estimatedOutputBytes)}",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val modeDetail = if (plan.useTargetBitrate) {
                            plan.presetSummaryLabel
                        } else {
                            "${config.codec.displayName} • ${config.qualityPreset.label}"
                        }
                        Text(
                            text = "$modeDetail • Audio ${if (plan.targetAudioBitrateBps == 0) "Off" else "On"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.secondary
                    ) {
                        Text(
                            text = "~${plan.estimatedSavingsPercent}% smaller",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResolutionOptionCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    badge: String?,
    testTagName: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) Color(0xFF1A261B) else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.secondary
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag(testTagName)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (badge != null) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Green checkmark on active item, crisp empty ring on inactive
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondary),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                Surface(
                    shape = CircleShape,
                    color = Color.Transparent,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
                    modifier = Modifier.size(24.dp)
                ) {}
            }
        }
    }
}

@Composable
private fun StickyBottomActionBar(
    onPreviewClick: () -> Unit,
    onCompressClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 8.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Left: Outlined dark button with red border and red text "Preview"
            OutlinedButton(
                onClick = onPreviewClick,
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .testTag("preview_button"),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = Color(0xFF161616),
                    contentColor = MaterialTheme.colorScheme.primary
                )
            ) {
                Text(
                    text = stringResource(R.string.action_preview),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }

            // Right: Solid red filled button with white text "Compress"
            Button(
                onClick = onCompressClick,
                modifier = Modifier
                    .weight(1.35f)
                    .height(52.dp)
                    .testTag("compress_button"),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = Color.White
                )
            ) {
                Text(
                    text = stringResource(R.string.action_compress),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}
