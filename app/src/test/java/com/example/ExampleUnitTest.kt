package com.example

import com.example.compression.CompressionCalculator
import com.example.compression.CompressionConfig
import com.example.compression.QualityPreset
import com.example.compression.ResolutionOption
import com.example.compression.VideoCodec
import com.example.compression.VideoMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    private fun samplePortraitVideo() = VideoMetadata(
        uri = "content://media/external/video/media/42",
        displayName = "VID_20261012_193659_289.mp4",
        fileSizeBytes = 58L * 1024L * 1024L,
        width = 240,
        height = 544,
        durationMs = 120_000L,
        bitrateBps = 4_000_000L,
        rotationDegrees = 0,
        frameRate = 30f,
        hasAudio = true,
        mimeType = "video/mp4"
    )

    @Test
    fun `downscale presets preserve aspect ratio and only show resolutions below original`() {
        val presets = CompressionCalculator.generateDownscalePresets(samplePortraitVideo())
        assertEquals(2, presets.size)
        assertEquals("160p", presets[0].label)
        assertEquals(160, presets[0].width)
        assertEquals(362, presets[0].height)
        assertEquals("128p", presets[1].label)
        assertEquals(128, presets[1].width)
        assertEquals(290, presets[1].height)
    }

    @Test
    fun `default resolution auto selects 240p above 240p and original at or below 240p`() {
        val hdVideo = samplePortraitVideo().copy(width = 572, height = 1280)
        val hdPresets = CompressionCalculator.generateDownscalePresets(hdVideo)
        val hdDefault = CompressionCalculator.defaultResolutionOption(hdVideo, hdPresets)
        assertTrue(hdDefault is ResolutionOption.Preset)
        assertEquals(240, (hdDefault as ResolutionOption.Preset).shortEdge)

        val lowResVideo = samplePortraitVideo() // 240x544
        val lowPresets = CompressionCalculator.generateDownscalePresets(lowResVideo)
        val lowDefault = CompressionCalculator.defaultResolutionOption(lowResVideo, lowPresets)
        assertEquals(ResolutionOption.Original, lowDefault)

        val tinyVideo = samplePortraitVideo().copy(width = 160, height = 360)
        val tinyPresets = CompressionCalculator.generateDownscalePresets(tinyVideo)
        assertEquals(ResolutionOption.Original, CompressionCalculator.defaultResolutionOption(tinyVideo, tinyPresets))
    }

    @Test
    fun `default codec is standard h264 and ultra saver yields smaller estimated size`() {
        val hdVideo = samplePortraitVideo().copy(
            width = 1080,
            height = 1920,
            fileSizeBytes = 120L * 1024L * 1024L,
            bitrateBps = 8_000_000L
        )
        val defaultConfig = CompressionConfig(source = hdVideo, outputFileName = "sample")
        assertEquals(VideoCodec.H264_AVC, defaultConfig.codec)

        val hevcPlan = CompressionCalculator.buildPlan(
            defaultConfig.copy(codec = VideoCodec.H265_HEVC, qualityPreset = QualityPreset.BALANCED)
        )
        val avcPlan = CompressionCalculator.buildPlan(
            defaultConfig.copy(codec = VideoCodec.H264_AVC, qualityPreset = QualityPreset.BALANCED)
        )
        assertTrue(hevcPlan.targetVideoBitrateBps < avcPlan.targetVideoBitrateBps)
        assertTrue(hevcPlan.estimatedOutputBytes < hdVideo.fileSizeBytes)
    }

    @Test
    fun `custom file size and libx265 arguments avoid invalid profile flags`() {
        val hdVideo = samplePortraitVideo().copy(width = 720, height = 1280)
        val config = CompressionConfig(
            source = hdVideo,
            outputFileName = "clip",
            copyMetadata = true,
            removeAudio = false,
            audioVolumePercent = 180,
            codec = VideoCodec.H265_HEVC,
            resolutionOption = ResolutionOption.CustomFileSize(12f)
        )
        val plan = CompressionCalculator.buildPlan(config)
        assertTrue(plan.estimatedOutputBytes <= 13L * 1024L * 1024L)
        assertTrue(plan.equivalentFfmpegCommand.contains("-c:v libx265"))
        assertTrue(plan.equivalentFfmpegCommand.contains("open-gop=0"))
        assertTrue(plan.equivalentFfmpegCommand.contains("-fps_mode cfr"))
        assertFalse(plan.equivalentFfmpegCommand.contains("-profile:v main"))
        assertFalse(plan.equivalentFfmpegCommand.contains("profile=main"))
        assertTrue(plan.equivalentFfmpegCommand.contains("-map_metadata 0"))
        assertTrue(plan.equivalentFfmpegCommand.contains("volume=1.80"))

        // Below 320p automatically uses H.264 Main Profile so mobile Gallery players never fail
        val tinyPlan = CompressionCalculator.buildPlan(
            config.copy(source = samplePortraitVideo(), resolutionOption = ResolutionOption.Original)
        )
        assertTrue(tinyPlan.equivalentFfmpegCommand.contains("-c:v libx264"))
        assertTrue(tinyPlan.equivalentFfmpegCommand.contains("-profile:v main"))

        val mutedPlan = CompressionCalculator.buildPlan(config.copy(removeAudio = true))
        assertTrue(mutedPlan.equivalentFfmpegCommand.contains("-an"))
    }

    @Test
    fun `50mb original resolution video compresses into 2 to 8 mb range with ultra saver balanced`() {
        val fiftyMbVideo = VideoMetadata(
            uri = "content://media/external/video/media/99",
            displayName = "camera_clip.mp4",
            fileSizeBytes = 50L * 1024L * 1024L,
            width = 1080,
            height = 1920,
            durationMs = 35_000L,
            bitrateBps = 12_000_000L,
            rotationDegrees = 0,
            frameRate = 30f,
            hasAudio = true,
            mimeType = "video/mp4"
        )
        val plan = CompressionCalculator.buildPlan(
            CompressionConfig(
                source = fiftyMbVideo,
                outputFileName = "camera_clip",
                codec = VideoCodec.H265_HEVC,
                qualityPreset = QualityPreset.BALANCED,
                resolutionOption = ResolutionOption.Original
            )
        )
        assertEquals(1080, plan.targetWidth)
        assertEquals(1920, plan.targetHeight)
        val outMb = plan.estimatedOutputBytes / (1024.0 * 1024.0)
        assertTrue("Expected 2..8 MB, got $outMb MB", outMb in 2.0..8.0)
    }
}
