@file:OptIn(ExperimentalMaterial3Api::class)

package io.github.chibisueru.telegramdrive.shared.music

import io.github.chibisueru.telegramdrive.shared.ui.Choice
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistRemove
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.chibisueru.telegramdrive.shared.NaturalOrder
import java.text.DateFormat
import java.util.Date

/** The ⋮ next to a song: what can be done with it, and (with the switch) what's known about it. */
@Composable
fun SongSheet(center: MusicCenter, song: Song, playlist: String?, onDismiss: () -> Unit) {
    var info by remember { mutableStateOf(false) }
    var choosePlaylist by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val library by center.library.collectAsState()

    if (confirmDelete || choosePlaylist) LocalMusicUi.current.backHandler(true, onDismiss)
    if (choosePlaylist) return PlaylistDialog(center, listOf(song), onDismiss)
    if (confirmDelete) return AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete this song?") },
        text = { Text("“${song.title}” goes to the drive's trash, where it can be restored for 30 days.") },
        confirmButton = { TextButton(onClick = { center.delete(song); onDismiss() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
    LocalMusicUi.current.backHandler(true, onDismiss)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(center, song, 56.dp, RoundedCornerShape(12.dp))
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(song.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    song.artist?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
            // The whole width of the screen.
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp)) {
                listOf("Options", "Info").forEachIndexed { i, label ->
                    SegmentedButton(selected = info == (i == 1), onClick = { info = i == 1 }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(label, Modifier.padding(vertical = 4.dp)) }
                }
            }
            if (!info) {
                fun run(block: () -> Unit) { block(); onDismiss() }
                Option(Icons.Filled.PlayArrow, "Play") { run { center.control.playSongs(listOf(song), song, shuffle = false) } }
                Option(if (song.liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (song.liked) "Remove from Liked" else "Like",
                    tint = if (song.liked) MaterialTheme.colorScheme.primary else null) { center.setLiked(song, !song.liked) }
                Option(Icons.Filled.SkipNext, "Play next") { run { center.playNext(song) } }
                Option(Icons.AutoMirrored.Filled.QueueMusic, "Add to queue") { run { center.addToQueue(song) } }
                Option(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist") { choosePlaylist = true }
                if (playlist != null) Option(Icons.Filled.PlaylistRemove, "Remove from this playlist") { run { center.removeFromPlaylist(playlist, song) } }
                Option(Icons.Filled.Delete, "Delete", tint = MaterialTheme.colorScheme.error) { confirmDelete = true }
            } else {
                val t = song.tags
                InfoLine("Title", song.title)
                InfoLine("Artist", t?.artist)
                InfoLine("Album", t?.album)
                InfoLine("Album artist", t?.albumArtist?.takeIf { it != t.artist })
                InfoLine("Track", t?.track?.takeIf { it > 0 }?.let { n -> if (t.disc > 0) "$n (disc ${t.disc})" else "$n" })
                InfoLine("Year", t?.year?.takeIf { it > 0 }?.toString())
                InfoLine("Genre", t?.genre)
                InfoLine("Length", song.durationMs.takeIf { it > 0 }?.let(::clock))
                InfoLine("Format", song.file.name.substringAfterLast('.', "").uppercase().ifEmpty { song.file.mimeType })
                InfoLine("Bit rate", song.durationMs.takeIf { it > 1000 }?.let { "about ${song.file.size * 8 / it} kbit/s" })
                InfoLine("Size", "%.1f MB".format(song.file.size / 1_048_576.0))
                InfoLine("File", song.file.name)
                InfoLine("Folder", library.path(song.file.folderId))
                InfoLine("Added", DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(song.file.createdAt)))
                if (t == null) Text("This song hasn't been scanned yet, so there's no more to show.", style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            }
        }
    }
}

@Composable
private fun Option(icon: ImageVector, label: String, tint: Color? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = tint ?: MaterialTheme.colorScheme.onSurfaceVariant)
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 20.dp),
            color = if (tint == MaterialTheme.colorScheme.error) tint else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun InfoLine(label: String, value: String?) {
    if (value.isNullOrBlank()) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
        Text(label, Modifier.width(110.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
internal fun PlaylistDialog(center: MusicCenter, songs: List<Song>, onDismiss: () -> Unit) {
    val library by center.library.collectAsState()
    var create by remember { mutableStateOf(false) }
    if (create) return NameDialog("New playlist", "", "Create", onDismiss) { center.createPlaylist(it, songs.map { s -> s.id }.distinct()); center.say("Added to “${it.trim()}”") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to playlist") },
        text = {
            LazyColumn(Modifier.heightIn(max = 400.dp)) {
                item { DialogRow(Icons.Filled.Add, "New playlist") { create = true } }
                items(sortPlaylists(library.playlists, SortChoice(LibrarySort.NAME)), key = { it.id }) { p ->
                    DialogRow(Icons.AutoMirrored.Filled.PlaylistPlay, p.name) { center.addToPlaylist(p, songs); onDismiss() }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun DialogRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null)
        Text(label, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val focus = remember { FocusRequester() }
    LocalMusicUi.current.backHandler(true, onDismiss)
    fun submit() { if (value.text.isNotBlank()) { onConfirm(value.text); onDismiss() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(value, { value = it }, singleLine = true, label = { Text("Name") }, keyboardActions = KeyboardActions(onAny = { submit() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus))
            LaunchedEffect(Unit) { focus.requestFocus() }
        },
        confirmButton = { TextButton(onClick = { submit() }, enabled = value.text.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Where to look for music: any drive folders, each with everything inside. */
@Composable
fun MusicFoldersDialog(center: MusicCenter, onDismiss: () -> Unit) {
    val library by center.library.collectAsState()
    LocalMusicUi.current.backHandler(true, onDismiss)
    var chosen by remember { mutableStateOf(center.data.value.folders.toSet()) }
    // Opened down to the folders already chosen.
    var open by remember {
        mutableStateOf(buildSet {
            chosen.forEach { id -> var p = center.library.value.folders[id]?.parentId; while (p != null && add(p)) p = center.library.value.folders[p]?.parentId }
        })
    }
    val children = remember(library) { library.folders.values.groupBy { it.parentId }.mapValues { (_, l) -> l.sortedWith(compareBy(NaturalOrder) { it.name }) } }
    val counts = remember(library) { library.folders.keys.associateWith { library.songsUnder(it).size } }

    class Line(val folder: TrackFolder, val depth: Int, val included: Boolean)
    val lines = remember(children, open, chosen) {
        buildList {
            fun walk(parent: String?, depth: Int, included: Boolean) {
                for (f in children[parent].orEmpty()) {
                    add(Line(f, depth, included))
                    if (f.id in open && depth < 50) walk(f.id, depth + 1, included || f.id in chosen)
                }
            }
            walk(null, 0, MusicData.ROOT in chosen)
        }
    }
    fun toggle(id: String) { chosen = if (id in chosen) chosen - id else chosen + id }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Music folders") },
        text = {
            Column {
                Text("Subfolders of a chosen folder are included.", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp))
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                    item(key = MusicData.ROOT) {
                        FolderLine(Icons.Filled.Cloud, "Whole drive", 0, MusicData.ROOT in chosen, locked = false, expanded = null, count = 0, onExpand = {}) { toggle(MusicData.ROOT) }
                        HorizontalDivider()
                    }
                    items(lines, key = { it.folder.id }) { l ->
                        FolderLine(
                            Icons.Filled.Folder, l.folder.name, l.depth, l.included || l.folder.id in chosen, locked = l.included,
                            expanded = if (children[l.folder.id].isNullOrEmpty()) null else l.folder.id in open, count = counts[l.folder.id] ?: 0,
                            onExpand = { open = if (l.folder.id in open) open - l.folder.id else open + l.folder.id },
                        ) { toggle(l.folder.id) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { center.setFolders(chosen); onDismiss() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun FolderLine(icon: ImageVector, name: String, depth: Int, checked: Boolean, locked: Boolean, expanded: Boolean?, count: Int, onExpand: () -> Unit, onToggle: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = !locked, onClick = onToggle).padding(start = (depth.coerceAtMost(8) * 20).dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            if (expanded != null) IconButton(onClick = onExpand) { Icon(if (expanded) Icons.Filled.ExpandMore else Icons.AutoMirrored.Filled.KeyboardArrowRight, if (expanded) "Close" else "Open") }
        }
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(name, Modifier.weight(1f).padding(horizontal = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
        if (count > 0) Text("$count", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Checkbox(checked, { onToggle() }, enabled = !locked)
    }
}

/** In the settings: what the music player is colored by. */
@Composable
fun PlayerColorsChoice(center: MusicCenter, appColors: String, modifier: Modifier = Modifier) {
    val prefs by center.prefs.collectAsState()
    Choice(listOf("Album art", appColors), if (prefs.coverColors) 0 else 1, modifier) { center.setCoverColors(it == 0) }
}
