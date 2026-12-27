package com.yenaly.han1meviewer.logic.downloadlist

import android.content.Context
import androidx.core.content.FileProvider
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yenaly.han1meviewer.logic.dao.MiscellanyDatabase
import com.yenaly.han1meviewer.logic.model.HanimeVideo
import com.yenaly.han1meviewer.ui.downloadlist.DownloadListViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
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
                val second = item.copy(version = "v1")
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
    fun cancelledPickerAndSuccessfulReexport() = runBlocking {
        val id = System.currentTimeMillis().toString()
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

            store.export(listOf(pending), uri)
            val exported = checkNotNull(store.observe(id, null).first())
            assertNotNull(exported.exportedAt)
            val json = JSONObject(output.readText())
            assertEquals(id, json.getJSONArray("items").getJSONObject(0).getString("videoId"))
            assertEquals(exported.exportedAt, json.getString("exportedAt"))

            store.requeue(listOf(exported))
            assertEquals(pending, store.observe(id, null).first())
            store.export(listOf(pending), uri)
            assertNotNull(store.observe(id, null).first()?.exportedAt)
        } finally {
            store.observe(id, null).first()?.let { store.remove(listOf(it)) }
            output.delete()
        }
        assertNull(store.observe(id, null).first())
    }
}
