package com.yenaly.han1meviewer.ui.downloadlist

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.yenaly.han1meviewer.R
import com.yenaly.han1meviewer.logic.downloadlist.DownloadListItem
import com.yenaly.han1meviewer.ui.component.appbar.HanimeTopAppBar
import com.yenaly.han1meviewer.ui.component.content.EmptyContent
import com.yenaly.han1meviewer.ui.component.dialog.ConfirmDialog
import com.yenaly.han1meviewer.util.text.toSimplified
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val JSON_MIME = "application/json"

private val selectionSaver = listSaver<Set<String>, String>(
    save = { it.toList() },
    restore = { it.toSet() },
)

@Composable
fun DownloadListScreen(onBack: () -> Unit, onVideo: (String) -> Unit) {
    val model = viewModel<DownloadListViewModel>()
    val entries by model.items.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val save = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(JSON_MIME),
        model::finishExport,
    )

    var exported by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val (pending, saved) = remember(entries) { entries.partition { it.exportedAt == null } }
    val tabItems = if (exported) saved else pending
    val visible = remember(tabItems, query) {
        if (query.isBlank()) return@remember tabItems
        val term = query.trim().toSimplified()
        tabItems.filter {
            it.videoId.contains(term, ignoreCase = true) ||
                it.title.toSimplified().contains(term, ignoreCase = true) ||
                it.chineseTitle?.toSimplified()?.contains(term, ignoreCase = true) == true
        }
    }
    // 全选、删除和导出只作用于当前标签的可见结果，切换搜索条件时清空选择。
    var selected by rememberSaveable(stateSaver = selectionSaver) { mutableStateOf(emptySet<String>()) }
    val selection = remember(visible, selected) {
        if (selected.isEmpty()) emptyList() else visible.filter { it.key in selected }
    }
    val selecting = selection.isNotEmpty()
    val targets = selection.ifEmpty { visible }
    var deleting by remember { mutableStateOf(false) }

    LaunchedEffect(model, context) {
        model.events.collectLatest { event ->
            when (event) {
                DownloadListEvent.Error -> snackbar.showSnackbar(context.getString(R.string.download_list_error))
                is DownloadListEvent.Saved -> {
                    selected = emptySet()
                    val result = snackbar.showSnackbar(
                        message = context.getString(R.string.download_list_saved, event.count),
                        actionLabel = context.getString(R.string.share),
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        runCatching { shareList(context, event.uri) }.onFailure {
                            snackbar.showSnackbar(context.getString(R.string.download_list_share_error))
                        }
                    }
                }
            }
        }
    }

    fun changeTab(showExported: Boolean) {
        if (exported == showExported) return
        selected = emptySet()
        exported = showExported
    }

    fun back() {
        when {
            busy -> return
            selecting -> selected = emptySet()
            searching -> {
                query = ""
                searching = false
            }
            else -> onBack()
        }
    }
    BackHandler(enabled = busy || selecting || searching) { back() }

    Scaffold(
        topBar = {
            HanimeTopAppBar(
                title = if (selecting) stringResource(R.string.download_list_selected, selection.size)
                    else stringResource(R.string.download_list),
                onBack = ::back,
                actions = {
                    val allSelected = selecting && selection.size == visible.size
                    TextButton(
                        enabled = !busy && visible.isNotEmpty(),
                        onClick = {
                            focus.clearFocus()
                            selected = if (allSelected) emptySet() else visible.map { it.key }.toSet()
                        },
                    ) {
                        Text(stringResource(if (allSelected) R.string.deselect_all else R.string.select_all))
                    }
                    if (selecting) {
                        FilledIconButton(enabled = !busy, onClick = { deleting = true }) {
                            Icon(painterResource(R.drawable.ic_baseline_delete_24), stringResource(R.string.delete))
                        }
                    } else {
                        FilledIconButton(enabled = !busy, onClick = {
                            searching = !searching
                            query = ""
                        }) {
                            if (searching) Icon(Icons.Filled.Clear, stringResource(R.string.close))
                            else Icon(painterResource(R.drawable.ic_baseline_search_24), stringResource(R.string.search))
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (exported && selecting) {
                    TextButton(
                        enabled = !busy,
                        onClick = {
                            model.requeue(selection)
                            selected = emptySet()
                        },
                    ) {
                        Text(stringResource(R.string.download_list_requeue))
                    }
                }
                Button(
                    modifier = Modifier.weight(1f),
                    enabled = !busy && targets.isNotEmpty(),
                    onClick = {
                        focus.clearFocus()
                        if (model.prepareExport(targets)) {
                            val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
                            runCatching { save.launch("download-list-$stamp.json") }.onFailure {
                                model.finishExport(null)
                                scope.launch {
                                    snackbar.showSnackbar(context.getString(R.string.download_list_picker_error))
                                }
                            }
                        }
                    },
                ) {
                    Icon(painterResource(R.drawable.baseline_export_24), null, Modifier.size(18.dp))
                    val label = when {
                        exported -> R.string.download_list_export_again
                        selecting -> R.string.download_list_export_selection
                        query.isNotBlank() -> R.string.download_list_export_matches
                        else -> R.string.download_list_export_all
                    }
                    Text(stringResource(label, targets.size), Modifier.padding(start = 8.dp))
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            PrimaryTabRow(selectedTabIndex = if (exported) 1 else 0) {
                Tab(
                    selected = !exported,
                    enabled = !busy,
                    onClick = { changeTab(false) },
                    text = { Text(stringResource(R.string.download_list_pending, pending.size)) },
                )
                Tab(
                    selected = exported,
                    enabled = !busy,
                    onClick = { changeTab(true) },
                    text = { Text(stringResource(R.string.download_list_exported, saved.size)) },
                )
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (searching) {
                DownloadListSearch(query, enabled = !busy) {
                    if (query != it) selected = emptySet()
                    query = it
                }
            }
            if (visible.isEmpty()) {
                val message = when {
                    query.isNotBlank() -> R.string.download_list_no_matches
                    exported -> R.string.download_list_empty_exported
                    else -> R.string.download_list_empty_pending
                }
                EmptyContent(stringResource(message))
            } else key(exported, query) {
                LazyColumn(contentPadding = PaddingValues(vertical = 4.dp)) {
                    items(visible, key = { it.key }) { item ->
                        val checked = item.key in selected
                        DownloadListRow(
                            item = item,
                            enabled = !busy,
                            checked = checked,
                            onOpen = if (selecting) null else ({ onVideo(item.videoId) }),
                            onToggle = {
                                focus.clearFocus()
                                selected = if (checked) selected - item.key else selected + item.key
                            },
                        )
                    }
                }
            }
        }
    }

    ConfirmDialog(
        visible = deleting && selecting,
        title = stringResource(R.string.download_list_delete, selection.size),
        message = stringResource(R.string.download_list_delete_hint),
        confirmText = stringResource(R.string.delete),
        dismissText = stringResource(R.string.cancel),
        onDismiss = { deleting = false },
        onConfirm = {
            deleting = false
            model.remove(selection)
            selected = emptySet()
        },
    )
}

@Composable
private fun DownloadListSearch(query: String, enabled: Boolean, onQuery: (String) -> Unit) {
    val requester = remember { FocusRequester() }
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            .focusRequester(requester),
        singleLine = true,
        placeholder = { Text(stringResource(R.string.download_list_search)) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(enabled = enabled, onClick = { onQuery("") }) {
                    Icon(Icons.Filled.Clear, stringResource(R.string.download_list_clear_query))
                }
            }
        },
    )
    LaunchedEffect(Unit) { requester.requestFocus() }
}

@Composable
private fun DownloadListRow(
    item: DownloadListItem,
    enabled: Boolean,
    checked: Boolean,
    onOpen: (() -> Unit)?,
    onToggle: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (checked) colors.secondaryContainer else colors.surface)
            .combinedClickable(enabled = enabled, onClick = onOpen ?: onToggle, onLongClick = onToggle)
            .padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AsyncImage(
            model = item.coverUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(88.dp, 60.dp).clip(MaterialTheme.shapes.small)
                .background(colors.surfaceContainerHighest),
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                item.title,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            val version = item.versionLabel?.takeIf { it.isNotBlank() }
                ?: item.version.takeUnless { it == "main" || it.isBlank() }
            Text(
                listOfNotNull("#${item.videoId}", version).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = colors.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val date = remember(item.addedAt, item.exportedAt) {
                runCatching {
                    Instant.parse(item.exportedAt ?: item.addedAt).atZone(ZoneId.systemDefault()).toLocalDate()
                }.getOrNull()
            }
            if (date != null) {
                val dateLabel = if (item.exportedAt == null) R.string.download_list_added_on
                    else R.string.download_list_exported_on
                Text(
                    stringResource(dateLabel, date.toString()),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
        Checkbox(
            modifier = Modifier.semantics { contentDescription = item.title },
            checked = checked,
            enabled = enabled,
            onCheckedChange = { onToggle() },
        )
    }
}

private fun shareList(context: Context, uri: Uri) {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = JSON_MIME
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, context.getString(R.string.share)))
}
