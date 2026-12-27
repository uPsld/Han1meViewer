package com.yenaly.han1meviewer.logic.downloadlist

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToStream
import java.io.OutputStream

@Serializable
private data class DownloadListExport(
    val schemaVersion: Int,
    val exportedAt: String,
    val items: List<DownloadListItem>,
)

/** Only mark the selected snapshot after the provider has accepted and closed the entire file. */
@OptIn(ExperimentalSerializationApi::class)
internal suspend fun exportDownloadList(
    items: List<DownloadListItem>,
    exportedAt: String,
    open: () -> OutputStream?,
    onSaved: suspend (List<DownloadListItem>, String) -> Unit,
) {
    require(items.isNotEmpty())
    val document = DownloadListExport(1, exportedAt, items.map { it.forExport() })
    checkNotNull(open()).buffered().use { Json.encodeToStream(document, it) }
    onSaved(items, exportedAt)
}
