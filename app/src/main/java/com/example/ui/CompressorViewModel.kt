package com.example.ui

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.compression.CompressionCalculator
import com.example.compression.CompressionConfig
import com.example.compression.CompressionCoordinator
import com.example.compression.CompressionJobState
import com.example.compression.CompressionPlan
import com.example.compression.CompressionResult
import com.example.compression.MediaStoreExporter
import com.example.compression.QualityPreset
import com.example.compression.ResolutionOption
import com.example.compression.VideoCodec
import com.example.compression.VideoCompressionEngine
import com.example.compression.VideoMetadata
import com.example.compression.VideoMetadataExtractor
import com.example.data.AppDatabase
import com.example.data.CompressedVideoEntity
import com.example.data.CompressionHistoryRepository
import com.example.data.DefaultResolutionSetting
import com.example.data.SavedCompressionPreferences
import com.example.data.UserPreferencesRepository
import com.example.media.GalleryMediaItem
import com.example.media.InAppMediaRepository
import com.example.media.MediaAccessLevel
import com.example.media.MediaAlbum
import com.example.recorder.ScreenRecordResolution
import com.example.recorder.ScreenRecordSizeRate
import com.example.recorder.ScreenRecorderCoordinator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

sealed class GallerySaveStatus {
    data object Idle : GallerySaveStatus()
    data object Saving : GallerySaveStatus()
    data class Saved(val message: String) : GallerySaveStatus()
    data class Error(val message: String) : GallerySaveStatus()
}

sealed class WebCompressionState {
    data object Idle : WebCompressionState()
    data object Preparing : WebCompressionState()
    data class Compressing(
        val fileName: String,
        val progressPercent: Int,
        val elapsedMs: Long,
        val etaMs: Long?,
        val modeLabel: String,
        val resolutionLabel: String,
        val qualityLabel: String
    ) : WebCompressionState()
    data class Error(val message: String) : WebCompressionState()
}

class CompressorViewModel(application: Application) : AndroidViewModel(application) {

    private val dao = AppDatabase.getInstance(application).compressedVideoDao()
    private val repository = CompressionHistoryRepository(dao)
    private val userPrefs = UserPreferencesRepository(application)
    private val webCompressionEngine = VideoCompressionEngine(application)

    val hevcSupported: Boolean = webCompressionEngine.isHevcEncodingSupported()

    val savedPreferences: StateFlow<SavedCompressionPreferences> = userPrefs.preferencesFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = SavedCompressionPreferences()
        )

    val history: StateFlow<List<CompressedVideoEntity>> = repository.history
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val totalBytesSaved: StateFlow<Long> = repository.history
        .map { list -> list.sumOf { it.savedBytes } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0L
        )

    val jobState: StateFlow<CompressionJobState> = CompressionCoordinator.jobState

    // In-App Native MediaStore Gallery State (Videos & Images, Newest First)
    private val _mediaAccessLevel = MutableStateFlow(InAppMediaRepository.getMediaAccessLevel(application))
    val mediaAccessLevel: StateFlow<MediaAccessLevel> = _mediaAccessLevel.asStateFlow()

    private val _galleryVideos = MutableStateFlow<List<GalleryMediaItem>>(emptyList())
    val galleryVideos: StateFlow<List<GalleryMediaItem>> = _galleryVideos.asStateFlow()

    private val _galleryImages = MutableStateFlow<List<GalleryMediaItem>>(emptyList())
    val galleryImages: StateFlow<List<GalleryMediaItem>> = _galleryImages.asStateFlow()

    private val _videoAlbums = MutableStateFlow<List<MediaAlbum>>(emptyList())
    val videoAlbums: StateFlow<List<MediaAlbum>> = _videoAlbums.asStateFlow()

    private val _imageAlbums = MutableStateFlow<List<MediaAlbum>>(emptyList())
    val imageAlbums: StateFlow<List<MediaAlbum>> = _imageAlbums.asStateFlow()

    private val _isScanningGallery = MutableStateFlow(false)
    val isScanningGallery: StateFlow<Boolean> = _isScanningGallery.asStateFlow()

    // Inline Web Upload Compression State
    private val _webCompressionState = MutableStateFlow<WebCompressionState>(WebCompressionState.Idle)
    val webCompressionState: StateFlow<WebCompressionState> = _webCompressionState.asStateFlow()

    // Manual Compress Studio State
    private val _isLoadingVideo = MutableStateFlow(false)
    val isLoadingVideo: StateFlow<Boolean> = _isLoadingVideo.asStateFlow()

    private val _selectedVideo = MutableStateFlow<VideoMetadata?>(null)
    val selectedVideo: StateFlow<VideoMetadata?> = _selectedVideo.asStateFlow()

    private val _selectedThumbnail = MutableStateFlow<Bitmap?>(null)
    val selectedThumbnail: StateFlow<Bitmap?> = _selectedThumbnail.asStateFlow()

    private val _config = MutableStateFlow<CompressionConfig?>(null)
    val config: StateFlow<CompressionConfig?> = _config.asStateFlow()

    private val _plan = MutableStateFlow<CompressionPlan?>(null)
    val plan: StateFlow<CompressionPlan?> = _plan.asStateFlow()

    private val _downscalePresets = MutableStateFlow<List<ResolutionOption.Preset>>(emptyList())
    val downscalePresets: StateFlow<List<ResolutionOption.Preset>> = _downscalePresets.asStateFlow()

    private val _activeResult = MutableStateFlow<CompressionResult?>(null)
    val activeResult: StateFlow<CompressionResult?> = _activeResult.asStateFlow()

    private val _gallerySaveStatus = MutableStateFlow<GallerySaveStatus>(GallerySaveStatus.Idle)
    val gallerySaveStatus: StateFlow<GallerySaveStatus> = _gallerySaveStatus.asStateFlow()

    init {
        viewModelScope.launch {
            jobState.collect { state ->
                if (state is CompressionJobState.Completed) {
                    _activeResult.value = state.result
                    _gallerySaveStatus.value = if (state.result.savedToGallery) {
                        GallerySaveStatus.Saved("Saved automatically to Movies/CoreCompress")
                    } else {
                        GallerySaveStatus.Idle
                    }
                    refreshGallery()
                }
            }
        }
        viewModelScope.launch {
            userPrefs.preferencesFlow.collect { saved ->
                ScreenRecorderCoordinator.setSelectedResolution(saved.screenRecordResolution)
                ScreenRecorderCoordinator.setSelectedSizeRate(saved.screenRecordSizeRate)
                ScreenRecorderCoordinator.setAllowSingleAppCapture(saved.allowSingleAppRecording)
                ScreenRecorderCoordinator.setLiveCompressEnabled(saved.liveCompressWhileRecording)
                ScreenRecorderCoordinator.setShowCompressPercentInBubble(saved.showLiveCompressPercentInBubble)
            }
        }
        refreshMediaAccessAndGallery()
    }

    private var lastGalleryScanTimeMs: Long = 0L

    // ---- Native MediaStore Gallery Operations ----

    fun refreshMediaAccessAndGallery(force: Boolean = false) {
        val prevLevel = _mediaAccessLevel.value
        val level = InAppMediaRepository.getMediaAccessLevel(getApplication())
        _mediaAccessLevel.value = level
        if (level != MediaAccessLevel.NONE) {
            val now = System.currentTimeMillis()
            val permissionChanged = prevLevel != level
            if (force || permissionChanged || now - lastGalleryScanTimeMs > 5_000L) {
                refreshGallery()
            }
        }
    }

    fun refreshGallery() {
        val level = InAppMediaRepository.getMediaAccessLevel(getApplication())
        _mediaAccessLevel.value = level
        if (level == MediaAccessLevel.NONE) return
        if (_isScanningGallery.value) return
        viewModelScope.launch {
            _isScanningGallery.value = true
            try {
                val scanResult = InAppMediaRepository.scanMedia(getApplication())
                _galleryVideos.value = scanResult.videos
                _galleryImages.value = scanResult.images
                _videoAlbums.value = scanResult.videoAlbums
                _imageAlbums.value = scanResult.imageAlbums
                lastGalleryScanTimeMs = System.currentTimeMillis()
            } finally {
                _isScanningGallery.value = false
            }
        }
    }

    // ---- All-Rounder Global Settings (Persisted in DataStore) ----

    fun setAutoCompressEnabled(enabled: Boolean) {
        viewModelScope.launch { userPrefs.saveAutoCompress(enabled) }
    }

    fun setGlobalCodec(codec: VideoCodec) {
        viewModelScope.launch { userPrefs.saveCodec(codec) }
        updateConfig { it.copy(codec = codec) }
    }

    fun setGlobalQualityPreset(preset: QualityPreset) {
        viewModelScope.launch { userPrefs.saveQualityPreset(preset) }
        updateConfig {
            it.copy(
                qualityPreset = preset,
                customCrf = if (preset == QualityPreset.CUSTOM) it.customCrf else preset.crf,
                customAudioBitrateKbps = if (preset == QualityPreset.CUSTOM) it.customAudioBitrateKbps else preset.audioBitrateKbps
            )
        }
    }

    fun setGlobalCustomCrf(crf: Int) {
        val clamped = crf.coerceIn(18, 32)
        viewModelScope.launch { userPrefs.saveCustomCrf(clamped) }
        updateConfig { it.copy(qualityPreset = QualityPreset.CUSTOM, customCrf = clamped) }
    }

    fun setGlobalCustomAudioBitrate(kbps: Int) {
        viewModelScope.launch { userPrefs.saveCustomAudioBitrate(kbps) }
        updateConfig { it.copy(qualityPreset = QualityPreset.CUSTOM, customAudioBitrateKbps = kbps) }
    }

    fun setGlobalResolutionSetting(setting: DefaultResolutionSetting) {
        viewModelScope.launch { userPrefs.saveResolutionSetting(setting) }
    }

    fun setGlobalCustomTargetMb(mb: Float) {
        viewModelScope.launch { userPrefs.saveCustomTargetMb(mb) }
    }

    fun setGlobalCopyMetadata(enabled: Boolean) {
        viewModelScope.launch { userPrefs.saveCopyMetadata(enabled) }
        updateConfig { it.copy(copyMetadata = enabled) }
    }

    fun setGlobalRemoveAudio(enabled: Boolean) {
        viewModelScope.launch { userPrefs.saveRemoveAudio(enabled) }
        updateConfig { it.copy(removeAudio = enabled) }
    }

    fun setGlobalAudioVolume(percent: Int) {
        val clamped = percent.coerceIn(0, 300)
        viewModelScope.launch { userPrefs.saveAudioVolume(clamped) }
        updateConfig { it.copy(audioVolumePercent = clamped) }
    }

    fun resetGlobalAudioVolume() {
        setGlobalAudioVolume(100)
    }

    fun setAutoSaveToGallery(enabled: Boolean) {
        viewModelScope.launch { userPrefs.saveAutoSaveToGallery(enabled) }
    }

    fun setScreenRecordResolution(resolution: ScreenRecordResolution) {
        ScreenRecorderCoordinator.setSelectedResolution(resolution)
        ScreenRecorderCoordinator.setSelectedSizeRate(resolution.defaultSizeRate)
        viewModelScope.launch { userPrefs.saveScreenRecordResolution(resolution) }
    }

    fun setScreenRecordSizeRate(rate: ScreenRecordSizeRate) {
        ScreenRecorderCoordinator.setSelectedSizeRate(rate)
        viewModelScope.launch { userPrefs.saveScreenRecordSizeRate(rate) }
    }

    fun setAllowSingleAppRecording(enabled: Boolean) {
        ScreenRecorderCoordinator.setAllowSingleAppCapture(enabled)
        viewModelScope.launch { userPrefs.saveAllowSingleAppRecording(enabled) }
    }

    fun setLiveCompressWhileRecording(enabled: Boolean) {
        ScreenRecorderCoordinator.setLiveCompressEnabled(enabled)
        viewModelScope.launch { userPrefs.saveLiveCompressWhileRecording(enabled) }
    }

    fun setShowLiveCompressPercentInBubble(show: Boolean) {
        ScreenRecorderCoordinator.setShowCompressPercentInBubble(show)
        viewModelScope.launch { userPrefs.saveShowLiveCompressPercentInBubble(show) }
    }

    // ---- Inline Auto-Compression for Website File Upload ----

    fun compressForWebUpload(
        sourceUri: Uri,
        onCompleted: (attachedUri: Uri, bannerMessage: String) -> Unit,
        onFailedOrCancelled: () -> Unit
    ) {
        viewModelScope.launch {
            _webCompressionState.value = WebCompressionState.Preparing
            val app = getApplication<Application>()
            val metadata = VideoMetadataExtractor.extract(app, sourceUri)
            val presets = CompressionCalculator.generateDownscalePresets(metadata)
            val prefs = userPrefs.getSavedPreferences()
            val chosenRes = prefs.resolveResolutionOption(metadata, presets)

            val uploadConfig = CompressionConfig(
                source = metadata,
                outputFileName = metadata.baseFileNameWithoutExtension,
                copyMetadata = prefs.copyMetadata,
                removeAudio = prefs.removeAudio || !metadata.hasAudio,
                audioVolumePercent = prefs.audioVolumePercent,
                codec = prefs.codec,
                qualityPreset = prefs.qualityPreset,
                customCrf = prefs.customCrf,
                customAudioBitrateKbps = prefs.customAudioBitrateKbps,
                resolutionOption = chosenRes,
                isPreviewClip = false
            )
            val uploadPlan = CompressionCalculator.buildPlan(uploadConfig)

            val qualityLabel = if (uploadPlan.useTargetBitrate) {
                uploadPlan.presetSummaryLabel
            } else {
                uploadConfig.qualityPreset.label
            }
            val resolutionLabel = "${uploadPlan.targetWidth} × ${uploadPlan.targetHeight}"
            val modeLabel = uploadPlan.effectiveCodec.displayName

            _webCompressionState.value = WebCompressionState.Compressing(
                fileName = metadata.displayName,
                progressPercent = 0,
                elapsedMs = 0L,
                etaMs = null,
                modeLabel = modeLabel,
                resolutionLabel = resolutionLabel,
                qualityLabel = qualityLabel
            )

            webCompressionEngine.startCompression(
                config = uploadConfig,
                plan = uploadPlan,
                onProgress = { pct, elapsedMs, etaMs ->
                    _webCompressionState.value = WebCompressionState.Compressing(
                        fileName = metadata.displayName,
                        progressPercent = pct,
                        elapsedMs = elapsedMs,
                        etaMs = etaMs,
                        modeLabel = modeLabel,
                        resolutionLabel = resolutionLabel,
                        qualityLabel = qualityLabel
                    )
                },
                onCompleted = { result ->
                    val outputFile = File(result.outputFilePath)
                    val contentUri = runCatching {
                        FileProvider.getUriForFile(
                            app,
                            "${app.packageName}.fileprovider",
                            outputFile
                        )
                    }.getOrElse { Uri.fromFile(outputFile) }

                    val banner = "Compressed ${CompressionCalculator.formatFileSize(result.originalSizeBytes)} → " +
                        "${CompressionCalculator.formatFileSize(result.compressedSizeBytes)} (-${result.savingsPercent}%) & attached!"

                    _webCompressionState.value = WebCompressionState.Idle
                    // Hand compressed file to WebView immediately so upload starts with zero delay
                    onCompleted(contentUri, banner)

                    // Defer secondary history/gallery copy slightly so disk I/O never competes with the active upload
                    viewModelScope.launch(Dispatchers.IO) {
                        delay(3000L)
                        var savedUri: String? = null
                        if (prefs.autoSaveToGallery) {
                            savedUri = MediaStoreExporter.saveVideoToGallery(
                                context = app,
                                sourceFilePath = result.outputFilePath,
                                displayName = result.outputFileName
                            ).getOrNull()?.toString()
                        }
                        dao.insert(
                            CompressedVideoEntity(
                                outputFileName = result.outputFileName,
                                outputFilePath = result.outputFilePath,
                                originalUri = result.originalUri,
                                originalFileName = result.originalFileName,
                                originalSizeBytes = result.originalSizeBytes,
                                compressedSizeBytes = result.compressedSizeBytes,
                                originalWidth = result.originalWidth,
                                originalHeight = result.originalHeight,
                                outputWidth = result.outputWidth,
                                outputHeight = result.outputHeight,
                                durationMs = result.durationMs,
                                codecLabel = result.codecUsed,
                                presetLabel = result.presetLabel,
                                savedToGallery = savedUri != null,
                                galleryUri = savedUri
                            )
                        )
                        if (savedUri != null) {
                            refreshGallery()
                        }
                    }
                },
                onError = { errMsg ->
                    _webCompressionState.value = WebCompressionState.Error(errMsg)
                    onFailedOrCancelled()
                }
            )
        }
    }

    fun cancelWebCompression() {
        webCompressionEngine.cancel()
        _webCompressionState.value = WebCompressionState.Idle
    }

    fun dismissWebCompressionError() {
        _webCompressionState.value = WebCompressionState.Idle
    }

    // ---- Manual Compression Studio Operations ----

    fun onVideoUriSelected(uri: Uri, onReady: () -> Unit) {
        viewModelScope.launch {
            _isLoadingVideo.value = true
            _selectedThumbnail.value = null
            val app = getApplication<Application>()
            val metadata = VideoMetadataExtractor.extract(app, uri)
            val presets = CompressionCalculator.generateDownscalePresets(metadata)
            val savedPrefs = userPrefs.getSavedPreferences()
            val defaultResolution = savedPrefs.resolveResolutionOption(metadata, presets)

            val initialConfig = CompressionConfig(
                source = metadata,
                outputFileName = metadata.baseFileNameWithoutExtension,
                copyMetadata = savedPrefs.copyMetadata,
                removeAudio = savedPrefs.removeAudio || !metadata.hasAudio,
                audioVolumePercent = savedPrefs.audioVolumePercent,
                codec = savedPrefs.codec,
                qualityPreset = savedPrefs.qualityPreset,
                customCrf = savedPrefs.customCrf,
                customAudioBitrateKbps = savedPrefs.customAudioBitrateKbps,
                resolutionOption = defaultResolution,
                isPreviewClip = false
            )

            _selectedVideo.value = metadata
            _downscalePresets.value = presets
            _config.value = initialConfig
            _plan.value = CompressionCalculator.buildPlan(initialConfig)
            _isLoadingVideo.value = false
            onReady()

            val thumb = VideoMetadataExtractor.extractThumbnail(app, metadata.uri)
            _selectedThumbnail.value = thumb
        }
    }

    private fun updateConfig(transform: (CompressionConfig) -> CompressionConfig) {
        val current = _config.value ?: return
        val updated = transform(current)
        _config.value = updated
        _plan.value = CompressionCalculator.buildPlan(updated)
    }

    fun updateOutputFileName(name: String) {
        updateConfig { it.copy(outputFileName = name) }
    }

    fun toggleCopyMetadata(checked: Boolean) {
        setGlobalCopyMetadata(checked)
    }

    fun toggleRemoveAudio(checked: Boolean) {
        setGlobalRemoveAudio(checked)
    }

    fun updateAudioVolume(percent: Int) {
        setGlobalAudioVolume(percent)
    }

    fun resetAudioVolume() {
        resetGlobalAudioVolume()
    }

    fun selectCodec(codec: VideoCodec) {
        setGlobalCodec(codec)
    }

    fun selectQualityPreset(preset: QualityPreset) {
        setGlobalQualityPreset(preset)
    }

    fun updateCustomCrf(crf: Int) {
        setGlobalCustomCrf(crf)
    }

    fun updateCustomAudioBitrate(kbps: Int) {
        setGlobalCustomAudioBitrate(kbps)
    }

    fun selectResolutionOption(option: ResolutionOption) {
        updateConfig { it.copy(resolutionOption = option) }
    }

    fun startPreviewCompression() {
        val current = _config.value ?: return
        val previewConfig = current.copy(isPreviewClip = true)
        val previewPlan = CompressionCalculator.buildPlan(previewConfig)
        _gallerySaveStatus.value = GallerySaveStatus.Idle
        CompressionCoordinator.startJob(getApplication(), previewConfig, previewPlan)
    }

    fun startFullCompression() {
        val current = _config.value ?: return
        val fullConfig = current.copy(isPreviewClip = false)
        val fullPlan = CompressionCalculator.buildPlan(fullConfig)
        _gallerySaveStatus.value = GallerySaveStatus.Idle
        CompressionCoordinator.startJob(getApplication(), fullConfig, fullPlan)
    }

    fun cancelCompression() {
        CompressionCoordinator.cancelActiveJob(getApplication())
    }

    fun resetJobState() {
        CompressionCoordinator.resetToIdle()
    }

    fun saveResultToGallery() {
        val result = _activeResult.value ?: return
        if (_gallerySaveStatus.value is GallerySaveStatus.Saving) return

        viewModelScope.launch {
            _gallerySaveStatus.value = GallerySaveStatus.Saving
            val exportResult = MediaStoreExporter.saveVideoToGallery(
                context = getApplication(),
                sourceFilePath = result.outputFilePath,
                displayName = result.outputFileName
            )
            exportResult.onSuccess { uri ->
                result.historyEntryId?.let { id ->
                    repository.markSavedToGallery(id, uri.toString())
                }
                _gallerySaveStatus.value = GallerySaveStatus.Saved("Saved to Movies/CoreCompress")
            }.onFailure { err ->
                _gallerySaveStatus.value = GallerySaveStatus.Error(
                    err.localizedMessage ?: "Could not save video to Gallery."
                )
            }
        }
    }

    fun shareVideo(filePath: String, title: String) {
        MediaStoreExporter.shareVideo(getApplication(), filePath, title)
    }

    fun openHistoryItem(entity: CompressedVideoEntity) {
        _gallerySaveStatus.value = if (entity.savedToGallery) {
            GallerySaveStatus.Saved("Saved to Movies/CoreCompress")
        } else {
            GallerySaveStatus.Idle
        }
        _activeResult.value = CompressionResult(
            outputFilePath = entity.outputFilePath,
            outputFileName = entity.outputFileName,
            originalUri = entity.originalUri,
            originalFileName = entity.originalFileName,
            originalSizeBytes = entity.originalSizeBytes,
            compressedSizeBytes = entity.compressedSizeBytes,
            originalWidth = entity.originalWidth,
            originalHeight = entity.originalHeight,
            outputWidth = entity.outputWidth,
            outputHeight = entity.outputHeight,
            durationMs = entity.durationMs,
            codecUsed = when {
                entity.codecLabel.contains("265", ignoreCase = true) ||
                    entity.codecLabel.contains("HEVC", ignoreCase = true) -> VideoCodec.H265_HEVC.displayName
                entity.codecLabel.contains("264", ignoreCase = true) ||
                    entity.codecLabel.contains("AVC", ignoreCase = true) -> VideoCodec.H264_AVC.displayName
                else -> entity.codecLabel
            },
            presetLabel = entity.presetLabel,
            elapsedMs = 0L,
            isPreviewClip = false,
            equivalentFfmpegCommand = "",
            historyEntryId = entity.id
        )
    }

    fun deleteHistoryItem(entity: CompressedVideoEntity) {
        viewModelScope.launch {
            repository.deleteEntry(entity)
        }
    }

    override fun onCleared() {
        super.onCleared()
        webCompressionEngine.cancel()
    }
}
