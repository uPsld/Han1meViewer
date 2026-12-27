package com.yenaly.han1meviewer.ui.downloadlist

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yenaly.han1meviewer.logic.downloadlist.DownloadListItem
import com.yenaly.han1meviewer.logic.downloadlist.DownloadListStore
import com.yenaly.han1meviewer.util.text.toSimplified
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface DownloadListEvent {
    data class Saved(val uri: Uri, val count: Int) : DownloadListEvent
    data object Error : DownloadListEvent
}

internal data class IndexedVideo(val item: DownloadListItem) {
    private val title = item.title.toSimplified()
    private val chineseTitle = item.chineseTitle?.toSimplified()

    fun matches(term: String): Boolean = item.videoId.contains(term) ||
        title.contains(term, ignoreCase = true) ||
        chineseTitle?.contains(term, ignoreCase = true) == true
}

class DownloadListViewModel : ViewModel() {
    private val messages = Channel<DownloadListEvent>(Channel.BUFFERED)
    val events = messages.receiveAsFlow()
    private val working = MutableStateFlow(false)
    val busy = working.asStateFlow()

    // Normalize Chinese and Japanese titles once per list change, never on each keystroke.
    internal val items = DownloadListStore.observeAll()
        .map { entries -> entries.map(::IndexedVideo) }
        .flowOn(Dispatchers.Default)
        .catch { messages.send(DownloadListEvent.Error) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    // The system document picker can outlive the composition. Never substitute a new selection.
    private var pending: List<DownloadListItem>? = null

    fun prepareExport(items: List<DownloadListItem>): Boolean {
        if (items.isEmpty() || working.value) return false
        pending = items.toList()
        working.value = true
        return true
    }

    fun finishExport(uri: Uri?) {
        val snapshot = pending
        pending = null
        if (snapshot == null) {
            // The process may have been killed while the picker was open.
            if (uri != null) messages.trySend(DownloadListEvent.Error)
            return
        }
        if (uri == null) {
            working.value = false
            return
        }
        launchWrite {
            val count = DownloadListStore.export(snapshot, uri)
            messages.send(DownloadListEvent.Saved(uri, count))
        }
    }

    fun remove(items: List<DownloadListItem>) {
        if (!working.value) launchWrite { DownloadListStore.remove(items) }
    }

    fun requeue(items: List<DownloadListItem>) {
        if (!working.value) launchWrite { DownloadListStore.requeue(items) }
    }

    private fun launchWrite(write: suspend () -> Unit) {
        working.value = true
        viewModelScope.launch {
            try {
                write()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                messages.send(DownloadListEvent.Error)
            } finally {
                working.value = false
            }
        }
    }
}
