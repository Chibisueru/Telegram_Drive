package io.github.chibisueru.telegramdrive.shared.music

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** In the library: how many look like copies, until it's closed (it comes back for new ones). */
@Composable
internal fun DupesNotice(center: MusicCenter, onOpen: () -> Unit) {
    val groups by center.duplicates.collectAsState()
    val prefs by center.prefs.collectAsState()
    if (groups.none { it.key !in prefs.dupesSeen }) return
    Row(Modifier.padding(start = 16.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        AssistChip(onClick = onOpen, label = { Text(dupesCount(groups) + " · Review") },
            trailingIcon = { Icon(Icons.Filled.Close, "Hide", Modifier.clickable { center.dismissDupesNotice() }) })
    }
}

private fun dupesCount(groups: List<DupeGroup>): String {
    val exact = groups.count { it.exact }; val possible = groups.size - exact
    return listOfNotNull(
        exact.takeIf { it > 0 }?.let { if (it == 1) "1 duplicate" else "$it duplicates" },
        possible.takeIf { it > 0 }?.let { if (it == 1) "1 possible duplicate" else "$it possible duplicates" },
    ).joinToString(", ")
}

internal fun sizeText(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes / (1L shl 20).toDouble())
    else -> "${(bytes / 1024).coerceAtLeast(1)} KB"
}

/** FLAC · 1,012 kbps · 3:41 · 28.4 MB */
private fun details(s: Song): String {
    val c = Copy(s, "")
    return listOfNotNull(c.format.ifEmpty { null }, c.kbps.takeIf { it > 0 }?.let { "%,d kbps".format(it) }, s.durationMs.takeIf { it > 0 }?.let(::clock), sizeText(s.file.size)).joinToString(" · ")
}

/**
 * Songs that look like copies: duplicates (same title, artist and length) and possible ones
 * (other lengths, or an edition word apart). Each group: keep one (the rest to the trash), keep
 * all as one song, or say they aren't the same. Many at once by a rule, after a look at what it does.
 */
@Composable
internal fun DuplicatesScreen(center: MusicCenter, onBack: () -> Unit) {
    val groups by center.duplicates.collectAsState()
    val library by center.library.collectAsState()
    var trashing by remember { mutableStateOf<List<Pair<DupeGroup, Song>>?>(null) }
    var bulk by remember { mutableStateOf(false) }
    val exact = groups.filter { it.exact }
    val possible = groups.filter { !it.exact }
    val kept = library.all.values.filter { it.copies.isNotEmpty() }.sortedWith(compareBy(io.github.chibisueru.telegramdrive.shared.NaturalOrder) { it.title })
    val list = rememberLazyListState()

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text("Duplicates", style = MaterialTheme.typography.headlineSmall)
                Text(if (groups.isEmpty()) "Nothing to look at" else dupesCount(groups), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (groups.isNotEmpty()) FilledTonalButton({ bulk = true }) { Text("Many at once…") }
        }
        Box(Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 24.dp + LocalBottomSpace.current)) {
                if (groups.isEmpty() && kept.isEmpty()) item { Text("No songs look like copies of each other. Songs are compared once they're scanned.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (exact.isNotEmpty()) item(key = "h-exact") { Section("Duplicates", "Same title, artist and length (within 2 seconds)") }
                items(exact, key = { it.key }) { g -> GroupCard(center, library, g, onKeep = { keep -> trashing = listOf(g to keep) }) }
                if (possible.isNotEmpty()) item(key = "h-possible") { Section("Possible duplicates", "Same title and artist, but another length, or only an edition word apart (“Remastered”, “Explicit”…)") }
                items(possible, key = { it.key }) { g -> GroupCard(center, library, g, onKeep = { keep -> trashing = listOf(g to keep) }) }
                if (kept.isNotEmpty()) item(key = "h-kept") { Section("Kept as one", "One song in the library. Plays the best copy, or the smallest on mobile data.") }
                items(kept, key = { "kept-" + it.id }) { s -> KeptRow(library, s) { center.separate(s) } }
            }
            LocalMusicUi.current.listScrollbar(this, list)
        }
    }

    trashing?.let { chosen -> ConfirmTrash(library, chosen, onDismiss = { trashing = null }) { center.keepOnly(chosen); trashing = null } }
    if (bulk) BulkDialog(center, library, groups, onDismiss = { bulk = false }, onTrash = { trashing = it; bulk = false })
}

@Composable
private fun Section(title: String, about: String) = Column(Modifier.padding(start = 8.dp, top = 16.dp, bottom = 8.dp)) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    Text(about, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun GroupCard(center: MusicCenter, library: Library, g: DupeGroup, onKeep: (Song) -> Unit) {
    var keep by remember(g.key) { mutableStateOf(Duplicates.best(g.songs).id) }
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)) {
            val first = g.songs.first()
            Text(first.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            first.artist?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            for (s in g.songs) Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { keep = s.id }, verticalAlignment = Alignment.CenterVertically) {
                RadioButton(keep == s.id, { keep = s.id })
                Column(Modifier.weight(1f)) {
                    // Titles differ in possible duplicates: each copy's own.
                    if (!g.exact) Text(s.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(library.path(s.file.folderId).removePrefix("My Drive / "), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(details(s), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                IconButton({ center.control.playSongs(listOf(s), s, shuffle = false) }) { Icon(Icons.Filled.PlayArrow, "Play this copy") }
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
                TextButton({ center.notDuplicates(g) }) { Text("Not duplicates") }
                OutlinedButton({ center.keepAllAsOne(listOf(g)) }) { Text("Keep all as one") }
                FilledTonalButton({ g.songs.firstOrNull { it.id == keep }?.let(onKeep) }) { Text("Keep this one") }
            }
        }
    }
}

@Composable
private fun KeptRow(library: Library, s: Song, onSeparate: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.ContentCopy, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(listOfNotNull(s.title, s.artist).joinToString(" — "), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text((listOf(s.file) + s.copies).joinToString(" + ") { f -> f.name.substringAfterLast('.').uppercase() + " in " + library.folderName(f.folderId ?: MusicData.ROOT) },
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        TextButton(onSeparate) { Text("Show separately") }
    }
}

/** The files that go, and how much room that makes. */
@Composable
private fun ConfirmTrash(library: Library, chosen: List<Pair<DupeGroup, Song>>, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val gone = chosen.flatMap { (g, keep) -> g.songs.filter { it.id != keep.id } }.distinctBy { it.id }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (gone.size == 1) "Move 1 file to the trash?" else "Move ${gone.size} files to the trash?") },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                Text("Frees ${sizeText(gone.sumOf { it.file.size })}. They stay in the drive's trash for 30 days.", style = MaterialTheme.typography.bodyMedium)
                for (s in gone.take(200)) Text("${s.file.name}  ·  ${library.path(s.file.folderId).removePrefix("My Drive / ")}", style = MaterialTheme.typography.bodySmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                if (gone.size > 200) Text("…and ${gone.size - 200} more", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = { TextButton(onConfirm) { Text("Move to trash", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

/** A rule for many groups, with what it would do before it does it. */
@Composable
private fun BulkDialog(center: MusicCenter, library: Library, groups: List<DupeGroup>, onDismiss: () -> Unit, onTrash: (List<Pair<DupeGroup, Song>>) -> Unit) {
    // Folders that hold one copy of some group: the choices for "keep the copy in…", most useful first.
    val folderChoices = remember(groups, library) {
        fun chain(id: String?): List<String> = generateSequence(id) { library.folders[it]?.parentId }.toList()
        groups.filter { it.exact }.flatMap { g ->
            val per = g.songs.map { chain(it.file.folderId).toSet() }
            per.flatten().toSet().filter { f -> per.count { f in it } == 1 }
        }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(12).map { it.key }
    }
    val rules = buildList {
        add(Duplicates.Rule.LosslessPairs)
        folderChoices.forEach { add(Duplicates.Rule.KeepIn(it, library.path(it).removePrefix("My Drive / "))) }
        add(Duplicates.Rule.KeepBest); add(Duplicates.Rule.KeepSmallest)
    }
    var rule by remember { mutableStateOf<Duplicates.Rule>(Duplicates.Rule.LosslessPairs) }
    var withPossible by remember { mutableStateOf(false) }
    val under = { s: Song, folder: String -> generateSequence(s.file.folderId) { library.folders[it]?.parentId }.any { it == folder } }
    val outcomes = remember(rule, withPossible, groups) { Duplicates.apply(rule, groups.filter { it.exact || withPossible }, under) }
    val trashed = outcomes.flatMap { it.trashed }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Many at once") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                var open by remember { mutableStateOf(false) }
                Box {
                    OutlinedButton({ open = true }, Modifier.fillMaxWidth()) { Text(rule.label, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    DropdownMenu(open, { open = false }) {
                        rules.forEach { r -> DropdownMenuItem(text = { Text(r.label) }, onClick = { rule = r; open = false }) }
                    }
                }
                Row(Modifier.clickable { withPossible = !withPossible }.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(withPossible, { withPossible = it })
                    Text("Possible duplicates too", style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    if (outcomes.isEmpty()) "No group fits this."
                    else "${outcomes.size} ${if (outcomes.size == 1) "group" else "groups"}" + if (trashed.isEmpty()) ", each kept as one song" else ": ${trashed.size} files to the trash, ${sizeText(trashed.sumOf { it.file.size })} freed",
                    style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(vertical = 8.dp),
                )
                for (o in outcomes.take(100)) {
                    val s = o.group.songs.first()
                    Text(listOfNotNull(s.title, s.artist).joinToString(" — "), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (o.keepAll) "Kept as one: " + o.group.songs.joinToString(" + ") { Copy(it, "").format }
                        else "Keeps ${Copy(o.keep!!, "").format} in ${library.folderName(o.keep.file.folderId ?: MusicData.ROOT)} · trashes " + o.trashed.joinToString { Copy(it, "").format + " in " + library.folderName(it.file.folderId ?: MusicData.ROOT) },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 6.dp))
                }
                if (outcomes.size > 100) Text("…and ${outcomes.size - 100} more", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton({
                if (outcomes.all { it.keepAll }) { center.keepAllAsOne(outcomes.map { it.group }); onDismiss() }
                else onTrash(outcomes.map { it.group to it.keep!! })
            }, enabled = outcomes.isNotEmpty()) { Text(if (outcomes.all { it.keepAll }) "Keep as one" else "Next…") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}
