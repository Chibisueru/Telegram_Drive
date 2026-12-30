package io.github.chibisueru.telegramdrive.desktop.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.chibisueru.telegramdrive.desktop.AppContainer
import io.github.chibisueru.telegramdrive.desktop.data.AppSettings
import io.github.chibisueru.telegramdrive.desktop.data.DriveFile
import io.github.chibisueru.telegramdrive.desktop.data.DriveIndex
import io.github.chibisueru.telegramdrive.desktop.data.Folder
import io.github.chibisueru.telegramdrive.desktop.data.SortMode
import io.github.chibisueru.telegramdrive.desktop.data.folderSortKey
import io.github.chibisueru.telegramdrive.desktop.data.sortFiles
import io.github.chibisueru.telegramdrive.desktop.data.sortFolders
import io.github.chibisueru.telegramdrive.shared.ui.Selection
import kotlinx.coroutines.launch

sealed interface DriveItem {
    val id: String
    val name: String
    val starred: Boolean

    data class Dir(val folder: Folder) : DriveItem {
        override val id get() = folder.id
        override val name get() = folder.name
        override val starred get() = folder.starred
    }

    data class Doc(val file: DriveFile) : DriveItem {
        override val id get() = file.id
        override val name get() = file.name
        override val starred get() = file.starred
    }
}

enum class Special(val title: String) { FAVORITES("Favorites"), RECENT("Recent"), TRASH("Trash") }

/** A snackbar message, optionally with an action such as "Undo". */
data class UiMessage(val text: String, val actionLabel: String? = null, val action: (() -> Unit)? = null)

/** What the file browser shows. Lives as long as the window, so switching tabs keeps your place. */
class BrowserState(private val c: AppContainer) {
    var folderId by mutableStateOf<String?>(null)
        private set
    var special by mutableStateOf<Special?>(null)
        private set
    var query by mutableStateOf("")
    /** What's picked, and where a Shift-click range starts. */
    var selection by mutableStateOf(Selection.NONE)
    var message by mutableStateOf<UiMessage?>(null)
    /** The file open in the viewer, plus the files you can step through with ←/→. */
    var viewing by mutableStateOf<Pair<DriveFile, List<DriveFile>>?>(null)
    /** A Markdown file open for writing. */
    var editing by mutableStateOf<io.github.chibisueru.telegramdrive.shared.notes.DriveNote?>(null)

    val searching get() = query.isNotBlank()

    /** Where you were, for Back and Forward (Alt+←/→ and the mouse's side buttons). */
    private data class Place(val folderId: String?, val special: Special?)
    private val back = ArrayList<Place>()
    private val forward = ArrayList<Place>()
    var canGoBack by mutableStateOf(false)
        private set
    var canGoForward by mutableStateOf(false)
        private set

    /** Folders opened up in the sidebar's tree. */
    var expanded by mutableStateOf<Set<String>>(emptySet())

    /** What's being dragged, shared by the sidebar and the folder view. */
    val drag = DragUi()

    fun isPinned(id: String) = id in c.settings.current.pinned
    fun pin(ids: List<String>) = c.settings.update { s -> s.copy(pinned = s.pinned + ids.filter { it !in s.pinned }) }
    fun unpin(id: String) = c.settings.update { it.copy(pinned = it.pinned - id) }

    private fun leave() {
        val here = Place(folderId, special)
        if (back.lastOrNull() != here) back += here
        if (back.size > 100) back.removeAt(0)
        forward.clear()
        updateHistory()
    }

    private fun updateHistory() { canGoBack = back.isNotEmpty(); canGoForward = forward.isNotEmpty() }

    private fun go(p: Place) {
        folderId = p.folderId; special = p.special; query = ""; selection = Selection.NONE
        updateHistory()
    }

    fun goBack() {
        val p = back.removeLastOrNull() ?: return
        forward += Place(folderId, special); go(p)
    }

    fun goForward() {
        val p = forward.removeLastOrNull() ?: return
        back += Place(folderId, special); go(p)
    }

    val sortKey: String
        get() = when {
            searching -> "special:SEARCH"
            special != null -> "special:${special!!.name}"
            else -> folderSortKey(folderId)
        }

    fun sortOf(s: AppSettings): SortMode = s.sortFor(sortKey)

    /** What [special] (by default the page on screen) lists. */
    fun items(idx: DriveIndex, s: AppSettings, special: Special? = this.special): List<DriveItem> {
        val sort = s.sortFor(if (searching) "special:SEARCH" else if (special != null) "special:${special.name}" else folderSortKey(folderId))
        val liveFolders = idx.folders.filter { it.deletedAt == null }
        val liveFiles = idx.files.filter { it.deletedAt == null }
        fun sorted(fo: List<Folder>, fi: List<DriveFile>) =
            sortFolders(fo, sort).map { DriveItem.Dir(it) } + sortFiles(fi, sort).map { DriveItem.Doc(it) }
        val q = query.trim()
        return when {
            q.isNotEmpty() -> sorted(liveFolders.filter { it.name.contains(q, true) }, liveFiles.filter { it.name.contains(q, true) })
            special == Special.FAVORITES -> sorted(liveFolders.filter { it.starred }, liveFiles.filter { it.starred })
            special == Special.RECENT -> {
                val byId = liveFiles.associateBy { it.id }
                s.recent.entries.sortedByDescending { it.value }.mapNotNull { byId[it.key] }.map { DriveItem.Doc(it) }
            }
            special == Special.TRASH ->
                idx.folders.filter { it.trashedRoot && it.deletedAt != null }.sortedByDescending { it.deletedAt }.map { DriveItem.Dir(it) } +
                    idx.files.filter { it.trashedRoot && it.deletedAt != null }.sortedByDescending { it.deletedAt }.map { DriveItem.Doc(it) }
            else -> sorted(liveFolders.filter { it.parentId == folderId }, liveFiles.filter { it.folderId == folderId })
        }
    }

    /** Breadcrumbs from the top level to the open folder. */
    fun path(idx: DriveIndex): List<Folder> {
        val byId = idx.folders.associateBy { it.id }
        val out = ArrayList<Folder>()
        var cur = folderId?.let { byId[it] }
        while (cur != null && out.size < 100) {
            out.add(0, cur); cur = cur.parentId?.let { byId[it] }
        }
        return out
    }

    fun openFolder(id: String?) {
        if (id != folderId || special != null) leave()
        folderId = id; special = null; query = ""; selection = Selection.NONE
        // Its place in the tree shows, opened up.
        if (id != null) expanded = expanded + path(c.drive.index.value).map { it.id }
    }

    fun openSpecial(s: Special) {
        // (The open folder stays, to come back to.)
        if (special != s) leave()
        special = s; query = ""; selection = Selection.NONE
        if (s == Special.TRASH) c.scope.launch { runCatching { c.drive.purgeOldTrash() } }
    }

    /** Back from Favorites and such, to the folder that was open. */
    fun showDrive() { if (special != null) leave(); special = null; query = ""; selection = Selection.NONE }

    fun goUp(idx: DriveIndex) {
        when {
            searching -> query = ""
            special != null -> showDrive()
            else -> openFolder(path(idx).lastOrNull()?.parentId)
        }
    }

    fun setSort(mode: SortMode) = c.settings.update { it.copy(folderSorts = it.folderSorts + (sortKey to mode)) }

    // ---- Actions ----

    private fun count(list: List<DriveItem>) = if (list.size == 1) "“${list[0].name}”" else "${list.size} items"
    private fun List<DriveItem>.fileIds() = filterIsInstance<DriveItem.Doc>().map { it.id }
    private fun List<DriveItem>.folderIds() = filterIsInstance<DriveItem.Dir>().map { it.id }

    fun open(item: DriveItem, all: List<DriveItem>) {
        when (item) {
            is DriveItem.Dir -> if (special != Special.TRASH) openFolder(item.id)
            is DriveItem.Doc -> {
                if (special == Special.TRASH) return
                c.drive.markOpened(item.id)
                if (item.file.name.substringAfterLast('.', "").lowercase() in setOf("md", "markdown") && item.file.remoteId.isNotEmpty()) editing = note(c.drive.pathOfFile(item.file))
                else viewing = item.file to all.filterIsInstance<DriveItem.Doc>().map { it.file }
            }
        }
    }

    private fun note(path: String) = io.github.chibisueru.telegramdrive.shared.notes.DriveNote(c.scope, { c.texts }, path, c.deviceName)

    /** Makes "New note.md" in this folder and opens it. */
    fun newNote() {
        val folder = c.drive.pathOf(folderId)
        c.scope.launch {
            runCatching { io.github.chibisueru.telegramdrive.shared.notes.DriveNote.createIn(c.texts, folder) }
                .onSuccess { path -> editing = note(path); runCatching { c.drive.syncNow() } }
                .onFailure { message = UiMessage("Couldn't make the note: ${it.message}") }
        }
    }

    /** Closes the open Markdown file, saving what's left. */
    fun closeNote() {
        val n = editing ?: return
        editing = null
        c.scope.launch { n.close(); runCatching { c.drive.syncNow() } }
    }

    /** Files, and folders as .tar.zst archives with everything in them. */
    fun download(list: List<DriveItem>) {
        if (list.isEmpty()) return
        c.transfers.download(list.fileIds(), list.folderIds())
        selection = Selection.NONE
        val into = c.settings.current.downloadFolder.name
        val folders = list.filterIsInstance<DriveItem.Dir>()
        message = UiMessage(when {
            folders.isEmpty() -> "Saving ${count(list)} to $into."
            list.size == 1 -> "Saving “${folders[0].name}” as ${io.github.chibisueru.telegramdrive.desktop.transfer.archiveName(folders[0].name)} to $into."
            else -> "Saving ${count(list)} to $into (folders as ${io.github.chibisueru.telegramdrive.desktop.transfer.localArchiveFormat.extension})."
        } + " Progress is in Transfers.")
    }

    /** Everything in [list] as one archive, named after the folder they're in ("Photos.zip"). */
    fun downloadAsOne(list: List<DriveItem>) {
        if (list.isEmpty()) return
        val parents = list.map { (it as? DriveItem.Doc)?.file?.folderId ?: (it as? DriveItem.Dir)?.folder?.parentId }.distinct()
        val parent = parents.singleOrNull()?.let { c.drive.folder(it)?.name } ?: if (parents == listOf(null)) "My Drive" else null
        val name = io.github.chibisueru.telegramdrive.shared.ArchivePlan.name((list.singleOrNull() as? DriveItem.Dir)?.name, parent)
        c.transfers.downloadAsOne(list.fileIds(), list.folderIds(), name)
        selection = Selection.NONE
        message = UiMessage("Saving ${count(list)} as ${io.github.chibisueru.telegramdrive.desktop.transfer.archiveName(name)} to ${c.settings.current.downloadFolder.name}. Progress is in Transfers.")
    }

    fun move(list: List<DriveItem>, target: String?) {
        val names = count(list)
        val skipped = c.drive.move(list.fileIds(), list.folderIds(), target)
        selection = Selection.NONE
        message = if (skipped > 0) UiMessage("Can't move a folder into itself")
        else UiMessage("Moved $names to ${target?.let { c.drive.folder(it)?.name } ?: "My Drive"}")
    }

    fun copy(list: List<DriveItem>, target: String?) {
        val skipped = c.drive.copy(list.fileIds(), list.folderIds(), target)
        selection = Selection.NONE
        message = if (skipped > 0) UiMessage("Can't copy a folder into itself")
        else UiMessage("Copying ${count(list)} to ${target?.let { c.drive.folder(it)?.name } ?: "My Drive"}")
    }

    /** Items by ID, as dragged around the window. */
    fun itemsById(ids: Collection<String>): List<DriveItem> = ids.mapNotNull { id ->
        c.drive.folder(id)?.let { DriveItem.Dir(it) } ?: c.drive.file(id)?.let { DriveItem.Doc(it) }
    }

    fun setStarred(list: List<DriveItem>, starred: Boolean) {
        c.drive.setStarred(list.map { it.id }, starred)
        selection = Selection.NONE
        message = UiMessage(if (starred) "Added ${count(list)} to Favorites" else "Removed ${count(list)} from Favorites")
    }

    fun trash(list: List<DriveItem>) {
        val files = list.fileIds(); val folders = list.folderIds()
        c.drive.trash(files, folders)
        selection = Selection.NONE
        message = UiMessage("Moved ${count(list)} to the trash", "Undo") { c.drive.restore(files, folders) }
    }

    fun restore(list: List<DriveItem>) {
        c.drive.restore(list.fileIds(), list.folderIds())
        selection = Selection.NONE
        message = UiMessage("Restored ${count(list)}")
    }

    fun deleteForever(list: List<DriveItem>) = c.scope.launch {
        val text = count(list)
        try {
            c.drive.deleteForever(list.fileIds(), list.folderIds())
            message = UiMessage("Deleted $text permanently")
        } catch (e: Exception) {
            message = UiMessage(e.message ?: "Couldn't delete")
        }
        selection = Selection.NONE
    }

    fun emptyTrash() = c.scope.launch {
        runCatching { c.drive.emptyTrash() }.onFailure { message = UiMessage(it.message ?: "Couldn't empty the trash") }
            .onSuccess { message = UiMessage("Trash emptied") }
    }
}
