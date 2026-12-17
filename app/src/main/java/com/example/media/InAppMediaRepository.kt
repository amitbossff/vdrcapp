package com.example.media

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

enum class GalleryMediaType {
    VIDEO,
    IMAGE
}

enum class MediaAccessLevel {
    NONE,
    LIMITED,
    FULL
}

data class GalleryMediaItem(
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val lastModifiedMs: Long,
    val mediaType: GalleryMediaType,
    val folderName: String,
    val isAppCompressed: Boolean = false
)

data class MediaAlbum(
    val name: String,
    val count: Int,
    val coverItem: GalleryMediaItem
)

data class GalleryScanResult(
    val videos: List<GalleryMediaItem>,
    val images: List<GalleryMediaItem>,
    val videoAlbums: List<MediaAlbum>,
    val imageAlbums: List<MediaAlbum>
)

/**
 * Native MediaStore gallery repository that loads all device videos and images
 * directly (sorted strictly newest-first) once Photos & Videos permission is granted.
 */
object InAppMediaRepository {

    private val thumbnailCache = object : LruCache<String, Bitmap>(120) {}

    fun requiredMediaPermissions(): Array<String> {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_IMAGES
            )
            else -> arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE
            )
        }
    }

    fun getMediaAccessLevel(context: Context): MediaAccessLevel {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                val hasVideos = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_VIDEO
                ) == PackageManager.PERMISSION_GRANTED
                val hasImages = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_IMAGES
                ) == PackageManager.PERMISSION_GRANTED
                val hasLimited = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                ) == PackageManager.PERMISSION_GRANTED
                when {
                    hasVideos && hasImages -> MediaAccessLevel.FULL
                    hasVideos || hasImages || hasLimited -> MediaAccessLevel.LIMITED
                    else -> MediaAccessLevel.NONE
                }
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                val hasVideos = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_VIDEO
                ) == PackageManager.PERMISSION_GRANTED
                val hasImages = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_MEDIA_IMAGES
                ) == PackageManager.PERMISSION_GRANTED
                if (hasVideos || hasImages) MediaAccessLevel.FULL else MediaAccessLevel.NONE
            }
            else -> {
                val hasStorage = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.READ_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED
                if (hasStorage) MediaAccessLevel.FULL else MediaAccessLevel.NONE
            }
        }
    }

    suspend fun scanMedia(context: Context): GalleryScanResult = withContext(Dispatchers.IO) {
        val videos = queryMediaStoreVideos(context)
        val images = queryMediaStoreImages(context)

        // Build albums sorted by most recent item in each album
        val videoAlbums = videos
            .groupBy { it.folderName }
            .map { (albumName, items) ->
                MediaAlbum(name = albumName, count = items.size, coverItem = items.first())
            }
            .sortedByDescending { it.coverItem.lastModifiedMs }

        val imageAlbums = images
            .groupBy { it.folderName }
            .map { (albumName, items) ->
                MediaAlbum(name = albumName, count = items.size, coverItem = items.first())
            }
            .sortedByDescending { it.coverItem.lastModifiedMs }

        GalleryScanResult(
            videos = videos,
            images = images,
            videoAlbums = videoAlbums,
            imageAlbums = imageAlbums
        )
    }

    private fun queryMediaStoreVideos(context: Context): List<GalleryMediaItem> {
        val result = mutableListOf<GalleryMediaItem>()
        val seenNamesAndSizes = HashSet<String>()

        val projection = mutableListOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            projection.add(MediaStore.Video.Media.RELATIVE_PATH)
        }

        val sortOrder = "${MediaStore.Video.Media.DATE_ADDED} DESC, ${MediaStore.Video.Media.DATE_MODIFIED} DESC"

        runCatching {
            context.contentResolver.query(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                projection.toTypedArray(),
                "${MediaStore.Video.Media.SIZE} > 0",
                null,
                sortOrder
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                val durIdx = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                val addedIdx = cursor.getColumnIndex(MediaStore.Video.Media.DATE_ADDED)
                val modIdx = cursor.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
                val bucketIdx = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
                val relPathIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                } else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        id
                    )
                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null) ?: "Video_$id.mp4"
                    val mime = (if (mimeIdx >= 0) cursor.getString(mimeIdx) else null) ?: "video/mp4"
                    val lowerMime = mime.lowercase(Locale.US)
                    val lowerName = name.lowercase(Locale.US)
                    if (lowerMime.startsWith("image/") ||
                        lowerName.endsWith(".jpg") || lowerName.endsWith(".jpeg") ||
                        lowerName.endsWith(".png") || lowerName.endsWith(".webp") ||
                        lowerName.endsWith(".gif") || lowerName.endsWith(".heic")
                    ) {
                        continue
                    }
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                    val duration = if (durIdx >= 0) cursor.getLong(durIdx) else 0L
                    val dateAddedSec = if (addedIdx >= 0) cursor.getLong(addedIdx) else 0L
                    val dateModSec = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                    val timestampMs = maxOf(dateAddedSec, dateModSec) * 1000L
                    val bucket = (if (bucketIdx >= 0) cursor.getString(bucketIdx) else null)
                        ?.ifBlank { "Videos" } ?: "Videos"
                    val relPath = if (relPathIdx >= 0) cursor.getString(relPathIdx).orEmpty() else ""

                    val isCompressed = !name.startsWith("ScreenRec_", ignoreCase = true) &&
                        (bucket.equals("CoreCompress", ignoreCase = true) ||
                            relPath.contains("CoreCompress", ignoreCase = true))

                    seenNamesAndSizes.add("${name}_$size")
                    result.add(
                        GalleryMediaItem(
                            uriString = contentUri.toString(),
                            displayName = name,
                            mimeType = mime,
                            sizeBytes = size,
                            durationMs = duration,
                            lastModifiedMs = timestampMs,
                            mediaType = GalleryMediaType.VIDEO,
                            folderName = bucket,
                            isAppCompressed = isCompressed
                        )
                    )
                }
            }
        }

        // Also include any app-local compressed videos not yet exported to MediaStore
        val compressedDir = File(context.filesDir, "compressed")
        if (compressedDir.exists() && compressedDir.isDirectory) {
            compressedDir.listFiles()
                ?.filter { it.isFile && it.length() > 0L && it.extension.equals("mp4", ignoreCase = true) }
                ?.forEach { file ->
                    val dedupeKey = "${file.name}_${file.length()}"
                    if (dedupeKey in seenNamesAndSizes) return@forEach
                    val uri = runCatching {
                        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file).toString()
                    }.getOrNull() ?: return@forEach

                    result.add(
                        GalleryMediaItem(
                            uriString = uri,
                            displayName = file.name,
                            mimeType = "video/mp4",
                            sizeBytes = file.length(),
                            durationMs = 0L,
                            lastModifiedMs = file.lastModified(),
                            mediaType = GalleryMediaType.VIDEO,
                            folderName = "CoreCompress",
                            isAppCompressed = true
                        )
                    )
                }
        }

        return result.sortedByDescending { it.lastModifiedMs }
    }

    private fun queryMediaStoreImages(context: Context): List<GalleryMediaItem> {
        val result = mutableListOf<GalleryMediaItem>()

        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DISPLAY_NAME,
            MediaStore.Images.Media.MIME_TYPE,
            MediaStore.Images.Media.SIZE,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.DATE_MODIFIED,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME
        )

        val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC, ${MediaStore.Images.Media.DATE_MODIFIED} DESC"

        runCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                "${MediaStore.Images.Media.SIZE} > 0",
                null,
                sortOrder
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.Images.Media.DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndex(MediaStore.Images.Media.MIME_TYPE)
                val sizeIdx = cursor.getColumnIndex(MediaStore.Images.Media.SIZE)
                val addedIdx = cursor.getColumnIndex(MediaStore.Images.Media.DATE_ADDED)
                val modIdx = cursor.getColumnIndex(MediaStore.Images.Media.DATE_MODIFIED)
                val bucketIdx = cursor.getColumnIndex(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idIdx)
                    val contentUri = ContentUris.withAppendedId(
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                        id
                    )
                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null) ?: "Image_$id.jpg"
                    val mime = (if (mimeIdx >= 0) cursor.getString(mimeIdx) else null) ?: "image/jpeg"
                    val lowerMime = mime.lowercase(Locale.US)
                    val lowerName = name.lowercase(Locale.US)
                    if (lowerMime.startsWith("video/") ||
                        lowerName.endsWith(".mp4") || lowerName.endsWith(".mov") ||
                        lowerName.endsWith(".mkv") || lowerName.endsWith(".webm") ||
                        lowerName.endsWith(".avi") || lowerName.endsWith(".3gp") ||
                        lowerName.endsWith(".m4v")
                    ) {
                        continue
                    }
                    val size = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L
                    val dateAddedSec = if (addedIdx >= 0) cursor.getLong(addedIdx) else 0L
                    val dateModSec = if (modIdx >= 0) cursor.getLong(modIdx) else 0L
                    val timestampMs = maxOf(dateAddedSec, dateModSec) * 1000L
                    val bucket = (if (bucketIdx >= 0) cursor.getString(bucketIdx) else null)
                        ?.ifBlank { "Pictures" } ?: "Pictures"

                    result.add(
                        GalleryMediaItem(
                            uriString = contentUri.toString(),
                            displayName = name,
                            mimeType = mime,
                            sizeBytes = size,
                            durationMs = 0L,
                            lastModifiedMs = timestampMs,
                            mediaType = GalleryMediaType.IMAGE,
                            folderName = bucket,
                            isAppCompressed = false
                        )
                    )
                }
            }
        }

        return result.sortedByDescending { it.lastModifiedMs }
    }

    suspend fun loadThumbnail(
        context: Context,
        item: GalleryMediaItem
    ): Bitmap? {
        thumbnailCache.get(item.uriString)?.let { return it }

        return withContext(Dispatchers.IO) {
            val uri = Uri.parse(item.uriString)
            val bitmap: Bitmap? = if (item.mediaType == GalleryMediaType.VIDEO) {
                loadVideoThumb(context, uri)
            } else {
                loadImageThumb(context, uri)
            }
            if (bitmap != null) {
                thumbnailCache.put(item.uriString, bitmap)
            }
            bitmap
        }
    }

    private fun loadVideoThumb(context: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val thumb = context.contentResolver.loadThumbnail(uri, Size(300, 300), null)
                if (thumb != null) return thumb
            }
        }
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    500_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    300,
                    300
                ) ?: retriever.getScaledFrameAtTime(
                    0L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    300,
                    300
                )
            } else {
                retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } catch (_: Exception) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun loadImageThumb(context: Context, uri: Uri): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val thumb = context.contentResolver.loadThumbnail(uri, Size(300, 300), null)
                if (thumb != null) return thumb
            }
        }
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
            var sampleSize = 1
            while (maxDim / sampleSize > 320) sampleSize *= 2

            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, opts)
            }
        }.getOrNull()
    }

    fun formatDurationHms(durationMs: Long): String {
        val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }

    fun formatCompactSize(bytes: Long): String {
        if (bytes <= 0L) return "0KB"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.1fGB", gb)
            mb >= 10.0 -> "${mb.toInt()}MB"
            mb >= 1.0 -> String.format(Locale.US, "%.1fMB", mb).removeSuffix(".0MB").let {
                if (it.endsWith("MB")) it else "${it}MB"
            }
            else -> "${kb.toInt()}KB"
        }
    }
}
