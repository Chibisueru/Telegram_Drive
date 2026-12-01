@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.chibisueru.telegramdrive.desktop.ui

import io.github.chibisueru.telegramdrive.shared.ui.rememberPages
import androidx.compose.foundation.pager.HorizontalPager
import io.github.chibisueru.telegramdrive.shared.ui.groupShape
import io.github.chibisueru.telegramdrive.shared.ui.Bubble
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.itemsIndexed
import io.github.chibisueru.telegramdrive.shared.ui.bouncy
import io.github.chibisueru.telegramdrive.shared.ui.ShapedIcon
import androidx.compose.material3.MaterialShapes
import androidx.compose.animation.core.tween
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.input.pointer.isCtrlPressed as isCtrlDown
import androidx.compose.ui.input.pointer.isMetaPressed as isMetaDown
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.chibisueru.telegramdrive.desktop.AppContainer
import io.github.chibisueru.telegramdrive.desktop.AppDirs
import io.github.chibisueru.telegramdrive.desktop.data.SortMode
import io.github.chibisueru.telegramdrive.desktop.data.TRASH_DAYS
import io.github.chibisueru.telegramdrive.desktop.data.ViewMode
import io.github.chibisueru.telegramdrive.desktop.data.formatDate
import io.github.chibisueru.telegramdrive.desktop.data.formatSize

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun BrowserScreen(c: AppContainer, state: BrowserState, onTransfers: () -> Unit = {}) {
    val idx by c.drive.index.collectAsState()
    val settings by c.settings.flow.collectAsState()
    val items = remember(idx, settings, state.folderId, state.special, state.query) { state.items(idx, settings) }
    val path = remember(idx, state.folderId) { state.path(idx) }
    val selected = items.filter { it.id in state.selection }
    val inTrash = state.special == Special.TRASH
    val windowInfo = LocalWindowInfo.current
    val focus = remember { FocusRequester() }
    val snackbar = remember { SnackbarHostState() }

    var newFolder by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(state.query.isNotEmpty()) }
    var renaming by remember { mutableStateOf<DriveItem?>(null) }
    var moving by remember { mutableStateOf<List<DriveItem>?>(null) }
    var deleting by remember { mutableStateOf<List<DriveItem>?>(null) }
    var emptyingTrash by remember { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        val m = state.message ?: return@LaunchedEffect
        // With an action ("Undo") Material keeps a snackbar up forever unless it's given a duration.
        val result = snackbar.showSnackbar(m.text, m.actionLabel, withDismissAction = m.actionLabel == null,
            duration = if (m.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short)
        if (result == SnackbarResult.ActionPerformed) m.action?.invoke()
        state.message = null
    }
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun toggle(item: DriveItem) {
        state.selection = if (item.id in state.selection) state.selection - item.id else state.selection + item.id
        state.anchor = item.id
    }

    /**
     * Click opens (folders and files). Ctrl-click and the hover checkbox select; Shift-click
     * selects a range; while anything is selected, clicks add or remove items.
     */
    fun click(item: DriveItem) {
        focus.requestFocus()
        val mods = windowInfo.keyboardModifiers
        when {
            mods.isCtrlDown || (AppDirs.isMac && mods.isMetaDown) -> {
                state.selection = if (item.id in state.selection) state.selection - item.id else state.selection + item.id
                state.anchor = item.id
            }
            mods.isShiftPressed && state.anchor != null -> {
                val a = items.indexOfFirst { it.id == state.anchor }
                val b = items.indexOf(item)
                if (a >= 0 && b >= 0) state.selection = items.subList(minOf(a, b), maxOf(a, b) + 1).map { it.id }.toSet()
            }
            state.selection.isNotEmpty() -> toggle(item)
            else -> state.open(item, items)
        }
    }

    fun targets(item: DriveItem) = if (item.id in state.selection) selected else listOf(item)

    fun menuFor(item: DriveItem): List<ContextMenuItem> {
        val list = targets(item)
        if (item.id !in state.selection) state.selection = setOf(item.id)
        if (inTrash) return listOf(
            ContextMenuItem("Restore") { state.restore(list) },
            ContextMenuItem("Delete forever…") { deleting = list },
        )
        return buildList {
            if (list.size == 1) add(ContextMenuItem("Open") { state.open(item, items) })
            if (list.any { it is DriveItem.Doc }) add(ContextMenuItem("Download") { state.download(list) })
            if (list.size == 1) add(ContextMenuItem("Rename…") { renaming = item })
            add(ContextMenuItem("Move to…") { moving = list })
            if (list.all { it.starred }) add(ContextMenuItem("Remove from Favorites") { state.setStarred(list, false) })
            else add(ContextMenuItem("Add to Favorites") { state.setStarred(list, true) })
            if (state.searching || state.special != null) {
                val parent = (item as? DriveItem.Doc)?.file?.folderId ?: (item as? DriveItem.Dir)?.folder?.parentId
                if (list.size == 1) add(ContextMenuItem("Show in folder") { state.openFolder(parent) })
            }
            add(ContextMenuItem("Move to trash") { state.trash(list) })
        }
    }

    // My Drive, Favorites, Recent and Trash, to swipe between.
    val pager = rememberPages(state.special?.let { it.ordinal + 1 } ?: 0, Special.entries.size + 1) { page ->
        if (!state.searching) if (page == 0) state.showDrive() else state.openSpecial(Special.entries[page - 1])
    }

    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxSize().focusRequester(focus).focusable().onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when {
                    (if (AppDirs.isMac) e.isMetaPressed else e.isCtrlPressed) && e.key == Key.A -> { state.selection = items.map { it.id }.toSet(); true }
                    (if (AppDirs.isMac) e.isMetaPressed else e.isCtrlPressed) && e.key == Key.F -> { searchOpen = true; true }
                    e.key == Key.Escape && searchOpen -> { state.query = ""; searchOpen = false; focus.requestFocus(); true }
                    e.key == Key.Escape -> { if (state.selection.isNotEmpty()) state.selection = emptySet() else state.goUp(idx); true }
                    e.key == Key.Backspace -> { state.goUp(idx); true }
                    e.key == Key.Enter && selected.size == 1 -> { state.open(selected[0], items); true }
                    e.key == Key.Delete && selected.isNotEmpty() -> { if (inTrash) deleting = selected else state.trash(selected); true }
                    e.key == Key.F2 && selected.size == 1 && !inTrash -> { renaming = selected[0]; true }
                    else -> false
                }
            },
        ) {
            // ---- Title ----
            val inFolder = state.folderId != null && state.special == null && !state.searching
            Row(
                Modifier.fillMaxWidth().height(76.dp).padding(start = if (inFolder) 8.dp else 20.dp, end = 12.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (inFolder) Action(Icons.AutoMirrored.Filled.ArrowBack, "Back") { state.goUp(idx) }
                Column(Modifier.weight(1f).padding(start = if (inFolder) 4.dp else 0.dp)) {
                    Text(
                        if (inFolder) path.lastOrNull()?.name ?: "Drive" else "Drive",
                        style = if (inFolder) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.displaySmall,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    if (inFolder) Row(Modifier.horizontalScroll(rememberScrollState(Int.MAX_VALUE)), verticalAlignment = Alignment.CenterVertically) {
                        Crumb("My Drive", false) { state.openFolder(null) }
                        path.forEachIndexed { i, f ->
                            Text("›", Modifier.padding(horizontal = 2.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Crumb(f.name, i == path.lastIndex) { state.openFolder(f.id) }
                        }
                    }
                }
                Action(Icons.Filled.Search, "Search (Ctrl+F)") { if (searchOpen) { state.query = ""; searchOpen = false } else searchOpen = true }
                Action(Icons.Filled.Refresh, "Check for changes from other devices") { c.refreshSoon() }
                TransfersButton(c, onTransfers)
            }
            if (searchOpen) {
                val searchFocus = remember { FocusRequester() }
                OutlinedTextField(
                    state.query, { state.query = it; state.selection = emptySet() },
                    placeholder = { Text("Search your drive") }, singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    trailingIcon = { IconButton(onClick = { state.query = ""; searchOpen = false }) { Icon(Icons.Filled.Close, "Close search") } },
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).focusRequester(searchFocus),
                )
                LaunchedEffect(Unit) { searchFocus.requestFocus() }
            }

            // ---- Quick access, or the selection bar in its place ---- (the same height, so the files don't move)
            // The last selection, for while the bar fades away.
            var shownSelection by remember { mutableStateOf(selected) }
            if (selected.isNotEmpty()) shownSelection = selected
            Crossfade(selected.isNotEmpty(), Modifier.fillMaxWidth().height(56.dp), animationSpec = tween(120)) { selecting ->
                if (selecting) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    ) {
                        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { state.selection = emptySet() }) { Icon(Icons.Filled.Close, "Clear selection") }
                            Text("${shownSelection.size} selected", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Action(Icons.Filled.SelectAll, "Select all") { state.selection = items.map { it.id }.toSet() }
                            if (inTrash) {
                                Action(Icons.Filled.Restore, "Restore") { if (selected.isNotEmpty()) state.restore(selected) }
                                Action(Icons.Filled.DeleteForever, "Delete forever") { if (selected.isNotEmpty()) deleting = selected }
                            } else {
                                if (shownSelection.any { it is DriveItem.Doc }) Action(Icons.Filled.Download, "Download") { if (selected.isNotEmpty()) state.download(selected) }
                                Action(Icons.AutoMirrored.Filled.DriveFileMove, "Move to…") { if (selected.isNotEmpty()) moving = selected }
                                if (shownSelection.all { it.starred }) Action(Icons.Filled.Star, "Remove from Favorites") { if (selected.isNotEmpty()) state.setStarred(selected, false) }
                                else Action(Icons.Outlined.StarOutline, "Add to Favorites") { if (selected.isNotEmpty()) state.setStarred(selected, true) }
                                Action(Icons.Outlined.Delete, "Move to trash") { if (selected.isNotEmpty()) state.trash(selected) }
                            }
                        }
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Bubble("My Drive", !state.searching && pager.targetPage == 0) { searchOpen = false; if (state.special == null) state.openFolder(null) else state.showDrive() }
                        listOf(Special.FAVORITES, Special.RECENT, Special.TRASH).forEach { sp ->
                            Bubble(sp.title, !state.searching && pager.targetPage == sp.ordinal + 1) { searchOpen = false; state.openSpecial(sp) }
                        }
                    }
                }
            }
            // ---- Upload and new folder; view and sort ----
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (inTrash) androidx.compose.material3.FilledTonalButton({ emptyingTrash = true }, androidx.compose.material3.ButtonDefaults.shapes(), enabled = items.isNotEmpty()) { Text("Empty trash") }
                else if (state.special == null && !state.searching) {
                    UploadButton(
                        onFiles = { Pickers.pickFiles().takeIf { it.isNotEmpty() }?.let { upload(c, state, it) } },
                        onFolder = { Pickers.pickFolders("Upload folders (with everything inside)").takeIf { it.isNotEmpty() }?.let { upload(c, state, it) } },
                    )
                    androidx.compose.material3.FilledTonalButton({ newFolder = true }, androidx.compose.material3.ButtonDefaults.shapes()) {
                        Icon(Icons.Filled.CreateNewFolder, null, Modifier.size(18.dp)); Text("  New folder")
                    }
                }
                Text(
                    if (inTrash) "Items are deleted for good after $TRASH_DAYS days" else if (items.size == 1) "1 item" else "${items.size} items",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                )
                ViewMenu(settings.viewMode) { m -> c.settings.update { it.copy(viewMode = m) } }
                if (state.special != Special.RECENT && !inTrash) SortMenu(state.sortOf(settings), state::setSort)
            }

            // ---- Content ----
            @Composable
            fun Page(special: Special?) = Box(Modifier.fillMaxSize()) {
                @Suppress("NAME_SHADOWING")
                val items = if (special == state.special) items else remember(idx, settings, state.folderId, special) { state.items(idx, settings, special) }
                if (items.isEmpty()) {
                    when {
                        state.searching -> EmptyState(Icons.Filled.Search, "Nothing found", "No file or folder name contains “${state.query.trim()}”.")
                        special == Special.FAVORITES -> EmptyState(Icons.Outlined.StarOutline, "No favorites yet", "Right-click a file or folder and choose “Add to Favorites”.")
                        special == Special.RECENT -> EmptyState(Icons.Filled.History, "Nothing opened yet", "Files you open on this computer show up here.")
                        special == Special.TRASH -> EmptyState(Icons.Outlined.Delete, "Trash is empty", "Deleted items stay here for $TRASH_DAYS days.")
                        else -> EmptyState(Icons.Outlined.CloudUpload, "This folder is empty", "Drag files or folders here, or use Upload.")
                    }
                } else when (settings.viewMode) {
                    ViewMode.LIST, ViewMode.COMPACT -> {
                        val compact = settings.viewMode == ViewMode.COMPACT
                        val listState = rememberLazyListState()
                        VerticalScrollbar(rememberScrollbarAdapter(listState), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(end = 2.dp))
                        LazyColumn(Modifier.fillMaxSize().padding(end = 10.dp), state = listState, contentPadding = PaddingValues(start = 12.dp, end = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            item { ListHeader(showLocation = false) }
                            itemsIndexed(items, key = { _, it -> it.id }) { i, item ->
                                ContextMenuArea(items = { menuFor(item) }) {
                                    ListRow(c, item, i == 0, i == items.lastIndex, item.id in state.selection, compact, special == Special.TRASH, state.selection.isNotEmpty(), { toggle(item) }) { click(item) }
                                }
                            }
                        }
                    }
                    ViewMode.GRID, ViewMode.LARGE_GRID -> {
                        val large = settings.viewMode == ViewMode.LARGE_GRID
                        val gridState = rememberLazyGridState()
                        VerticalScrollbar(rememberScrollbarAdapter(gridState), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(end = 2.dp))
                        LazyVerticalGrid(
                            GridCells.Adaptive(if (large) 220.dp else 150.dp),
                            Modifier.fillMaxSize().padding(end = 10.dp),
                            state = gridState,
                            contentPadding = PaddingValues(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            items(items, key = { it.id }) { item ->
                                ContextMenuArea(items = { menuFor(item) }) {
                                    GridCell(c, item, item.id in state.selection, state.selection.isNotEmpty(), { toggle(item) }) { click(item) }
                                }
                            }
                        }
                    }
                }
            }
            if (state.searching) Box(Modifier.weight(1f).fillMaxWidth()) { Page(state.special) }
            else HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), userScrollEnabled = selected.isEmpty()) { page -> Page(if (page == 0) null else Special.entries[page - 1]) }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }

    // ---- Dialogs ----
    if (newFolder) TextInputDialog("New folder", "", "Folder name", "Create", { newFolder = false }) { name ->
        c.drive.createFolder(state.folderId, name); newFolder = false
    }
    renaming?.let { item ->
        TextInputDialog("Rename", item.name, "Name", "Rename", { renaming = null }) { name ->
            c.drive.rename(item.id, name); renaming = null
        }
    }
    moving?.let { list ->
        val exclude = list.filterIsInstance<DriveItem.Dir>().flatMap { c.drive.descendantsOf(it.id, idx.folders) }.toSet()
        FolderPickerDialog(
            title = if (list.size == 1) "Move “${list[0].name}”" else "Move ${list.size} items",
            folders = idx.folders.filter { it.deletedAt == null },
            confirmLabel = "Move here",
            exclude = exclude,
            onDismiss = { moving = null },
        ) { target -> state.move(list, target); moving = null }
    }
    deleting?.let { list ->
        ConfirmDialog(
            "Delete forever?",
            (if (list.size == 1) "“${list[0].name}”" else "${list.size} items") + " will be deleted from Telegram. This can't be undone.",
            "Delete forever", { deleting = null },
        ) { state.deleteForever(list) }
    }
    if (emptyingTrash) ConfirmDialog(
        "Empty the trash?", "Everything in the trash will be deleted from Telegram. This can't be undone.",
        "Empty trash", { emptyingTrash = false },
    ) { state.emptyTrash() }
}

fun upload(c: AppContainer, state: BrowserState, files: List<java.io.File>) {
    val target = if (state.special == null && !state.searching) state.folderId else null
    c.transfers.upload(files, target)
    val n = files.size
    state.message = UiMessage("Uploading $n item${if (n == 1) "" else "s"}. Progress is in Transfers.")
}

@Composable
private fun Crumb(text: String, current: Boolean, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = if (current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 4.dp, vertical = 1.dp),
    )
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun Action(icon: ImageVector, label: String, tonal: Boolean = false, onClick: () -> Unit) {
    TooltipArea(tooltip = {
        Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.inverseSurface) {
            Text(label, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.inverseOnSurface,
                style = MaterialTheme.typography.bodySmall)
        }
    }) {
        if (tonal) androidx.compose.material3.FilledTonalIconButton(onClick, androidx.compose.material3.IconButtonDefaults.shapes()) { Icon(icon, label) }
        else IconButton(onClick, androidx.compose.material3.IconButtonDefaults.shapes()) { Icon(icon, label) }
    }
}

@Composable
private fun ViewMenu(current: ViewMode, onPick: (ViewMode) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Action(Icons.Outlined.GridView, "View", tonal = true) { open = true }
        DropdownMenu(open, { open = false }) {
            ViewMode.entries.forEach { m ->
                DropdownMenuItem(text = { Text(m.label) }, onClick = { onPick(m); open = false },
                    leadingIcon = { if (m == current) Icon(Icons.Filled.Check, null) else Spacer(Modifier.size(24.dp)) })
            }
        }
    }
}

@Composable
private fun SortMenu(current: SortMode, onPick: (SortMode) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Action(Icons.AutoMirrored.Filled.Sort, "Sort this folder", tonal = true) { open = true }
        DropdownMenu(open, { open = false }) {
            Text("Sort this folder", Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            SortMode.entries.forEach { m ->
                DropdownMenuItem(text = { Text(m.label) }, onClick = { onPick(m); open = false },
                    leadingIcon = { if (m == current) Icon(Icons.Filled.Check, null) else Spacer(Modifier.size(24.dp)) })
            }
        }
    }
}

@Composable
private fun UploadButton(onFiles: () -> Unit, onFolder: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Button({ open = true }, androidx.compose.material3.ButtonDefaults.shapes()) { Icon(Icons.Filled.Upload, null, Modifier.size(18.dp)); Text("  Upload") }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem(text = { Text("Files…") }, onClick = { open = false; onFiles() },
                leadingIcon = { Icon(Icons.Filled.Upload, null) })
            DropdownMenuItem(text = { Text("Folders…") }, onClick = { open = false; onFolder() },
                leadingIcon = { Icon(Icons.Outlined.FolderOpen, null) })
        }
    }
}

/** The place for a row's checkbox, in front of its icon. */
private val CHECKBOX_WIDTH = 42.dp

@Composable
private fun ListHeader(showLocation: Boolean) {
    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(CHECKBOX_WIDTH + 48.dp))
            HeaderText("Name", Modifier.weight(1f))
            HeaderText("Added", Modifier.width(130.dp))
            HeaderText("Size", Modifier.width(90.dp))
        }
    }
}

@Composable
private fun HeaderText(text: String, modifier: Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun ListRow(
    c: AppContainer, item: DriveItem, first: Boolean, last: Boolean, selected: Boolean, compact: Boolean, inTrash: Boolean,
    selecting: Boolean, onToggle: () -> Unit, onClick: () -> Unit,
) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val bg = when {
        selected -> MaterialTheme.colorScheme.primaryContainer
        hovered -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    Row(
        Modifier.fillMaxWidth().height(if (compact) 38.dp else 56.dp).clip(groupShape(first, last, selected)).background(bg)
            .hoverable(hover).clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(CHECKBOX_WIDTH)) {
            if (hovered || selecting) Checkbox(selected, { onToggle() }, Modifier.size(if (compact) 22.dp else 34.dp))
        }
        Box(Modifier.width(48.dp)) { ItemIcon(c, item, if (compact) 22.dp else 34.dp) }
        Text(item.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge)
        if (item.starred) Icon(Icons.Filled.Star, "Favorite", Modifier.padding(horizontal = 8.dp).size(16.dp), tint = MaterialTheme.colorScheme.tertiary)
        val date = when (item) {
            is DriveItem.Dir -> if (inTrash) item.folder.deletedAt else item.folder.createdAt
            is DriveItem.Doc -> if (inTrash) item.file.deletedAt else item.file.createdAt
        }
        Text(date?.takeIf { it > 0 }?.let(::formatDate) ?: "", Modifier.width(130.dp), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text((item as? DriveItem.Doc)?.file?.size?.let(::formatSize) ?: "—", Modifier.width(90.dp), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ItemIcon(c: AppContainer, item: DriveItem, size: androidx.compose.ui.unit.Dp) {
    when (item) {
        is DriveItem.Dir -> ShapedIcon(Icons.Filled.Folder, MaterialShapes.Cookie6Sided, size + 4.dp, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
        is DriveItem.Doc -> {
            val thumb = thumbnailOf(c.files, item.file)
            if (thumb != null) {
                Image(thumb, null, Modifier.size(size).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
            } else {
                ShapedIcon(iconFor(item.file), MaterialShapes.Cookie4Sided, size + 4.dp, kindColor(item.file).copy(alpha = 0.16f), kindColor(item.file))
            }
        }
    }
}

@Composable
private fun GridCell(c: AppContainer, item: DriveItem, selected: Boolean, selecting: Boolean, onToggle: () -> Unit, onClick: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val corner by androidx.compose.animation.core.animateDpAsState(if (selected) 40.dp else 24.dp, androidx.compose.animation.core.spring(0.5f, 400f))
    Surface(
        shape = RoundedCornerShape(corner.coerceAtLeast(0.dp)),
        color = when {
            selected -> MaterialTheme.colorScheme.secondaryContainer
            hovered -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier.bouncy(hover, 0.97f).clip(RoundedCornerShape(corner.coerceAtLeast(0.dp))).hoverable(hover).clickable(hover, androidx.compose.material3.ripple(), onClick = onClick).pointerHoverIcon(PointerIcon.Hand),
    ) {
        Column {
            Box(
                Modifier.fillMaxWidth().aspectRatio(1.25f).padding(8.dp).clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) {
                val thumb = (item as? DriveItem.Doc)?.let { thumbnailOf(c.files, it.file) }
                when {
                    thumb != null -> Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    item is DriveItem.Dir -> ShapedIcon(Icons.Filled.Folder, MaterialShapes.Cookie6Sided, 84.dp, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                    item is DriveItem.Doc -> ShapedIcon(iconFor(item.file), MaterialShapes.Cookie4Sided, 76.dp, kindColor(item.file).copy(alpha = 0.16f), kindColor(item.file))
                }
                if (item.starred) Icon(Icons.Filled.Star, "Favorite", Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp),
                    tint = MaterialTheme.colorScheme.tertiary)
                if (hovered || selecting) Surface(
                    shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                    modifier = Modifier.align(Alignment.TopStart).padding(4.dp),
                ) { Checkbox(selected, { onToggle() }) }
            }
            Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp)) {
                Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium)
                Text(
                    when (item) {
                        is DriveItem.Dir -> "Folder"
                        is DriveItem.Doc -> formatSize(item.file.size)
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
