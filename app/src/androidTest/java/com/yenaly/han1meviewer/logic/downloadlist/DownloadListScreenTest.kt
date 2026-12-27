package com.yenaly.han1meviewer.logic.downloadlist

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.content.FileProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.model.HanimeVideo
import com.yenaly.han1meviewer.ui.downloadlist.DownloadListScreen
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class DownloadListScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun openSavedVersionAndMoveItBackToPending() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val id = System.currentTimeMillis().toString()
        val store = DownloadListStore
        val output = File.createTempFile("list-ui", ".json", context.cacheDir)
        val uri = FileProvider.getUriForFile(context, context.packageName + ".fileProvider", output)
        val video = HanimeVideo(
            title = "List UI $id", coverUrl = "", chineseTitle = null,
            introduction = null, uploadTime = null, videoUrls = linkedMapOf(),
            tags = emptyList(), currentVersionKey = "v1",
        )
        try {
            runBlocking {
                store.add(id, video)
                store.export(listOf(checkNotNull(store.observe(id, "v1").first())), uri)
            }
            var opened: Pair<String, String>? = null
            compose.setContent {
                MaterialTheme {
                    DownloadListScreen(onBack = {}, onVideo = { code, version -> opened = code to version })
                }
            }
            val savedTab = context.getString(R.string.download_list_exported, 1)
            waitForText(savedTab)
            compose.onNodeWithText(savedTab).performClick()
            waitForText(video.title)
            compose.onNodeWithText(video.title).performClick()
            compose.runOnIdle { assertEquals(id to "v1", opened) }
            compose.onNodeWithContentDescription(video.title).performClick()
            compose.onNodeWithText(context.getString(R.string.download_list_requeue)).performClick()
            val pendingTab = context.getString(R.string.download_list_pending, 1)
            waitForText(pendingTab)
            compose.onNodeWithText(pendingTab).performClick()
            waitForText(video.title)
        } finally {
            runBlocking { store.observe(id, "v1").first()?.let { store.remove(listOf(it)) } }
            output.delete()
        }
    }

    private fun waitForText(text: String) {
        compose.waitUntil(timeoutMillis = 15_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
