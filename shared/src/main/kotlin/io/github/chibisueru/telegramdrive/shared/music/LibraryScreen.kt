@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.chibisueru.telegramdrive.shared.music

import androidx.compose.material3.FilledIconButton
import androidx.compose.foundation.combinedClickable
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Check
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import io.github.chibisueru.telegramdrive.shared.ui.Selection
import io.github.chibisueru.telegramdrive.shared.ui.SelectionBox
import io.github.chibisueru.telegramdrive.shared.ui.SelectionBoxOverlay
import io.github.chibisueru.telegramdrive.shared.ui.Tracked
import io.github.chibisueru.telegramdrive.shared.ui.rememberSelectionBox
import io.github.chibisueru.telegramdrive.shared.ui.selectionBox
import androidx.compose.foundation.layout.BoxWithConstraints
import io.github.chibisueru.telegramdrive.shared.ui.groupShape
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import io.github.chibisueru.telegramdrive.shared.ui.morphShape
import io.github.chibisueru.telegramdrive.shared.ui.funShape
import io.github.chibisueru.telegramdrive.shared.ui.bouncy
import io.github.chibisueru.telegramdrive.shared.ui.ShapedIcon
import io.github.chibisueru.telegramdrive.shared.ui.PlayingBars
import io.github.chibisueru.telegramdrive.shared.ui.Bubble
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.drop
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.ripple
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** What differs between the phone and the desktop. */
class MusicUi(
    val backHandler: @Composable (enabled: Boolean, onBack: () -> Unit) -> Unit = { _, _ -> },
    val listScrollbar: @Composable BoxScope.(LazyListState) -> Unit = {},
    val gridScrollbar: @Composable BoxScope.(LazyGridState) -> Unit = {},
    /** A mouse and keyboard: Ctrl/Shift-click and the selection box pick, a click plays or opens. Otherwise a long press picks. */
    val desktop: Boolean = false,
    /** The right-click menu around [content] (the desktop); its items are worked out when it opens. */
    val contextMenu: @Composable (items: () -> List<Pair<String, () -> Unit>>, content: @Composable () -> Unit) -> Unit = { _, content -> content() },
)
val LocalMusicUi = staticCompositionLocalOf { MusicUi() }

/** Covered by what floats at the bottom of the screen: lists go on behind it. */
val LocalBottomSpace = compositionLocalOf { 0.dp }

enum class LibraryTab(val label: String) { SONGS("Songs"), ALBUMS("Albums"), ARTISTS("Artists"), PLAYLISTS("Playlists"), FOLDERS("Folders"), LIKED("Liked") }

/** A page opened from a tab. */
sealed interface LibraryPage {
    data class AlbumPage(val key: String) : LibraryPage
    data class ArtistPage(val key: String) : LibraryPage
    data class PlaylistPage(val id: String) : LibraryPage
    data class FolderPage(val id: String) : LibraryPage
    data object DuplicatesPage : LibraryPage
}

/** Where you are in the library; kept while you look at other parts of the app. */
class LibraryState {
    var tab by mutableStateOf(LibraryTab.SONGS)
    var pages by mutableStateOf<List<LibraryPage>>(emptyList())
    var query by mutableStateOf<String?>(null)
    internal val lists = HashMap<String, LazyListState>()
    internal val grids = HashMap<String, LazyGridState>()
    fun open(p: LibraryPage) { pages = pages + p; clearPicked() }
    fun back() { pages = pages.dropLast(1); clearPicked() }

    /** What's picked, and in which list (a tab, or a page's songs); another list starts with nothing picked. */
    var picked by mutableStateOf(Selection.NONE)
        private set
    var pickedIn by mutableStateOf<String?>(null)
        private set
    fun pickedIn(list: String) = if (pickedIn == list) picked else Selection.NONE
    fun pick(list: String, s: Selection) { pickedIn = list; picked = s }
    fun clearPicked() { picked = Selection.NONE; pickedIn = null }
    /** Which sections of an artist's page are open, by page; all closed at first. */
    internal val opened = androidx.compose.runtime.mutableStateMapOf<String, Set<String>>()
    /** Each list's items in the order shown, for Shift ranges and the order songs play in. */
    internal val orders = HashMap<String, List<String>>()
}

private val songSorts = listOf(LibrarySort.TITLE, LibrarySort.ARTIST, LibrarySort.ALBUM, LibrarySort.FILE, LibrarySort.ADDED, LibrarySort.DURATION)

@Composable
fun LibraryScreen(center: MusicCenter, state: LibraryState, modifier: Modifier = Modifier) {
    val library by center.library.collectAsState()
    val prefs by center.prefs.collectAsState()
    val now by center.control.now.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    val message by center.message.collectAsState()
    var sheetFor by remember { mutableStateOf<Pair<Song, String?>?>(null) }
    var pickFolders by remember { mutableStateOf(false) }
    var newPlaylist by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Playlist?>(null) }

    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        val result = snackbar.showSnackbar(m.text, m.action, duration = if (m.action != null) SnackbarDuration.Long else SnackbarDuration.Short)
        if (result == SnackbarResult.ActionPerformed) m.run?.invoke()
        if (center.message.value === m) center.message.value = null
    }
    LocalMusicUi.current.backHandler(state.pages.isNotEmpty() || state.query != null) {
        if (state.pages.isNotEmpty()) state.back() else state.query = null
    }
    val ui = LocalMusicUi.current
    /** Ctrl and Shift as the last mouse event had them (each pointer event carries them). */
    val mods = remember { mutableStateOf(androidx.compose.ui.input.pointer.PointerKeyboardModifiers()) }
    var confirmDelete by remember { mutableStateOf<List<Song>?>(null) }
    var deletePlaylists by remember { mutableStateOf<List<Playlist>?>(null) }
    var addToPlaylist by remember { mutableStateOf<List<Song>?>(null) }
    /** The list on screen: a tab, or a page's songs. Something picked elsewhere is let go. */
    val here = state.pages.lastOrNull()?.let { "page:$it" } ?: state.tab.name
    LaunchedEffect(here) { if (state.pickedIn != here) state.clearPicked() }
    // Back (Escape on the desktop) lets go of what's picked first.
    ui.backHandler(!state.pickedIn(here).isEmpty) { state.clearPicked() }

    /** The songs of what's picked in [list], in the order shown: an album's, an artist's or a playlist's, all of them. */
    fun songsOf(list: String, ids: Set<String>): List<Song> {
        val order = state.orders[list].orEmpty().filter { it in ids }
        return when (list) {
            LibraryTab.ALBUMS.name -> order.mapNotNull { k -> library.albums.firstOrNull { it.key == k } }.flatMap { it.songs }
            LibraryTab.ARTISTS.name -> order.mapNotNull { k -> library.artists.firstOrNull { it.key == k } }.flatMap { sortSongs(it.songs, SortChoice(LibrarySort.ALBUM)) }
            LibraryTab.PLAYLISTS.name -> order.mapNotNull { id -> library.playlists.firstOrNull { it.id == id } }.flatMap { library.songsOf(it) }
            else -> order.mapNotNull { library.all[it] }
        }.distinctBy { it.id }
    }

    /**
     * A click or tap on an item of [list]. On the desktop Ctrl and Shift pick, a plain click
     * plays or opens ([open]); on the phone a long press picks, and then taps do too.
     */
    fun press(list: String, id: String, long: Boolean, open: () -> Unit) {
        val picked = state.pickedIn(list)
        if (ui.desktop) {
            val keys = mods.value
            val ctrl = keys.isCtrlPressed || keys.isMetaPressed
            if (ctrl || keys.isShiftPressed) state.pick(list, picked.click(id, state.orders[list].orEmpty(), ctrl, keys.isShiftPressed))
            else { state.clearPicked(); open() }
        } else {
            val next = picked.tap(id, long)
            if (next == null) open() else state.pick(list, next)
        }
    }

    /** What can be done with what's picked in [list] (the selection bar, the right-click menu). */
    fun actions(list: String): List<Pair<String, () -> Unit>> {
        val ids = state.pickedIn(list).ids
        val songs = songsOf(list, ids)
        val playlistPage = if (list.startsWith("page:")) (state.pages.lastOrNull() as? LibraryPage.PlaylistPage)?.id else null
        fun done(block: () -> Unit): () -> Unit = { block(); state.clearPicked() }
        return buildList {
            if (songs.isNotEmpty()) {
                add(PLAY to done { center.control.playSongs(songs, songs.first(), shuffle = false) })
                add("Play next" to done { center.playNext(songs) })
                add("Add to queue" to done { center.addToQueue(songs) })
                add(ADD_TO_PLAYLIST to { addToPlaylist = songs })
                val allLiked = songs.all { it.liked }
                add((if (allLiked) UNLIKE else LIKE) to done { center.setLiked(songs, !allLiked) })
                if (playlistPage != null) add("Remove from this playlist" to done { center.removeFromPlaylist(playlistPage, songs) })
                add("Download" to done { center.download(songs) })
            }
            // A playlist's songs stay; it's the playlists that go.
            if (list == LibraryTab.PLAYLISTS.name) add("Delete playlists…" to { deletePlaylists = library.playlists.filter { it.id in ids } })
            else if (songs.isNotEmpty()) add("Delete…" to { confirmDelete = songs })
        }
    }

    /** The right-click menu: for the selection when the item is in it, else for the item alone. */
    @Composable
    fun Menu(list: String, id: String, content: @Composable () -> Unit) = ui.contextMenu({
        if (id !in state.pickedIn(list)) state.pick(list, Selection.NONE.only(id))
        actions(list)
    }, content)

    /** A header, with the selection bar over it while something is picked: it keeps its height, so the list stays where it is. */
    @Composable
    fun PickOver(list: String, header: @Composable () -> Unit) {
        val picked = state.pickedIn(list)
        Box {
            Column { header() }
            if (!picked.isEmpty) androidx.compose.material3.Surface(Modifier.matchParentSize(), color = MaterialTheme.colorScheme.surface) {
                Box(contentAlignment = Alignment.Center) { PickBar(picked.size, actions(list), onClose = { state.clearPicked() }) }
            }
        }
    }

    fun sortOf(key: String, default: SortChoice) = prefs.sorts[key] ?: default
    val q = state.query?.trim().orEmpty()
    fun List<Song>.found() = if (q.isEmpty()) this else filter { s -> listOf(s.title, s.artist, s.album, s.file.name).any { it?.contains(q, ignoreCase = true) == true } }

    /** A list of songs, playing from the one clicked; [list] names it for picking. */
    @Composable
    fun Songs(key: String, list: String, songs: List<Song>, playlist: String? = null, numbers: Boolean = false, header: (@Composable () -> Unit)? = null, emptyText: String,
              sections: List<ArtistSection>? = null) {
        val listState = state.lists.getOrPut(key) { LazyListState() }
        // Shift ranges go over what's to be seen: closed albums' songs stay out.
        state.orders[list] = (sections?.filter { it.key in state.opened[list].orEmpty() }?.flatMap { it.songs } ?: songs).map { it.id }
        val box = rememberSelectionBox()
        val picked = state.pickedIn(list)
        Box(Modifier.fillMaxSize().selectionBox(box, ui.desktop, { state.pickedIn(list) }, { state.pick(list, it) },
            ctrl = { mods.value.isCtrlPressed || mods.value.isMetaPressed }, scroll = listState, onEmptyClick = { state.clearPicked() })) {
            LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp + LocalBottomSpace.current)) {
                header?.let { item(key = "header") { it() } }
                if (songs.isEmpty()) item(key = "empty") { Hint(emptyText) }
                fun rows(part: List<Song>, numbered: Boolean, appearsOn: Boolean = false) = itemsIndexed(part, key = { _, it -> it.id }) { i, song ->
                    Menu(list, song.id) {
                        SongRow(center, song, current = song.id == now.currentId, playing = now.playing, first = i == 0, last = i == part.lastIndex, number = if (numbered) song.tags?.track else null,
                            selected = song.id in picked, box = box, onMore = { sheetFor = song to playlist },
                            onLongClick = if (ui.desktop) null else ({ press(list, song.id, long = true) {} })) {
                            press(list, song.id, long = false) { center.control.playSongs(songs, song, shuffle = false) }
                        }
                    }
                }
                if (sections == null) rows(songs, numbers)
                else for (sec in sections) {
                    val open = sec.key in state.opened[list].orEmpty()
                    item(key = "section:" + sec.key) {
                        SectionHeader(center, sec, open,
                            onToggle = { state.opened[list] = state.opened[list].orEmpty().let { if (open) it - sec.key else it + sec.key } },
                            onPlay = { center.control.playSongs(sec.songs, sec.songs.first(), shuffle = false) })
                    }
                    if (open) rows(sec.songs, numbered = sec.album != null && !sec.appearsOn)
                }
            }
            SelectionBoxOverlay(box)
            LocalMusicUi.current.listScrollbar(this, listState)
        }
    }

    /** Albums, artists: tiles to open, or pick (all their songs). */
    @Composable
    fun <T> Tiles(list: String, items: List<T>, id: (T) -> String, emptyText: String, tile: @Composable (T, Picks) -> Unit, open: (T) -> Unit) {
        state.orders[list] = items.map(id)
        val box = rememberSelectionBox()
        val picked = state.pickedIn(list)
        val gridState = state.grids.getOrPut(list.lowercase()) { LazyGridState() }
        Grid(state, list.lowercase(), items, id, emptyText, Modifier.selectionBox(box, ui.desktop, { state.pickedIn(list) }, { state.pick(list, it) },
            ctrl = { mods.value.isCtrlPressed || mods.value.isMetaPressed }, scroll = gridState, onEmptyClick = { state.clearPicked() }),
            overlay = { SelectionBoxOverlay(box) }) { t ->
            Menu(list, id(t)) {
                tile(t, Picks(id(t), id(t) in picked, box,
                    onClick = { press(list, id(t), long = false) { open(t) } },
                    onLongClick = if (ui.desktop) null else ({ press(list, id(t), long = true) {} })))
            }
        }
    }

    BoxWithConstraints(modifier.fillMaxSize().pointerInput(Unit) {
        awaitPointerEventScope { while (true) mods.value = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).keyboardModifiers }
    }) {
        val short = maxHeight < io.github.chibisueru.telegramdrive.shared.ui.SHORT_PAGE
        Column(Modifier.fillMaxSize()) {
            val page = state.pages.lastOrNull()
            if (page == null) {
                // ---- Library, its tabs, shuffle and sort ----
                val pager = rememberPagerState(state.tab.ordinal) { LibraryTab.entries.size }
                val scope = rememberCoroutineScope()
                // Swiped to another page: its bubble is the chosen one, and comes into view.
                val tabs = state.lists.getOrPut("tabs") { LazyListState(maxOf(0, state.tab.ordinal - 1)) }
                LaunchedEffect(pager) {
                    snapshotFlow { pager.currentPage }.drop(1).collect { page ->
                        state.tab = LibraryTab.entries[page]
                        scope.launch { tabs.animateScrollToItem(maxOf(0, page - 1)) }
                    }
                }
                val sorts = sortsOf(state.tab)
                val sort = sortOf(state.tab.name, SortChoice(sorts.first(), sorts.first().descending))
                val toShuffle = if (state.tab == LibraryTab.LIKED) library.liked else library.songs
                @Composable
                fun Bubbles(m: Modifier, padding: PaddingValues) = LazyRow(state = tabs, contentPadding = padding, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = m) {
                    items(LibraryTab.entries) { t -> Bubble(t.label, state.tab == t) { scope.launch { pager.animateScrollToPage(t.ordinal) } } }
                }
                @Composable
                fun SearchField(m: Modifier) {
                    val focus = remember { FocusRequester() }
                    OutlinedTextField(
                        state.query.orEmpty(), { state.query = it }, singleLine = true, placeholder = { Text("Search your music") },
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        trailingIcon = { IconButton(onClick = { state.query = null }) { Icon(Icons.Filled.Close, "Close search") } },
                        shape = CircleShape, modifier = m.focusRequester(focus),
                    )
                    LaunchedEffect(Unit) { focus.requestFocus() }
                }
                if (short) PickOver(here) {
                    // Short (a phone held sideways): everything in one row, so the songs keep the screen.
                    Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Library", style = MaterialTheme.typography.titleLarge, maxLines = 1, modifier = Modifier.padding(end = 8.dp))
                        if (state.query != null) SearchField(Modifier.weight(1f).padding(horizontal = 4.dp))
                        else Bubbles(Modifier.weight(1f), PaddingValues(horizontal = 4.dp))
                        FilledIconButton({ center.control.playSongs(toShuffle, null, shuffle = true) }, shapes = IconButtonDefaults.shapes(), enabled = toShuffle.isNotEmpty()) {
                            Icon(Icons.Filled.Shuffle, "Shuffle")
                        }
                        SortButton(sorts, sort) { center.setSort(state.tab.name, it) }
                        if (state.query == null) IconButton({ state.query = "" }, IconButtonDefaults.shapes()) { Icon(Icons.Filled.Search, "Search music") }
                        ScanButton(center)
                        IconButton({ pickFolders = true }, IconButtonDefaults.shapes()) { Icon(Icons.Filled.FolderOpen, "Music folders") }
                    }
                } else {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Library", style = MaterialTheme.typography.displaySmall, modifier = Modifier.weight(1f))
                        IconButton({ state.query = if (state.query == null) "" else null }, IconButtonDefaults.shapes()) { Icon(Icons.Filled.Search, "Search music") }
                        ScanButton(center)
                        IconButton({ pickFolders = true }, IconButtonDefaults.shapes()) { Icon(Icons.Filled.FolderOpen, "Music folders") }
                    }
                    if (state.query != null) SearchField(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))
                    Bubbles(Modifier.padding(top = 6.dp, bottom = 2.dp), PaddingValues(horizontal = 16.dp))
                    DupesNotice(center) { state.open(LibraryPage.DuplicatesPage) }
                    PickOver(here) { Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        ShuffleButton(toShuffle.isNotEmpty()) { center.control.playSongs(toShuffle, null, shuffle = true) }
                        Text(counted(state.tab, library), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
                        SortButton(sorts, sort) { center.setSort(state.tab.name, it) }
                    } }
                }
                HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), userScrollEnabled = state.pickedIn(here).isEmpty) { page ->
                    val tab = LibraryTab.entries[page]
                    @Suppress("NAME_SHADOWING")
                    val sort = sortOf(tab.name, SortChoice(sortsOf(tab).first(), sortsOf(tab).first().descending))
                    when {
                        !library.loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(72.dp)) }
                        library.roots.isEmpty() && tab != LibraryTab.PLAYLISTS && tab != LibraryTab.LIKED -> NoFolders({ pickFolders = true }) { center.setFolders(listOf(MusicData.ROOT)) }
                        else -> key(tab) {
                            when (tab) {
                                LibraryTab.SONGS -> {
                                    val list = remember(library, sort, q) { sortSongs(library.songs.found(), sort) }
                                    Songs("songs", tab.name, list, emptyText = if (q.isEmpty()) "No music in the chosen folders" else "Nothing found")
                                }
                                LibraryTab.LIKED -> {
                                    val list = remember(library, sort, q) { sortSongs(library.liked.found(), sort) }
                                    Songs("liked", tab.name, list, emptyText = if (q.isEmpty()) "Songs you like with the heart show up here" else "Nothing found")
                                }
                                LibraryTab.ALBUMS -> {
                                    val list = remember(library, sort, q) { sortAlbums(library.albums.filter { it.name.contains(q, true) || it.artist?.contains(q, true) == true }, sort) }
                                    Tiles(tab.name, list, { it.key }, "No albums", { a, p ->
                                        Tile(center, a.songs.first(), Icons.Filled.Album, a.name, a.artist ?: songCount(a.songs.size), AlbumShape, picks = p)
                                    }) { a -> state.open(LibraryPage.AlbumPage(a.key)) }
                                }
                                LibraryTab.ARTISTS -> {
                                    val list = remember(library, sort, q) { sortArtists(library.artists.filter { it.name.contains(q, true) }, sort) }
                                    Tiles(tab.name, list, { it.key }, "No artists", { a, p ->
                                        Tile(center, a.songs.firstOrNull { it.coverKey != null } ?: a.songs.first(), Icons.Filled.Person, a.name, songCount(a.songs.size), funShape(a.key), centered = true, picks = p)
                                    }) { a -> state.open(LibraryPage.ArtistPage(a.key)) }
                                }
                                LibraryTab.PLAYLISTS -> {
                                    val list = remember(library, sort, q) { sortPlaylists(library.playlists.filter { it.name.contains(q, true) }, sort) }
                                    state.orders[tab.name] = list.map { it.id }
                                    val box = rememberSelectionBox()
                                    val picked = state.pickedIn(tab.name)
                                    Rows(state, "playlists", Modifier.selectionBox(box, ui.desktop, { state.pickedIn(tab.name) }, { state.pick(tab.name, it) },
                                        ctrl = { mods.value.isCtrlPressed || mods.value.isMetaPressed }, scroll = state.lists["playlists"], onEmptyClick = { state.clearPicked() }),
                                        overlay = { SelectionBoxOverlay(box) }) {
                                        item(key = "new") { LineRow(Icons.Filled.Add, "New playlist", null) { newPlaylist = true } }
                                        items(list, key = { it.id }) { p ->
                                            val songs = library.songsOf(p)
                                            Menu(tab.name, p.id) {
                                                PlaylistRow(center, p, songs, onRename = { renaming = p }, picks = Picks(p.id, p.id in picked, box,
                                                    onClick = { press(tab.name, p.id, long = false) { state.open(LibraryPage.PlaylistPage(p.id)) } },
                                                    onLongClick = if (ui.desktop) null else ({ press(tab.name, p.id, long = true) {} })))
                                            }
                                        }
                                    }
                                }
                                LibraryTab.FOLDERS -> {
                                    val list = remember(library, sort, q) { sortFolders(library.roots.filter { library.folderName(it).contains(q, true) }, library, sort) }
                                    Rows(state, "folders") {
                                        item(key = "choose") { LineRow(Icons.Filled.FolderOpen, "Choose music folders", null) { pickFolders = true } }
                                        items(list, key = { it }) { id ->
                                            LineRow(Icons.Filled.Folder, library.folderName(id), "${songCount(library.songsUnder(id).size)} · ${library.path(id.takeIf { it != MusicData.ROOT })}") { state.open(LibraryPage.FolderPage(id)) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (page == LibraryPage.DuplicatesPage) {
                DuplicatesScreen(center, onBack = { state.back() })
            } else {
                // ---- An album, artist, playlist or folder ----
                val songs: List<Song>
                val name: String
                var sub: String? = null
                val sortKey: String
                val sorts: List<LibrarySort>
                var playlist: Playlist? = null
                when (page) {
                    is LibraryPage.AlbumPage -> {
                        val a = library.albums.firstOrNull { it.key == page.key }
                        songs = a?.songs.orEmpty(); name = a?.name ?: "Album"; sortKey = "album"; sorts = listOf(LibrarySort.TRACK) + songSorts
                        sub = listOfNotNull(a?.artist, a?.year?.takeIf { it > 0 }?.toString()).joinToString(" · ").ifEmpty { null }
                    }
                    is LibraryPage.ArtistPage -> {
                        val a = library.artists.firstOrNull { it.key == page.key }
                        songs = a?.songs.orEmpty(); name = a?.name ?: "Artist"; sortKey = "artist"; sorts = listOf(LibrarySort.ALBUM) + (songSorts - LibrarySort.ALBUM)
                    }
                    is LibraryPage.PlaylistPage -> {
                        playlist = library.playlists.firstOrNull { it.id == page.id }
                        songs = playlist?.let { library.songsOf(it) }.orEmpty(); name = playlist?.name ?: "Playlist"
                        sortKey = "playlist:${page.id}"; sorts = listOf(LibrarySort.CUSTOM) + songSorts
                    }
                    is LibraryPage.FolderPage -> {
                        songs = library.songsIn(page.id); name = library.folderName(page.id); sortKey = "folder"; sorts = listOf(LibrarySort.FILE) + (songSorts - LibrarySort.FILE)
                        sub = library.path(page.id.takeIf { it != MusicData.ROOT })
                    }
                    LibraryPage.DuplicatesPage -> return@BoxWithConstraints
                }
                val sort = sortOf(sortKey, SortChoice(sorts.first()))
                // An artist by album: their albums, newest first, to open one at a time; then what they're on elsewhere.
                val sections = remember(library, page, sort) {
                    (page as? LibraryPage.ArtistPage)?.takeIf { sort.by == LibrarySort.ALBUM }?.let { p ->
                        library.artists.firstOrNull { it.key == p.key }?.let { artistSections(it, library.albums, oldestFirst = sort.reversed) }
                    }
                }
                val shown = remember(songs, sort, sections) { sections?.flatMap { it.songs } ?: sortSongs(songs, sort) }
                val everything = if (page is LibraryPage.FolderPage) library.songsUnder(page.id) else songs
                val length = everything.sumOf { it.durationMs }
                val info = listOfNotNull(sub, songCount(everything.size), if (length > 0) clock(length) else null).joinToString(" · ")
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ state.back() }, IconButtonDefaults.shapes()) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    val art = everything.firstOrNull { it.coverKey != null }
                    if (art != null && page !is LibraryPage.FolderPage) {
                        Cover(center, art, 72.dp, if (page is LibraryPage.ArtistPage) funShape(page.key) else AlbumShape)
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(name, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(info, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    playlist?.let { p -> PlaylistMenu(onRename = { renaming = p }) { center.deletePlaylist(p); state.back() } }
                }
                PickOver(here) { Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    ShuffleButton(everything.isNotEmpty()) { center.control.playSongs(everything, null, shuffle = true) }
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton({
                        val list = if (page is LibraryPage.FolderPage) shown + sortSongs(everything - shown.toSet(), sort) else shown
                        center.control.playSongs(list, list.first(), shuffle = false)
                    }, ButtonDefaults.shapes(), enabled = everything.isNotEmpty()) { Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp)); Text("  Play") }
                    Spacer(Modifier.weight(1f))
                    SortButton(sorts, sort) { center.setSort(sortKey, it) }
                } }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    key(page) {
                        val subfolders = if (page is LibraryPage.FolderPage) library.subfolders(page.id).map { it to library.songsUnder(it.id).size }.filter { it.second > 0 }
                            .sortedWith(compareBy(io.github.chibisueru.telegramdrive.shared.NaturalOrder) { it.first.name }) else emptyList()
                        Songs(
                            "page:$page", here, shown, playlist?.id, numbers = page is LibraryPage.AlbumPage,
                            header = if (subfolders.isEmpty()) null else ({
                                Column { subfolders.forEach { (f, n) -> LineRow(Icons.Filled.Folder, f.name, songCount(n)) { state.open(LibraryPage.FolderPage(f.id)) } } }
                            }),
                            emptyText = when { subfolders.isNotEmpty() -> ""; playlist != null -> "Add songs with the ⋮ button next to them"; else -> "No songs here" },
                            sections = sections,
                        )
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = LocalBottomSpace.current))
    }

    sheetFor?.let { (song, playlist) -> SongSheet(center, library.all[song.id] ?: song, playlist) { sheetFor = null } }
    addToPlaylist?.let { songs -> PlaylistDialog(center, songs) { addToPlaylist = null; state.clearPicked() } }
    confirmDelete?.let { songs ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(if (songs.size == 1) "Delete this song?" else "Delete ${songs.size} songs?") },
            text = { Text((if (songs.size == 1) "“${songs[0].title}” goes" else "They go") + " to the drive's trash, where they can be restored for 30 days.") },
            confirmButton = { androidx.compose.material3.TextButton({ center.delete(songs); confirmDelete = null; state.clearPicked() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { androidx.compose.material3.TextButton({ confirmDelete = null }) { Text("Cancel") } },
        )
    }
    deletePlaylists?.let { lists ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { deletePlaylists = null },
            title = { Text(if (lists.size == 1) "Delete “${lists[0].name}”?" else "Delete ${lists.size} playlists?") },
            text = { Text("Only the playlists go; their songs stay in your library.") },
            confirmButton = { androidx.compose.material3.TextButton({ lists.forEach { center.deletePlaylist(it) }; deletePlaylists = null; state.clearPicked() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { androidx.compose.material3.TextButton({ deletePlaylists = null }) { Text("Cancel") } },
        )
    }
    if (pickFolders) MusicFoldersDialog(center) { pickFolders = false }
    if (newPlaylist) NameDialog("New playlist", "", "Create", { newPlaylist = false }) { center.createPlaylist(it) }
    renaming?.let { p -> NameDialog("Rename playlist", p.name, "Rename", { renaming = null }) { center.renamePlaylist(p.id, it) } }
}

private fun sortsOf(tab: LibraryTab) = when (tab) {
    LibraryTab.SONGS -> songSorts
    LibraryTab.LIKED -> listOf(LibrarySort.LIKED) + songSorts
    LibraryTab.ALBUMS -> listOf(LibrarySort.NAME, LibrarySort.ARTIST, LibrarySort.YEAR, LibrarySort.ADDED, LibrarySort.COUNT)
    LibraryTab.ARTISTS, LibraryTab.FOLDERS -> listOf(LibrarySort.NAME, LibrarySort.COUNT)
    LibraryTab.PLAYLISTS -> listOf(LibrarySort.NAME, LibrarySort.ADDED, LibrarySort.COUNT)
}

private fun counted(tab: LibraryTab, l: Library) = when (tab) {
    LibraryTab.SONGS -> songCount(l.songs.size)
    LibraryTab.ALBUMS -> if (l.albums.size == 1) "1 album" else "${l.albums.size} albums"
    LibraryTab.ARTISTS -> if (l.artists.size == 1) "1 artist" else "${l.artists.size} artists"
    LibraryTab.PLAYLISTS -> if (l.playlists.size == 1) "1 playlist" else "${l.playlists.size} playlists"
    LibraryTab.FOLDERS -> if (l.roots.size == 1) "1 folder" else "${l.roots.size} folders"
    LibraryTab.LIKED -> songCount(l.liked.size)
}

private fun sortFolders(ids: List<String>, l: Library, s: SortChoice): List<String> {
    val list = if (s.by == LibrarySort.COUNT) ids.sortedBy { l.songsUnder(it).size } else ids.sortedWith(compareBy(io.github.chibisueru.telegramdrive.shared.NaturalOrder) { l.folderName(it) })
    return if (s.reversed) list.reversed() else list
}

internal fun songCount(n: Int) = if (n == 1) "1 song" else "$n songs"

fun clock(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600; val m = total % 3600 / 60; val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

// ---- Pieces ----

/** How an item takes part in picking: whether it's picked, the box to report to, and its clicks. */
internal class Picks(val id: String, val selected: Boolean, val box: SelectionBox, val onClick: () -> Unit, val onLongClick: (() -> Unit)?)

private const val PLAY = "Play"
private const val ADD_TO_PLAYLIST = "Add to playlist…"
private const val LIKE = "Like"
private const val UNLIKE = "Remove from Liked"

/** The selection bar: how many, Play, Add to playlist and the heart at hand, the rest under ⋮. */
@Composable
private fun PickBar(count: Int, actions: List<Pair<String, () -> Unit>>, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val byName = actions.toMap()
    androidx.compose.material3.Surface(
        color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(28.dp),
        modifier = modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp),
    ) {
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClose, IconButtonDefaults.shapes()) { Icon(Icons.Filled.Close, "Cancel selection") }
            Text("$count selected", style = MaterialTheme.typography.titleMedium, maxLines = 1, modifier = Modifier.weight(1f).padding(start = 4.dp))
            byName[PLAY]?.let { IconButton(it, IconButtonDefaults.shapes()) { Icon(Icons.Filled.PlayArrow, PLAY) } }
            byName[ADD_TO_PLAYLIST]?.let { IconButton(it, IconButtonDefaults.shapes()) { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist") } }
            byName[LIKE]?.let { IconButton(it, IconButtonDefaults.shapes()) { Icon(Icons.Filled.FavoriteBorder, LIKE) } }
            byName[UNLIKE]?.let { IconButton(it, IconButtonDefaults.shapes()) { Icon(Icons.Filled.Favorite, UNLIKE, tint = MaterialTheme.colorScheme.primary) } }
            val rest = actions.filter { it.first !in setOf(PLAY, ADD_TO_PLAYLIST, LIKE, UNLIKE) }
            if (rest.isNotEmpty()) Box {
                var open by remember { mutableStateOf(false) }
                IconButton({ open = true }, IconButtonDefaults.shapes()) { Icon(Icons.Filled.MoreVert, "More") }
                DropdownMenu(open, { open = false }) {
                    rest.forEach { (label, run) ->
                        DropdownMenuItem(text = { Text(label, color = if (label.startsWith("Delete")) MaterialTheme.colorScheme.error else androidx.compose.ui.graphics.Color.Unspecified) },
                            onClick = { open = false; run() })
                    }
                }
            }
        }
    }
}

/** An album on an artist's page: tap to open or close it; ▶ plays the artist's songs on it. */
@Composable
private fun SectionHeader(center: MusicCenter, sec: ArtistSection, open: Boolean, onToggle: () -> Unit, onPlay: () -> Unit) {
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 3.dp).clip(RoundedCornerShape(20.dp)).clickable(onClick = onToggle)
            .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (sec.album != null) Cover(center, sec.album.songs.firstOrNull { it.coverKey != null } ?: sec.songs.first(), 56.dp, AlbumShape)
        else Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
            Icon(if (sec.appearsOn) Icons.Filled.Person else Icons.Filled.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(sec.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val about = listOfNotNull(
                sec.album?.year?.takeIf { it > 0 }?.toString(),
                if (sec.appearsOn) sec.songs.mapNotNull { it.album }.distinct().size.let { if (it == 1) "on 1 album" else "on $it albums" } else null,
                songCount(sec.songs.size),
            ).joinToString(" · ")
            Text(about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        IconButton(onPlay, IconButtonDefaults.shapes()) { Icon(Icons.Filled.PlayArrow, "Play ${sec.title}") }
        Icon(Icons.Filled.ExpandMore, if (open) "Close" else "Open", Modifier.padding(end = 8.dp).graphicsLayer { rotationZ = turn })
    }
}

/** A check over the corner of a picked item's picture. */
@Composable
private fun BoxScope.PickedMark(selected: Boolean) {
    if (!selected) return
    androidx.compose.material3.Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surface, modifier = Modifier.align(Alignment.TopStart).padding(6.dp).size(28.dp)) {
        Icon(Icons.Filled.CheckCircle, "Selected", tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun ShuffleButton(enabled: Boolean, onClick: () -> Unit) {
    Button(onClick, ButtonDefaults.shapes(), enabled = enabled) { Icon(Icons.Filled.Shuffle, null, Modifier.size(18.dp)); Text("  Shuffle") }
}

/** The three lines: what to sort by; choosing the same again turns it around. */
@Composable
private fun SortButton(options: List<LibrarySort>, current: SortChoice, onPick: (SortChoice) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        FilledTonalIconButton({ open = true }, IconButtonDefaults.shapes()) { Icon(Icons.AutoMirrored.Filled.Sort, "Sort") }
        DropdownMenu(open, { open = false }) {
            options.forEach { o ->
                val on = o == current.by
                DropdownMenuItem(
                    text = { Text(o.label, fontWeight = if (on) FontWeight.SemiBold else null) },
                    trailingIcon = { if (on) Icon(if (current.reversed) Icons.Filled.ArrowDownward else Icons.Filled.ArrowUpward, if (current.reversed) "Descending" else "Ascending") },
                    onClick = { onPick(SortChoice(o, if (on) !current.reversed else o.descending)); open = false },
                )
            }
        }
    }
}

@Composable
private fun ScanButton(center: MusicCenter) {
    val scan by center.scan.collectAsState()
    IconButton({ center.scanNow() }, IconButtonDefaults.shapes()) {
        val s = scan
        if (s is ScanState.Running) Box(contentAlignment = Alignment.Center) {
            CircularWavyProgressIndicator(progress = { if (s.total > 0) s.done.toFloat() / s.total else 0f }, modifier = Modifier.size(36.dp))
            Icon(Icons.Filled.Sync, "Scanning songs: ${s.done} of ${s.total}", Modifier.size(16.dp))
        } else Icon(Icons.Filled.Sync, "Scan songs")
    }
}

@Composable
private fun NoFolders(onChoose: () -> Unit, onEverything: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        ShapedIcon(Icons.Filled.MusicNote, MaterialShapes.Cookie9Sided, 120.dp, MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
        Text("Where is your music?", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 16.dp))
        Text("Choose the drive folders to look in. Their subfolders are included.", textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 20.dp))
        Button(onChoose, ButtonDefaults.shapes()) { Text("Choose folders") }
        FilledTonalButton(onEverything, ButtonDefaults.shapes(), modifier = Modifier.padding(top = 8.dp)) { Text("Use the whole drive") }
    }
}

@Composable
private fun Hint(text: String) {
    if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(32.dp))
}

/** Albums' covers, and the one in the player: the same at every size. */
internal val AlbumShape = RoundedCornerShape(18)

@Composable
internal fun Cover(center: MusicCenter, song: Song?, size: Dp?, shape: Shape, icon: ImageVector = Icons.Filled.MusicNote, modifier: Modifier = Modifier, container: Color? = null) {
    val name = song?.coverKey
    var image by remember(name) { mutableStateOf<ImageBitmap?>(song?.let { center.cachedCover(it) }) }
    if (song != null && name != null) LaunchedEffect(name) { if (image == null) image = center.cover(song) }
    Box(
        (if (size != null) modifier.size(size) else modifier).clip(shape).background(container ?: MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        val i = image
        if (i != null) Image(i, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(icon, null, Modifier.fillMaxSize(0.45f), tint = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@Composable
private fun SongRow(
    center: MusicCenter, song: Song, current: Boolean, playing: Boolean, first: Boolean, last: Boolean, number: Int?,
    selected: Boolean = false, box: SelectionBox? = null, onLongClick: (() -> Unit)? = null, onMore: () -> Unit, onClick: () -> Unit,
) {
    val c = MaterialTheme.colorScheme
    val bg by animateColorAsState(when { selected -> c.secondaryContainer; current -> c.primaryContainer; else -> c.surfaceContainer })
    val fg = if (current && !selected) c.onPrimaryContainer else c.onSurface
    val sub = if (current && !selected) c.onPrimaryContainer else c.onSurfaceVariant
    box?.Tracked(song.id)
    Row(
        Modifier.fillMaxWidth().then(if (box != null) with(box) { Modifier.item(song.id) } else Modifier)
            .padding(horizontal = 12.dp, vertical = 1.5.dp).clip(groupShape(first, last, current || selected)).background(bg)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(start = 10.dp, end = 2.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The number, cover and names are the row's own; a selection box can start from the space after them.
        Box(Modifier.weight(1f)) {
            Row(if (box != null) with(box) { Modifier.grab(song.id) } else Modifier, verticalAlignment = Alignment.CenterVertically) {
                if (number != null && number > 0) Text("$number", style = MaterialTheme.typography.titleSmall, color = sub, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.width(32.dp).padding(end = 8.dp))
                Box {
                    Cover(center, song, 48.dp, morphShape(current && playing, MaterialShapes.Square, MaterialShapes.Cookie9Sided))
                    if (selected) Box(Modifier.matchParentSize().clip(RoundedCornerShape(12.dp)).background(c.primary), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Check, "Selected", tint = c.onPrimary)
                    }
                }
                Column(Modifier.padding(horizontal = 12.dp)) {
                    Text(song.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, color = fg, fontWeight = if (current) FontWeight.Bold else FontWeight.Medium)
                    val line = listOfNotNull(song.artist, song.album).joinToString(" · ")
                    if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodyMedium, color = sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (song.liked) Icon(Icons.Filled.Favorite, "Liked", Modifier.padding(end = 8.dp).size(16.dp), tint = if (current) fg else c.primary)
        if (current) PlayingBars(playing, fg, Modifier.padding(horizontal = 6.dp).height(18.dp))
        else if (song.durationMs > 0) Text(clock(song.durationMs), style = MaterialTheme.typography.bodySmall, color = sub)
        IconButton(onMore, IconButtonDefaults.shapes()) { Icon(Icons.Filled.MoreVert, "More", tint = sub) }
    }
}

@Composable
private fun LineRow(icon: ImageVector, name: String, sub: String?, trailing: @Composable () -> Unit = {}, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        ShapedIcon(icon, if (icon == Icons.Filled.Folder) MaterialShapes.Cookie6Sided else MaterialShapes.Cookie12Sided, 52.dp, MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

@Composable
private fun PlaylistRow(center: MusicCenter, p: Playlist, songs: List<Song>, onRename: () -> Unit, picks: Picks) {
    picks.box.Tracked(p.id)
    Row(
        Modifier.fillMaxWidth().then(with(picks.box) { Modifier.item(p.id) })
            .background(if (picks.selected) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
            .combinedClickable(onClick = picks.onClick, onLongClick = picks.onLongClick).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            Row(with(picks.box) { Modifier.grab(p.id) }, verticalAlignment = Alignment.CenterVertically) {
                Box {
                    Cover(center, songs.firstOrNull { it.coverKey != null }, 52.dp, funShape(p.id), Icons.AutoMirrored.Filled.PlaylistPlay)
                    PickedMark(picks.selected)
                }
                Column(Modifier.padding(horizontal = 12.dp)) {
                    Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(songCount(songs.size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        PlaylistMenu(onRename) { center.deletePlaylist(p) }
    }
}

@Composable
private fun PlaylistMenu(onRename: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Filled.MoreVert, "Playlist options") }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem(text = { Text("Rename") }, onClick = { open = false; onRename() })
            DropdownMenuItem(text = { Text("Delete playlist") }, onClick = { open = false; onDelete() })
        }
    }
}

@Composable
private fun Rows(state: LibraryState, key: String, modifier: Modifier = Modifier, overlay: @Composable () -> Unit = {}, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    val listState = state.lists.getOrPut(key) { LazyListState() }
    Box(modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp + LocalBottomSpace.current), content = content)
        overlay()
        LocalMusicUi.current.listScrollbar(this, listState)
    }
}

@Composable
private fun <T> Grid(state: LibraryState, key: String, list: List<T>, id: (T) -> Any, emptyText: String, modifier: Modifier = Modifier, overlay: @Composable () -> Unit = {}, tile: @Composable (T) -> Unit) {
    if (list.isEmpty()) return Hint(emptyText)
    val gridState = state.grids.getOrPut(key) { LazyGridState() }
    Box(modifier.fillMaxSize()) {
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), state = gridState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp + LocalBottomSpace.current),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { items(list, key = id) { tile(it) } }
        overlay()
        LocalMusicUi.current.gridScrollbar(this, gridState)
    }
}

@Composable
private fun Tile(center: MusicCenter, song: Song, icon: ImageVector, name: String, sub: String, shape: Shape, centered: Boolean = false, picks: Picks) {
    val source = remember { MutableInteractionSource() }
    picks.box.Tracked(picks.id)
    Column(
        Modifier.then(with(picks.box) { Modifier.item(picks.id).grab(picks.id) }).bouncy(source).clip(RoundedCornerShape(28.dp))
            .background(if (picks.selected) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent)
            .combinedClickable(source, ripple(), onClick = picks.onClick, onLongClick = picks.onLongClick).padding(4.dp),
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Box {
            Cover(center, song, null, shape, icon, Modifier.fillMaxWidth().aspectRatio(1f))
            PickedMark(picks.selected)
        }
        Spacer(Modifier.height(6.dp))
        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
