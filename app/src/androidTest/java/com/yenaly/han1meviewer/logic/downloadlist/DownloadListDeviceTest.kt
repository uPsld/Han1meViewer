package com.yenaly.han1meviewer.logic.downloadlist

import android.content.Context
import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yenaly.han1meviewer.logic.BackupManager
import com.yenaly.han1meviewer.logic.dao.MiscellanyDatabase
import com.yenaly.han1meviewer.logic.model.HanimeVideo
import com.yenaly.han1meviewer.ui.downloadlist.DownloadListViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class DownloadListDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val video = HanimeVideo(
        title = "Test 01", coverUrl = "", chineseTitle = "测试 01",
        introduction = null, uploadTime = null, videoUrls = linkedMapOf(),
        tags = listOf("a,b", "测试"),
    )

    @Test
    fun upgradePreservesExistingKeyframesAndSupportsVersionedEntries() = runBlocking {
        val name = "migration-${UUID.randomUUID()}.db"
        try {
            context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
                old.execSQL(
                    """CREATE TABLE HKeyframeEntity (
                        videoCode TEXT NOT NULL PRIMARY KEY, title TEXT NOT NULL,
                        keyframes TEXT NOT NULL, lastModifiedTime INTEGER NOT NULL,
                        createdTime INTEGER NOT NULL, author TEXT)"""
                )
                old.execSQL("INSERT INTO HKeyframeEntity VALUES ('7','existing','[]',1,1,NULL)")
                old.version = 1
            }
            val db = Room.databaseBuilder(context, MiscellanyDatabase::class.java, name)
                .addMigrations(MiscellanyDatabase.Migration1To2).build()
            try {
                assertEquals("existing", db.hKeyframeDao.findBy("7")?.title)
                val dao = db.downloadListDao
                val item = DownloadListItem.fromVideo("7", video, "2026-01-01T10:00:00Z")
                val second = item.copy(
                    version = "v1", author = "作者", description = "旧记录",
                    tags = video.tags, uploadDate = "2025-12-31",
                )
                dao.insert(listOf(item, item, second))
                assertEquals(setOf(item, second), dao.getAll().toSet())
                dao.setExportedAt(item.sourceUrl, "main", item.addedAt, null, "2026-01-02T11:00:00Z")
                dao.insert(listOf(item))
                dao.delete(item.sourceUrl, "main", item.addedAt, null)
                assertNotNull(dao.observe(item.sourceUrl, "main").first()?.exportedAt)
                assertEquals(second, dao.observe(item.sourceUrl, "v1").first())
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
        Unit
    }

    @Test
    fun previousDebugBackupRestoresPendingAndExportedItems() = runBlocking {
        val db = MiscellanyDatabase.instance
        val file = File.createTempFile("old-backup", ".json", context.cacheDir)
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileProvider", file)
        val rollback = IllegalStateException("Roll back test rows")
        try {
            file.writeText(
                """{"version":2,"appVersionCode":1,"appVersionName":"debug+1","downloadList":[
                    {"videoId":"007","version":"main","versionLabel":null,"title":"A","chineseTitle":null,
                     "sourceUrl":"https://hanime1.me/watch?v=007","coverUrl":"","author":null,
                     "description":null,"tags":[],"uploadDate":null,"addedAt":"2026-01-01T01:00:00Z"},
                    {"videoId":"008","version":"v1","versionLabel":"1","title":"B","chineseTitle":null,
                     "sourceUrl":"https://hanime1.me/watch?v=008","coverUrl":"","author":null,
                     "description":null,"tags":[],"uploadDate":null,"addedAt":"2026-01-01T01:00:00Z",
                     "exportedAt":"2026-01-02T01:00:00Z"}]}"""
            )
            db.withTransaction<Unit> {
                BackupManager.importFrom(context, uri)
                val rows = db.downloadListDao.getAll().associateBy { it.videoId }
                assertEquals(2, rows.size)
                assertNull(rows.getValue("007").exportedAt)
                assertEquals("v1", rows.getValue("008").version)
                assertEquals("2026-01-02T01:00:00Z", rows.getValue("008").exportedAt)
                throw rollback
            }
        } catch (error: IllegalStateException) {
            if (error !== rollback) throw error
        } finally {
            file.delete()
        }
    }

    @Test
    fun cancelledPickerAndSuccessfulReexport() = runBlocking {
        val id = "00" + System.currentTimeMillis()
        val store = DownloadListStore
        val output = File.createTempFile("download-list", ".json", context.cacheDir)
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileProvider", output)
        try {
            store.add(id, video)
            val pending = checkNotNull(store.observe(id, null).first())
            val model = DownloadListViewModel()
            assertTrue(model.prepareExport(listOf(pending)))
            assertFalse(model.prepareExport(listOf(pending)))
            model.finishExport(null)
            assertFalse(model.busy.value)
            assertNull(store.observe(id, null).first()?.exportedAt)

            store.add(id, video.copy(currentVersionKey = "v1"))
            val alternate = checkNotNull(store.observe(id, "v1").first())
            assertEquals(1, store.export(listOf(pending, alternate), uri))
            val exported = checkNotNull(store.observe(id, null).first())
            assertNotNull(exported.exportedAt)
            assertEquals(exported.exportedAt, store.observe(id, "v1").first()?.exportedAt)
            val rows = JSONArray(output.readText())
            assertEquals(1, rows.length())
            val row = rows.getJSONObject(0)
            assertEquals(3, row.length())
            assertEquals(video.title, row.get("fileName"))
            assertEquals(pending.sourceUrl, row.get("sourceUrl"))
            assertEquals(id, row.get("videoId"))

            store.requeue(listOf(exported))
            assertEquals(pending, store.observe(id, null).first())
            assertEquals(1, store.export(listOf(pending), uri))
            assertNotNull(store.observe(id, null).first()?.exportedAt)
        } finally {
            store.observe(id, null).first()?.let { store.remove(listOf(it)) }
            store.observe(id, "v1").first()?.let { store.remove(listOf(it)) }
            output.delete()
        }
        assertNull(store.observe(id, null).first())
    }
}
