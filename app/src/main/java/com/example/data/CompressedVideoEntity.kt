package com.example.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "compressed_videos")
data class CompressedVideoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val outputFileName: String,
    val outputFilePath: String,
    val originalUri: String,
    val originalFileName: String,
    val originalSizeBytes: Long,
    val compressedSizeBytes: Long,
    val originalWidth: Int,
    val originalHeight: Int,
    val outputWidth: Int,
    val outputHeight: Int,
    val durationMs: Long,
    val codecLabel: String,
    val presetLabel: String,
    val savedToGallery: Boolean = false,
    val galleryUri: String? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    val savedBytes: Long
        get() = (originalSizeBytes - compressedSizeBytes).coerceAtLeast(0L)

    val savingsPercent: Int
        get() = if (originalSizeBytes > 0L) {
            (((originalSizeBytes - compressedSizeBytes).toDouble() / originalSizeBytes.toDouble()) * 100.0)
                .toInt()
                .coerceIn(0, 99)
        } else 0
}
