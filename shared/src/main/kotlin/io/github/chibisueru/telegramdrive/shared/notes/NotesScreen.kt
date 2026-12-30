package io.github.chibisueru.telegramdrive.shared.notes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Title
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VerticalSplit
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.chibisueru.telegramdrive.shared.music.LocalBottomSpace
import io.github.chibisueru.telegramdrive.shared.ui.AddAction
import io.github.chibisueru.telegramdrive.shared.ui.AddButton
import io.github.chibisueru.telegramdrive.shared.ui.Selection
import io.github.chibisueru.telegramdrive.shared.ui.SendToChatDialog
import io.github.chibisueru.telegramdrive.shared.ui.TelegramSend
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What the Notes tab needs from the app it's in. */
class NotesUi(
    val desktop: Boolean,
    /** Sends notes to a Telegram chat; null while signed out. */
    val telegram: () -> TelegramSend?,
    /** Says how sending went ("Sent 1 file to Anna"). */
    val onSent: (String) -> Unit = {},
    /** "Send a copy" on the phone, "Download" on the desktop. */
    val sendLabel: String,
    val send: (List<Note>) -> Unit,
    /** Picks text files to bring in as notes; they come back as (name, text). Null where there's none. */
    val import: (((List<Pair<String, String>>) -> Unit) -> Unit)? = null,
    /** The right-click menu around [content] (desktop); the phone uses long presses. */
    val contextMenu: @Composable (items: () -> List<Pair<String, () -> Unit>>, content: @Composable () -> Unit) -> Unit = { _, content -> content() },
    /** A scrollbar for the list (desktop). */
    val scrollbar: @Composable (androidx.compose.foundation.lazy.LazyListState, Modifier) -> Unit = { _, _ -> },
    /** The system back gesture or Esc, while [enabled]. */
    val backHandler: @Composable (enabled: Boolean, onBack: () -> Unit) -> Unit = { _, _ -> },
)

sealed interface NoteFilter {
    data object All : NoteFilter
    data object Favorites : NoteFilter
    data object Uncategorized : NoteFilter
    data class Category(val name: String) : NoteFilter
}

enum class NoteView { EDIT, BOTH, PREVIEW }

/** Where you are in the Notes tab; kept while you look at other tabs. */
class NotesState {
    var filter by mutableStateOf<NoteFilter>(NoteFilter.All)
    var query by mutableStateOf("")
    var searching by mutableStateOf(false)
    /** The note that's open. */
    var open by mutableStateOf<String?>(null)
    var picked by mutableStateOf(Selection.NONE)
    /** Phone: the open note shown as it looks. Desktop: the editor, the preview or both. */
    var preview by mutableStateOf(false)
    var view by mutableStateOf(NoteView.BOTH)
}

/** The notes [filter] and [query] leave, favorites first, then the newest. */
fun visibleNotes(notes: List<Note>, filter: NoteFilter, query: String): List<Note> {
    val q = query.trim()
    return notes.asSequence().filter { !it.deleted }.filter { n ->
        when (filter) {
            NoteFilter.All -> true
            NoteFilter.Favorites -> n.favorite
            NoteFilter.Uncategorized -> n.category.isEmpty()
            is NoteFilter.Category -> n.category == filter.name || n.category.startsWith(filter.name + "/")
        }
    }.filter { q.isEmpty() || it.shownTitle.contains(q, true) || it.content.contains(q, true) }
        .sortedWith(compareByDescending<Note> { it.favorite }.thenByDescending { it.modified }).toList()
}

private fun day(seconds: Long): String {
    val t = Instant.ofEpochSecond(seconds).atZone(ZoneId.systemDefault())
    val today = LocalDate.now()
    return when {
        t.toLocalDate() == today -> t.format(DateTimeFormatter.ofPattern("HH:mm"))
        t.year == today.year -> t.format(DateTimeFormatter.ofPattern("MMM d"))
        else -> t.format(DateTimeFormatter.ofPattern("MMM d, yyyy"))
    }
}

/** A line or two of what's under the title, without Markdown marks; around the match when searching. */
private fun snippet(n: Note, query: String): String {
    val lines = n.content.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val body = if (lines.firstOrNull()?.let { Markdown.title(it) } == n.shownTitle) lines.drop(1) else lines
    val q = query.trim()
    val from = if (q.isEmpty()) 0 else body.indexOfFirst { it.contains(q, true) }.coerceAtLeast(0)
    return body.drop(from).take(3).joinToString(" · ") { it.replace(Regex("""^#+\s*|^[-*+]\s+(\[.]\s+)?|^>\s*|[*_`]"""), "") }
}

private fun highlight(text: String, query: String, color: Color): AnnotatedString = buildAnnotatedString {
    val q = query.trim()
    if (q.isEmpty()) { append(text); return@buildAnnotatedString }
    var at = 0
    while (true) {
        val i = text.indexOf(q, at, ignoreCase = true)
        if (i < 0) break
        append(text.substring(at, i))
        withStyle(SpanStyle(background = color, fontWeight = FontWeight.Bold)) { append(text.substring(i, i + q.length)) }
        at = i + q.length
    }
    append(text.substring(at))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NotesScreen(store: NotesStore, ui: NotesUi, state: NotesState, modifier: Modifier = Modifier) {
    val s by store.state.collectAsState()
    // While it's on screen, changes from elsewhere come in every minute.
    LaunchedEffect(Unit) {
        if (!store.state.value.loaded) store.load()
        while (true) { store.sync(); kotlinx.coroutines.delay(60_000) }
    }
    val shown = remember(s.notes, state.filter, state.query) { visibleNotes(s.notes, state.filter, state.query) }
    val order = shown.map { it.key }
    LaunchedEffect(order) { state.picked = state.picked.within(order) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val mods = remember { mutableStateOf(PointerKeyboardModifiers()) }
    var moving by remember { mutableStateOf<List<String>?>(null) }
    var sharing by remember { mutableStateOf<List<Note>?>(null) }
    var naming by remember { mutableStateOf<Pair<String, String?>?>(null) } // (title, the category it renames)

    fun newNote() {
        val category = (state.filter as? NoteFilter.Category)?.name ?: ""
        state.picked = Selection.NONE
        state.open = store.create(category); state.preview = false
    }
    fun delete(keys: Collection<String>) {
        val gone = s.notes.filter { it.key in keys && !it.readonly }
        if (gone.isEmpty()) return
        store.delete(gone.map { it.key })
        if (state.open in keys) state.open = null
        state.picked = Selection.NONE
        scope.launch {
            val r = snackbar.showSnackbar(if (gone.size == 1) "Note deleted" else "${gone.size} notes deleted", "Undo", duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) store.undelete(gone.map { it.copy(dirty = true) })
        }
    }
    fun press(n: Note, long: Boolean) {
        if (ui.desktop) {
            val k = mods.value
            val ctrl = k.isCtrlPressed || k.isMetaPressed
            if (ctrl || k.isShiftPressed) state.picked = state.picked.click(n.key, order, ctrl, k.isShiftPressed)
            else { state.picked = Selection.NONE.only(n.key); state.open = n.key }
        } else {
            val next = state.picked.tap(n.key, long)
            if (next == null) { state.open = n.key; state.preview = n.content.isNotBlank() } else state.picked = next
        }
    }
    val clipboard = LocalClipboardManager.current
    fun picked() = s.notes.filter { it.key in state.picked.ids }
    fun actionsFor(notes: List<Note>): List<Pair<String, () -> Unit>> = buildList {
        val keys = notes.map { it.key }
        val writable = notes.filter { !it.readonly }.map { it.key }
        if (writable.isNotEmpty()) {
            val allFav = notes.all { it.favorite }
            add((if (allFav) "Remove from favorites" else "Add to favorites") to { store.setFavorite(writable, !allFav) })
            add("Move to category…" to { moving = writable })
        }
        if (notes.size == 1) add("Copy text" to { clipboard.setText(AnnotatedString(notes.single().content)) })
        add(ui.sendLabel to { ui.send(notes) })
        if (notes.any { it.id != null } && ui.telegram() != null) add("Send to a Telegram chat…" to { sharing = notes.filter { it.id != null } })
        if (writable.isNotEmpty()) add("Delete" to { delete(keys) })
    }

    ui.backHandler(state.open != null && !ui.desktop) { state.open = null }
    ui.backHandler(!state.picked.isEmpty) { state.picked = Selection.NONE }

    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    if (ui.desktop) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    BoxWithConstraints(modifier.fillMaxSize()
        // Ctrl+N: a new note (desktop).
        .then(if (ui.desktop) Modifier.focusRequester(focus).focusable().onPreviewKeyEvent { e ->
            if (e.type == KeyEventType.KeyDown && (e.isCtrlPressed || e.isMetaPressed) && e.key == Key.N && !e.isShiftPressed) { newNote(); true } else false
        } else Modifier)
        .pointerInput(Unit) {
        awaitPointerEventScope { while (true) mods.value = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).keyboardModifiers }
    }) {
        val wide = maxWidth >= 840.dp
        val addActions = buildList {
            add(AddAction("New note", Icons.Filled.NoteAdd, ::newNote))
            add(AddAction("New category", Icons.Filled.CreateNewFolder) { naming = "New category" to null })
            ui.import?.let { pick ->
                add(AddAction("Import files", Icons.Filled.FileUpload) {
                    pick { files ->
                        val cat = (state.filter as? NoteFilter.Category)?.name ?: ""
                        files.forEach { (name, text) ->
                            val title = name.substringBeforeLast('.')
                            val key = store.create(cat, text)
                            if (Markdown.title(text) != title) store.rename(key, title)
                        }
                        scope.launch { snackbar.showSnackbar(if (files.size == 1) "Imported 1 note" else "Imported ${files.size} notes") }
                    }
                })
            }
        }
        val list: @Composable (Modifier) -> Unit = { m ->
            NoteList(m, s, shown, state, ui, wide, store, onPress = ::press, actionsFor = ::actionsFor, picked = ::picked,
                onDelete = { delete(state.picked.ids) }, onMove = { moving = state.picked.ids.toList() },
                onCategoryMenu = { name, action -> when (action) {
                    "rename" -> naming = "Rename category" to name
                    "remove" -> { store.removeCategory(name); if (state.filter == NoteFilter.Category(name)) state.filter = NoteFilter.All }
                } })
        }
        val open = state.open?.let { k -> s.notes.firstOrNull { it.key == k && !it.deleted } }
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                Categories(Modifier.width(200.dp).fillMaxHeight(), s, state, ui) { name, action ->
                    when (action) {
                        "rename" -> naming = "Rename category" to name
                        "remove" -> { store.removeCategory(name); if (state.filter == NoteFilter.Category(name)) state.filter = NoteFilter.All }
                    }
                }
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Box(Modifier.width(320.dp).fillMaxHeight()) {
                    list(Modifier.fillMaxSize())
                    AddButton(addActions, Modifier.padding(end = 16.dp, bottom = 16.dp + LocalBottomSpace.current))
                }
                VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    if (open == null) Empty(Icons.AutoMirrored.Filled.Notes, if (s.notes.none { !it.deleted }) "No notes yet" else "No note open",
                        if (s.notes.none { !it.deleted }) "Make one with the + button." else "Pick a note on the left, or make a new one.")
                    else NoteEditor(store, open, state, ui, wide = true, actions = { actionsFor(listOf(open)) }, onBack = null)
                }
            }
        } else {
            if (open != null) NoteEditor(store, open, state, ui, wide = false, actions = { actionsFor(listOf(open)) }, onBack = { state.open = null })
            else Box(Modifier.fillMaxSize()) {
                list(Modifier.fillMaxSize())
                if (state.picked.isEmpty) AddButton(addActions, Modifier.padding(end = 16.dp, bottom = 16.dp + LocalBottomSpace.current))
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp + LocalBottomSpace.current))
    }

    moving?.let { keys ->
        CategoryDialog(s.categories, onDismiss = { moving = null }) { cat ->
            store.setCategory(keys, cat); moving = null; state.picked = Selection.NONE
        }
    }
    naming?.let { (title, old) ->
        NameDialog(title, old ?: "", onDismiss = { naming = null }) { name ->
            if (old == null) { store.addCategory(name); state.filter = NoteFilter.Category(name.trim('/', ' ')) }
            else { store.renameCategory(old, name); if (state.filter == NoteFilter.Category(old)) state.filter = NoteFilter.Category(name.trim('/', ' ')) }
            naming = null
        }
    }
    sharing?.let { notes ->
        val telegram = ui.telegram()
        if (telegram == null) sharing = null
        else SendToChatDialog(
            telegram, notes.singleOrNull()?.let { "“${it.shownTitle}”" } ?: "${notes.size} notes",
            notes.mapNotNull { it.id }, emptyList(),
            onDismiss = { sharing = null; state.picked = Selection.NONE }, onSent = ui.onSent,
        )
    }
}

@Composable
private fun Empty(icon: ImageVector, title: String, body: String) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
/** The desktop's left pane: all notes, favorites and each category (nested ones indented). */
@Composable
private fun Categories(modifier: Modifier, s: NotesData, state: NotesState, ui: NotesUi, onMenu: (String, String) -> Unit) {
    val live = s.notes.filter { !it.deleted }
    Column(modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp, horizontal = 8.dp)) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Notes", style = MaterialTheme.typography.displaySmall, maxLines = 1, modifier = Modifier.weight(1f))
            if (s.syncing) androidx.compose.material3.LoadingIndicator(Modifier.size(36.dp))
        }
        @Composable
        fun row(f: NoteFilter, label: String, icon: ImageVector, count: Int, depth: Int = 0, menu: Boolean = false) {
            val on = state.filter == f
            val item: @Composable () -> Unit = {
                Surface(
                    onClick = { state.filter = f; state.picked = Selection.NONE },
                    shape = RoundedCornerShape(50), color = if (on) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent,
                    modifier = Modifier.fillMaxWidth().height(40.dp),
                ) {
                    Row(Modifier.padding(start = 12.dp + (depth * 14).dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, Modifier.size(20.dp))
                        Text(label, Modifier.weight(1f).padding(start = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            fontWeight = if (on) FontWeight.Bold else null)
                        if (count > 0) Text("$count", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            val name = (f as? NoteFilter.Category)?.name
            if (menu && name != null) ui.contextMenu({ listOf("Rename…" to { onMenu(name, "rename") }, "Remove category (keeps its notes)" to { onMenu(name, "remove") }) }, item)
            else item()
        }
        row(NoteFilter.All, "All notes", Icons.AutoMirrored.Filled.Notes, live.size)
        row(NoteFilter.Favorites, "Favorites", Icons.Filled.Star, live.count { it.favorite })
        if (live.any { it.category.isEmpty() } && s.categories.isNotEmpty()) row(NoteFilter.Uncategorized, "No category", Icons.Outlined.Folder, live.count { it.category.isEmpty() })
        if (s.categories.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp, horizontal = 12.dp))
            Text("Categories", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 12.dp, bottom = 4.dp))
            for (c in s.categories) row(NoteFilter.Category(c), c.substringAfterLast('/'), Icons.Outlined.Folder,
                live.count { it.category == c || it.category.startsWith("$c/") }, depth = c.count { it == '/' }, menu = true)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NoteList(
    modifier: Modifier, s: NotesData, shown: List<Note>, state: NotesState, ui: NotesUi, wide: Boolean, store: NotesStore,
    onPress: (Note, Boolean) -> Unit, actionsFor: (List<Note>) -> List<Pair<String, () -> Unit>>, picked: () -> List<Note>,
    onDelete: () -> Unit, onMove: () -> Unit, onCategoryMenu: (String, String) -> Unit,
) {
    val c = MaterialTheme.colorScheme
    Column(modifier) {
        // The title (and search), with the selection bar over it while picking, so the list doesn't move.
        Box {
            Column {
                if (wide) Row(Modifier.fillMaxWidth().padding(top = 8.dp).height(64.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    SearchBox(state, Modifier.weight(1f), focusOnOpen = false)
                } else {
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp).height(64.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Notes", style = MaterialTheme.typography.displaySmall, maxLines = 1, modifier = Modifier.weight(1f))
                        if (s.syncing) androidx.compose.material3.LoadingIndicator(Modifier.size(40.dp))
                        IconButton({ state.searching = !state.searching; if (!state.searching) state.query = "" }, androidx.compose.material3.IconButtonDefaults.shapes()) {
                            Icon(Icons.Filled.Search, "Search notes")
                        }
                    }
                    if (state.searching) SearchBox(state, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), focusOnOpen = true)
                }
            }
            if (!state.picked.isEmpty && (!ui.desktop || state.picked.size > 1)) Surface(color = c.surface, modifier = Modifier.matchParentSize()) {
                Box(contentAlignment = Alignment.BottomStart) { PickBar(state, picked, actionsFor, onDelete, onMove, store, all = shown.map { it.key }) }
            }
        }
        s.error?.let { e ->
            val offline = s.notes.any { it.dirty }
            Text(if (offline) "Offline: changes are kept here and sync later." else e, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 2.dp))
        }
        if (!wide) {
            var menuFor by remember { mutableStateOf<String?>(null) }
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp, bottom = 6.dp)) {
                val chips = buildList {
                    add(NoteFilter.All to "All"); add(NoteFilter.Favorites to "Favorites")
                    if (s.categories.isNotEmpty() && s.notes.any { !it.deleted && it.category.isEmpty() }) add(NoteFilter.Uncategorized to "No category")
                    s.categories.forEach { add(NoteFilter.Category(it) to it) }
                }
                items(chips, key = { it.second + it.first.javaClass.simpleName }) { (f, label) ->
                    Box {
                        // A tap on the open category: its menu (rename it, or take it away).
                        io.github.chibisueru.telegramdrive.shared.ui.Bubble(label, state.filter == f) {
                            if (f is NoteFilter.Category && state.filter == f) menuFor = f.name else state.filter = f
                        }
                        if (f is NoteFilter.Category) DropdownMenu(menuFor == f.name, { menuFor = null }) {
                            DropdownMenuItem({ Text("Rename…") }, { menuFor = null; onCategoryMenu(f.name, "rename") })
                            DropdownMenuItem({ Text("Remove category (keeps its notes)") }, { menuFor = null; onCategoryMenu(f.name, "remove") })
                        }
                    }
                }
            }
        }
        if (shown.isEmpty()) {
            Empty(if (state.query.isNotBlank()) Icons.Filled.Search else Icons.AutoMirrored.Filled.Notes,
                if (state.query.isNotBlank()) "Nothing found" else if (!s.loaded) "Loading…" else "No notes here",
                if (state.query.isNotBlank()) "No note has “${state.query.trim()}” in it." else "Make one with the + button.")
            return@Column
        }
        val listState = rememberLazyListState()
        Box(Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(), listState, contentPadding = PaddingValues(top = 4.dp, bottom = 96.dp + LocalBottomSpace.current)) {
                itemsIndexed(shown, key = { _, n -> n.key }) { i, n ->
                    ui.contextMenu({
                        val ns = if (n.key in state.picked) picked() else listOf(n)
                        actionsFor(ns)
                    }) {
                        NoteRow(n, state.query, first = i == 0, last = i == shown.lastIndex, picked = n.key in state.picked, open = wide && state.open == n.key, onPress = onPress)
                    }
                }
            }
            ui.scrollbar(listState, Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
    }
}

@Composable
private fun SearchBox(state: NotesState, modifier: Modifier, focusOnOpen: Boolean) {
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    OutlinedTextField(
        state.query, { state.query = it }, modifier.focusRequester(focus), singleLine = true,
        placeholder = { Text("Search notes") }, leadingIcon = { Icon(Icons.Filled.Search, null) },
        trailingIcon = {
            if (state.query.isNotEmpty() || focusOnOpen) IconButton({ state.query = ""; if (focusOnOpen) state.searching = false }) { Icon(Icons.Filled.Close, "Close search") }
        },
        shape = androidx.compose.foundation.shape.CircleShape,
    )
    if (focusOnOpen) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
}

/** A note in the list, in the same grouped rows as the music and settings. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NoteRow(n: Note, query: String, first: Boolean, last: Boolean, picked: Boolean, open: Boolean, onPress: (Note, Boolean) -> Unit) {
    val c = MaterialTheme.colorScheme
    val bg by androidx.compose.animation.animateColorAsState(when { picked -> c.secondaryContainer; open -> c.primaryContainer; else -> c.surfaceContainer })
    val fg = if (open && !picked) c.onPrimaryContainer else c.onSurface
    val sub = if (open && !picked) c.onPrimaryContainer else c.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 1.5.dp)
            .clip(io.github.chibisueru.telegramdrive.shared.ui.groupShape(first, last, picked || open)).background(bg)
            .combinedClickable(onClick = { onPress(n, false) }, onLongClick = { onPress(n, true) })
            .padding(start = 18.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (picked) Box(Modifier.padding(end = 14.dp).size(28.dp).clip(androidx.compose.foundation.shape.CircleShape).background(c.primary), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Check, "Selected", Modifier.size(18.dp), tint = c.onPrimary)
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(highlight(n.shownTitle, query, c.tertiaryContainer), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = fg,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                if (n.favorite) Icon(Icons.Filled.Star, "Favorite", Modifier.padding(start = 6.dp).size(16.dp), tint = if (open) fg else c.primary)
            }
            val body = snippet(n, query)
            if (body.isNotEmpty()) Text(highlight(body, query, c.tertiaryContainer), style = MaterialTheme.typography.bodyMedium, color = sub,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(listOfNotNull(day(n.modified), n.category.ifEmpty { null }).joinToString(" · "), style = MaterialTheme.typography.labelMedium, color = sub,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.weight(1f))
                if (n.conflict != null) Icon(Icons.Filled.Warning, "Changed on another device too", Modifier.size(16.dp), tint = c.error)
                else if (n.dirty) Icon(Icons.Filled.CloudOff, "Not synced yet", Modifier.size(16.dp), tint = sub)
                if (n.readonly) Icon(Icons.Filled.Lock, "Read only", Modifier.size(16.dp), tint = sub)
            }
        }
    }
}

@Composable
private fun PickBar(state: NotesState, picked: () -> List<Note>, actionsFor: (List<Note>) -> List<Pair<String, () -> Unit>>, onDelete: () -> Unit, onMove: () -> Unit,
                    store: NotesStore, all: List<String>) {
    var more by remember { mutableStateOf(false) }
    val notes = picked()
    Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton({ state.picked = Selection.NONE }) { Icon(Icons.Filled.Close, "Clear selection") }
        Text("${state.picked.size} picked", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        val writable = notes.filter { !it.readonly }.map { it.key }
        if (writable.isNotEmpty()) {
            val allFav = notes.all { it.favorite }
            IconButton({ store.setFavorite(writable, !allFav) }) { Icon(if (allFav) Icons.Filled.Star else Icons.Outlined.StarOutline, if (allFav) "Remove from favorites" else "Add to favorites") }
            IconButton(onMove) { Icon(Icons.Filled.DriveFileMove, "Move to category") }
            IconButton(onDelete) { Icon(Icons.Filled.Delete, "Delete") }
        }
        Box {
            IconButton({ more = true }) { Icon(Icons.Filled.MoreVert, "More") }
            DropdownMenu(more, { more = false }) {
                DropdownMenuItem({ Text("Select all") }, { more = false; state.picked = Selection.NONE.all(all) })
                actionsFor(notes).filter { it.first !in setOf("Delete", "Move to category…") && !it.first.endsWith("favorites") }
                    .forEach { (label, go) -> DropdownMenuItem({ Text(label) }, { more = false; go() }) }
            }
        }
    }
}

/** The open note: its text, or how it looks, or both side by side (desktop). */
@Composable
private fun NoteEditor(store: NotesStore, note: Note, state: NotesState, ui: NotesUi, wide: Boolean, actions: () -> List<Pair<String, () -> Unit>>, onBack: (() -> Unit)?) {
    var value by remember(note.key) { mutableStateOf(TextFieldValue(note.content, TextRange(note.content.length))) }
    // Changes from elsewhere (a sync, a merge) come into the open text.
    LaunchedEffect(note.content) {
        if (note.content != value.text) value = value.copy(text = note.content, selection = TextRange(value.selection.start.coerceAtMost(note.content.length), value.selection.end.coerceAtMost(note.content.length)))
    }
    fun set(v: TextFieldValue) { value = v; if (v.text != note.content) store.setContent(note.key, v.text) }
    val view = if (wide) state.view else if (state.preview) NoteView.PREVIEW else NoteView.EDIT
    val c = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().then(if (wide) Modifier else Modifier.imePadding())) {
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            onBack?.let { IconButton(it) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }
            Column(Modifier.weight(1f).padding(start = if (onBack == null) 16.dp else 4.dp)) {
                Text(note.shownTitle, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(note.category.ifEmpty { null }, day(note.modified), if (note.dirty) "not synced yet" else null, if (note.readonly) "read only" else null).joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium, color = c.onSurfaceVariant, maxLines = 1)
            }
            if (wide) ViewPicker(state.view) { state.view = it } else IconButton({ state.preview = !state.preview }) {
                Icon(if (state.preview) Icons.Filled.Edit else Icons.Filled.Visibility, if (state.preview) "Edit" else "Preview")
            }
            if (!note.readonly) IconButton({ store.setFavorite(listOf(note.key), !note.favorite) }) {
                Icon(if (note.favorite) Icons.Filled.Star else Icons.Outlined.StarOutline, if (note.favorite) "Remove from favorites" else "Add to favorites",
                    tint = if (note.favorite) c.primary else c.onSurfaceVariant)
            }
            var more by remember { mutableStateOf(false) }
            Box {
                IconButton({ more = true }) { Icon(Icons.Filled.MoreVert, "More") }
                DropdownMenu(more, { more = false }) {
                    actions().filter { !it.first.endsWith("favorites") }.forEach { (label, go) -> DropdownMenuItem({ Text(label) }, { more = false; go() }) }
                }
            }
        }
        note.conflict?.let { theirs -> ConflictBanner(theirs.content) { store.resolve(note.key, it) } }
        Row(Modifier.weight(1f).fillMaxWidth()) {
            if (view != NoteView.PREVIEW) {
                TextField(
                    value, ::set, Modifier.weight(1f).fillMaxHeight(), readOnly = note.readonly,
                    placeholder = { Text("Start with a title on the first line") },
                    textStyle = MaterialTheme.typography.bodyLarge,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                )
            }
            if (view == NoteView.BOTH) VerticalDivider(color = c.outlineVariant)
            if (view != NoteView.EDIT) {
                Box(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
                    if (note.content.isBlank()) Text("Nothing written yet", color = c.onSurfaceVariant)
                    MarkdownView(note.content, Modifier.fillMaxWidth().padding(bottom = 96.dp),
                        onToggle = if (note.readonly) null else { line -> store.setContent(note.key, Markdown.toggle(note.content, line)) })
                }
            }
        }
        AnimatedVisibility(view != NoteView.PREVIEW && !note.readonly) {
            // Over the dock, or right on the keyboard while it's up.
            val typing = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
            FormatBar(value, ::set, Modifier.padding(bottom = if (wide || typing) 0.dp else LocalBottomSpace.current))
        }
    }
}

/** Edit, both side by side, or preview: three small buttons. */
@Composable
internal fun ViewPicker(view: NoteView, onView: (NoteView) -> Unit) {
    SingleChoiceSegmentedButtonRow(Modifier.padding(end = 4.dp)) {
        NoteView.entries.forEachIndexed { i, v ->
            SegmentedButton(view == v, { onView(v) }, SegmentedButtonDefaults.itemShape(i, NoteView.entries.size), icon = {}, modifier = Modifier.width(52.dp),
                label = { Icon(when (v) { NoteView.EDIT -> Icons.Filled.Edit; NoteView.BOTH -> Icons.Filled.VerticalSplit; NoteView.PREVIEW -> Icons.Filled.Visibility },
                    when (v) { NoteView.EDIT -> "Edit"; NoteView.BOTH -> "Edit and preview"; NoteView.PREVIEW -> "Preview" }, Modifier.size(20.dp)) })
        }
    }
}

/** Bold, italic, heading, list, checkbox: around the selection, or at the start of its lines. */
@Composable
internal fun FormatBar(value: TextFieldValue, onValue: (TextFieldValue) -> Unit, modifier: Modifier = Modifier) {
    fun wrap(mark: String) {
        val sel = value.selection; val t = value.text
        val a = minOf(sel.start, sel.end); val b = maxOf(sel.start, sel.end)
        onValue(TextFieldValue(t.substring(0, a) + mark + t.substring(a, b) + mark + t.substring(b), TextRange(a + mark.length, b + mark.length)))
    }
    fun prefix(mark: String) {
        val t = value.text
        val a = t.lastIndexOf('\n', (minOf(value.selection.start, value.selection.end) - 1).coerceAtLeast(-1)).let { if (it < 0) 0 else it + 1 }
        val b = maxOf(value.selection.start, value.selection.end)
        val lines = t.substring(a, b.coerceAtLeast(a)).split('\n')
        val all = lines.all { it.startsWith(mark) }
        val changed = lines.joinToString("\n") { if (all) it.removePrefix(mark) else mark + it.removePrefix("- [ ] ").removePrefix("- ").removePrefix("# ") }
        val text = t.substring(0, a) + changed + t.substring(b.coerceAtLeast(a))
        val end = a + changed.length
        onValue(TextFieldValue(text, TextRange(end)))
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton({ wrap("**") }) { Icon(Icons.Filled.FormatBold, "Bold") }
            IconButton({ wrap("*") }) { Icon(Icons.Filled.FormatItalic, "Italic") }
            IconButton({ prefix("# ") }) { Icon(Icons.Filled.Title, "Heading") }
            IconButton({ prefix("- ") }) { Icon(Icons.AutoMirrored.Filled.FormatListBulleted, "List") }
            IconButton({ prefix("- [ ] ") }) { Icon(Icons.Filled.CheckBox, "Checkbox") }
        }
    }
}

@Composable
internal fun ConflictBanner(theirs: String, onKeep: (NotesStore.Keep) -> Unit) {
    var showing by remember { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text("Changed on another device too", style = MaterialTheme.typography.titleSmall)
            Text("The same lines were changed there, so they couldn't be put together. Nothing is lost until you choose.",
                style = MaterialTheme.typography.bodyMedium)
            if (showing) Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(theirs, Modifier.padding(8.dp).height(160.dp).verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodySmall)
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End) {
                TextButton({ showing = !showing }) { Text(if (showing) "Hide theirs" else "See theirs") }
                TextButton({ onKeep(NotesStore.Keep.MINE) }) { Text("Keep mine") }
                TextButton({ onKeep(NotesStore.Keep.THEIRS) }) { Text("Keep theirs") }
                TextButton({ onKeep(NotesStore.Keep.BOTH) }) { Text("Keep both") }
            }
        }
    }
}

@Composable
private fun CategoryDialog(categories: List<String>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    var new by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to category") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TextButton({ onPick("") }, Modifier.fillMaxWidth()) { Text("No category", Modifier.fillMaxWidth()) }
                categories.forEach { cat -> TextButton({ onPick(cat) }, Modifier.fillMaxWidth()) { Text(cat, Modifier.fillMaxWidth()) } }
                OutlinedTextField(new, { new = it }, Modifier.fillMaxWidth().padding(top = 8.dp), singleLine = true,
                    label = { Text("New category") }, supportingText = { Text("Use / to put it inside another: Work/Projects") })
            }
        },
        confirmButton = { TextButton({ onPick(new) }, enabled = new.isNotBlank()) { Text("Move") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Name") }, supportingText = { Text("Use / to put it inside another: Work/Projects") }) },
        confirmButton = { TextButton({ onDone(name) }, enabled = name.isNotBlank()) { Text(if (initial.isEmpty()) "Create" else "Rename") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
