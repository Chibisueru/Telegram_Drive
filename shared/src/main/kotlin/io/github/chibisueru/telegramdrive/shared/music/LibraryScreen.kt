@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package io.github.chibisueru.telegramdrive.shared.music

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
}

/** Where you are in the library; kept while you look at other parts of the app. */
class LibraryState {
    var tab by mutableStateOf(LibraryTab.SONGS)
    var pages by mutableStateOf<List<LibraryPage>>(emptyList())
    var query by mutableStateOf<String?>(null)
    internal val lists = HashMap<String, LazyListState>()
    internal val grids = HashMap<String, LazyGridState>()
    fun open(p: LibraryPage) { pages = pages + p }
    fun back() { pages = pages.dropLast(1) }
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

    fun sortOf(key: String, default: SortChoice) = prefs.sorts[key] ?: default
    val q = state.query?.trim().orEmpty()
    fun List<Song>.found() = if (q.isEmpty()) this else filter { s -> listOf(s.title, s.artist, s.album, s.file.name).any { it?.contains(q, ignoreCase = true) == true } }

    /** A list of songs, playing from the one clicked. */
    @Composable
    fun Songs(key: String, songs: List<Song>, playlist: String? = null, numbers: Boolean = false, header: (@Composable () -> Unit)? = null, emptyText: String) {
        val listState = state.lists.getOrPut(key) { LazyListState() }
        Box(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp + LocalBottomSpace.current)) {
                header?.let { item(key = "header") { it() } }
                if (songs.isEmpty()) item(key = "empty") { Hint(emptyText) }
                itemsIndexed(songs, key = { _, it -> it.id }) { i, song ->
                    SongRow(center, song, current = song.id == now.currentId, playing = now.playing, first = i == 0, last = i == songs.lastIndex, number = if (numbers) song.tags?.track else null,
                        onMore = { sheetFor = song to playlist }) { center.control.playSongs(songs, song, shuffle = false) }
                }
            }
            LocalMusicUi.current.listScrollbar(this, listState)
        }
    }

    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            val page = state.pages.lastOrNull()
            if (page == null) {
                // ---- Library, its tabs, shuffle and sort ----
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Library", style = MaterialTheme.typography.displaySmall, modifier = Modifier.weight(1f))
                    IconButton({ state.query = if (state.query == null) "" else null }, IconButtonDefaults.shapes()) { Icon(Icons.Filled.Search, "Search music") }
                    ScanButton(center)
                    IconButton({ pickFolders = true }, IconButtonDefaults.shapes()) { Icon(Icons.Filled.FolderOpen, "Music folders") }
                }
                state.query?.let { query ->
                    val focus = remember { FocusRequester() }
                    OutlinedTextField(
                        query, { state.query = it }, singleLine = true, placeholder = { Text("Search your music") },
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        trailingIcon = { IconButton(onClick = { state.query = null }) { Icon(Icons.Filled.Close, "Close search") } },
                        shape = CircleShape, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).focusRequester(focus),
                    )
                    LaunchedEffect(Unit) { focus.requestFocus() }
                }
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
                LazyRow(state = tabs, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)) {
                    items(LibraryTab.entries) { t -> Bubble(t.label, state.tab == t) { scope.launch { pager.animateScrollToPage(t.ordinal) } } }
                }
                val sorts = sortsOf(state.tab)
                val sort = sortOf(state.tab.name, SortChoice(sorts.first()))
                val toShuffle = if (state.tab == LibraryTab.LIKED) library.liked else library.songs
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    ShuffleButton(toShuffle.isNotEmpty()) { center.control.playSongs(toShuffle, null, shuffle = true) }
                    Text(counted(state.tab, library), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
                    SortButton(sorts, sort) { center.setSort(state.tab.name, it) }
                }
                HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
                    val tab = LibraryTab.entries[page]
                    @Suppress("NAME_SHADOWING")
                    val sort = sortOf(tab.name, SortChoice(sortsOf(tab).first()))
                    when {
                        !library.loaded -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator(Modifier.size(72.dp)) }
                        library.roots.isEmpty() && tab != LibraryTab.PLAYLISTS && tab != LibraryTab.LIKED -> NoFolders({ pickFolders = true }) { center.setFolders(listOf(MusicData.ROOT)) }
                        else -> key(tab) {
                            when (tab) {
                                LibraryTab.SONGS -> {
                                    val list = remember(library, sort, q) { sortSongs(library.songs.found(), sort) }
                                    Songs("songs", list, emptyText = if (q.isEmpty()) "No music in the chosen folders" else "Nothing found")
                                }
                                LibraryTab.LIKED -> {
                                    val list = remember(library, sort, q) { sortSongs(library.liked.found(), sort) }
                                    Songs("liked", list, emptyText = if (q.isEmpty()) "Songs you like with the heart show up here" else "Nothing found")
                                }
                                LibraryTab.ALBUMS -> {
                                    val list = remember(library, sort, q) { sortAlbums(library.albums.filter { it.name.contains(q, true) || it.artist?.contains(q, true) == true }, sort) }
                                    Grid(state, "albums", list, { it.key }, "No albums") { a ->
                                        Tile(center, a.songs.first(), Icons.Filled.Album, a.name, a.artist ?: songCount(a.songs.size), AlbumShape) { state.open(LibraryPage.AlbumPage(a.key)) }
                                    }
                                }
                                LibraryTab.ARTISTS -> {
                                    val list = remember(library, sort, q) { sortArtists(library.artists.filter { it.name.contains(q, true) }, sort) }
                                    Grid(state, "artists", list, { it.key }, "No artists") { a ->
                                        Tile(center, a.songs.firstOrNull { it.tags?.cover != null } ?: a.songs.first(), Icons.Filled.Person, a.name, songCount(a.songs.size), funShape(a.key), centered = true) { state.open(LibraryPage.ArtistPage(a.key)) }
                                    }
                                }
                                LibraryTab.PLAYLISTS -> {
                                    val list = remember(library, sort, q) { sortPlaylists(library.playlists.filter { it.name.contains(q, true) }, sort) }
                                    Rows(state, "playlists") {
                                        item(key = "new") { LineRow(Icons.Filled.Add, "New playlist", null) { newPlaylist = true } }
                                        items(list, key = { it.id }) { p ->
                                            val songs = library.songsOf(p)
                                            PlaylistRow(center, p, songs, onRename = { renaming = p }) { state.open(LibraryPage.PlaylistPage(p.id)) }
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
                }
                val sort = sortOf(sortKey, SortChoice(sorts.first()))
                val shown = remember(songs, sort) { sortSongs(songs, sort) }
                val everything = if (page is LibraryPage.FolderPage) library.songsUnder(page.id) else songs
                val length = everything.sumOf { it.durationMs }
                val info = listOfNotNull(sub, songCount(everything.size), if (length > 0) clock(length) else null).joinToString(" · ")
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ state.back() }, IconButtonDefaults.shapes()) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    val art = everything.firstOrNull { it.tags?.cover != null }
                    if (art != null && page !is LibraryPage.FolderPage) {
                        Cover(center, art, 72.dp, if (page is LibraryPage.ArtistPage) funShape(page.key) else AlbumShape)
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(name, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(info, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    playlist?.let { p -> PlaylistMenu(onRename = { renaming = p }) { center.deletePlaylist(p); state.back() } }
                }
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    ShuffleButton(everything.isNotEmpty()) { center.control.playSongs(everything, null, shuffle = true) }
                    Spacer(Modifier.width(8.dp))
                    FilledTonalButton({
                        val list = if (page is LibraryPage.FolderPage) shown + sortSongs(everything - shown.toSet(), sort) else shown
                        center.control.playSongs(list, list.first(), shuffle = false)
                    }, ButtonDefaults.shapes(), enabled = everything.isNotEmpty()) { Icon(Icons.Filled.PlayArrow, null, Modifier.size(18.dp)); Text("  Play") }
                    Spacer(Modifier.weight(1f))
                    SortButton(sorts, sort) { center.setSort(sortKey, it) }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    key(page) {
                        val subfolders = if (page is LibraryPage.FolderPage) library.subfolders(page.id).map { it to library.songsUnder(it.id).size }.filter { it.second > 0 }
                            .sortedWith(compareBy(io.github.chibisueru.telegramdrive.shared.NaturalOrder) { it.first.name }) else emptyList()
                        Songs(
                            "page:$page", shown, playlist?.id, numbers = page is LibraryPage.AlbumPage,
                            header = if (subfolders.isEmpty()) null else ({
                                Column { subfolders.forEach { (f, n) -> LineRow(Icons.Filled.Folder, f.name, songCount(n)) { state.open(LibraryPage.FolderPage(f.id)) } } }
                            }),
                            emptyText = when { subfolders.isNotEmpty() -> ""; playlist != null -> "Add songs with the ⋮ button next to them"; else -> "No songs here" },
                        )
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = LocalBottomSpace.current))
    }

    sheetFor?.let { (song, playlist) -> SongSheet(center, library.all[song.id] ?: song, playlist) { sheetFor = null } }
    if (pickFolders) MusicFoldersDialog(center) { pickFolders = false }
    if (newPlaylist) NameDialog("New playlist", "", "Create", { newPlaylist = false }) { center.createPlaylist(it) }
    renaming?.let { p -> NameDialog("Rename playlist", p.name, "Rename", { renaming = null }) { center.renamePlaylist(p.id, it) } }
}

private fun sortsOf(tab: LibraryTab) = when (tab) {
    LibraryTab.SONGS, LibraryTab.LIKED -> songSorts
    LibraryTab.ALBUMS -> listOf(LibrarySort.NAME, LibrarySort.ARTIST, LibrarySort.YEAR, LibrarySort.COUNT)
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
                    onClick = { onPick(SortChoice(o, if (on) !current.reversed else o == LibrarySort.ADDED || o == LibrarySort.COUNT)); open = false },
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
    val name = song?.tags?.cover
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
private fun SongRow(center: MusicCenter, song: Song, current: Boolean, playing: Boolean, first: Boolean, last: Boolean, number: Int?, onMore: () -> Unit, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (current) c.primaryContainer else c.surfaceContainer)
    val fg = if (current) c.onPrimaryContainer else c.onSurface
    val sub = if (current) c.onPrimaryContainer else c.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 1.5.dp).clip(groupShape(first, last, current)).background(bg).clickable(onClick = onClick)
            .padding(start = 10.dp, end = 2.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null && number > 0) Text("$number", style = MaterialTheme.typography.titleSmall, color = sub, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.width(32.dp).padding(end = 8.dp))
        Cover(center, song, 48.dp, morphShape(current && playing, MaterialShapes.Square, MaterialShapes.Cookie9Sided))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(song.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, color = fg, fontWeight = if (current) FontWeight.Bold else FontWeight.Medium)
            val line = listOfNotNull(song.artist, song.album).joinToString(" · ")
            if (line.isNotEmpty()) Text(line, style = MaterialTheme.typography.bodyMedium, color = sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
private fun PlaylistRow(center: MusicCenter, p: Playlist, songs: List<Song>, onRename: () -> Unit, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(center, songs.firstOrNull { it.tags?.cover != null }, 52.dp, funShape(p.id), Icons.AutoMirrored.Filled.PlaylistPlay)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(songCount(songs.size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun Rows(state: LibraryState, key: String, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    val listState = state.lists.getOrPut(key) { LazyListState() }
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp + LocalBottomSpace.current), content = content)
        LocalMusicUi.current.listScrollbar(this, listState)
    }
}

@Composable
private fun <T> Grid(state: LibraryState, key: String, list: List<T>, id: (T) -> Any, emptyText: String, tile: @Composable (T) -> Unit) {
    if (list.isEmpty()) return Hint(emptyText)
    val gridState = state.grids.getOrPut(key) { LazyGridState() }
    Box(Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), state = gridState,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp + LocalBottomSpace.current),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { items(list, key = id) { tile(it) } }
        LocalMusicUi.current.gridScrollbar(this, gridState)
    }
}

@Composable
private fun Tile(center: MusicCenter, song: Song, icon: ImageVector, name: String, sub: String, shape: Shape, centered: Boolean = false, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Column(Modifier.bouncy(source).clip(RoundedCornerShape(28.dp)).clickable(source, ripple(), onClick = onClick).padding(4.dp), horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
        Cover(center, song, null, shape, icon, Modifier.fillMaxWidth().aspectRatio(1f))
        Spacer(Modifier.height(6.dp))
        Text(name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
