package io.github.chibisueru.telegramdrive.shared.notes

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/** What the store needs from the Notes app on the server (a fake one in tests). */
/** How a note was when it last matched the server: what both sides' changes are measured from. */
@Serializable
data class Synced(val title: String = "", val content: String = "", val category: String = "", val favorite: Boolean = false)

/**
 * A note as this device has it. [key] is this device's name for it (a new note has no [id] until
 * the server has it). [dirty]: changed here and not saved to the server yet. [conflict]: the
 * server's version, when it changed the same lines differently; waits for the user.
 */
@Serializable
data class Note(
    val key: String,
    val id: String? = null,
    val title: String = "",
    val content: String = "",
    val category: String = "",
    val favorite: Boolean = false,
    /** Seconds. */
    val modified: Long = 0,
    val etag: String = "",
    val readonly: Boolean = false,
    /** The note's file in the drive, e.g. "/Notes/Work/Plan.md". */
    val path: String = "",
    val base: Synced? = null,
    val dirty: Boolean = false,
    val deleted: Boolean = false,
    val conflict: RemoteNote? = null,
) {
    val shownTitle: String get() = title.ifBlank { Markdown.title(content) }.ifBlank { NEW_NOTE }
    val synced: Synced get() = Synced(title, content, category, favorite)

    companion object { const val NEW_NOTE = "New note" }
}

@Serializable
private data class Saved(val notes: List<Note> = emptyList(), val categories: List<String> = emptyList(), val lastSync: Long = 0)

data class NotesData(
    val notes: List<Note> = emptyList(),
    /** Every category: those of the notes and those made here and still empty. */
    val categories: List<String> = emptyList(),
    val syncing: Boolean = false,
    val error: String? = null,
    /** Milliseconds; 0 before the first sync. */
    val lastSync: Long = 0,
    val loaded: Boolean = false,
)

/**
 * Notes, kept on this device so they can be read and changed offline, and synced with the
 * server's Notes app. A save says which version it changes (the note's etag); when the note
 * changed on the server meanwhile, changes on different lines are merged, and only when both
 * changed the same lines does the note wait for the user ([Note.conflict]).
 */
class NotesStore(
    private val scope: CoroutineScope,
    private val file: File,
    /** The server, or null while signed out. */
    private val api: () -> NotesApi?,
    /** Put after a kept copy's title: "Plan (from Laptop)". */
    private val device: String,
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val _state = MutableStateFlow(NotesData())
    val state: StateFlow<NotesData> = _state
    private val syncLock = Mutex()
    private val saveLock = Mutex()
    private var soon: Job? = null
    private var extraCategories = emptyList<String>()

    /** Reads what's kept here. */
    suspend fun load() = withContext(Dispatchers.IO) {
        val saved = runCatching { json.decodeFromString(Saved.serializer(), file.readText()) }.getOrNull() ?: Saved()
        extraCategories = saved.categories
        _state.update { it.copy(notes = saved.notes, lastSync = saved.lastSync, loaded = true).withCategories() }
    }

    private fun NotesData.withCategories(): NotesData {
        val used = notes.filter { !it.deleted }.map { it.category }.filter { it.isNotEmpty() }.toSet()
        extraCategories = extraCategories.filter { it !in used }
        return copy(categories = (used + extraCategories).sortedWith(String.CASE_INSENSITIVE_ORDER))
    }

    private fun change(f: (List<Note>) -> List<Note>) {
        _state.update { it.copy(notes = f(it.notes)).withCategories() }
        save()
    }

    private fun save() {
        val s = _state.value
        scope.launch(Dispatchers.IO) {
            saveLock.withLock {
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, file.name + ".tmp")
                tmp.writeText(json.encodeToString(Saved.serializer(), Saved(s.notes, extraCategories, s.lastSync)))
                if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
            }
        }
    }

    fun note(key: String): Note? = _state.value.notes.firstOrNull { it.key == key }

    private fun edit(key: String, f: (Note) -> Note) {
        change { list -> list.map { if (it.key == key && !it.readonly) f(it).copy(dirty = true, modified = now() / 1000) else it } }
        syncSoon()
    }

    // ---- Changes made here ----

    /** A new, empty note in [category]; its key. */
    fun create(category: String = "", content: String = ""): String {
        val key = UUID.randomUUID().toString()
        change { it + Note(key, content = content, category = category, modified = now() / 1000, dirty = true) }
        if (content.isNotEmpty()) syncSoon()
        return key
    }

    /** The note's text; its title follows the first line unless it was given its own. */
    fun setContent(key: String, content: String) = edit(key) { n ->
        val follows = n.title.isBlank() || n.title == Markdown.title(n.content) || n.title == Note.NEW_NOTE
        n.copy(content = content, title = if (follows) Markdown.title(content) else n.title)
    }

    /** Gives the note a title of its own (its file's name), apart from its first line. */
    fun rename(key: String, title: String) = edit(key) { it.copy(title = title.trim()) }

    fun setFavorite(keys: Collection<String>, favorite: Boolean) = keys.forEach { k -> edit(k) { it.copy(favorite = favorite) } }

    fun setCategory(keys: Collection<String>, category: String) = keys.forEach { k -> edit(k) { it.copy(category = category.trim('/', ' ')) } }

    /** To the server's trash. */
    fun delete(keys: Collection<String>) {
        change { list -> list.mapNotNull { n -> if (n.key !in keys || n.readonly) n else if (n.id == null) null else n.copy(deleted = true, dirty = true) } }
        syncSoon()
    }

    /** Takes back [delete] while it hasn't reached the server. */
    fun undelete(notes: List<Note>) {
        val byKey = notes.associateBy { it.key }
        change { list -> list.map { byKey[it.key] ?: it } + notes.filter { n -> list.none { it.key == n.key } } }
    }

    fun addCategory(name: String) {
        val n = name.trim('/', ' ')
        if (n.isEmpty()) return
        extraCategories = (extraCategories + n).distinct()
        change { it }
    }

    /** Renames a category, and the ones inside it. */
    fun renameCategory(from: String, to: String) {
        val t = to.trim('/', ' ')
        if (t.isEmpty() || t == from) return
        fun moved(c: String) = if (c == from) t else if (c.startsWith("$from/")) t + c.removePrefix(from) else c
        extraCategories = extraCategories.map(::moved)
        _state.value.notes.filter { moved(it.category) != it.category }.forEach { n -> edit(n.key) { it.copy(category = moved(it.category)) } }
        change { it }
    }

    /** Takes a category away; its notes stay, without a category. */
    fun removeCategory(name: String) {
        extraCategories = extraCategories.filter { it != name && !it.startsWith("$name/") }
        _state.value.notes.filter { it.category == name || it.category.startsWith("$name/") }.forEach { n -> edit(n.key) { it.copy(category = "") } }
        change { it }
    }

    enum class Keep { MINE, THEIRS, BOTH }

    /** Settles a [Note.conflict]. BOTH: this note takes the server's version and this device's becomes a new note. */
    fun resolve(key: String, keep: Keep) {
        val n = note(key) ?: return
        val theirs = n.conflict ?: return
        val server = fromServer(key, theirs)
        when (keep) {
            Keep.MINE -> change { list -> list.map { if (it.key == key) it.copy(conflict = null, etag = theirs.etag, base = server.synced, dirty = true) else it } }
            Keep.THEIRS -> change { list -> list.map { if (it.key == key) server else it } }
            Keep.BOTH -> change { list ->
                list.map { if (it.key == key) server else it } +
                    n.copy(key = UUID.randomUUID().toString(), id = null, etag = "", base = null, conflict = null, dirty = true, path = "",
                        title = "${n.shownTitle} (from $device)")
            }
        }
        syncSoon()
    }

    // ---- Syncing ----

    /** Syncs in a moment: changes made while typing go together. */
    fun syncSoon(wait: Long = 1000) {
        soon?.cancel()
        soon = scope.launch { delay(wait); sync() }
    }

    private fun fromServer(key: String, s: RemoteNote) = Note(
        key, s.id, s.title, s.content, s.category, s.favorite, s.modified, s.etag, s.readonly, s.path,
        base = Synced(s.title, s.content, s.category, s.favorite),
    )

    /** Saves what changed here, then takes what changed on the server. */
    suspend fun sync() = syncLock.withLock {
        val api = api() ?: return@withLock
        _state.update { it.copy(syncing = true) }
        try {
            for (n in _state.value.notes.filter { it.dirty && it.conflict == null }) push(api, n)
            pull(api.notes())
            _state.update { it.copy(error = null, lastSync = now()) }
            save()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            _state.update { it.copy(error = e.message ?: "Couldn't sync notes") }
        } finally {
            _state.update { it.copy(syncing = false) }
        }
    }

    /**
     * After the server took [sent] for the note [key]: it's in step with the server now, unless it
     * was changed again here meanwhile, which then still has to go.
     */
    private fun settle(key: String, sent: Note, server: RemoteNote) = change { list ->
        list.map { cur ->
            if (cur.key != key) cur
            else if (cur.synced == sent.synced && cur.deleted == sent.deleted) fromServer(key, server)
            else cur.copy(id = server.id, etag = server.etag, path = server.path, base = Synced(server.title, server.content, server.category, server.favorite))
        }
    }

    private suspend fun push(api: NotesApi, n: Note) {
        try {
            when {
                n.deleted -> {
                    n.id?.let { id -> api.delete(id) }
                    change { list -> list.filter { it.key != n.key || !it.deleted } }
                }
                n.id == null -> settle(n.key, n, api.create(n.shownTitle, n.content, n.category, n.favorite, n.modified))
                else -> try {
                    settle(n.key, n, api.update(n.id, n.etag, n.shownTitle, n.content, n.category, n.favorite, n.modified))
                } catch (e: NoteChangedException) {
                    merge(api, n, e.current)
                }
            }
        } catch (e: NoteGoneException) {
            // Deleted elsewhere while changed here: keep what was written as a new note.
            if (!n.deleted) settle(n.key, n, api.create(n.shownTitle, n.content, n.category, n.favorite, n.modified))
        }
    }

    private suspend fun merge(api: NotesApi, mine: Note, theirs: RemoteNote) {
        val base = mine.base ?: Synced()
        val content = Merge3.merge(base.content, mine.content, theirs.content)
        if (content == null) {
            change { list -> list.map { if (it.key == mine.key) it.copy(conflict = theirs) else it } }
            return
        }
        // Title, category and star: whoever changed it; this device when both did.
        fun <T> pick(b: T, m: T, t: T) = if (m != b) m else t
        val titleMoved = mine.title != base.title && Markdown.title(mine.content) != mine.title
        val title = if (titleMoved) mine.title else if (theirs.title != base.title) theirs.title else Markdown.title(content).ifBlank { mine.shownTitle }
        val merged = mine.copy(title = title, content = content, category = pick(base.category, mine.category, theirs.category),
            favorite = pick(base.favorite, mine.favorite, theirs.favorite))
        try {
            val saved = api.update(theirs.id, theirs.etag, merged.shownTitle, merged.content, merged.category, merged.favorite, merged.modified)
            // What's here now is the merge, unless typing went on meanwhile: then that's merged in too.
            change { list ->
                list.map { cur ->
                    if (cur.key != mine.key) cur
                    else if (cur.synced == mine.synced) fromServer(cur.key, saved)
                    else {
                        val again = Merge3.merge(mine.content, cur.content, saved.content)
                        if (again == null) cur.copy(conflict = saved)
                        else cur.copy(content = again, etag = saved.etag, base = fromServer(cur.key, saved).synced)
                    }
                }
            }
        } catch (e: NoteChangedException) {
            // Changed yet again: the next sync tries once more, from the newer version.
            change { list -> list.map { if (it.key == mine.key) it.copy(conflict = null) else it } }
        }
    }

    private fun pull(remote: List<RemoteNote>) = change { list ->
        val byId = remote.associateBy { it.id }
        val known = HashSet<String>()
        val out = ArrayList<Note>()
        for (n in list) {
            val id = n.id
            if (id == null) { out += n; continue }
            known += id
            val s = byId[id]
            when {
                // Gone from the server and not changed here: deleted elsewhere.
                s == null -> if (n.dirty && !n.deleted) out += n.copy(id = null, etag = "", base = null)
                n.conflict != null -> out += if (s.etag != n.conflict.etag) n.copy(conflict = s) else n
                n.dirty -> out += n
                s.etag != n.etag || s.path != n.path || s.readonly != n.readonly -> out += fromServer(n.key, s)
                else -> out += n
            }
        }
        for (s in remote) if (s.id !in known) out += fromServer(UUID.randomUUID().toString(), s)
        out
    }
}
