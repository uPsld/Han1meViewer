package com.yenaly.han1meviewer.logic.downloadlist

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToStream
import java.io.OutputStream

/** Keep the exchange format independent of the Room entity and full app backup. */
@Serializable
private data class DownloadListExportEntry(
    val fileName: String,
    val sourceUrl: String,
    val videoId: String,
)

/** Only mark the selected snapshot after the provider has accepted and closed the entire file. */
@OptIn(ExperimentalSerializationApi::class)
internal suspend fun exportDownloadList(
    items: List<DownloadListItem>,
    exportedAt: String,
    open: () -> OutputStream?,
    onSaved: suspend (List<DownloadListItem>, String) -> Unit,
): Int {
    require(items.isNotEmpty())
    // Two selected versions can describe the same file once version metadata is omitted.
    val entries = items.map {
        DownloadListExportEntry(fileName = it.title, sourceUrl = it.sourceUrl, videoId = it.videoId)
    }.distinct()
    checkNotNull(open()).buffered().use { Json.encodeToStream(entries, it) }
    onSaved(items, exportedAt)
    return entries.size
}
