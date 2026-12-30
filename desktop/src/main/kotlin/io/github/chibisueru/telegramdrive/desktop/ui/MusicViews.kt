@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.chibisueru.telegramdrive.desktop.ui

import kotlinx.coroutines.launch
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.chibisueru.telegramdrive.desktop.AppContainer
import io.github.chibisueru.telegramdrive.shared.music.MusicUi

/** What Escape goes back from, the topmost last. */
object EscapeStack {
    private val handlers = ArrayList<() -> Unit>()
    fun add(h: () -> Unit) { handlers += h }
    fun remove(h: () -> Unit) { handlers -= h }
    fun goBack(): Boolean = handlers.lastOrNull()?.let { it(); true } ?: false
}

val desktopMusicUi = MusicUi(
    backHandler = { enabled, onBack ->
        val latest by rememberUpdatedState(onBack)
        DisposableEffect(enabled) {
            val h = { latest() }
            if (enabled) EscapeStack.add(h)
            onDispose { EscapeStack.remove(h) }
        }
    },
    listScrollbar = { VerticalScrollbar(rememberScrollbarAdapter(it), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(end = 2.dp)) },
    gridScrollbar = { VerticalScrollbar(rememberScrollbarAdapter(it), Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(end = 2.dp)) },
    desktop = true,
    contextMenu = { items, content ->
        androidx.compose.foundation.ContextMenuArea(items = { items().map { (label, run) -> androidx.compose.foundation.ContextMenuItem(label, run) } }) { content() }
    },
)

/** Opens Transfers; shows how many are running and how far they are. */
@Composable
fun TransfersButton(c: AppContainer, onClick: () -> Unit) {
    val list by c.transfers.list.collectAsState()
    val active = list.filter { it.active }
    IconButton(onClick = onClick) {
        BadgedBox(badge = { if (active.isNotEmpty()) Badge { Text("${active.size}") } }) {
            Box(contentAlignment = Alignment.Center) {
                if (active.isNotEmpty()) CircularWavyProgressIndicator(progress = { active.map { it.progress }.average().toFloat() }, modifier = Modifier.size(38.dp))
                Icon(Icons.Outlined.SwapVert, "Transfers", Modifier.size(if (active.isNotEmpty()) 18.dp else 24.dp))
            }
        }
    }
}

/** The Notes tab on the desktop: right-click menus, scrollbars, Esc, and notes saved to the download folder. */
fun desktopNotesUi(c: AppContainer) = io.github.chibisueru.telegramdrive.shared.notes.NotesUi(
    desktop = true,
    telegram = { if (c.online) c.send else null },
    sendLabel = "Download",
    send = { notes -> saveNotes(c, notes) },
    import = { done ->
        val files = Pickers.pickFiles("Import notes (.md or .txt)")
        done(files.filter { it.length() < 5_000_000 }.mapNotNull { f -> runCatching { f.name to f.readText() }.getOrNull() })
    },
    contextMenu = desktopMusicUi.contextMenu,
    backHandler = desktopMusicUi.backHandler,
    scrollbar = { state, modifier -> VerticalScrollbar(rememberScrollbarAdapter(state), modifier.padding(end = 2.dp)) },
)

/** Notes as .md files in the download folder; several go in a folder of their own. */
private fun saveNotes(c: AppContainer, notes: List<io.github.chibisueru.telegramdrive.shared.notes.Note>) {
    if (notes.isEmpty()) return
    fun safe(s: String) = s.replace(Regex("""[\\/:*?"<>|]"""), " ").trim().ifEmpty { "Note" }
    fun free(dir: java.io.File, name: String, ext: String): java.io.File {
        var f = java.io.File(dir, "$name$ext"); var n = 2
        while (f.exists()) f = java.io.File(dir, "$name ${n++}$ext")
        return f
    }
    val base = c.settings.current.downloadFolder
    val dir = if (notes.size == 1) base else free(base, "Notes ${java.time.LocalDate.now()}", "").also { it.mkdirs() }
    notes.forEach { n -> free(dir, safe(n.shownTitle), ".md").writeText(n.content) }
    runCatching { java.awt.Desktop.getDesktop().open(dir) }
}
