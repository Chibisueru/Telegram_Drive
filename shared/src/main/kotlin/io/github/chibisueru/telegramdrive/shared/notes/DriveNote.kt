package io.github.chibisueru.telegramdrive.shared.notes

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * A Markdown file in the drive, open for writing. Saves a moment after typing stops, saying which
 * version it changes; when the file changed elsewhere meanwhile, changes on different lines are
 * merged, and the same lines changed on both sides wait for the user ([conflict]).
 */
class DriveNote(private val scope: CoroutineScope, private val files: () -> TextFiles, path: String, private val device: String) {
    var path by mutableStateOf(path); private set
    var text by mutableStateOf(""); private set
    var loaded by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var dirty by mutableStateOf(false); private set
    /** The file's text elsewhere, when it clashes with this. */
    var conflict by mutableStateOf<String?>(null); private set
    val name: String get() = path.substringAfterLast('/')
    private var etag = ""
    private var base = ""
    private var conflictEtag = ""
    private val lock = Mutex()
    private var soon: Job? = null

    suspend fun load() {
        try {
            val (t, e) = files().read(path)
            text = t; base = t; etag = e; loaded = true; error = null
        } catch (e: Exception) {
            error = e.message ?: "Couldn't open the file"
        }
    }

    fun edit(t: String) {
        if (t == text) return
        text = t; dirty = true
        soon?.cancel()
        soon = scope.launch { delay(1000); save() }
    }

    suspend fun save() = lock.withLock {
        if (!dirty || conflict != null) return@withLock
        val mine = text
        try {
            try {
                etag = files().write(path, mine, ifVersion = etag)
                base = mine
            } catch (e: TextChangedException) {
                // Changed elsewhere since it was read.
                val (theirs, theirEtag) = files().read(path)
                val merged = Merge3.merge(base, mine, theirs)
                if (merged == null) { conflict = theirs; conflictEtag = theirEtag; return@withLock }
                etag = files().write(path, merged, ifVersion = theirEtag)
                base = merged
                text = if (text == mine) merged else Merge3.merge(mine, text, merged) ?: text
            }
            dirty = text != base
            error = null
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            error = "Not saved yet: ${e.message ?: "no connection"}"
        }
    }

    fun resolve(keep: NotesStore.Keep) {
        val theirs = conflict ?: return
        when (keep) {
            NotesStore.Keep.MINE -> { etag = conflictEtag; base = theirs; conflict = null; dirty = true; scope.launch { save() } }
            NotesStore.Keep.THEIRS -> { etag = conflictEtag; base = theirs; text = theirs; conflict = null; dirty = false }
            NotesStore.Keep.BOTH -> {
                val mine = text
                scope.launch {
                    runCatching { createIn(files(), parentOf(path), "${name.substringBeforeLast('.')} (from $device)", mine) }
                        .onFailure { error = "Couldn't keep a copy: ${it.message}"; return@launch }
                    etag = conflictEtag; base = theirs; text = theirs; conflict = null; dirty = false
                }
            }
        }
    }

    /** On closing: saves what's left, and a "New note" takes its title as its name. */
    suspend fun close() = withContext(NonCancellable) {
        soon?.cancel()
        save()
        val title = Markdown.title(text).replace(Regex("""[\\/:*?"<>|]"""), " ").trim().take(80)
        if (!dirty && conflict == null && name.startsWith(NEW_NAME) && title.isNotEmpty() && title != name.substringBeforeLast('.')) {
            val to = parentOf(path).trimEnd('/') + "/" + title + "." + name.substringAfterLast('.', "md")
            if (runCatching { files().exists(to) }.getOrDefault(true).not() && runCatching { files().move(path, to) }.isSuccess) path = to
        }
    }

    companion object {
        const val NEW_NAME = "New note"

        /** Makes "[name].md" in [folder] ("New note 2.md" when taken); its path. */
        suspend fun createIn(files: TextFiles, folder: String, name: String = NEW_NAME, text: String = ""): String {
            val dir = folder.trimEnd('/')
            for (n in 1..200) {
                val path = "$dir/${if (n == 1) name else "$name $n"}.md"
                try { files.write(path, text, create = true); return path } catch (_: TextExistsException) {}
            }
            throw java.io.IOException("Couldn't find a free name for the note")
        }
    }
}

/** A drive Markdown file, open: its text, how it looks, or (wide) both. [onClose] gets the path it ended up at. */
@Composable
fun DriveNoteScreen(note: DriveNote, wide: Boolean, onClose: () -> Unit) {
    LaunchedEffect(note) { note.load() }
    var view by remember { mutableStateOf(if (wide) NoteView.BOTH else NoteView.EDIT) }
    var value by remember(note.loaded) { mutableStateOf(TextFieldValue(note.text, TextRange(note.text.length))) }
    LaunchedEffect(note.text) { if (note.text != value.text) value = value.copy(text = note.text, selection = TextRange(value.selection.start.coerceAtMost(note.text.length))) }
    fun set(v: TextFieldValue) { value = v; note.edit(v.text) }
    val c = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxSize(), color = c.surface) {
        Column(Modifier.fillMaxSize().then(if (wide) Modifier else Modifier.imePadding())) {
            Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close") }
                Column(Modifier.weight(1f).padding(start = 4.dp)) {
                    Text(note.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(note.error ?: if (note.dirty) "Saving…" else parentOf(note.path).ifEmpty { "/" }, style = MaterialTheme.typography.labelMedium,
                        color = if (note.error != null) c.error else c.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (wide) ViewPicker(view) { view = it } else IconButton({ view = if (view == NoteView.PREVIEW) NoteView.EDIT else NoteView.PREVIEW }) {
                    Icon(if (view == NoteView.PREVIEW) Icons.Filled.Edit else Icons.Filled.Visibility, if (view == NoteView.PREVIEW) "Edit" else "Preview")
                }
            }
            note.conflict?.let { theirs -> ConflictBanner(theirs) { note.resolve(it) } }
            if (!note.loaded) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (note.error == null) CircularProgressIndicator() else Text(note.error ?: "", color = c.error)
                }
                return@Column
            }
            Row(Modifier.weight(1f).fillMaxWidth()) {
                if (view != NoteView.PREVIEW) TextField(
                    value, ::set, Modifier.weight(1f).fillMaxHeight(), textStyle = MaterialTheme.typography.bodyLarge,
                    placeholder = { Text("Start with a title on the first line") },
                    colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                )
                if (view == NoteView.BOTH) VerticalDivider(color = c.outlineVariant)
                if (view != NoteView.EDIT) Box(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)) {
                    MarkdownView(note.text, Modifier.fillMaxWidth().padding(bottom = 48.dp), onToggle = { line -> set(TextFieldValue(Markdown.toggle(note.text, line))) })
                }
            }
            if (view != NoteView.PREVIEW) FormatBar(value, ::set)
        }
    }
}
