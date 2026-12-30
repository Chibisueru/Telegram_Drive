@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.chibisueru.telegramdrive.desktop.ui

import androidx.compose.material.icons.automirrored.filled.NoteAdd
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.Image
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ArrowDropUp
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderShared
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.FileCopy
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isCtrlPressed as isCtrlDown
import androidx.compose.ui.input.pointer.isMetaPressed as isMetaDown
import androidx.compose.ui.input.pointer.isShiftPressed as isShiftDown
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.chibisueru.telegramdrive.desktop.AppContainer
import io.github.chibisueru.telegramdrive.desktop.AppDirs
import io.github.chibisueru.telegramdrive.desktop.data.FileKind
import io.github.chibisueru.telegramdrive.desktop.data.Folder
import io.github.chibisueru.telegramdrive.desktop.data.SortMode
import io.github.chibisueru.telegramdrive.desktop.data.TRASH_DAYS
import io.github.chibisueru.telegramdrive.desktop.data.ViewMode
import io.github.chibisueru.telegramdrive.desktop.data.formatDate
import io.github.chibisueru.telegramdrive.desktop.data.formatSize
import io.github.chibisueru.telegramdrive.desktop.data.kindOf
import io.github.chibisueru.telegramdrive.desktop.data.sortFolders
import io.github.chibisueru.telegramdrive.shared.ui.Selection
import io.github.chibisueru.telegramdrive.shared.ui.SelectionBox
import io.github.chibisueru.telegramdrive.shared.ui.SelectionBoxOverlay
import io.github.chibisueru.telegramdrive.shared.ui.Tracked
import io.github.chibisueru.telegramdrive.shared.ui.rememberSelectionBox
import io.github.chibisueru.telegramdrive.shared.ui.selectionBox
import io.github.chibisueru.telegramdrive.shared.ui.ShapedIcon
import io.github.chibisueru.telegramdrive.shared.ui.bouncy
import kotlinx.coroutines.launch

/**
 * The file browser, laid out like a desktop file manager: a sidebar with places and the folder
 * tree, a toolbar with Back, Forward, Up and the path, and the open folder with a status bar.
 * A click selects, a double click (or Enter) opens; Ctrl and Shift add to the selection. Items
 * can be dragged onto folders anywhere in the window, or out of it to the file manager.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun BrowserScreen(c: AppContainer, state: BrowserState, onTransfers: () -> Unit = {}) {
    val idx by c.drive.index.collectAsState()
    val settings by c.settings.flow.collectAsState()
    val items = remember(idx, settings, state.folderId, state.special, state.query) { state.items(idx, settings) }
    val path = remember(idx, state.folderId) { state.path(idx) }
    val selected = items.filter { it.id in state.selection }
    val inTrash = state.special == Special.TRASH
    val canAdd = state.special == null && !state.searching
    val windowInfo = LocalWindowInfo.current
    val focus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val drag = state.drag
    /** What the small player covers at the bottom while music plays. */
    val under = io.github.chibisueru.telegramdrive.shared.music.LocalBottomSpace.current

    var newFolder by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<DriveItem?>(null) }
    var moving by remember { mutableStateOf<List<DriveItem>?>(null) }
    var copying by remember { mutableStateOf<List<DriveItem>?>(null) }
    var sharing by remember { mutableStateOf<List<DriveItem>?>(null) }
    var deleting by remember { mutableStateOf<List<DriveItem>?>(null) }
    var emptyingTrash by remember { mutableStateOf(false) }
    /** The last plain click, to tell a double click. */
    var lastClick by remember { mutableStateOf<Pair<String, Long>?>(null) }
    /** The item the arrow keys move from. */
    var lead by remember { mutableStateOf<String?>(null) }
    // Each place starts at its top.
    val listState = remember(state.folderId, state.special, state.searching) { LazyListState() }
    val gridState = remember(state.folderId, state.special, state.searching) { LazyGridState() }
    val box = rememberSelectionBox()

    LaunchedEffect(state.message) {
        val m = state.message ?: return@LaunchedEffect
        // With an action ("Undo") Material keeps a snackbar up forever unless it's given a duration.
        val result = snackbar.showSnackbar(m.text, m.actionLabel, withDismissAction = m.actionLabel == null,
            duration = if (m.actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short)
        if (result == SnackbarResult.ActionPerformed) m.action?.invoke()
        state.message = null
    }
    LaunchedEffect(Unit) { focus.requestFocus() }

    fun click(item: DriveItem) {
        focus.requestFocus()
        val mods = windowInfo.keyboardModifiers
        val ctrl = mods.isCtrlDown || (AppDirs.isMac && mods.isMetaDown)
        state.selection = state.selection.click(item.id, items.map { it.id }, ctrl, mods.isShiftDown)
        if (!ctrl && !mods.isShiftDown) {
            val now = System.currentTimeMillis()
            val double = lastClick?.let { (id, at) -> id == item.id && now - at < 450 } == true
            lastClick = if (double) null else item.id to now
            if (double) state.open(item, items)
        }
        lead = item.id
    }

    /** Arrow keys: moves the selection by [delta] items; with Shift it grows from the anchor. */
    fun step(delta: Int, extend: Boolean) {
        if (items.isEmpty()) return
        val from = items.indexOfFirst { it.id == (lead ?: state.selection.anchor) }
        val to = if (from < 0) (if (delta > 0) 0 else items.lastIndex) else (from + delta).coerceIn(0, items.lastIndex)
        state.selection = if (extend) state.selection.range(items.map { it.id }, items[to].id) else state.selection.only(items[to].id)
        lead = items[to].id
        scope.launch {
            if (settings.viewMode == ViewMode.GRID || settings.viewMode == ViewMode.LARGE_GRID) {
                if (gridState.layoutInfo.visibleItemsInfo.none { it.index == to && it.offset.y >= 0 }) gridState.animateScrollToItem(to)
            } else {
                val visible = listState.layoutInfo.visibleItemsInfo
                val fits = visible.any { it.index == to && it.offset >= 0 && it.offset + it.size <= listState.layoutInfo.viewportEndOffset }
                if (!fits) listState.animateScrollToItem(if (delta < 0 || visible.isEmpty()) to else maxOf(0, to - visible.size + 2))
            }
        }
    }

    fun gridColumns(): Int {
        val visible = gridState.layoutInfo.visibleItemsInfo
        return visible.count { it.row == visible.firstOrNull()?.row }.coerceAtLeast(1)
    }

    fun targets(item: DriveItem) = if (item.id in state.selection) selected else listOf(item)

    fun menuFor(item: DriveItem): List<ContextMenuItem> {
        val list = targets(item)
        if (item.id !in state.selection) state.selection = state.selection.only(item.id)
        if (inTrash) return listOf(
            ContextMenuItem("Restore") { state.restore(list) },
            ContextMenuItem("Delete forever…") { deleting = list },
        )
        return buildList {
            if (list.size == 1) add(ContextMenuItem("Open") { state.open(item, items) })
            add(ContextMenuItem("Download") { state.download(list) })
            if (list.size > 1) add(ContextMenuItem("Download as one ${io.github.chibisueru.telegramdrive.desktop.transfer.localArchiveFormat.extension}") { state.downloadAsOne(list) })
            if (list.size == 1) add(ContextMenuItem("Rename…") { renaming = item })
            add(ContextMenuItem("Move to…") { moving = list })
            add(ContextMenuItem("Copy to…") { copying = list })
            add(ContextMenuItem("Send to a Telegram chat…") { sharing = list })
            if (list.all { it.starred }) add(ContextMenuItem("Remove from Favorites") { state.setStarred(list, false) })
            else add(ContextMenuItem("Add to Favorites") { state.setStarred(list, true) })
            if (state.searching || state.special != null) {
                val parent = (item as? DriveItem.Doc)?.file?.folderId ?: (item as? DriveItem.Dir)?.folder?.parentId
                if (list.size == 1) add(ContextMenuItem("Show in folder") { state.openFolder(parent) })
            }
            if (list.size == 1 && item is DriveItem.Dir) {
                if (state.isPinned(item.id)) add(ContextMenuItem("Unpin from sidebar") { state.unpin(item.id) })
                else add(ContextMenuItem("Pin to sidebar") { state.pin(listOf(item.id)) })
            }
            add(ContextMenuItem("Move to trash") { state.trash(list) })
        }
    }

    val mod = { e: androidx.compose.ui.input.key.KeyEvent -> if (AppDirs.isMac) e.isMetaPressed else e.isCtrlPressed }

    Box(
        Modifier.fillMaxSize()
            // The mouse's side buttons go back and forward, like in a file manager.
            .onPointerEvent(PointerEventType.Press) { e ->
                when (e.button) {
                    PointerButton.Back -> state.goBack()
                    PointerButton.Forward -> state.goForward()
                    else -> {}
                }
            },
    ) {
        Column(
            Modifier.fillMaxSize().focusRequester(focus).focusable().onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                val grid = settings.viewMode == ViewMode.GRID || settings.viewMode == ViewMode.LARGE_GRID
                when {
                    e.isAltPressed && e.key == Key.DirectionLeft -> { state.goBack(); true }
                    e.isAltPressed && e.key == Key.DirectionRight -> { state.goForward(); true }
                    e.isAltPressed && e.key == Key.DirectionUp -> { state.goUp(idx); true }
                    mod(e) && e.key == Key.A -> { state.selection = state.selection.all(items.map { it.id }); true }
                    mod(e) && e.key == Key.F -> { searchFocus.requestFocus(); true }
                    mod(e) && e.isShiftPressed && e.key == Key.N && canAdd -> { newFolder = true; true }
                    e.key == Key.F5 -> { c.refreshSoon(); true }
                    e.key == Key.DirectionDown -> { step(if (grid) gridColumns() else 1, e.isShiftPressed); true }
                    e.key == Key.DirectionUp -> { step(if (grid) -gridColumns() else -1, e.isShiftPressed); true }
                    e.key == Key.DirectionRight && grid -> { step(1, e.isShiftPressed); true }
                    e.key == Key.DirectionLeft && grid -> { step(-1, e.isShiftPressed); true }
                    e.key == Key.MoveHome -> { step(-items.size, e.isShiftPressed); true }
                    e.key == Key.MoveEnd -> { step(items.size, e.isShiftPressed); true }
                    e.key == Key.Escape -> { if (!state.selection.isEmpty) state.selection = Selection.NONE else state.goUp(idx); true }
                    e.key == Key.Backspace -> { state.goUp(idx); true }
                    e.key == Key.Enter && selected.size == 1 -> { state.open(selected[0], items); true }
                    e.key == Key.Delete && selected.isNotEmpty() -> { if (inTrash) deleting = selected else state.trash(selected); true }
                    e.key == Key.F2 && selected.size == 1 && !inTrash -> { renaming = selected[0]; true }
                    else -> false
                }
            },
        ) {
            // ---- Toolbar: Back, Forward, Up, the path, search ----
            Row(
                Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                ToolButton(Icons.AutoMirrored.Filled.ArrowBack, "Back (Alt+←)", state.canGoBack) { state.goBack() }
                ToolButton(Icons.AutoMirrored.Filled.ArrowForward, "Forward (Alt+→)", state.canGoForward) { state.goForward() }
                ToolButton(Icons.Filled.ArrowUpward, "Up (Alt+↑)", state.folderId != null || state.special != null || state.searching) { state.goUp(idx) }
                Spacer(Modifier.width(6.dp))
                PathBar(c, state, drag, path, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                SearchBox(state, searchFocus, onDone = { focus.requestFocus() })
                Action(Icons.Filled.Refresh, "Check for changes from other devices (F5)") { c.refreshSoon() }
                TransfersButton(c, onTransfers)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(Modifier.weight(1f).fillMaxWidth()) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    // ---- Actions for the folder and the selection; view and sort ----
                    Row(
                        Modifier.fillMaxWidth().height(56.dp).padding(start = 12.dp, end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (inTrash) androidx.compose.material3.FilledTonalButton({ emptyingTrash = true }, androidx.compose.material3.ButtonDefaults.shapes(), enabled = items.isNotEmpty()) { Text("Empty trash") }
                        if (selected.isNotEmpty()) {
                            if (inTrash) VerticalDivider(Modifier.height(28.dp).padding(horizontal = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            if (inTrash) {
                                Action(Icons.Filled.Restore, "Restore") { state.restore(selected) }
                                Action(Icons.Filled.DeleteForever, "Delete forever") { deleting = selected }
                            } else {
                                Action(Icons.Filled.Download, "Download") { state.download(selected) }
                                if (selected.size > 1) Action(Icons.Outlined.Archive, "Download as one ${io.github.chibisueru.telegramdrive.desktop.transfer.localArchiveFormat.extension}") { state.downloadAsOne(selected) }
                                Action(Icons.AutoMirrored.Filled.DriveFileMove, "Move to…") { moving = selected }
                                Action(Icons.Outlined.FileCopy, "Copy to…") { copying = selected }
                                Action(Icons.AutoMirrored.Filled.Send, "Send to a Telegram chat") { sharing = selected }
                                if (selected.all { it.starred }) Action(Icons.Filled.Star, "Remove from Favorites") { state.setStarred(selected, false) }
                                else Action(Icons.Outlined.StarOutline, "Add to Favorites") { state.setStarred(selected, true) }
                                Action(Icons.Outlined.Delete, "Move to trash (Delete)") { state.trash(selected) }
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        ViewMenu(settings.viewMode) { m -> c.settings.update { it.copy(viewMode = m) } }
                        if (state.special != Special.RECENT && !inTrash) SortMenu(state.sortOf(settings), state::setSort)
                    }

                    // ---- The folder ----
                    val pane = rememberDropSpot(
                        drag,
                        label = { ids -> if (ids == null) "Upload to ${if (canAdd) path.lastOrNull()?.name ?: "My Drive" else "My Drive"}" else null },
                        accepts = { true },
                        onItems = {},
                        onFiles = { files -> upload(c, state, files) },
                    )
                    val dropping = pane.hovered && drag.items.isEmpty()
                    Box(
                        Modifier.weight(1f).fillMaxWidth()
                            .then(pane.modifier)
                            .padding(horizontal = 6.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .then(if (dropping) Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f))
                                .border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)) else Modifier)
                            // Dragging from empty space draws a selection box; a click there clears the selection.
                            .selectionBox(
                                box, enabled = true, selection = { state.selection }, onSelection = { state.selection = it },
                                ctrl = { windowInfo.keyboardModifiers.isCtrlDown || (AppDirs.isMac && windowInfo.keyboardModifiers.isMetaDown) },
                                scroll = if (settings.viewMode == ViewMode.GRID || settings.viewMode == ViewMode.LARGE_GRID) gridState else listState,
                                onEmptyClick = { state.selection = Selection.NONE; focus.requestFocus() },
                            ),
                    ) {
                        if (items.isEmpty()) {
                            when {
                                state.searching -> EmptyState(Icons.Filled.Search, "Nothing found", "No file or folder name contains “${state.query.trim()}”.")
                                state.special == Special.FAVORITES -> EmptyState(Icons.Outlined.StarOutline, "No favorites yet", "Right-click a file or folder and choose “Add to Favorites”, or drag it onto Favorites.")
                                state.special == Special.RECENT -> EmptyState(Icons.Filled.History, "Nothing opened yet", "Files you open on this computer show up here.")
                                inTrash -> EmptyState(Icons.Outlined.Delete, "Trash is empty", "Deleted items stay here for $TRASH_DAYS days.")
                                else -> EmptyState(Icons.Outlined.CloudUpload, "This folder is empty", "Drag files or folders here, or use Upload.")
                            }
                        } else when (settings.viewMode) {
                            ViewMode.LIST, ViewMode.COMPACT -> Column(Modifier.fillMaxSize()) {
                                val compact = settings.viewMode == ViewMode.COMPACT
                                ListHeader(state.sortOf(settings), sortable = state.special != Special.RECENT && !inTrash, inTrash, state::setSort)
                                Box(Modifier.weight(1f).fillMaxWidth()) {
                                    LazyColumn(Modifier.fillMaxSize().padding(end = 14.dp), state = listState,
                                        contentPadding = PaddingValues(start = 6.dp, end = 2.dp, bottom = 24.dp + under), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                        items(items, key = { it.id }) { item ->
                                            ContextMenuArea(items = { menuFor(item) }) {
                                                ListRow(c, state, drag, box, item, items, item.id in state.selection, compact, inTrash) { click(item) }
                                            }
                                        }
                                    }
                                    VerticalScrollbar(rememberScrollbarAdapter(listState), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 4.dp, horizontal = 2.dp))
                                }
                            }
                            ViewMode.GRID, ViewMode.LARGE_GRID -> {
                                val large = settings.viewMode == ViewMode.LARGE_GRID
                                LazyVerticalGrid(
                                    GridCells.Adaptive(if (large) 200.dp else 132.dp),
                                    Modifier.fillMaxSize().padding(end = 14.dp),
                                    state = gridState,
                                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp + under),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items(items, key = { it.id }) { item ->
                                        ContextMenuArea(items = { menuFor(item) }) {
                                            GridCell(c, state, drag, box, item, items, item.id in state.selection, inTrash) { click(item) }
                                        }
                                    }
                                }
                                VerticalScrollbar(rememberScrollbarAdapter(gridState), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(vertical = 4.dp, horizontal = 2.dp))
                            }
                        }
                        SelectionBoxOverlay(box)
                        // New folder, uploads and a new note: the + button, bottom right.
                        if (canAdd) io.github.chibisueru.telegramdrive.shared.ui.AddButton(listOf(
                            io.github.chibisueru.telegramdrive.shared.ui.AddAction("New folder", Icons.Filled.CreateNewFolder) { newFolder = true },
                            io.github.chibisueru.telegramdrive.shared.ui.AddAction("Upload files", Icons.Filled.Upload) { Pickers.pickFiles().takeIf { it.isNotEmpty() }?.let { upload(c, state, it) } },
                            io.github.chibisueru.telegramdrive.shared.ui.AddAction("Upload a folder", Icons.Outlined.FolderOpen) {
                                Pickers.pickFolders("Upload folders (with everything inside)").takeIf { it.isNotEmpty() }?.let { upload(c, state, it) }
                            },
                            io.github.chibisueru.telegramdrive.shared.ui.AddAction("New note", Icons.AutoMirrored.Filled.NoteAdd) { state.newNote() },
                        ), Modifier.padding(end = 20.dp, bottom = 16.dp + under))
                        if (dropping) Surface(
                            shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp),
                        ) {
                            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Outlined.CloudUpload, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onPrimary)
                                Text("  Drop to upload to ${if (canAdd) path.lastOrNull()?.name ?: "My Drive" else "My Drive"}", color = MaterialTheme.colorScheme.onPrimary,
                                    style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }

                    // ---- Status bar ---- (not while the small player floats over this spot)
                    if (under == 0.dp) Row(Modifier.fillMaxWidth().height(30.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        val total = if (items.size == 1) "1 item" else "${items.size} items"
                        val text = when {
                            selected.isNotEmpty() -> {
                                val size = selected.filterIsInstance<DriveItem.Doc>().sumOf { it.file.size }
                                val folders = selected.count { it is DriveItem.Dir }
                                "${selected.size} of ${items.size} selected" + when {
                                    folders == selected.size -> ""
                                    else -> " · ${formatSize(size)}" + if (folders > 0) " (and $folders folder${if (folders == 1) "" else "s"})" else ""
                                }
                            }
                            inTrash -> "$total · Items are deleted for good after $TRASH_DAYS days"
                            else -> total
                        }
                        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp).padding(bottom = under))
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
    sharing?.let { list ->
        io.github.chibisueru.telegramdrive.shared.ui.SendToChatDialog(
            c.send, list.singleOrNull()?.let { "“${it.name}”" } ?: "${list.size} items",
            list.filterIsInstance<DriveItem.Doc>().map { it.id }, list.filterIsInstance<DriveItem.Dir>().map { it.id },
            onDismiss = { sharing = null }, onSent = { state.message = UiMessage(it) },
        )
    }
    copying?.let { list ->
        val exclude = list.filterIsInstance<DriveItem.Dir>().flatMap { c.drive.descendantsOf(it.id, idx.folders) }.toSet()
        FolderPickerDialog(
            title = if (list.size == 1) "Copy “${list[0].name}”" else "Copy ${list.size} items",
            folders = idx.folders.filter { it.deletedAt == null },
            confirmLabel = "Copy here",
            exclude = exclude,
            onDismiss = { copying = null },
        ) { target -> state.copy(list, target); copying = null }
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

/** Uploads into the open folder (My Drive while Favorites, Recent, Trash or a search shows). */
fun upload(c: AppContainer, state: BrowserState, files: List<java.io.File>) =
    upload(c, state, files, if (state.special == null && !state.searching) state.folderId else null)

fun upload(c: AppContainer, state: BrowserState, files: List<java.io.File>, folderId: String?) {
    c.transfers.upload(files, folderId)
    val n = files.size
    val into = folderId?.let { c.drive.folder(it)?.name } ?: "My Drive"
    state.message = UiMessage("Uploading $n item${if (n == 1) "" else "s"} to $into. Progress is in Transfers.")
}

// ---- Toolbar ----

@Composable
private fun ToolButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Tip(label) {
        IconButton(onClick, enabled = enabled, shapes = androidx.compose.material3.IconButtonDefaults.shapes()) { Icon(icon, label) }
    }
}

/** Where you are, each part a button (and a place to drop things). */
@Composable
private fun PathBar(c: AppContainer, state: BrowserState, drag: DragUi, path: List<Folder>, modifier: Modifier) {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = modifier.height(40.dp)) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 6.dp).horizontalScroll(rememberScrollState(Int.MAX_VALUE)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                state.searching -> Crumb(Icons.Filled.Search, "Search results for “${state.query.trim()}”", true, null) {}
                state.special != null -> Crumb(placeIcon(state.special), state.special!!.title, true, null) {}
                else -> {
                    Crumb(Icons.Outlined.Cloud, "My Drive", path.isEmpty(), rememberFolderDrop(c, state, drag, null, "My Drive")) { state.openFolder(null) }
                    path.forEachIndexed { i, f ->
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Crumb(null, f.name, i == path.lastIndex, rememberFolderDrop(c, state, drag, f.id, f.name)) { state.openFolder(f.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Crumb(icon: ImageVector?, text: String, current: Boolean, drop: DropSpot?, onClick: () -> Unit) {
    val hot = drop?.hovered == true
    Row(
        Modifier.then(drop?.modifier ?: Modifier).clip(RoundedCornerShape(50))
            .background(if (hot) MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant); Spacer(Modifier.width(6.dp)) }
        Text(
            text, style = MaterialTheme.typography.bodyMedium, maxLines = 1,
            fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
            color = if (current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SearchBox(state: BrowserState, focus: FocusRequester, onDone: () -> Unit) {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.width(240.dp).height(40.dp)) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Search, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                if (state.query.isEmpty()) Text("Search (Ctrl+F)", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                BasicTextField(
                    state.query, { state.query = it; state.selection = Selection.NONE },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus).onPreviewKeyEvent { e ->
                        if (e.type == KeyEventType.KeyDown && e.key == Key.Escape) { state.query = ""; onDone(); true }
                        else if (e.type == KeyEventType.KeyDown && (e.key == Key.Enter || e.key == Key.DirectionDown)) { onDone(); true }
                        else false
                    },
                )
            }
            if (state.query.isNotEmpty()) IconButton({ state.query = ""; onDone() }, Modifier.size(32.dp)) { Icon(Icons.Filled.Close, "Clear search", Modifier.size(18.dp)) }
        }
    }
}

private fun placeIcon(s: Special?): ImageVector = when (s) {
    null -> Icons.Outlined.Cloud
    Special.FAVORITES -> Icons.Outlined.StarOutline
    Special.RECENT -> Icons.Filled.History
    Special.TRASH -> Icons.Outlined.Delete
}

// ---- Shared bits ----

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun Tip(label: String, content: @Composable () -> Unit) {
    TooltipArea(tooltip = {
        Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.inverseSurface) {
            Text(label, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.inverseOnSurface,
                style = MaterialTheme.typography.bodySmall)
        }
    }) { content() }
}

@Composable
fun Action(icon: ImageVector, label: String, tonal: Boolean = false, onClick: () -> Unit) {
    Tip(label) {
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

// ---- List ----

private val ICON_COLUMN = 40.dp
private val DATE_COLUMN = 150.dp
private val TYPE_COLUMN = 110.dp
private val SIZE_COLUMN = 90.dp

/** Column titles; a click sorts by that column, a second click turns the order around. */
@Composable
private fun ListHeader(sort: SortMode, sortable: Boolean, inTrash: Boolean, onSort: (SortMode) -> Unit) {
    Row(Modifier.fillMaxWidth().height(34.dp).padding(start = 18.dp, end = 26.dp), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.width(ICON_COLUMN))
        HeaderCell("Name", Modifier.weight(1f), sortable, if (sort == SortMode.NAME) true else null) { onSort(SortMode.NAME) }
        HeaderCell(if (inTrash) "Deleted" else "Modified", Modifier.width(DATE_COLUMN), sortable,
            when (sort) { SortMode.OLDEST -> true; SortMode.NEWEST -> false; else -> null }) { onSort(if (sort == SortMode.NEWEST) SortMode.OLDEST else SortMode.NEWEST) }
        HeaderCell("Type", Modifier.width(TYPE_COLUMN), sortable, if (sort == SortMode.TYPE) true else null) { onSort(SortMode.TYPE) }
        HeaderCell("Size", Modifier.width(SIZE_COLUMN), sortable,
            when (sort) { SortMode.SMALLEST -> true; SortMode.LARGEST -> false; else -> null }) { onSort(if (sort == SortMode.LARGEST) SortMode.SMALLEST else SortMode.LARGEST) }
    }
    HorizontalDivider(Modifier.padding(horizontal = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

/** [ascending]: null when the list isn't sorted by this column. */
@Composable
private fun HeaderCell(text: String, modifier: Modifier, sortable: Boolean, ascending: Boolean?, onClick: () -> Unit) {
    Row(
        modifier.fillMaxHeight().then(if (sortable) Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick) else Modifier).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1,
            color = if (ascending != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
        if (ascending != null && sortable) Icon(if (ascending) Icons.Filled.ArrowDropUp else Icons.Filled.ArrowDropDown, null, Modifier.size(20.dp))
    }
}

private fun typeOf(item: DriveItem): String = when (item) {
    is DriveItem.Dir -> if (item.folder.shared) "Shared folder" else "Folder"
    is DriveItem.Doc -> when (kindOf(item.file.mimeType, item.file.name)) {
        FileKind.IMAGE -> "Image"
        FileKind.VIDEO -> "Video"
        FileKind.AUDIO -> "Audio"
        FileKind.PDF -> "PDF"
        FileKind.TEXT -> "Text"
        FileKind.ARCHIVE -> "Archive"
        FileKind.APK -> "Android app"
        FileKind.OTHER -> item.file.name.substringAfterLast('.', "").uppercase().takeIf { it.isNotEmpty() && it.length <= 5 }?.let { "$it file" } ?: "File"
    }
}

/** Highlights for an item: selected, under the pointer, or a folder something is being dropped on. */
@Composable
private fun itemColor(selected: Boolean, hovered: Boolean, dropping: Boolean, rest: androidx.compose.ui.graphics.Color) = when {
    dropping -> MaterialTheme.colorScheme.primaryContainer
    selected -> MaterialTheme.colorScheme.secondaryContainer
    hovered -> MaterialTheme.colorScheme.surfaceContainerHigh
    else -> rest
}

@Composable
private fun ListRow(
    c: AppContainer, state: BrowserState, drag: DragUi, box: SelectionBox, item: DriveItem, all: List<DriveItem>,
    selected: Boolean, compact: Boolean, inTrash: Boolean, onClick: () -> Unit,
) {
    box.Tracked(item.id)
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val drop = if (item is DriveItem.Dir && !inTrash) rememberFolderDrop(c, state, drag, item.id, item.name) else null
    val dropping = drop?.hovered == true
    val shape = RoundedCornerShape(10.dp)
    Row(
        Modifier.fillMaxWidth().height(if (compact) 32.dp else 44.dp)
            .then(with(box) { Modifier.item(item.id) })
            .then(drop?.modifier ?: Modifier)
            .clip(shape)
            .background(itemColor(selected, hovered, dropping, androidx.compose.ui.graphics.Color.Transparent))
            .then(if (dropping) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .dragItem(c, state, drag, item, { all }, enabled = !inTrash)
            .hoverable(hover).clickable(hover, null, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The icon and name are the row's own; a selection box can start from the space after them.
        Box(Modifier.weight(1f)) {
            Row(with(box) { Modifier.grab(item.id) }, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(ICON_COLUMN)) { ItemIcon(c, item, if (compact) 20.dp else 28.dp) }
                Text(item.name, Modifier.padding(horizontal = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge)
            }
        }
        if (item.starred) Icon(Icons.Filled.Star, "Favorite", Modifier.padding(horizontal = 8.dp).size(16.dp), tint = MaterialTheme.colorScheme.tertiary)
        val date = when (item) {
            is DriveItem.Dir -> if (inTrash) item.folder.deletedAt else item.folder.createdAt
            is DriveItem.Doc -> if (inTrash) item.file.deletedAt else item.file.createdAt
        }
        val dim = MaterialTheme.colorScheme.onSurfaceVariant
        Text(date?.takeIf { it > 0 }?.let(::formatDate) ?: "", Modifier.width(DATE_COLUMN).padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, color = dim, maxLines = 1)
        Text(typeOf(item), Modifier.width(TYPE_COLUMN).padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, color = dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text((item as? DriveItem.Doc)?.file?.size?.let(::formatSize) ?: "—", Modifier.width(SIZE_COLUMN).padding(horizontal = 4.dp), style = MaterialTheme.typography.bodyMedium, color = dim, maxLines = 1)
    }
}

@Composable
private fun ItemIcon(c: AppContainer, item: DriveItem, size: Dp) {
    when (item) {
        is DriveItem.Dir -> ShapedIcon(if (item.folder.shared) Icons.Filled.FolderShared else Icons.Filled.Folder, MaterialShapes.Cookie6Sided, size + 4.dp, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
        is DriveItem.Doc -> {
            val thumb = thumbnailOf(c.files, item.file)
            if (thumb != null) {
                Image(thumb, null, Modifier.size(size).clip(RoundedCornerShape(8.dp)), contentScale = ContentScale.Crop)
            } else {
                ShapedIcon(iconFor(item.file), MaterialShapes.Cookie4Sided, size + 4.dp, kindColor(item.file).copy(alpha = 0.16f), kindColor(item.file))
            }
        }
    }
}

// ---- Grid ----

@Composable
private fun GridCell(
    c: AppContainer, state: BrowserState, drag: DragUi, box: SelectionBox, item: DriveItem, all: List<DriveItem>,
    selected: Boolean, inTrash: Boolean, onClick: () -> Unit,
) {
    box.Tracked(item.id)
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val drop = if (item is DriveItem.Dir && !inTrash) rememberFolderDrop(c, state, drag, item.id, item.name) else null
    val dropping = drop?.hovered == true
    val shape = RoundedCornerShape(20.dp)
    Surface(
        shape = shape,
        color = itemColor(selected, hovered, dropping, MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier
            .then(with(box) { Modifier.item(item.id).grab(item.id) })
            .then(drop?.modifier ?: Modifier)
            .bouncy(hover, 0.97f).clip(shape)
            .then(if (dropping) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)
            .dragItem(c, state, drag, item, { all }, enabled = !inTrash)
            .hoverable(hover).clickable(hover, null, onClick = onClick),
    ) {
        Column {
            Box(
                Modifier.fillMaxWidth().aspectRatio(1.25f).padding(8.dp).clip(RoundedCornerShape(14.dp))
                    // Folders are just a big folder, without a tile behind them.
                    .then(if (item is DriveItem.Dir) Modifier else Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest)),
                contentAlignment = Alignment.Center,
            ) {
                val thumb = (item as? DriveItem.Doc)?.let { thumbnailOf(c.files, it.file) }
                when {
                    thumb != null -> Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    item is DriveItem.Dir -> Icon(if (item.folder.shared) Icons.Filled.FolderShared else Icons.Filled.Folder, null, Modifier.fillMaxSize(0.92f), tint = MaterialTheme.colorScheme.primary)
                    item is DriveItem.Doc -> ShapedIcon(iconFor(item.file), MaterialShapes.Cookie4Sided, 64.dp, kindColor(item.file).copy(alpha = 0.16f), kindColor(item.file))
                }
                if (item.starred) Icon(Icons.Filled.Star, "Favorite", Modifier.align(Alignment.TopEnd).padding(6.dp).size(18.dp),
                    tint = MaterialTheme.colorScheme.tertiary)
            }
            Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp)) {
                Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium)
                Text(
                    when (item) {
                        is DriveItem.Dir -> if (item.folder.shared) "Shared folder" else "Folder"
                        is DriveItem.Doc -> formatSize(item.file.size)
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
