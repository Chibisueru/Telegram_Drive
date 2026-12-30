@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package io.github.chibisueru.telegramdrive.desktop.ui

import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferAction
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.DragAndDropTransferable
import androidx.compose.ui.draganddrop.awtTransferable
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.chibisueru.telegramdrive.desktop.AppContainer
import io.github.chibisueru.telegramdrive.desktop.AppDirs
import io.github.chibisueru.telegramdrive.desktop.data.DriveFile
import io.github.chibisueru.telegramdrive.desktop.data.safeFileName
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.awt.datatransfer.UnsupportedFlavorException
import java.io.File
import java.nio.file.Files
import java.util.UUID

/**
 * Drag and drop, through the system's own, so items can also be dragged out to the file manager
 * and files dragged in from it:
 *  - files and folders dragged onto a folder (in the list, the sidebar or the path bar) move there;
 *  - onto Trash they're trashed, onto Favorites they're starred;
 *  - files and folders from other apps upload to the folder they're dropped on, or the open one;
 *  - dragged out of the window, the files are fetched (if needed) and handed over as files.
 */
object DragDrop {
    /** Telegram Drive items (their IDs, one per line), so drops inside the window move instead of upload. */
    val ITEMS: DataFlavor = DataFlavor("application/x-telegram-drive-items;class=java.lang.String", "Telegram Drive items")

    /** Items dragged out bigger than this aren't offered as files: they'd be fetched while the window waits. */
    const val OUT_LIMIT = 1L shl 30

    /** The IDs of Telegram Drive items in a drag from this window, or null for other drags. */
    fun idsOf(e: DragAndDropEvent): List<String>? {
        val t = e.awtTransferable
        if (!t.isDataFlavorSupported(ITEMS)) return null
        return runCatching { (t.getTransferData(ITEMS) as String).lines().filter { it.isNotBlank() } }.getOrNull()
    }

    fun hasFiles(e: DragAndDropEvent) = idsOf(e) == null && e.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)

    @Suppress("UNCHECKED_CAST")
    fun filesOf(e: DragAndDropEvent): List<File> =
        runCatching { e.awtTransferable.getTransferData(DataFlavor.javaFileListFlavor) as List<File> }.getOrNull().orEmpty()
}

/** What's being dragged right now, for the label that follows the pointer. */
class DragUi {
    /** Items dragged from this window. */
    var items by mutableStateOf<List<DriveItem>>(emptyList())
    /** Where the pointer is, in the window. */
    var pointer by mutableStateOf<Offset?>(null)
    /** What a drop there would do ("Move to Photos"), or null if nothing. */
    var action by mutableStateOf<String?>(null)
    /** Files from another app are over the window. */
    var external by mutableStateOf(false)

    fun clear() { items = emptyList(); pointer = null; action = null; external = false }
}

/** The files and folders handed to another app when items are dragged out of the window. */
private class ItemsTransferable(private val c: AppContainer, private val items: List<DriveItem>, offerFiles: Boolean) : Transferable {
    private val flavors = if (offerFiles) arrayOf(DragDrop.ITEMS, DataFlavor.javaFileListFlavor) else arrayOf(DragDrop.ITEMS)
    private var made: List<File>? = null

    override fun getTransferDataFlavors() = flavors.clone()
    override fun isDataFlavorSupported(flavor: DataFlavor) = flavor in flavors
    override fun getTransferData(flavor: DataFlavor): Any = when {
        flavor == DragDrop.ITEMS -> items.joinToString("\n") { it.id }
        flavor == DataFlavor.javaFileListFlavor && flavor in flavors -> synchronized(this) { made ?: materialize().also { made = it } }
        else -> throw UnsupportedFlavorException(flavor)
    }

    /** Fetches what isn't on this computer yet and lays it out in a fresh folder, as the drive has it. */
    private fun materialize(): List<File> = runBlocking {
        val root = File(AppDirs.cache, "drag")
        // Earlier drags' copies, once the app they went to has surely taken them.
        root.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86_400_000L }?.forEach { it.deleteRecursively() }
        val dir = File(root, UUID.randomUUID().toString()).apply { mkdirs() }
        val idx = c.drive.index.value
        suspend fun put(f: DriveFile, into: File) {
            val cached = c.files.download(f.remoteId, priority = 4, messageId = f.messageId)
            val dest = File(into, safeFileName(f.name))
            // A link to the cached copy where the disk allows it, so big files aren't copied twice.
            runCatching { Files.createLink(dest.toPath(), cached.toPath()) }.onFailure { cached.copyTo(dest, overwrite = true) }
        }
        suspend fun putFolder(id: String, into: File) {
            val folder = c.drive.folder(id) ?: return
            val here = File(into, safeFileName(folder.name)).apply { mkdirs() }
            idx.files.filter { it.folderId == id && it.deletedAt == null }.forEach { put(it, here) }
            idx.folders.filter { it.parentId == id && it.deletedAt == null }.forEach { putFolder(it.id, here) }
        }
        items.map { item ->
            when (item) {
                is DriveItem.Doc -> { put(item.file, dir); File(dir, safeFileName(item.file.name)) }
                is DriveItem.Dir -> { putFolder(item.id, dir); File(dir, safeFileName(item.folder.name)) }
            }
        }
    }
}

/** Total size of the items, folders with everything in them. */
private fun sizeOf(c: AppContainer, items: List<DriveItem>): Long {
    val idx = c.drive.index.value
    val folders = items.filterIsInstance<DriveItem.Dir>().flatMap { c.drive.descendantsOf(it.id, idx.folders) }.toSet()
    return items.filterIsInstance<DriveItem.Doc>().sumOf { it.file.size } +
        idx.files.filter { it.deletedAt == null && it.folderId in folders }.sumOf { it.size }
}

/**
 * Makes an item draggable. Dragging an item that isn't selected drags it alone (and selects it);
 * dragging a selected one drags the whole selection.
 */
fun Modifier.dragItem(c: AppContainer, state: BrowserState, drag: DragUi, item: DriveItem, all: () -> List<DriveItem>, enabled: Boolean = true): Modifier =
    if (!enabled) this else dragAndDropSource { offset: Offset ->
        if (item.id !in state.selection) state.selection = state.selection.only(item.id)
        val list = all().filter { it.id in state.selection }.ifEmpty { listOf(item) }
        drag.items = list
        DragAndDropTransferData(
            DragAndDropTransferable(ItemsTransferable(c, list, offerFiles = sizeOf(c, list) <= DragDrop.OUT_LIMIT)),
            supportedActions = listOf(DragAndDropTransferAction.Copy, DragAndDropTransferAction.Move),
            dragDecorationOffset = offset,
            onTransferCompleted = { drag.clear() },
        )
    }

/** A place things can be dropped on, and whether something droppable is over it now. */
class DropSpot(val modifier: Modifier, private val over: State<Boolean>) {
    val hovered get() = over.value
}

/**
 * Drops onto a folder (null: My Drive): items from the window move there, files from other apps
 * upload there. [onLinger] runs when something is held over it for a moment (to open a tree branch).
 */
@Composable
fun rememberFolderDrop(c: AppContainer, state: BrowserState, drag: DragUi, folderId: String?, name: String, onLinger: (() -> Unit)? = null): DropSpot =
    rememberDropSpot(
        drag,
        label = { ids -> if (ids == null) "Upload to $name" else "Move to $name" },
        accepts = { ids ->
            if (ids == null) return@rememberDropSpot true
            // Not into itself, a folder inside it, or where it already is.
            val items = state.itemsById(ids)
            val idx = c.drive.index.value
            val inside = items.filterIsInstance<DriveItem.Dir>().any { folderId != null && folderId in c.drive.descendantsOf(it.id, idx.folders) }
            val already = items.all { (it as? DriveItem.Doc)?.file?.folderId == folderId || (it as? DriveItem.Dir)?.folder?.parentId == folderId }
            !inside && !already
        },
        onItems = { ids -> state.move(state.itemsById(ids), folderId) },
        onFiles = { files -> upload(c, state, files, folderId) },
        onLinger = onLinger,
    )

/** The general form of [rememberFolderDrop]: [accepts] gets the dragged IDs, or null for files from another app. */
@Composable
fun rememberDropSpot(
    drag: DragUi,
    label: (ids: List<String>?) -> String?,
    accepts: (ids: List<String>?) -> Boolean,
    onItems: (List<String>) -> Unit,
    onFiles: ((List<File>) -> Unit)?,
    onLinger: (() -> Unit)? = null,
): DropSpot {
    val scope = rememberCoroutineScope()
    val overState = remember { mutableStateOf(false) }
    var over by overState
    val latestLabel by rememberUpdatedState(label)
    val latestAccepts by rememberUpdatedState(accepts)
    val latestItems by rememberUpdatedState(onItems)
    val latestFiles by rememberUpdatedState(onFiles)
    val latestLinger by rememberUpdatedState(onLinger)
    val target = remember {
        object : DragAndDropTarget {
            var ids: List<String>? = null
            var linger: Job? = null
            override fun onStarted(event: DragAndDropEvent) { ids = DragDrop.idsOf(event) }
            override fun onEntered(event: DragAndDropEvent) {
                over = true
                drag.action = latestLabel(ids)
                drag.pointer = event.positionInRootOrNull()
                linger?.cancel()
                latestLinger?.let { f -> linger = scope.launch { delay(700); if (over) f() } }
            }
            override fun onMoved(event: DragAndDropEvent) { drag.pointer = event.positionInRootOrNull() }
            override fun onExited(event: DragAndDropEvent) { over = false; linger?.cancel(); drag.action = null }
            override fun onEnded(event: DragAndDropEvent) { over = false; linger?.cancel(); drag.clear() }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                over = false; linger?.cancel()
                val ids = DragDrop.idsOf(event)
                if (ids != null) latestItems(ids) else {
                    val files = DragDrop.filesOf(event)
                    if (files.isEmpty()) return false
                    latestFiles?.invoke(files) ?: return false
                }
                drag.clear()
                return true
            }
        }
    }
    val modifier = Modifier.dragAndDropTarget(
        shouldStartDragAndDrop = { e ->
            val ids = DragDrop.idsOf(e)
            when {
                ids != null -> latestAccepts(ids)
                DragDrop.hasFiles(e) -> latestFiles != null && latestAccepts(null)
                else -> false
            }
        },
        target = target,
    )
    return DropSpot(modifier, overState)
}

/** The pointer in the window, in the same pixels as Compose's layout. */
private fun DragAndDropEvent.positionInRootOrNull(): Offset? {
    val e = nativeEvent as? java.awt.dnd.DropTargetEvent ?: return null
    val p = when (e) {
        is java.awt.dnd.DropTargetDragEvent -> e.location
        is java.awt.dnd.DropTargetDropEvent -> e.location
        else -> return null
    }
    val scale = e.dropTargetContext.component?.graphicsConfiguration?.defaultTransform?.scaleX ?: 1.0
    return Offset((p.x * scale).toFloat(), (p.y * scale).toFloat())
}

/** What a drop would do, next to the pointer. [origin]: where the box it's drawn in sits in the window. */
@Composable
fun DragLabel(drag: DragUi, origin: Offset) {
    val p = drag.pointer
    val action = drag.action
    if (p == null || action == null || drag.items.isEmpty()) return
    val local = p - origin
    androidx.compose.material3.Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        color = androidx.compose.material3.MaterialTheme.colorScheme.inverseSurface, shadowElevation = 4.dp,
        modifier = Modifier.offset { IntOffset(local.x.toInt() + 18, local.y.toInt() + 18) },
    ) {
        androidx.compose.material3.Text(
            action + if (drag.items.size > 1) " (${drag.items.size} items)" else "",
            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            color = androidx.compose.material3.MaterialTheme.colorScheme.inverseOnSurface,
            style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
        )
    }
}
