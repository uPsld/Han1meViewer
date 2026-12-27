package com.yenaly.han1meviewer.logic.downloadlist

import com.yenaly.han1meviewer.logic.model.HanimeLink
import com.yenaly.han1meviewer.logic.model.HanimeVideo
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream

class DownloadListTest {
    private val addedAt = "2026-01-01T10:00:00Z"
    private val exportedAt = "2026-01-02T10:00:00Z"
    private val links = linkedMapOf(
        "1080P" to HanimeLink("https://media.example/video.mp4?token=media-secret", "mp4")
    )
    private val video = HanimeVideo(
        title = "星空 \"Episode 1\" 🌌",
        coverUrl = "https://covers.example/1.jpg?signature=cover-secret#private",
        chineseTitle = "星空 第一集",
        introduction = "第一行\n第二行",
        uploadTime = LocalDate(2025, 12, 31),
        videoUrls = links,
        tags = listOf("夜空", "日本語", "A,B"),
        artist = HanimeVideo.Artist("作者", "https://example.org/avatar", "动画"),
        csrfToken = "csrf-secret",
        currentUserId = "private-account",
        versions = listOf(
            HanimeVideo.Version("main", "通常版", null, links),
            HanimeVideo.Version("v1", "特别版", null, links),
        ),
        currentVersionKey = "v1",
    )
    private val item = DownloadListItem.fromVideo("42", video, addedAt)

    @Test
    fun selectedVersionAndMetadataAreCaptured() {
        assertEquals("v1", item.version)
        assertEquals("特别版", item.versionLabel)
        assertEquals("https://hanime1.me/watch?v=42", item.sourceUrl)
        assertEquals(video.title, item.title)
        assertEquals(video.chineseTitle, item.chineseTitle)
        assertEquals(video.coverUrl, item.coverUrl)
        assertEquals("作者", item.author)
        assertEquals(video.introduction, item.description)
        assertEquals(video.tags, item.tags)
        assertEquals("2025-12-31", item.uploadDate)
        assertEquals(addedAt, item.addedAt)
        assertNull(item.exportedAt)
    }

    @Test
    fun singleVersionUsesMainAndKeysDistinguishBothIdAndVersion() {
        val single = video.copy(versions = emptyList(), currentVersionKey = null)
        val main = DownloadListItem.fromVideo("42", single, addedAt)
        assertEquals("main", main.version)
        assertNull(main.versionLabel)
        assertEquals("main", DownloadListItem.versionKey("  "))
        val other = DownloadListItem.fromVideo("43", video, addedAt)
        assertEquals(3, setOf(main.key, item.key, other.key).size)
    }

    @Test
    fun mirrorUrlsShareOneIdentityWithoutLeakingTheMirror() {
        val mirrored = DownloadListItem.fromVideo("42", video, addedAt, "https://private.example/")
        val otherSite = DownloadListItem.fromVideo("42", video, addedAt, "https://javchu.com/")
        assertEquals(item.key, mirrored.key)
        assertEquals("https://javchu.com/watch?v=42", otherSite.sourceUrl)
        assertFalse(item.key == otherSite.key)
    }

    @Test
    fun openingListEntryRestoresTheSelectedVersionWhenStillAvailable() {
        val loaded = video.copy(currentVersionKey = "main", videoUrls = linkedMapOf())
        val restored = loaded.withVersion(item.version)
        assertEquals("v1", restored.currentVersionKey)
        assertEquals(links, restored.videoUrls)
        assertEquals(loaded, loaded.withVersion("obsolete"))
        assertEquals(loaded, loaded.withVersion(null))
    }

    @Test
    fun invalidVideoIdsAreRejectedBeforeBuildingTheWatchUrl() {
        for (id in listOf("", "-1", "４２", "42&token=secret")) {
            assertThrows(IllegalArgumentException::class.java) {
                DownloadListItem.fromVideo(id, video, addedAt)
            }
        }
    }

    @Test
    fun exportDropsCredentialsAndNonWebCoverUrls() {
        for (url in listOf("https://user:pass@example.org/a.jpg", "file:///private/a.jpg", "bad url")) {
            assertEquals("", item.copy(coverUrl = url).forExport().coverUrl)
        }
    }

    @Test
    fun batchExportPreservesUnicodeAndOnlyMarksOriginalRowsAfterClosing() = runBlocking {
        val items = listOf(
            item.copy(exportedAt = "2026-01-01T12:00:00Z"),
            DownloadListItem.fromVideo("42", video.copy(currentVersionKey = "main"), addedAt),
        )
        val output = object : ByteArrayOutputStream() {
            var closed = false
            override fun close() {
                super.close()
                closed = true
            }
        }
        var callbacks = 0
        exportDownloadList(items, exportedAt, { output }) { saved, time ->
            assertTrue(output.closed)
            assertEquals(items, saved)
            assertEquals(exportedAt, time)
            callbacks++
        }
        assertEquals(1, callbacks)

        val json = output.toString("UTF-8")
        val document = Json.parseToJsonElement(json).jsonObject
        assertEquals(setOf("schemaVersion", "exportedAt", "items"), document.keys)
        assertEquals(JsonPrimitive(1), document["schemaVersion"])
        assertEquals(JsonPrimitive(exportedAt), document["exportedAt"])
        val rows = document.getValue("items").jsonArray
        assertEquals(items.size, rows.size)
        rows.forEachIndexed { index, row ->
            assertFalse("exportedAt" in row.jsonObject)
            val expected = items[index].copy(
                coverUrl = "https://covers.example/1.jpg",
                exportedAt = null,
            )
            assertEquals(expected, Json.decodeFromJsonElement<DownloadListItem>(row))
        }
        for (secret in listOf("media.example", "cover-secret", "csrf-secret", "private-account")) {
            assertFalse(json.contains(secret))
        }
    }

    @Test
    fun missingOutputStreamDoesNotMarkItems() {
        assertExportFails<IllegalStateException> { null }
    }

    @Test
    fun writeFailureDoesNotMarkItems() {
        assertExportFails<IOException> {
            object : OutputStream() {
                override fun write(b: Int) {
                    throw IOException("write failed")
                }
            }
        }
    }

    @Test
    fun closeFailureDoesNotMarkItems() {
        assertExportFails<IOException> {
            object : ByteArrayOutputStream() {
                override fun close() {
                    throw IOException("close failed")
                }
            }
        }
    }

    @Test
    fun emptyExportIsRejectedBeforeOpeningTheFile() {
        assertExportFails<IllegalArgumentException>(emptyList()) {
            throw AssertionError("An empty export must not truncate an existing file")
        }
    }

    private inline fun <reified E : Exception> assertExportFails(
        items: List<DownloadListItem> = listOf(item),
        noinline open: () -> OutputStream?,
    ) {
        var saved = false
        assertThrows(E::class.java) {
            runBlocking {
                exportDownloadList(items, exportedAt, open) { _, _ -> saved = true }
            }
        }
        assertFalse(saved)
    }
}
