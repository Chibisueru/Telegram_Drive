package io.github.chibisueru.telegramdrive.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import io.github.chibisueru.telegramdrive.desktop.data.DriveFile
import io.github.chibisueru.telegramdrive.desktop.data.ViewMode
import io.github.chibisueru.telegramdrive.desktop.ui.BrowserState
import io.github.chibisueru.telegramdrive.desktop.ui.TgDriveTheme
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The desktop file manager: clicks, history and folder downloads. */
class FileManagerTest {
    private val c by lazy {
        AppDirs.ensure()
        // No account when it starts, so it doesn't try to reach Telegram (and fall back to the
        // sign-in page partway through a test); then one, so the drive shows.
        io.github.chibisueru.telegramdrive.desktop.data.SettingsStore().update { it.copy(apiId = 0, apiHash = "", chatId = 0) }
        AppContainer().also { c ->
            c.settings.update { it.copy(apiId = 1, apiHash = "0".repeat(32), chatId = -1001, chatTitle = "Telegram Drive", accountName = "Test", viewMode = ViewMode.LIST) }
        }
    }

    @org.junit.Before
    fun freshDrive() = c.drive.clearLocal()

    // The test account is saved in the shared test profile: clear it, or the tests after this one
    // would start Telegram with it (and TDLib can abort the whole test process).
    @org.junit.After
    fun noAccount() = c.settings.update { it.copy(apiId = 0, apiHash = "", chatId = 0) }

    @Test
    fun backAndForward() {
        val state = BrowserState(c)
        val a = c.drive.createFolder(null, "A")
        val b = c.drive.createFolder(a, "B")
        state.openFolder(a)
        state.openFolder(b)
        assertTrue(a in state.expanded, "the tree opens down to the folder")
        state.goBack(); assertEquals(a, state.folderId)
        state.goBack(); assertEquals(null, state.folderId)
        assertTrue(!state.canGoBack)
        state.goForward(); state.goForward(); assertEquals(b, state.folderId)
        assertTrue(!state.canGoForward)
        state.openSpecial(io.github.chibisueru.telegramdrive.desktop.ui.Special.TRASH)
        state.goBack(); assertEquals(b, state.folderId); assertEquals(null, state.special)
    }

    @Test
    fun downloadsAFolderAsTarZst() {
        val out = Files.createTempDirectory("tgdrive-dl").toFile()
        c.settings.update { it.copy(downloadDir = out.path) }
        val top = c.drive.createFolder(null, "Trip")
        val sub = c.drive.createFolder(top, "Day 1")
        c.drive.createFolder(top, "Empty")
        val map = DriveFile("t1", top, "map.png", "image/png", 5, 1_000, 11, "/Trip/map.png")
        val beach = DriveFile("t2", sub, "beach.jpg", "image/jpeg", 6, 1_000, 12, "/Trip/Day 1/beach.jpg")
        listOf(map, beach).forEach { c.drive.addFile(it) }
        // Their bytes, as if downloaded from Telegram (no account needed).
        val bytes = HashMap<String, String>()
        fun cache(f: DriveFile, text: String) { bytes[f.id] = text }
        cache(map, "hello"); cache(beach, "sunny!")
        val fetch: suspend (DriveFile, (Float) -> Unit) -> File = { f, _ -> File(out, ".src/${f.id}/${f.name}").apply { parentFile.mkdirs(); writeText(bytes.getValue(f.id)) } }
        c.transfers.fetch = fetch

        c.transfers.cancelAll()
        val before = c.transfers.list.value.size
        c.transfers.download(emptyList(), listOf(top))
        val t = c.transfers.list.value.drop(before).single()
        assertEquals("Trip.tar.zst", t.name)
        assertEquals(11L, t.size)
        val deadline = System.currentTimeMillis() + 20_000
        while (c.transfers.list.value.first { it.id == t.id }.active && System.currentTimeMillis() < deadline) Thread.sleep(50)
        val done = c.transfers.list.value.first { it.id == t.id }
        assertEquals(io.github.chibisueru.telegramdrive.desktop.transfer.TransferState.DONE, done.state, done.error)
        assertEquals(File(out, "Trip.tar.zst"), done.savedTo)

        val listed = ProcessBuilder("tar", "--zstd", "-tvf", done.savedTo!!.path).redirectErrorStream(true).start()
        val text = listed.inputStream.bufferedReader().readText().also { listed.waitFor() }
        assertTrue(listOf("Trip/", "Trip/Day 1/", "Trip/Empty/", "Trip/map.png", "Trip/Day 1/beach.jpg").all { it in text }, text)
        val x = File(out, "x").apply { mkdirs() }
        ProcessBuilder("tar", "--zstd", "-xf", done.savedTo!!.path, "-C", x.path).start().waitFor()
        assertEquals("sunny!", File(x, "Trip/Day 1/beach.jpg").readText())
        assertTrue(File(x, "Trip/Empty").isDirectory)

        // A second one doesn't overwrite the first.
        c.transfers.download(emptyList(), listOf(top))
        val deadline2 = System.currentTimeMillis() + 20_000
        while (c.transfers.list.value.any { it.active } && System.currentTimeMillis() < deadline2) Thread.sleep(50)
        assertTrue(File(out, "Trip (2).tar.zst").isFile)
        assertTrue(out.listFiles()!!.none { it.name.endsWith(".part") })

        // Several items as one archive: the folder with its insides, the file beside it.
        val loose = DriveFile("t3", null, "map.png", "image/png", 4, 1_000, 13, "/map.png")
        c.drive.addFile(loose); cache(loose, "top!")
        c.transfers.downloadAsOne(listOf(loose.id), listOf(top), "My Drive")
        val deadline3 = System.currentTimeMillis() + 20_000
        while (c.transfers.list.value.any { it.active } && System.currentTimeMillis() < deadline3) Thread.sleep(50)
        val both = c.transfers.list.value.last()
        assertEquals(io.github.chibisueru.telegramdrive.desktop.transfer.TransferState.DONE, both.state, both.error)
        assertEquals("My Drive.tar.zst", both.savedTo!!.name)
        val l2 = ProcessBuilder("tar", "--zstd", "-tf", both.savedTo!!.path).redirectErrorStream(true).start()
        val names = l2.inputStream.bufferedReader().readLines().also { l2.waitFor() }
        assertEquals(listOf("Trip/", "Trip/Day 1/", "Trip/Day 1/beach.jpg", "Trip/Empty/", "Trip/map.png", "map.png"), names)

        // A .zip (Windows): the same insides; pictures stored, text squeezed.
        val zip = kotlinx.coroutines.runBlocking {
            io.github.chibisueru.telegramdrive.desktop.transfer.DriveArchive.write(c.drive, fetch, listOf(top), listOf(loose.id), "Mixed",
                io.github.chibisueru.telegramdrive.shared.ArchiveFormat.ZIP, out) {}
        }
        assertEquals("Mixed.zip", zip.name)
        java.util.zip.ZipFile(zip).use { z ->
            assertEquals(names, z.entries().toList().map { it.name })
            assertEquals("sunny!", z.getInputStream(z.getEntry("Trip/Day 1/beach.jpg")).readBytes().decodeToString())
            assertEquals(java.util.zip.ZipEntry.STORED, z.getEntry("map.png").method)
        }
        out.deleteRecursively()
    }

    @Test
    fun copiesGetNamesNotTakenYet() {
        c.drive.addFile(DriveFile("n1", null, "notes.txt", "text/plain", 1, 1, 1, "/notes.txt"))
        assertEquals("notes (2).txt", c.drive.freeName(null, "notes.txt"))
        // Two copies in one go, of files with the same name from different folders.
        assertEquals("notes (3).txt", c.drive.freeName(null, "notes.txt", listOf("notes (2).txt")))

        // Copies point at the same Telegram message: made at once, no upload.
        val trip = c.drive.createFolder(null, "Trip")
        c.drive.addFile(DriveFile("n2", trip, "map.png", "image/png", 5, 1, 22, "remote-map"))
        assertEquals(0, c.drive.copy(listOf("n1"), listOf(trip), null))
        val idx = c.drive.index.value
        assertEquals(listOf("notes (2).txt", "notes.txt"), idx.files.filter { it.folderId == null }.map { it.name }.sorted())
        val tripCopy = idx.folders.single { it.name == "Trip (2)" }
        assertEquals(listOf(22L), idx.files.filter { it.folderId == tripCopy.id }.map { it.messageId }, "the copy's file uses the same message")
        assertEquals(1, c.drive.copy(emptyList(), listOf(trip), tripCopy.id.let { trip }), "not into itself")
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun selectionBoxFromTheEmptyEndOfRows() {
        val state = BrowserState(c)
        val ids = (1..5).map { c.drive.createFolder(null, "A$it") }
        state.openFolder(null)
        val scene = ImageComposeScene(1280, 800, Density(1.25f)) {
            TgDriveTheme(1) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { App(c, state) } }
        }
        var t = 0L
        fun frames(n: Int = 10) = repeat(n) { scene.render(t); t += 16_000_000L }
        val held = androidx.compose.ui.input.pointer.PointerButtons(isPrimaryPressed = true)
        fun send(type: PointerEventType, at: Offset, down: Boolean) {
            scene.sendPointerEvent(type, at, buttons = if (down) held else androidx.compose.ui.input.pointer.PointerButtons(), button = androidx.compose.ui.input.pointer.PointerButton.Primary.takeIf { type != PointerEventType.Move })
            frames(2)
        }
        fun drag(from: Offset, to: Offset) {
            send(PointerEventType.Move, from, false); send(PointerEventType.Press, from, true)
            for (i in 1..8) send(PointerEventType.Move, from + (to - from) * (i / 8f), true)
            send(PointerEventType.Release, to, false)
        }
        fun click(at: Offset) { send(PointerEventType.Move, at, false); send(PointerEventType.Press, at, true); send(PointerEventType.Release, at, false) }
        frames(30)
        // Rows start at y 218 and are 56 px apart; the names are short, so x 700 is past them.
        val row = { i: Int -> 218f + 56f * i }
        drag(Offset(700f, row(0)), Offset(720f, row(2)))
        assertEquals(ids.take(3).toSet(), state.selection.ids, "the box picks what it touches")
        assertEquals(null, state.folderId); assertTrue(state.drag.items.isEmpty(), "and drags nothing")
        click(Offset(700f, row(3)))
        assertEquals(setOf(ids[3]), state.selection.ids, "a click on the end of a row still picks the row")
        click(Offset(700f, row(8)))
        assertEquals(emptySet(), state.selection.ids, "a click below the rows clears")
        scene.close()
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun theScrollbarScrollsALongFolder() {
        val state = BrowserState(c)
        val ids = (1..200).map { c.drive.createFolder(null, "F%03d".format(it)) }
        state.openFolder(null)
        val scene = ImageComposeScene(1280, 800, Density(1.25f)) {
            TgDriveTheme(1) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { App(c, state) } }
        }
        var t = 0L
        fun frames(n: Int = 10) = repeat(n) { scene.render(t); t += 16_000_000L }
        val held = androidx.compose.ui.input.pointer.PointerButtons(isPrimaryPressed = true)
        fun send(type: PointerEventType, at: Offset, down: Boolean) {
            scene.sendPointerEvent(type, at, buttons = if (down) held else androidx.compose.ui.input.pointer.PointerButtons(), button = androidx.compose.ui.input.pointer.PointerButton.Primary.takeIf { type != PointerEventType.Move })
            frames(2)
        }
        frames(30)
        // The scrollbar's thumb, at the window's right edge, top of the list: dragged halfway down.
        val x = 1262f
        send(PointerEventType.Move, Offset(x, 215f), false); send(PointerEventType.Press, Offset(x, 215f), true)
        for (i in 1..10) send(PointerEventType.Move, Offset(x, 215f + 30f * i), true)
        send(PointerEventType.Release, Offset(x, 515f), false)
        assertEquals(emptySet(), state.selection.ids, "no selection box")
        // A row on screen now is far down the folder.
        val name = Offset(430f, 300f)
        send(PointerEventType.Move, name, false); send(PointerEventType.Press, name, true); send(PointerEventType.Release, name, false)
        val first = ids.indexOf(state.selection.ids.single())
        assertTrue(first > 50, "scrolled to row $first")
        scene.close()
    }

    @OptIn(ExperimentalComposeUiApi::class)
    @Test
    fun clickSelectsAndDoubleClickOpens() {
        val state = BrowserState(c)
        val folder = c.drive.createFolder(null, "Aaa first")
        state.openFolder(null)
        val scene = ImageComposeScene(1280, 800, Density(1.25f)) {
            TgDriveTheme(1) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { App(c, state) } }
        }
        var t = 0L
        fun frames(n: Int = 10) = repeat(n) { scene.render(t); t += 16_000_000L }
        frames(30)
        // The first row of the list (folders come first, "Aaa first" sorts first).
        val row = Offset(600f, 218f)
        fun click() {
            scene.sendPointerEvent(PointerEventType.Press, row); frames(2)
            scene.sendPointerEvent(PointerEventType.Release, row); frames(2)
        }
        scene.sendPointerEvent(PointerEventType.Move, row); frames(2)
        click()
        assertEquals(setOf(folder), state.selection.ids, "a click selects")
        assertEquals(null, state.folderId, "a click doesn't open")
        click()
        assertEquals(folder, state.folderId, "a double click opens")
        scene.close()
    }
}
