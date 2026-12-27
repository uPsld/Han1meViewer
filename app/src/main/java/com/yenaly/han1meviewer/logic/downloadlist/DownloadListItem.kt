package com.yenaly.han1meviewer.logic.downloadlist

import androidx.room.Entity
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import com.yenaly.han1meviewer.constant.HanimeConstants
import com.yenaly.han1meviewer.logic.model.HanimeVideo
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URI

/** Keep the list independent of the phone's download queue and login session. */
@Serializable
@Entity(tableName = "download_list", primaryKeys = ["sourceUrl", "version"])
@TypeConverters(DownloadListTags::class)
data class DownloadListItem(
    val videoId: String,
    val version: String,
    val versionLabel: String?,
    val title: String,
    val chineseTitle: String?,
    val sourceUrl: String,
    val coverUrl: String,
    val author: String?,
    val description: String?,
    val tags: List<String>,
    val uploadDate: String?,
    val addedAt: String,
    val exportedAt: String? = null,
) {
    val key: String get() = "$sourceUrl#$version"

    companion object {
        fun versionKey(version: String?): String = version?.takeIf { it.isNotBlank() } ?: "main"

        // Mirrors share an ID space. The app's other built-in catalog has independent IDs.
        fun watchUrl(videoId: String, baseUrl: String): String {
            require(videoId.isNotEmpty() && videoId.all { it in '0'..'9' })
            val site = if (baseUrl == HanimeConstants.HANIME_URL[3]) baseUrl
                else HanimeConstants.ANIME_URL.first()
            return site + "watch?v=" + videoId
        }

        fun fromVideo(
            videoId: String,
            video: HanimeVideo,
            addedAt: String,
            baseUrl: String = HanimeConstants.ANIME_URL.first(),
        ): DownloadListItem {
            return DownloadListItem(
                videoId = videoId,
                version = versionKey(video.currentVersionKey),
                versionLabel = video.currentVersion?.title,
                title = video.title,
                chineseTitle = video.chineseTitle,
                sourceUrl = watchUrl(videoId, baseUrl),
                coverUrl = video.coverUrl,
                author = video.artist?.name,
                description = video.introduction,
                tags = video.tags,
                uploadDate = video.uploadTime?.toString(),
                addedAt = addedAt,
            )
        }
    }

    /** Signed thumbnail parameters are only useful on the phone. Never forward them. */
    internal fun forExport(): DownloadListItem {
        val cover = runCatching { URI(coverUrl) }.getOrNull()
        val publicCover = if (cover?.host != null && cover.userInfo == null &&
            (cover.scheme == "https" || cover.scheme == "http")
        ) {
            coverUrl.substringBefore('?').substringBefore('#')
        } else ""
        return copy(coverUrl = publicCover, exportedAt = null)
    }
}

class DownloadListTags {
    @TypeConverter
    fun encode(tags: List<String>): String = Json.encodeToString(tags)

    @TypeConverter
    fun decode(value: String): List<String> = Json.decodeFromString(value)
}
