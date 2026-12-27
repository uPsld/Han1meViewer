package com.yenaly.han1meviewer.logic.downloadlist

import android.net.Uri
import androidx.room.withTransaction
import com.yenaly.han1meviewer.logic.dao.MiscellanyDatabase
import com.yenaly.han1meviewer.logic.model.HanimeVideo
import com.yenaly.han1meviewer.util.ext.applicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.format.DateTimeFormatterBuilder

object DownloadListStore {
    private val db get() = MiscellanyDatabase.instance
    private val dao get() = db.downloadListDao
    private val timestamp = DateTimeFormatterBuilder().appendInstant(3).toFormatter()

    fun observe(videoId: String, version: String?): Flow<DownloadListItem?> =
        dao.observe(videoId, DownloadListItem.versionKey(version))

    fun observeAll(): Flow<List<DownloadListItem>> = dao.observeAll()

    suspend fun add(videoId: String, video: HanimeVideo) {
        val item = DownloadListItem.fromVideo(videoId, video, timestamp.format(Instant.now()))
        dao.insert(listOf(item))
    }

    suspend fun remove(items: List<DownloadListItem>) {
        db.withTransaction {
            items.forEach { dao.delete(it.videoId, it.version, it.addedAt, it.exportedAt) }
        }
    }

    suspend fun requeue(items: List<DownloadListItem>) = updateExportTime(items, null)

    private suspend fun updateExportTime(items: List<DownloadListItem>, exportedAt: String?) {
        db.withTransaction {
            items.forEach {
                dao.setExportedAt(it.videoId, it.version, it.addedAt, it.exportedAt, exportedAt)
            }
        }
    }

    suspend fun export(items: List<DownloadListItem>, uri: Uri) = withContext(Dispatchers.IO) {
        require(uri.scheme == "content")
        exportDownloadList(
            items = items,
            exportedAt = timestamp.format(Instant.now()),
            open = { applicationContext.contentResolver.openOutputStream(uri, "wt") },
            onSaved = ::updateExportTime,
        )
    }
}
