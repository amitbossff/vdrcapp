package com.example.data

import kotlinx.coroutines.flow.Flow
import java.io.File

class CompressionHistoryRepository(
    private val dao: CompressedVideoDao
) {
    val history: Flow<List<CompressedVideoEntity>> = dao.getAllHistory()

    suspend fun getById(id: Long): CompressedVideoEntity? = dao.getById(id)

    suspend fun insert(entity: CompressedVideoEntity): Long = dao.insert(entity)

    suspend fun markSavedToGallery(id: Long, galleryUri: String) =
        dao.markSavedToGallery(id, galleryUri)

    suspend fun deleteEntry(entity: CompressedVideoEntity) {
        dao.deleteById(entity.id)
        runCatching {
            val file = File(entity.outputFilePath)
            if (file.exists()) file.delete()
        }
    }
}
