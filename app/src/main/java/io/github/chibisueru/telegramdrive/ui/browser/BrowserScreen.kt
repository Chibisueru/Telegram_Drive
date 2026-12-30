@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.chibisueru.telegramdrive.ui.browser

import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.material3.FilledIconButton
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.platform.LocalConfiguration
import io.github.chibisueru.telegramdrive.shared.ui.rememberPages
import androidx.compose.foundation.pager.HorizontalPager
import io.github.chibisueru.telegramdrive.shared.ui.Bubble
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Button
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.animation.Crossfade
import io.github.chibisueru.telegramdrive.shared.music.LocalBottomSpace
import io.github.chibisueru.telegramdrive.shared.ui.ShapedIcon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.LoadingIndicator
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarOutline
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.ViewHeadline
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.filled.DriveFolderUpload
import io.github.chibisueru.telegramdrive.ui.components.VerticalScrollbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.chibisueru.telegramdrive.container
import io.github.chibisueru.telegramdrive.data.SortMode
import io.github.chibisueru.telegramdrive.data.TRASH_DAYS
import io.github.chibisueru.telegramdrive.data.ViewMode
import io.github.chibisueru.telegramdrive.ui.appViewModel
import kotlinx.coroutines.launch

private sealed interface Dialog {
    data object NewFolder : Dialog
    data class Rename(val item: DriveItem) : Dialog
    data class Move(val items: List<DriveItem>) : Dialog
    data class Copy(val items: List<DriveItem>) : Dialog
    data class Share(val items: List<DriveItem>) : Dialog
    data class DeleteForever(val items: List<DriveItem>) : Dialog
    data object EmptyTrash : Dialog
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen(onOpenFile: (String) -> Unit, onTransfers: () -> Unit) {
    val vm = appViewModel { c, _ -> BrowserViewModel(c) }
    val items by vm.items.collectAsStateWithLifecycle()
    val path by vm.path.collectAsStateWithLifecycle()
    val folderId by vm.currentFolderId.collectAsStateWithLifecycle()
    val special by vm.special.collectAsStateWithLifecycle()
    val searching by vm.searchActive.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val allFolders by vm.allFolders.collectAsStateWithLifecycle()
    val selection by vm.selection.collectAsStateWithLifecycle()
    val currentSort by vm.currentSort.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    var actionsFor by remember { mutableStateOf<DriveItem?>(null) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showViewMenu by remember { mutableStateOf(false) }
    val viewMode = settings?.viewMode ?: ViewMode.LIST
    val inTrash = special == Special.TRASH
    val inFolder = folderId != null && special == null && !searching
    // My Drive, Favorites, Recent and Trash, to swipe between.
    val pager = rememberPages(special?.let { it.ordinal + 1 } ?: 0, Special.entries.size + 1) { page ->
        if (!searching) if (page == 0) vm.showDrive() else vm.openSpecial(Special.entries[page - 1])
    }
    val selecting = !selection.isEmpty

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            // With an action ("Undo") Material keeps a snackbar up forever unless it's given a duration.
            val result = snackbar.showSnackbar(e.message, actionLabel = e.actionLabel, withDismissAction = e.actionLabel != null,
                duration = if (e.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) e.action?.invoke()
        }
    }

    // Sending copies: ready, the share sheet; until then how far, with a way out (big folders take a while).
    LaunchedEffect(Unit) {
        vm.shareReady.collect { ready ->
            context.container.appLock.allowExternalActivity()
            context.startActivity(io.github.chibisueru.telegramdrive.transfer.Sharing.intent(ready, "Send ${if (ready.uris.size == 1) "a copy" else "${ready.uris.size} copies"}"))
        }
    }
    val sharing by vm.sharing.collectAsStateWithLifecycle()
    sharing?.let { p ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Getting them ready") },
            text = {
                Column {
                    Text("Downloading what isn't on the phone yet; folders go as .zip.", style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
                }
            },
            confirmButton = { TextButton(vm::cancelShare) { Text("Cancel") } },
        )
    }

    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) {
            vm.uploadFolder(tree)
            if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    // "Take a photo": the camera app saves it to [photo], which is then uploaded here.
    var photo by remember { mutableStateOf<android.net.Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = photo
        photo = null
        if (ok && uri != null) vm.upload(listOf(uri))
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        vm.upload(uris)
        if (uris.isNotEmpty() &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    BackHandler(enabled = selecting) { vm.clearSelection() }
    BackHandler(enabled = !selecting && searching) { vm.setSearchActive(false) }
    BackHandler(enabled = !selecting && !searching && (folderId != null || special != null)) { vm.goUp() }

    fun open(item: DriveItem) = when {
        inTrash -> actionsFor = item // trashed items can only be restored or deleted
        item is DriveItem.Folder -> vm.openFolder(item.id)
        // Markdown opens for writing.
        item is DriveItem.File && item.name.substringAfterLast('.', "").lowercase() in setOf("md", "markdown") && item.file.remoteId.isNotEmpty() ->
            vm.openNote(item.file)
        else -> onOpenFile(item.id)
    }
    /** Tap: toggles while selecting, opens otherwise. Long press: selects. */
    fun onClick(item: DriveItem) { if (!vm.tap(item, long = false)) open(item) }
    fun onLongClick(item: DriveItem) { vm.tap(item, long = true) }

    Box(Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = io.github.chibisueru.telegramdrive.shared.ui.pageColor(),
        contentColor = MaterialTheme.colorScheme.onSurface,
        // The bottom navigation bar (in MainScreen) already handles the bottom inset.
        contentWindowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
        snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = LocalBottomSpace.current)) },
        topBar = {
            // Held sideways a phone is short: everything goes in one row, so the files keep the screen.
            val short = LocalConfiguration.current.screenHeightDp < 480
            @Composable
            fun Selection(modifier: Modifier) = Crossfade(selecting, modifier, label = "title") { showSelection ->
                if (showSelection) SelectionBar(
                    count = selection.size,
                    inTrash = inTrash,
                    onClose = vm::clearSelection,
                    onSelectAll = vm::selectAll,
                    onAction = { action ->
                        val chosen = vm.selectedItems()
                        if (chosen.isNotEmpty()) when (action) {
                            BulkAction.DOWNLOAD -> vm.download(chosen)
                            BulkAction.ZIP -> vm.downloadAsOne(chosen)
                            BulkAction.SHARE -> vm.share(chosen)
                            BulkAction.SHARE_PEOPLE -> dialog = Dialog.Share(chosen)
                            BulkAction.STAR -> vm.setStarred(chosen, !chosen.all { it.starred })
                            BulkAction.MOVE -> dialog = Dialog.Move(chosen)
                            BulkAction.COPY -> dialog = Dialog.Copy(chosen)
                            BulkAction.TRASH -> vm.trash(chosen)
                            BulkAction.RESTORE -> vm.restore(chosen)
                            BulkAction.DELETE_FOREVER -> dialog = Dialog.DeleteForever(chosen)
                        }
                    },
                    allStarred = vm.selectedItems().let { it.isNotEmpty() && it.all { i -> i.starred } },
                ) else Row(Modifier.fillMaxSize().padding(start = if (inFolder) 4.dp else 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (inFolder) IconButton({ vm.goUp() }, IconButtonDefaults.shapes()) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Up") }
                    Text(
                        path.lastOrNull()?.name?.takeIf { inFolder } ?: "Drive",
                        style = if (inFolder) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.displaySmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    IconButton({ vm.setSearchActive(!searching) }, IconButtonDefaults.shapes()) { Icon(Icons.Default.Search, "Search") }
                    io.github.chibisueru.telegramdrive.ui.music.TransfersButton(onTransfers)
                }
            }
            @Composable
            fun ViewAndSort() {
                Box {
                    FilledTonalIconButton({ showViewMenu = true }, IconButtonDefaults.shapes()) { Icon(viewMode.icon(), "View: ${viewMode.label()}") }
                    DropdownMenu(expanded = showViewMenu, onDismissRequest = { showViewMenu = false }) {
                        ViewMode.entries.forEach { mode ->
                            DropdownMenuItem(
                                text = { Text(mode.label()) },
                                leadingIcon = { Icon(mode.icon(), null) },
                                trailingIcon = { if (viewMode == mode) Icon(Icons.Default.Check, null) },
                                onClick = { vm.setViewMode(mode); showViewMenu = false },
                            )
                        }
                    }
                }
                if (special != Special.RECENT && !inTrash) Box {
                    FilledTonalIconButton({ showSortMenu = true }, IconButtonDefaults.shapes()) { Icon(Icons.AutoMirrored.Filled.Sort, "Sort") }
                    DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                        Text(
                            if (special == null && !searching) "Sort this folder" else "Sort this view",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                        SortMode.entries.forEach { mode ->
                            DropdownMenuItem(
                                text = { Text(mode.label()) },
                                trailingIcon = { if (currentSort == mode) Icon(Icons.Default.Check, null) },
                                onClick = { vm.setSort(mode); showSortMenu = false },
                            )
                        }
                    }
                }
            }
            @Composable
            fun SearchField(modifier: Modifier) {
                val focus = remember { FocusRequester() }
                OutlinedTextField(
                    query, { vm.query.value = it }, singleLine = true, placeholder = { Text("Search your drive") }, shape = CircleShape,
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    trailingIcon = { IconButton(onClick = { vm.setSearchActive(false) }) { Icon(Icons.Default.Close, "Close search") } },
                    modifier = modifier.focusRequester(focus),
                )
                LaunchedEffect(Unit) { focus.requestFocus() }
            }
            @Composable
            fun Bubbles(modifier: Modifier, padding: PaddingValues) = LazyRow(contentPadding = padding, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
                item { Bubble("My Drive", !searching && pager.targetPage == 0) { vm.setSearchActive(false); if (special == null) vm.openFolder(null) else vm.showDrive() } }
                items(listOf(Special.FAVORITES, Special.RECENT, Special.TRASH)) { sp ->
                    Bubble(sp.title, !searching && pager.targetPage == sp.ordinal + 1) { vm.setSearchActive(false); vm.openSpecial(sp) }
                }
            }

            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
                if (short) {
                    // ---- One row: title, the views (or the search box), then the buttons ----
                    Box(Modifier.fillMaxWidth().height(60.dp)) {
                        if (selecting) Selection(Modifier.fillMaxSize())
                        else Row(Modifier.fillMaxSize().padding(start = if (inFolder) 4.dp else 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (inFolder) IconButton({ vm.goUp() }, IconButtonDefaults.shapes()) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Up") }
                            Text(
                                path.lastOrNull()?.name?.takeIf { inFolder } ?: "Drive",
                                style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 220.dp).padding(end = 8.dp),
                            )
                            if (searching) SearchField(Modifier.weight(1f).padding(horizontal = 4.dp))
                            else Bubbles(Modifier.weight(1f), PaddingValues(horizontal = 4.dp))
                            when {
                                inTrash -> TextButton({ dialog = Dialog.EmptyTrash }, enabled = !items.isNullOrEmpty()) { Text("Empty trash") }
                            }
                            ViewAndSort()
                            if (!searching) IconButton({ vm.setSearchActive(true) }, IconButtonDefaults.shapes()) { Icon(Icons.Default.Search, "Search") }
                            io.github.chibisueru.telegramdrive.ui.music.TransfersButton(onTransfers)
                        }
                    }
                    return@Column
                }
                // ---- Title, or the selection bar in its place ---- (the same height, so the files don't move)
                Selection(Modifier.fillMaxWidth().padding(top = 8.dp).height(64.dp))
                if (searching) SearchField(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                Bubbles(Modifier.padding(top = 6.dp, bottom = 2.dp), PaddingValues(horizontal = 16.dp))
                if (!searching && special == null && path.isNotEmpty()) Breadcrumbs(path.map { it.id to it.name }, onClick = { vm.openFolder(it) })
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    when {
                        inTrash -> FilledTonalButton({ dialog = Dialog.EmptyTrash }, ButtonDefaults.shapes(), enabled = !items.isNullOrEmpty()) { Text("Empty trash") }
                    }
                    val n = items?.size ?: 0
                    Text(
                        if (inTrash) "Deleted for good after $TRASH_DAYS days" else if (n == 1) "1 item" else "$n items",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                    )
                    ViewAndSort()
                }
            }
        },
    ) { padding ->
        // Pull down to check for changes made on other devices right away.
        PullToRefreshBox(isRefreshing = refreshing, onRefresh = vm::refresh, modifier = Modifier.padding(padding)) {
        @Composable
        fun Page(list: List<DriveItem>?, sp: Special?) = AnimatedContent(
            targetState = Triple(if (sp == null) folderId else null, searching, viewMode),
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "folder",
        ) { (_, _, mode) ->
            when {
                list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(64.dp)) }
                list.isEmpty() -> EmptyState(searching = searching, special = sp)
                mode == ViewMode.LIST || mode == ViewMode.COMPACT -> Box(Modifier.fillMaxSize()) {
                    val listState = rememberLazyListState()
                    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp + LocalBottomSpace.current)) {
                        itemsIndexed(list, key = { _, it -> it.id }) { i, item ->
                            DriveRow(item, compact = mode == ViewMode.COMPACT, first = i == 0, last = i == list.lastIndex, selected = item.id in selection,
                                onClick = { onClick(item) }, onMore = { actionsFor = item }, onLongClick = { onLongClick(item) })
                        }
                    }
                    VerticalScrollbar(listState, Modifier.align(Alignment.CenterEnd))
                }
                else -> {
                    val (cell, gap) = when (mode) {
                        ViewMode.GALLERY -> 110.dp to 3.dp
                        ViewMode.LARGE_GRID -> 260.dp to 16.dp
                        else -> 160.dp to 12.dp
                    }
                    val gridState = rememberLazyGridState()
                    Box(Modifier.fillMaxSize()) {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(cell),
                        contentPadding = PaddingValues(start = gap, end = gap, top = gap, bottom = 24.dp + LocalBottomSpace.current),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                        verticalArrangement = Arrangement.spacedBy(gap),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(list, key = { it.id }) { item ->
                            Selectable(item.id in selection) {
                                if (mode == ViewMode.GALLERY) DriveGalleryTile(item, onClick = { onClick(item) }, onMore = { actionsFor = item }, onLongClick = { onLongClick(item) })
                                else DriveGridCell(item, onClick = { onClick(item) }, onMore = { actionsFor = item }, onLongClick = { onLongClick(item) })
                            }
                        }
                    }
                    VerticalScrollbar(gridState, Modifier.align(Alignment.CenterEnd))
                    }
                }
            }
        }
        if (searching) Page(items, special)
        else HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !selecting) { page ->
            val sp = if (page == 0) null else Special.entries[page - 1]
            val list by vm.pages.getValue(sp).collectAsStateWithLifecycle()
            Page(list, sp)
        }
        }
    }
    // New folder, uploads, a photo and a new note: the + button, bottom right, over the dock's corner.
    if (!searching && special == null && !selecting) io.github.chibisueru.telegramdrive.shared.ui.AddButton(listOf(
        io.github.chibisueru.telegramdrive.shared.ui.AddAction("New folder", Icons.Default.CreateNewFolder) { dialog = Dialog.NewFolder },
        io.github.chibisueru.telegramdrive.shared.ui.AddAction("Upload files", Icons.Default.UploadFile) {
            context.container.appLock.allowExternalActivity(); picker.launch(arrayOf("*/*"))
        },
        io.github.chibisueru.telegramdrive.shared.ui.AddAction("Upload a folder", Icons.Default.DriveFolderUpload) {
            context.container.appLock.allowExternalActivity(); folderPicker.launch(null)
        },
        io.github.chibisueru.telegramdrive.shared.ui.AddAction("Take a photo", Icons.Default.PhotoCamera) {
            val dir = java.io.File(context.cacheDir, "camera").apply { mkdirs() }
            val name = "Photo " + java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss")) + ".jpg"
            val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.files", java.io.File(dir, name))
            photo = uri
            context.container.appLock.allowExternalActivity()
            camera.launch(uri)
        },
        io.github.chibisueru.telegramdrive.shared.ui.AddAction("New note", Icons.AutoMirrored.Filled.NoteAdd) { vm.newNote() },
    ), Modifier.padding(end = 16.dp, bottom = 16.dp + LocalBottomSpace.current))
    }

    actionsFor?.let { item ->
        val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        fun act(block: () -> Unit) {
            scope.launch { state.hide() }.invokeOnCompletion { actionsFor = null; block() }
        }
        ModalBottomSheet(onDismissRequest = { actionsFor = null }, sheetState = state) {
            ItemActions(
                item = item,
                inTrash = inTrash,
                onOpen = { act { open(item) } },
                onDownload = { act { vm.download(listOf(item)) } },
                onRename = { act { dialog = Dialog.Rename(item) } },
                onMove = { act { dialog = Dialog.Move(listOf(item)) } },
                onCopy = { act { dialog = Dialog.Copy(listOf(item)) } },
                onShare = { act { vm.share(listOf(item)) } },
                onSharePeople = { act { dialog = Dialog.Share(listOf(item)) } },
                onStar = { act { vm.setStarred(listOf(item), !item.starred) } },
                onTrash = { act { vm.trash(listOf(item)) } },
                onRestore = { act { vm.restore(listOf(item)) } },
                onDeleteForever = { act { dialog = Dialog.DeleteForever(listOf(item)) } },
            )
        }
    }

    when (val d = dialog) {
        Dialog.NewFolder -> NameDialog("New folder", "", "Create", onDismiss = { dialog = null }) {
            vm.createFolder(it); dialog = null
        }
        is Dialog.Rename -> NameDialog("Rename", d.item.name, "Rename", onDismiss = { dialog = null }) {
            vm.rename(d.item, it); dialog = null
        }
        is Dialog.Move -> MoveDialog(
            title = if (d.items.size == 1) "Move “${d.items[0].name}”" else "Move ${d.items.size} items",
            folders = allFolders,
            exclude = d.items.filterIsInstance<DriveItem.Folder>().map { it.id }.toSet(),
            onDismiss = { dialog = null },
        ) { vm.move(d.items, it); dialog = null }
        is Dialog.Copy -> MoveDialog(
            title = if (d.items.size == 1) "Copy “${d.items[0].name}”" else "Copy ${d.items.size} items",
            folders = allFolders,
            confirmLabel = "Copy here",
            exclude = d.items.filterIsInstance<DriveItem.Folder>().map { it.id }.toSet(),
            onDismiss = { dialog = null },
        ) { vm.copy(d.items, it); dialog = null }
        is Dialog.Share -> io.github.chibisueru.telegramdrive.shared.ui.SendToChatDialog(
            context.container.send, if (d.items.size == 1) "“${d.items[0].name}”" else "${d.items.size} items",
            d.items.filterIsInstance<DriveItem.File>().map { it.id }, d.items.filterIsInstance<DriveItem.Folder>().map { it.id },
            onDismiss = { dialog = null; vm.clearSelection() }, onSent = { vm.say(it) },
        )
        is Dialog.DeleteForever -> DeleteForeverDialog(
            label = if (d.items.size == 1) "“${d.items[0].name}”" else "${d.items.size} items",
            onDismiss = { dialog = null },
        ) { vm.deleteForever(d.items); dialog = null }
        Dialog.EmptyTrash -> DeleteForeverDialog(label = "everything in the trash", onDismiss = { dialog = null }) {
            vm.emptyTrash(); dialog = null
        }
        null -> Unit
    }
}

private enum class BulkAction { DOWNLOAD, ZIP, SHARE, SHARE_PEOPLE, STAR, MOVE, COPY, TRASH, RESTORE, DELETE_FOREVER }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionBar(
    count: Int,
    inTrash: Boolean,
    allStarred: Boolean,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onAction: (BulkAction) -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClose, IconButtonDefaults.shapes()) { Icon(Icons.Default.Close, "Cancel selection") }
            Text("$count", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            @Composable
            fun act(icon: ImageVector, label: String, onClick: () -> Unit) = IconButton(onClick, IconButtonDefaults.shapes()) { Icon(icon, label) }
            act(Icons.Default.SelectAll, "Select all", onSelectAll)
            if (inTrash) {
                act(Icons.Default.RestoreFromTrash, "Restore") { onAction(BulkAction.RESTORE) }
                act(Icons.Default.DeleteForever, "Delete permanently") { onAction(BulkAction.DELETE_FOREVER) }
            } else {
                act(Icons.Default.Download, "Download") { onAction(BulkAction.DOWNLOAD) }
                act(Icons.AutoMirrored.Filled.DriveFileMove, "Move") { onAction(BulkAction.MOVE) }
                act(Icons.Default.Delete, "Move to trash") { onAction(BulkAction.TRASH) }
                // The rest, in a menu: the bar has room for no more.
                Box {
                    var more by remember { mutableStateOf(false) }
                    act(Icons.Default.MoreVert, "More") { more = true }
                    DropdownMenu(more, { more = false }) {
                        @Composable
                        fun item(icon: ImageVector, label: String, action: BulkAction) = DropdownMenuItem(
                            text = { Text(label) }, leadingIcon = { Icon(icon, null) }, onClick = { more = false; onAction(action) },
                        )
                        item(if (allStarred) Icons.Default.StarOutline else Icons.Default.Star, if (allStarred) "Remove from Favorites" else "Add to Favorites", BulkAction.STAR)
                        item(Icons.AutoMirrored.Filled.Send, "Send to a Telegram chat", BulkAction.SHARE_PEOPLE)
                        item(Icons.Default.Share, "Send a copy", BulkAction.SHARE)
                        item(Icons.Default.FileCopy, "Copy to…", BulkAction.COPY)
                        if (count > 1) item(Icons.Default.Archive, "Download as one .zip", BulkAction.ZIP)
                    }
                }
            }
        }
    }
}

/** Tints a selected item and marks it with a check. */
@Composable
private fun Selectable(selected: Boolean, content: @Composable BoxScope.() -> Unit) {
    Box {
        content()
        if (selected) {
            Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)))
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, modifier = Modifier.padding(6.dp).size(22.dp)) {
                Icon(Icons.Default.CheckCircle, "Selected", tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun Breadcrumbs(path: List<Pair<String, String>>, onClick: (String?) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        item {
            TextButton(onClick = { onClick(null) }) { Text("My Drive") }
        }
        itemsIndexed(path) { i, (id, name) ->
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = { onClick(id) }, enabled = i != path.lastIndex) {
                Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun EmptyState(searching: Boolean, special: Special?) {
    val (icon: ImageVector, title, text) = when {
        searching -> Triple(Icons.Default.Search, "No matches", "Try a different name.")
        special == Special.FAVORITES -> Triple(Icons.Default.StarOutline, "No favorites yet", "Long-press an item, or use its ⋮ menu, to add it to Favorites.")
        special == Special.RECENT -> Triple(Icons.Default.History, "Nothing opened yet", "Files you open show up here.")
        special == Special.TRASH -> Triple(Icons.Default.DeleteSweep, "The trash is empty", "Deleted items stay here for $TRASH_DAYS days.")
        else -> Triple(Icons.Default.CloudQueue, "This folder is empty", "Tap “New” to upload files or create a folder.")
    }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ShapedIcon(icon, MaterialShapes.Cookie9Sided, 128.dp, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 24.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

private fun ViewMode.label() = when (this) {
    ViewMode.LIST -> "List"
    ViewMode.COMPACT -> "Compact list"
    ViewMode.GRID -> "Grid"
    ViewMode.LARGE_GRID -> "Large grid"
    ViewMode.GALLERY -> "Gallery"
}

private fun ViewMode.icon() = when (this) {
    ViewMode.LIST -> Icons.AutoMirrored.Filled.ViewList
    ViewMode.COMPACT -> Icons.Default.ViewHeadline
    ViewMode.GRID -> Icons.Default.GridView
    ViewMode.LARGE_GRID -> Icons.Default.ViewModule
    ViewMode.GALLERY -> Icons.Default.Apps
}

private fun SortMode.label() = when (this) {
    SortMode.NAME -> "Name (A–Z)"
    SortMode.NEWEST -> "Newest first"
    SortMode.OLDEST -> "Oldest first"
    SortMode.LARGEST -> "Largest first"
    SortMode.SMALLEST -> "Smallest first"
    SortMode.TYPE -> "File type"
}
