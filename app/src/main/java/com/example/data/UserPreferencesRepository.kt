package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.compression.CompressionCalculator
import com.example.compression.QualityPreset
import com.example.compression.ResolutionOption
import com.example.compression.VideoCodec
import com.example.compression.VideoMetadata
import com.example.recorder.ScreenRecordResolution
import com.example.recorder.ScreenRecordSizeRate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.compressionPrefsDataStore by preferencesDataStore(name = "corecompress_prefs")

enum class DefaultResolutionSetting(val label: String, val shortEdge: Int?) {
    AUTO_240P("Auto (240p)", 240),
    ORIGINAL("Original", null),
    P720("720p", 720),
    P480("480p", 480),
    P360("360p", 360),
    P240("240p", 240),
    P160("160p", 160),
    CUSTOM_SIZE("Target MB", null)
}

data class SavedCompressionPreferences(
    val autoCompressEnabled: Boolean = true,
    val codec: VideoCodec = VideoCodec.H264_AVC,
    val qualityPreset: QualityPreset = QualityPreset.BALANCED,
    val customCrf: Int = 27,
    val customAudioBitrateKbps: Int = 64,
    val resolutionSetting: DefaultResolutionSetting = DefaultResolutionSetting.AUTO_240P,
    val customTargetMb: Float = 5f,
    val copyMetadata: Boolean = true,
    val removeAudio: Boolean = false,
    val audioVolumePercent: Int = 100,
    val autoSaveToGallery: Boolean = true,
    val linkedFolderUris: Set<String> = emptySet(),
    val screenRecordResolution: ScreenRecordResolution = ScreenRecordResolution.P360,
    val screenRecordSizeRate: ScreenRecordSizeRate = ScreenRecordResolution.P360.defaultSizeRate,
    val allowSingleAppRecording: Boolean = false,
    val liveCompressWhileRecording: Boolean = true,
    val showLiveCompressPercentInBubble: Boolean = true,
    val liveCompressedNames: Set<String> = emptySet()
) {
    fun resolveResolutionOption(
        source: VideoMetadata,
        presets: List<ResolutionOption.Preset>
    ): ResolutionOption {
        return when (resolutionSetting) {
            DefaultResolutionSetting.AUTO_240P ->
                CompressionCalculator.defaultResolutionOption(source, presets)
            DefaultResolutionSetting.ORIGINAL ->
                ResolutionOption.Original
            DefaultResolutionSetting.CUSTOM_SIZE ->
                ResolutionOption.CustomFileSize(customTargetMb.coerceIn(0.5f, 500f))
            else -> {
                val targetShort = resolutionSetting.shortEdge
                if (targetShort != null && source.shortEdge > targetShort) {
                    presets.firstOrNull { it.shortEdge == targetShort }
                        ?: CompressionCalculator.defaultResolutionOption(source, presets)
                } else {
                    ResolutionOption.Original
                }
            }
        }
    }
}

class UserPreferencesRepository(private val context: Context) {

    private object Keys {
        val AUTO_COMPRESS = booleanPreferencesKey("auto_compress_enabled")
        val CODEC = stringPreferencesKey("selected_codec")
        val QUALITY_PRESET = stringPreferencesKey("selected_quality_preset")
        val CUSTOM_CRF = intPreferencesKey("custom_crf")
        val CUSTOM_AUDIO_KBPS = intPreferencesKey("custom_audio_kbps")
        val RESOLUTION_SETTING = stringPreferencesKey("resolution_setting")
        val CUSTOM_TARGET_MB = floatPreferencesKey("custom_target_mb")
        val COPY_METADATA = booleanPreferencesKey("copy_metadata")
        val REMOVE_AUDIO = booleanPreferencesKey("remove_audio")
        val AUDIO_VOLUME = intPreferencesKey("audio_volume_percent")
        val AUTO_SAVE_GALLERY = booleanPreferencesKey("auto_save_gallery")
        val LINKED_FOLDERS = stringSetPreferencesKey("linked_folder_uris")
        val SCREEN_RECORD_RES = stringPreferencesKey("screen_record_resolution")
        val SCREEN_RECORD_SIZE_RATE = stringPreferencesKey("screen_record_size_rate")
        val ALLOW_SINGLE_APP_REC = booleanPreferencesKey("allow_single_app_recording")
        val LIVE_COMPRESS_REC = booleanPreferencesKey("live_compress_while_recording")
        val SHOW_LIVE_COMPRESS_PCT_BUBBLE = booleanPreferencesKey("show_live_compress_pct_bubble")
        val LIVE_COMPRESSED_NAMES = stringSetPreferencesKey("live_compressed_names")
    }

    val preferencesFlow: Flow<SavedCompressionPreferences> =
        context.compressionPrefsDataStore.data.map { prefs ->
            val codec = prefs[Keys.CODEC]
                ?.let { name -> VideoCodec.entries.firstOrNull { it.name == name } }
                ?: VideoCodec.H264_AVC
            val preset = prefs[Keys.QUALITY_PRESET]
                ?.let { name -> QualityPreset.entries.firstOrNull { it.name == name } }
                ?: QualityPreset.BALANCED
            val customCrf = (prefs[Keys.CUSTOM_CRF] ?: preset.crf).coerceIn(18, 32)
            val customAudio = prefs[Keys.CUSTOM_AUDIO_KBPS] ?: preset.audioBitrateKbps
            val resSetting = prefs[Keys.RESOLUTION_SETTING]
                ?.let { name -> DefaultResolutionSetting.entries.firstOrNull { it.name == name } }
                ?: DefaultResolutionSetting.AUTO_240P
            val screenRecRes = prefs[Keys.SCREEN_RECORD_RES]
                ?.let { name -> ScreenRecordResolution.entries.firstOrNull { it.name == name } }
                ?: ScreenRecordResolution.P360
            val screenRecSizeRate = prefs[Keys.SCREEN_RECORD_SIZE_RATE]
                ?.let { name -> ScreenRecordSizeRate.entries.firstOrNull { it.name == name } }
                ?: screenRecRes.defaultSizeRate

            SavedCompressionPreferences(
                autoCompressEnabled = prefs[Keys.AUTO_COMPRESS] ?: true,
                codec = codec,
                qualityPreset = preset,
                customCrf = customCrf,
                customAudioBitrateKbps = customAudio,
                resolutionSetting = resSetting,
                customTargetMb = (prefs[Keys.CUSTOM_TARGET_MB] ?: 5f).coerceIn(0.5f, 500f),
                copyMetadata = prefs[Keys.COPY_METADATA] ?: true,
                removeAudio = prefs[Keys.REMOVE_AUDIO] ?: false,
                audioVolumePercent = (prefs[Keys.AUDIO_VOLUME] ?: 100).coerceIn(0, 300),
                autoSaveToGallery = prefs[Keys.AUTO_SAVE_GALLERY] ?: true,
                linkedFolderUris = prefs[Keys.LINKED_FOLDERS] ?: emptySet(),
                screenRecordResolution = screenRecRes,
                screenRecordSizeRate = screenRecSizeRate,
                allowSingleAppRecording = prefs[Keys.ALLOW_SINGLE_APP_REC] ?: false,
                liveCompressWhileRecording = prefs[Keys.LIVE_COMPRESS_REC] ?: true,
                showLiveCompressPercentInBubble = prefs[Keys.SHOW_LIVE_COMPRESS_PCT_BUBBLE] ?: true,
                liveCompressedNames = prefs[Keys.LIVE_COMPRESSED_NAMES] ?: emptySet()
            )
        }

    suspend fun getSavedPreferences(): SavedCompressionPreferences = preferencesFlow.first()

    suspend fun saveAutoCompress(enabled: Boolean) {
        context.compressionPrefsDataStore.edit { it[Keys.AUTO_COMPRESS] = enabled }
    }

    suspend fun saveCodec(codec: VideoCodec) {
        context.compressionPrefsDataStore.edit { it[Keys.CODEC] = codec.name }
    }

    suspend fun saveQualityPreset(preset: QualityPreset) {
        context.compressionPrefsDataStore.edit { it[Keys.QUALITY_PRESET] = preset.name }
    }

    suspend fun saveCustomCrf(crf: Int) {
        context.compressionPrefsDataStore.edit {
            it[Keys.QUALITY_PRESET] = QualityPreset.CUSTOM.name
            it[Keys.CUSTOM_CRF] = crf.coerceIn(18, 32)
        }
    }

    suspend fun saveCustomAudioBitrate(kbps: Int) {
        context.compressionPrefsDataStore.edit {
            it[Keys.QUALITY_PRESET] = QualityPreset.CUSTOM.name
            it[Keys.CUSTOM_AUDIO_KBPS] = kbps
        }
    }

    suspend fun saveResolutionSetting(setting: DefaultResolutionSetting) {
        context.compressionPrefsDataStore.edit { it[Keys.RESOLUTION_SETTING] = setting.name }
    }

    suspend fun saveCustomTargetMb(mb: Float) {
        context.compressionPrefsDataStore.edit {
            it[Keys.RESOLUTION_SETTING] = DefaultResolutionSetting.CUSTOM_SIZE.name
            it[Keys.CUSTOM_TARGET_MB] = mb.coerceIn(0.5f, 500f)
        }
    }

    suspend fun saveCopyMetadata(enabled: Boolean) {
        context.compressionPrefsDataStore.edit { it[Keys.COPY_METADATA] = enabled }
    }

    suspend fun saveRemoveAudio(enabled: Boolean) {
        context.compressionPrefsDataStore.edit { it[Keys.REMOVE_AUDIO] = enabled }
    }

    suspend fun saveAudioVolume(percent: Int) {
        context.compressionPrefsDataStore.edit { it[Keys.AUDIO_VOLUME] = percent.coerceIn(0, 300) }
    }

    suspend fun saveAutoSaveToGallery(enabled: Boolean) {
        context.compressionPrefsDataStore.edit { it[Keys.AUTO_SAVE_GALLERY] = enabled }
    }

    suspend fun saveScreenRecordResolution(resolution: ScreenRecordResolution) {
        context.compressionPrefsDataStore.edit {
            it[Keys.SCREEN_RECORD_RES] = resolution.name
            it[Keys.SCREEN_RECORD_SIZE_RATE] = resolution.defaultSizeRate.name
        }
    }

    suspend fun saveScreenRecordSizeRate(rate: ScreenRecordSizeRate) {
        context.compressionPrefsDataStore.edit { it[Keys.SCREEN_RECORD_SIZE_RATE] = rate.name }
    }

    suspend fun saveAllowSingleAppRecording(enabled: Boolean) {
        context.compressionPrefsDataStore.edit { it[Keys.ALLOW_SINGLE_APP_REC] = enabled }
    }

    suspend fun saveLiveCompressWhileRecording(enabled: Boolean) {
        context.compressionPrefsDataStore.edit { it[Keys.LIVE_COMPRESS_REC] = enabled }
    }

    suspend fun saveShowLiveCompressPercentInBubble(show: Boolean) {
        context.compressionPrefsDataStore.edit { it[Keys.SHOW_LIVE_COMPRESS_PCT_BUBBLE] = show }
    }

    suspend fun recordLiveCompressedName(displayName: String) {
        context.compressionPrefsDataStore.edit { prefs ->
            val current = (prefs[Keys.LIVE_COMPRESSED_NAMES] ?: emptySet()).toMutableList()
            current.remove(displayName)
            current.add(displayName)
            prefs[Keys.LIVE_COMPRESSED_NAMES] = current.takeLast(40).toSet()
        }
    }

    suspend fun addLinkedFolderUri(uriString: String) {
        context.compressionPrefsDataStore.edit { prefs ->
            val current = prefs[Keys.LINKED_FOLDERS] ?: emptySet()
            prefs[Keys.LINKED_FOLDERS] = current + uriString
        }
    }

    suspend fun removeLinkedFolderUri(uriString: String) {
        context.compressionPrefsDataStore.edit { prefs ->
            val current = prefs[Keys.LINKED_FOLDERS] ?: emptySet()
            prefs[Keys.LINKED_FOLDERS] = current - uriString
        }
    }
}
