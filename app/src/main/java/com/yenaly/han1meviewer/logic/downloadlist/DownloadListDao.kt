package com.yenaly.han1meviewer.logic.downloadlist

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadListDao {
    @Query("SELECT * FROM download_list WHERE sourceUrl = :sourceUrl AND version = :version")
    fun observe(sourceUrl: String, version: String): Flow<DownloadListItem?>

    @Query("SELECT * FROM download_list ORDER BY addedAt DESC, videoId, version")
    fun observeAll(): Flow<List<DownloadListItem>>

    @Query("SELECT * FROM download_list")
    suspend fun getAll(): List<DownloadListItem>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(items: List<DownloadListItem>)

    @Query(
        """DELETE FROM download_list WHERE sourceUrl = :sourceUrl AND version = :version
           AND addedAt = :addedAt AND exportedAt IS :previous"""
    )
    suspend fun delete(sourceUrl: String, version: String, addedAt: String, previous: String?)

    @Query("DELETE FROM download_list")
    suspend fun deleteAll()

    // A removed and re-added entry must not be marked by an older export.
    @Query(
        """UPDATE download_list SET exportedAt = :exportedAt
           WHERE sourceUrl = :sourceUrl AND version = :version AND addedAt = :addedAt
             AND exportedAt IS :previous"""
    )
    suspend fun setExportedAt(
        sourceUrl: String,
        version: String,
        addedAt: String,
        previous: String?,
        exportedAt: String?,
    )
}
