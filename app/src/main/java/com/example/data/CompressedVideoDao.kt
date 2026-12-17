package com.example.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CompressedVideoDao {
    @Query("SELECT * FROM compressed_videos ORDER BY createdAtMillis DESC")
    fun getAllHistory(): Flow<List<CompressedVideoEntity>>

    @Query("SELECT * FROM compressed_videos WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): CompressedVideoEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(video: CompressedVideoEntity): Long

    @Query("UPDATE compressed_videos SET savedToGallery = 1, galleryUri = :galleryUri WHERE id = :id")
    suspend fun markSavedToGallery(id: Long, galleryUri: String)

    @Query("DELETE FROM compressed_videos WHERE id = :id")
    suspend fun deleteById(id: Long)
}
