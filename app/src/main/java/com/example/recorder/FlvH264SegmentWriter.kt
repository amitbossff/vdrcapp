package com.example.recorder

import android.media.MediaFormat
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer

/**
 * Lightweight pure-Kotlin FLV (H.264/AVCC) segment writer for MediaCodec output buffers.
 * Eliminates repeated native MediaMuxer/MPEG4Writer stop-release log errors while preserving
 * exact millisecond frame timestamps and lossless FFmpeg `-c copy` MP4 concatenation.
 */
class FlvH264SegmentWriter(
    outputFile: File,
    format: MediaFormat
) {
    private val out = BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024)
    private var closed = false
    private var headerWritten = false

    private val spsList = mutableListOf<ByteArray>()
    private val ppsList = mutableListOf<ByteArray>()

    init {
        extractCsd(format)
        if (spsList.isNotEmpty() && ppsList.isNotEmpty()) {
            writeHeaderAndSequenceConfig()
        }
    }

    private fun extractCsd(format: MediaFormat) {
        for (key in listOf("csd-0", "csd-1", "csd-2")) {
            val buf = runCatching { format.getByteBuffer(key) }.getOrNull() ?: continue
            val dup = buf.duplicate()
            val bytes = ByteArray(dup.remaining())
            dup.get(bytes)
            ingestCodecConfigBytes(bytes)
        }
    }

    fun ingestCodecConfigBytes(bytes: ByteArray) {
        val nalus = splitAnnexBNalUnits(bytes)
        for (nalu in nalus) {
            if (nalu.isEmpty()) continue
            when (nalu[0].toInt() and 0x1F) {
                7 -> if (spsList.none { it.contentEquals(nalu) }) spsList.add(nalu)
                8 -> if (ppsList.none { it.contentEquals(nalu) }) ppsList.add(nalu)
            }
        }
        if (!headerWritten && spsList.isNotEmpty() && ppsList.isNotEmpty()) {
            writeHeaderAndSequenceConfig()
        }
    }

    private fun writeHeaderAndSequenceConfig() {
        if (headerWritten) return
        headerWritten = true

        // FLV v1 header: 'F', 'L', 'V', version=1, flags=0x01 (video only), headerSize=9 + prevTagSize0=0
        out.write(byteArrayOf(0x46, 0x4C, 0x56, 0x01, 0x01, 0x00, 0x00, 0x00, 0x09))
        writeInt32BE(0)

        val sps = spsList.first()
        val avcConfig = ByteArrayOutputStream().apply {
            write(0x01) // configurationVersion
            write(if (sps.size > 1) sps[1].toInt() else 0x42) // AVCProfileIndication
            write(if (sps.size > 2) sps[2].toInt() else 0x00) // profile_compatibility
            write(if (sps.size > 3) sps[3].toInt() else 0x1F) // AVCLevelIndication
            write(0xFF) // lengthSizeMinusOne = 3 (4-byte lengths)

            val spsCount = spsList.size.coerceAtMost(31)
            write(0xE0 or spsCount)
            for (i in 0 until spsCount) {
                val item = spsList[i]
                write((item.size shr 8) and 0xFF)
                write(item.size and 0xFF)
                write(item)
            }

            val ppsCount = ppsList.size.coerceAtMost(255)
            write(ppsCount)
            for (i in 0 until ppsCount) {
                val item = ppsList[i]
                write((item.size shr 8) and 0xFF)
                write(item.size and 0xFF)
                write(item)
            }
        }.toByteArray()

        val dataSize = 5 + avcConfig.size
        writeFlvTagHeader(
            dataSize = dataSize,
            ptsMs = 0L,
            frameHeaderByte = 0x17, // Keyframe + AVC
            avcPacketType = 0x00    // Sequence header
        )
        out.write(avcConfig)
        writeInt32BE(11 + dataSize)
    }

    fun writeSample(encodedData: ByteBuffer, offset: Int, size: Int, ptsUs: Long, isKeyFrame: Boolean) {
        if (closed || size <= 0) return

        val dup = encodedData.duplicate()
        dup.position(offset)
        dup.limit(offset + size)
        val rawBytes = ByteArray(size)
        dup.get(rawBytes)

        val nalus = splitAnnexBNalUnits(rawBytes)
        if (nalus.isEmpty()) return

        // Capture any inline SPS/PPS before writing first sample if format omitted csd-0/csd-1
        if (!headerWritten) {
            for (nalu in nalus) {
                if (nalu.isEmpty()) continue
                when (nalu[0].toInt() and 0x1F) {
                    7 -> spsList.add(nalu)
                    8 -> ppsList.add(nalu)
                }
            }
            if (spsList.isNotEmpty() && ppsList.isNotEmpty()) {
                writeHeaderAndSequenceConfig()
            } else {
                return
            }
        }

        val avccPayload = ByteArrayOutputStream(size + 16)
        for (nalu in nalus) {
            if (nalu.isEmpty()) continue
            val len = nalu.size
            avccPayload.write((len shr 24) and 0xFF)
            avccPayload.write((len shr 16) and 0xFF)
            avccPayload.write((len shr 8) and 0xFF)
            avccPayload.write(len and 0xFF)
            avccPayload.write(nalu)
        }
        val payloadBytes = avccPayload.toByteArray()
        if (payloadBytes.isEmpty()) return

        val ptsMs = (ptsUs / 1000L).coerceAtLeast(0L)
        val dataSize = 5 + payloadBytes.size
        writeFlvTagHeader(
            dataSize = dataSize,
            ptsMs = ptsMs,
            frameHeaderByte = if (isKeyFrame) 0x17 else 0x27,
            avcPacketType = 0x01 // AVC NALU
        )
        out.write(payloadBytes)
        writeInt32BE(11 + dataSize)
    }

    private fun writeFlvTagHeader(
        dataSize: Int,
        ptsMs: Long,
        frameHeaderByte: Int,
        avcPacketType: Int
    ) {
        // TagType = 9 (video)
        out.write(0x09)
        // DataSize (24-bit BE)
        out.write((dataSize shr 16) and 0xFF)
        out.write((dataSize shr 8) and 0xFF)
        out.write(dataSize and 0xFF)
        // Timestamp (lower 24-bit BE) + TimestampExtended (upper 8-bit)
        val ts = ptsMs.coerceAtLeast(0L)
        out.write(((ts shr 16) and 0xFF).toInt())
        out.write(((ts shr 8) and 0xFF).toInt())
        out.write((ts and 0xFF).toInt())
        out.write(((ts shr 24) and 0xFF).toInt())
        // StreamID = 0 (24-bit)
        out.write(0x00)
        out.write(0x00)
        out.write(0x00)
        // VideoTagHeader (5 bytes): FrameType+CodecID, AVCPacketType, CompositionTime=0
        out.write(frameHeaderByte)
        out.write(avcPacketType)
        out.write(0x00)
        out.write(0x00)
        out.write(0x00)
    }

    private fun writeInt32BE(value: Int) {
        out.write((value shr 24) and 0xFF)
        out.write((value shr 16) and 0xFF)
        out.write((value shr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    fun close() {
        if (closed) return
        closed = true
        runCatching { out.flush() }
        runCatching { out.close() }
    }

    companion object {
        private fun splitAnnexBNalUnits(data: ByteArray): List<ByteArray> {
            val result = mutableListOf<ByteArray>()
            val n = data.size
            var i = 0
            var naluStart = -1

            while (i < n) {
                val startCodeLen = when {
                    i + 3 < n && data[i] == 0.toByte() && data[i + 1] == 0.toByte() &&
                        data[i + 2] == 0.toByte() && data[i + 3] == 1.toByte() -> 4
                    i + 2 < n && data[i] == 0.toByte() && data[i + 1] == 0.toByte() &&
                        data[i + 2] == 1.toByte() -> 3
                    else -> 0
                }
                if (startCodeLen > 0) {
                    if (naluStart >= 0 && i > naluStart) {
                        result.add(data.copyOfRange(naluStart, i))
                    }
                    i += startCodeLen
                    naluStart = i
                } else {
                    i++
                }
            }

            if (naluStart >= 0 && naluStart < n) {
                result.add(data.copyOfRange(naluStart, n))
            } else if (naluStart < 0 && n > 4) {
                // Fallback if encoder emitted length-prefixed AVCC already
                var pos = 0
                while (pos + 4 <= n) {
                    val len = ((data[pos].toInt() and 0xFF) shl 24) or
                        ((data[pos + 1].toInt() and 0xFF) shl 16) or
                        ((data[pos + 2].toInt() and 0xFF) shl 8) or
                        (data[pos + 3].toInt() and 0xFF)
                    pos += 4
                    if (len <= 0 || pos + len > n) break
                    result.add(data.copyOfRange(pos, pos + len))
                    pos += len
                }
            }
            return result
        }
    }
}
