package io.github.chibisueru.telegramdrive.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.remember
import io.github.chibisueru.telegramdrive.shared.ui.Choice
import io.github.chibisueru.telegramdrive.shared.ui.SettingGroup
import io.github.chibisueru.telegramdrive.shared.ui.SettingPage
import io.github.chibisueru.telegramdrive.shared.ui.SettingRow
import io.github.chibisueru.telegramdrive.shared.ui.SettingsPages
import io.github.chibisueru.telegramdrive.shared.ui.SettingsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.unit.Density
import io.github.chibisueru.telegramdrive.desktop.data.DriveFile
import io.github.chibisueru.telegramdrive.desktop.transfer.TransferState
import io.github.chibisueru.telegramdrive.desktop.ui.BrowserScreen
import io.github.chibisueru.telegramdrive.desktop.ui.BrowserState
import io.github.chibisueru.telegramdrive.desktop.ui.Special
import io.github.chibisueru.telegramdrive.desktop.ui.TgDriveTheme
import io.github.chibisueru.telegramdrive.desktop.ui.desktopMusicUi
import io.github.chibisueru.telegramdrive.shared.music.LocalMusicUi
import io.github.chibisueru.telegramdrive.shared.ui.TransferActions
import io.github.chibisueru.telegramdrive.shared.ui.TransferLine
import io.github.chibisueru.telegramdrive.shared.ui.TransfersPage
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals

/** Swiping between Drive's pages and between the transfers'; taking single errors off the list. */
class SwipePagesTest {
    private class Ui(val w: Int, val h: Int, content: @Composable () -> Unit) {
        private val main = Queued()
        val scene = ImageComposeScene(w, h, Density(1f), coroutineContext = main) { TgDriveTheme(2) { CompositionLocalProvider(LocalMusicUi provides desktopMusicUi) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { content() } } } }
        var t = 0L
        fun frame() { main.run(); scene.render(t).close() }
        fun settle(n: Int = 70) = repeat(n) { frame(); t += 16_000_000L; Thread.sleep(1) }
        fun swipe(from: Float, to: Float) {
            fun send(type: PointerEventType, x: Float) { scene.sendPointerEvent(type, Offset(x, h * 0.6f), timeMillis = t / 1_000_000, type = PointerType.Touch); frame(); t += 16_000_000L }
            send(PointerEventType.Press, w * from)
            for (i in 1..12) send(PointerEventType.Move, w * (from + (to - from) * i / 12))
            send(PointerEventType.Release, w * to)
            settle()
        }
        fun next() = swipe(0.85f, 0.15f)
        fun back() = swipe(0.15f, 0.85f)
        fun click(x: Float, y: Float) { for (e in listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release)) { scene.sendPointerEvent(e, Offset(x, y)); settle(20) } }
        fun shot(name: String) = System.getenv("SHOTS")?.let { java.io.File(it, name).writeBytes(scene.render(t).encodeToData()!!.bytes) }
    }

    @Test fun drive() = onUiThread {
        assumeTrue("needs a throwaway profile (set by build.gradle.kts)", System.getProperty("tgdrive.home") != null)
        AppDirs.ensure()
        val c = AppContainer()
        c.drive.clearLocal()
        val folder = c.drive.createFolder(null, "Inside")
        repeat(40) { c.drive.addFile(DriveFile("s$it", folder, "file $it", "text/plain", 1, 0, 1, "r", starred = it < 3)) }
        val state = BrowserState(c)
        val ui = Ui(900, 700) {
            androidx.compose.foundation.layout.Row {
                io.github.chibisueru.telegramdrive.desktop.ui.AppSidebar(c, state, Tab.FILES, {}, androidx.compose.ui.Modifier.width(220.dp).fillMaxHeight())
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) { BrowserScreen(c, state) }
            }
        }
        try {
            ui.settle()
            state.openFolder(folder)
            ui.settle()
            // The sidebar replaced swiping between pages: a swipe leaves the place alone.
            ui.next(); assertEquals(null, state.special); assertEquals(folder, state.folderId)
            ui.shot("sidebar.png")
            // Favorites, from the sidebar (the drive's second row, under the tabs and the pinned part).
            ui.click(100f, FAVORITES_Y)
            assertEquals(Special.FAVORITES, state.special)
            assertEquals(3, state.items(c.drive.index.value, c.settings.current).size)
            state.goBack(); ui.settle()
            assertEquals(null, state.special)
            assertEquals(folder, state.folderId, "back in the folder that was open")
            // The mouse wheel scrolls the list, also past its end, without changing the page.
            repeat(60) { ui.scene.sendPointerEvent(PointerEventType.Scroll, Offset(450f, 450f), scrollDelta = Offset(0f, 5f)); ui.settle(2) }
            ui.settle()
            assertEquals(null, state.special)
        } finally { ui.scene.close() }
    }

    @Test fun transfers() = onUiThread {
        var removed = emptyList<Long>(); var retried = emptyList<Long>()
        var lines by mutableStateOf(
            listOf(
                TransferLine(1, "Uploading.mkv", "Uploading · 40 % of 1 GB", true, TransferLine.State.RUNNING, 0.4f), TransferLine(2, "Waiting.zip", "Waiting", true, TransferLine.State.WAITING),
                TransferLine(3, "Done.flac", "Uploaded", true, TransferLine.State.DONE),
                TransferLine(4, "Broken.mp4", "The file is too big for Telegram", true, TransferLine.State.FAILED), TransferLine(5, "Stopped.pdf", "Cancelled", false, TransferLine.State.CANCELLED),
            ),
        )
        val ui = Ui(411, 700) {
            TransfersPage(lines, null, TransferActions({}, {}, {}, { retried = retried + it }, {}, { id -> removed = removed + id; lines = lines.filter { it.id != id } }, {}), {})
        }
        try {
            ui.settle(); ui.shot("transfers-active.png")
            ui.next(); ui.shot("transfers-done.png")
            ui.next(); ui.shot("transfers-errored.png")
            // The second one's two buttons: retry, then remove.
            ui.click(327f, 294f); assertEquals(listOf(5L), retried)
            ui.click(376f, 294f); assertEquals(listOf(5L), removed)
            ui.click(376f, 225f); assertEquals(listOf(5L, 4L), removed)
            ui.shot("transfers-none.png")
        } finally { ui.scene.close() }
    }

    @Test fun settings() = onUiThread {
        var on by mutableStateOf(false)
        var picked by mutableStateOf(0)
        var asked = 0
        val state = SettingsState()
        val ui = Ui(411, 700) {
            SettingsPages(
                listOf(
                    SettingPage("One", listOf(SettingGroup("A", listOf(
                        SettingRow(Icons.Filled.Check, "Switch", checked = on) { on = !on },
                        SettingRow(Icons.Filled.Check, "Choice", below = { Choice(listOf("x", "y"), picked) { picked = it } }),
                        SettingRow(Icons.Filled.Check, "Off", enabled = false) { asked++ },
                    )))),
                    SettingPage("Two", listOf(SettingGroup("B", listOf(SettingRow(Icons.Filled.Check, "Press") { asked++ })))),
                ),
                state, false, remember { SnackbarHostState() },
            )
        }
        try {
            ui.settle(); ui.shot("settings.png")
            ui.click(370f, 205f); assertEquals(true, on, "on the switch itself")
            ui.click(100f, 205f); assertEquals(false, on, "anywhere on the row")
            ui.click(300f, 335f); assertEquals(1, picked)
            ui.click(150f, 400f); assertEquals(0, asked, "disabled")
            ui.next(); assertEquals(1, state.page)
            ui.click(150f, 205f); assertEquals(1, asked)
            ui.back(); assertEquals(0, state.page)
        } finally { ui.scene.close() }
    }

    @Test fun `removing one error`() {
        assumeTrue(System.getProperty("tgdrive.home") != null)
        AppDirs.ensure()
        val c = AppContainer()
        listOf("r1", "r2", "r3").forEach { c.drive.addFile(DriveFile(it, null, it, "a/b", 1, 0, 1, "r")) }
        c.transfers.download(listOf("r1", "r2", "r3"))
        val ids = c.transfers.list.value.map { it.id }
        c.transfers.cancel(ids[0]); c.transfers.cancel(ids[1])
        c.transfers.removeErrored(ids[0])
        c.transfers.removeErrored(ids[2]) // still waiting or running: stays
        assertEquals(listOf(ids[1], ids[2]), c.transfers.list.value.map { it.id })
        assertEquals(TransferState.CANCELLED, c.transfers.list.value.first().state)
        c.transfers.cancelAll()
    }
}

private const val FAVORITES_Y = 255f
