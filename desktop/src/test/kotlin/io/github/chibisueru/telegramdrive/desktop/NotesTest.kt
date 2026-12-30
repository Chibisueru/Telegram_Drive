package io.github.chibisueru.telegramdrive.desktop

import io.github.chibisueru.telegramdrive.shared.notes.NoteChangedException
import io.github.chibisueru.telegramdrive.shared.notes.NoteGoneException
import io.github.chibisueru.telegramdrive.shared.notes.RemoteNote
import io.github.chibisueru.telegramdrive.shared.notes.Block
import io.github.chibisueru.telegramdrive.shared.notes.Markdown
import io.github.chibisueru.telegramdrive.shared.notes.Merge3
import io.github.chibisueru.telegramdrive.shared.notes.NoteFilter
import io.github.chibisueru.telegramdrive.shared.notes.NotesApi
import io.github.chibisueru.telegramdrive.shared.notes.NotesStore
import io.github.chibisueru.telegramdrive.shared.notes.visibleNotes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import androidx.compose.foundation.layout.fillMaxSize
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The drive's Notes folder, in memory. */
class FakeNotes : NotesApi {
    val notes = LinkedHashMap<String, RemoteNote>()
    var online = true
    private var next = 100L
    private var version = 0
    private fun stamp() = "e${++version}"
    private fun check() { if (!online) throw java.io.IOException("offline") }

    /** Someone else changes a note. */
    fun change(id: String, f: (RemoteNote) -> RemoteNote) { notes[id] = f(notes.getValue(id)).copy(etag = stamp()) }

    override suspend fun notes(): List<RemoteNote> { check(); return notes.values.toList() }
    override suspend fun create(title: String, content: String, category: String, favorite: Boolean, modified: Long): RemoteNote {
        check()
        val id = (next++).toString()
        return RemoteNote(id, stamp(), title, content, category, favorite, modified, path = "/Notes/${if (category.isEmpty()) "" else "$category/"}$title.md").also { notes[id] = it }
    }
    override suspend fun update(id: String, etag: String, title: String, content: String, category: String, favorite: Boolean, modified: Long): RemoteNote {
        check()
        val n = notes[id] ?: throw NoteGoneException()
        if (etag.isNotEmpty() && n.etag != etag) throw NoteChangedException(n)
        return n.copy(etag = stamp(), title = title, content = content, category = category, favorite = favorite, modified = modified).also { notes[id] = it }
    }
    override suspend fun delete(id: String) { check(); notes.remove(id) }
}

class NotesTest {
    private val dir: File = Files.createTempDirectory("notes").toFile()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val server = FakeNotes()

    @AfterTest fun done() { scope.cancel(); dir.deleteRecursively() }

    private fun store(name: String = "a", device: String = "Laptop") = NotesStore(scope, File(dir, "$name.json"), { server }, device)

    @Test
    fun mergesChangesOnDifferentLines() {
        val base = "Shopping\n- milk\n- eggs\n- bread"
        assertEquals("Shopping\n- oat milk\n- eggs\n- rye bread", Merge3.merge(base, "Shopping\n- oat milk\n- eggs\n- bread", "Shopping\n- milk\n- eggs\n- rye bread"))
        assertEquals("Shopping\n- milk\n- eggs\n- bread\n- jam\nTODO", Merge3.merge(base, base + "\n- jam", base + "\nTODO"),
            "both added at the same place: both kept, this device's first")
        assertNull(Merge3.merge(base, "Shopping\n- soy milk\n- eggs\n- bread", "Shopping\n- goat milk\n- eggs\n- bread"), "the same line changed two ways")
        assertEquals("Shopping\n- oat milk\n- eggs\n- bread", Merge3.merge(base, "Shopping\n- oat milk\n- eggs\n- bread", "Shopping\n- oat milk\n- eggs\n- bread"), "the same change twice")
        assertEquals("Title\nnew first\nmiddle\nnew last", Merge3.merge("Title\nfirst\nmiddle\nlast", "Title\nnew first\nmiddle\nlast", "Title\nfirst\nmiddle\nnew last"))
        assertEquals("a\nc", Merge3.merge("a\nb\nc", "a\nc", "a\nb\nc"), "a deleted line")
    }

    @Test
    fun readsMarkdown() {
        val text = "# Plan\n\nSome **bold** and *it*.\nSame paragraph.\n\n- [ ] one\n- [x] two\n  - nested\n1. first\n> quoted\n```\ncode **not bold**\n```\n---\n| a | b |\n|---|---|\n| 1 | 2 |"
        val b = Markdown.parse(text)
        assertEquals(Block.Heading(0, 1, "Plan"), b[0])
        assertEquals(Block.Paragraph(2, "Some **bold** and *it*.\nSame paragraph."), b[1])
        assertEquals(Block.Item(5, 0, null, false, "one"), b[2])
        assertEquals(Block.Item(6, 0, null, true, "two"), b[3])
        assertEquals(Block.Item(7, 1, null, null, "nested"), b[4])
        assertEquals(Block.Item(8, 0, 1, null, "first"), b[5])
        assertEquals(Block.Quote(9, "quoted"), b[6])
        assertEquals(Block.Code(10, "code **not bold**"), b[7])
        assertTrue(b[8] is Block.Rule)
        assertEquals(Block.Table(14, listOf(listOf("a", "b"), listOf("1", "2"))), b[9])
        assertEquals("Some bold and it.\nSame paragraph.", Markdown.inline("Some **bold** and *it*.\nSame paragraph.", androidx.compose.ui.graphics.Color.Gray, androidx.compose.ui.graphics.Color.Blue).text)
        assertEquals("see site", Markdown.inline("see [site](https://example.org)", androidx.compose.ui.graphics.Color.Gray, androidx.compose.ui.graphics.Color.Blue).text)
        assertEquals("- [x] one\n- [x] two", Markdown.toggle("- [ ] one\n- [x] two", 0))
        assertEquals("- [ ] one\n- [ ] two", Markdown.toggle("- [ ] one\n- [x] two", 1))
        assertEquals("Plan for May", Markdown.title("\n## **Plan** for May\nmore"))
    }

    @Test
    fun syncsBothWaysAndWorksOffline() = runBlocking {
        server.notes["1"] = RemoteNote("1", "e0", "From the web", "From the web\nhello", "Work", favorite = false, modified = 10, path = "/Notes/Work/From the web.md")
        val s = store()
        s.load(); s.sync()
        assertEquals(listOf("From the web"), s.state.value.notes.map { it.shownTitle })
        assertEquals(listOf("Work"), s.state.value.categories)

        // Offline: written here, kept here.
        server.online = false
        val key = s.create("Ideas")
        s.setContent(key, "Garden\n- tomatoes")
        s.sync()
        assertTrue(s.note(key)!!.dirty)
        assertNotNull(s.state.value.error)
        // It's in the file too: a restart keeps it. (Saving runs in the background; slow CI machines need a moment.)
        val file = File(dir, "a.json")
        val until = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < until && !(file.exists() && "tomatoes" in file.readText())) Thread.sleep(50)
        val again = store()
        again.load()
        assertEquals("Garden\n- tomatoes", again.note(key)?.content)

        server.online = true
        again.sync()
        val made = server.notes.values.single { it.title == "Garden" }
        assertEquals("Ideas", made.category)
        assertTrue(!again.note(key)!!.dirty)

        // Changed on the web: comes in.
        server.change("1") { it.copy(content = "From the web\nhello again") }
        again.sync()
        assertEquals("From the web\nhello again", again.state.value.notes.single { it.id == "1" }.content)

        // Deleted on the web: goes here too.
        server.notes.remove("1")
        again.sync()
        assertTrue(again.state.value.notes.none { it.id == "1" })
    }

    @Test
    fun aNoteChangedOnTwoDevices() = runBlocking {
        server.notes["1"] = RemoteNote("1", "e0", "List", "List\n- milk\n- eggs\n- bread", modified = 10, path = "/Notes/List.md")
        val s = store(); s.load(); s.sync()
        val key = s.state.value.notes.single().key

        // Different lines: merged, nothing asked.
        server.change("1") { it.copy(content = "List\n- milk\n- eggs\n- rye bread") }
        s.setContent(key, "List\n- oat milk\n- eggs\n- bread")
        s.sync()
        assertEquals("List\n- oat milk\n- eggs\n- rye bread", server.notes["1"]!!.content)
        assertEquals("List\n- oat milk\n- eggs\n- rye bread", s.note(key)!!.content)
        assertNull(s.note(key)!!.conflict)

        // The same line: waits, and nothing is lost.
        server.change("1") { it.copy(content = "List\n- soy milk\n- eggs\n- rye bread") }
        s.setContent(key, "List\n- goat milk\n- eggs\n- rye bread")
        s.sync()
        assertEquals("List\n- soy milk\n- eggs\n- rye bread", s.note(key)!!.conflict?.content)
        assertEquals("List\n- soy milk\n- eggs\n- rye bread", server.notes["1"]!!.content, "the server's version stays until you choose")

        // Keep both: this note is theirs, mine becomes a new note.
        s.resolve(key, NotesStore.Keep.BOTH)
        s.sync()
        assertEquals("List\n- soy milk\n- eggs\n- rye bread", s.note(key)!!.content)
        val copy = server.notes.values.single { it.id != "1" }
        assertEquals("List (from Laptop)", copy.title)
        assertEquals("List\n- goat milk\n- eggs\n- rye bread", copy.content)

        // Keep mine.
        server.change("1") { it.copy(content = "List\n- rice milk\n- eggs\n- rye bread") }
        s.setContent(key, "List\n- almond milk\n- eggs\n- rye bread")
        s.sync()
        s.resolve(key, NotesStore.Keep.MINE)
        s.sync()
        assertEquals("List\n- almond milk\n- eggs\n- rye bread", server.notes["1"]!!.content)
        assertNull(s.note(key)!!.conflict)
    }

    @Test
    fun favoritesCategoriesSearchAndDelete() = runBlocking {
        val s = store(); s.load()
        val a = s.create("Work/Projects", "Roadmap\nship notes")
        val b = s.create("", "Groceries\nmilk")
        val c = s.create("Work", "Standup\nnotes about roadmap")
        s.setFavorite(listOf(b), true)
        s.sync()
        val notes = s.state.value.notes
        assertEquals(listOf(b), visibleNotes(notes, NoteFilter.Favorites, "").map { it.key })
        assertEquals(setOf(a, c), visibleNotes(notes, NoteFilter.Category("Work"), "").map { it.key }.toSet(), "a category has the ones inside it")
        assertEquals(setOf(a, c), visibleNotes(notes, NoteFilter.All, "ROADMAP").map { it.key }.toSet(), "search looks in titles and text")
        assertEquals(b, visibleNotes(notes, NoteFilter.All, "").first().key, "favorites first")

        s.renameCategory("Work", "Job")
        s.sync()
        assertEquals(setOf("Job", "Job/Projects"), server.notes.values.map { it.category }.filter { it.isNotEmpty() }.toSet())

        s.delete(listOf(b))
        s.sync()
        assertTrue(server.notes.values.none { it.title == "Groceries" })
        assertTrue(s.state.value.notes.none { it.key == b })
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test
    fun theNotesTab() = runBlocking {
        server.notes["1"] = RemoteNote("1", "e0", "Groceries", "# Groceries\n- [ ] milk\n- [x] eggs\n\nGet **fresh** bread.", "Home", favorite = true, modified = 1_765_000_000, path = "/Notes/Home/Groceries.md")
        server.notes["2"] = RemoteNote("2", "e0", "Roadmap", "Roadmap\n## Q1\n1. Notes tab\n2. Offline\n> keep it small", "Work/Projects", modified = 1_764_000_000, path = "/Notes/Work/Projects/Roadmap.md")
        server.notes["3"] = RemoteNote("3", "e0", "Standup", "Standup\nTalked about `merge3` and | tables |", "Work", modified = 1_763_000_000, path = "/Notes/Work/Standup.md")
        val s = store(); s.load(); s.sync()
        val ui = io.github.chibisueru.telegramdrive.shared.notes.NotesUi(desktop = true, telegram = { null }, sendLabel = "Download", send = {})
        val place = io.github.chibisueru.telegramdrive.shared.notes.NotesState()
        val scene = androidx.compose.ui.ImageComposeScene(1280, 800, androidx.compose.ui.unit.Density(1.25f)) {
            io.github.chibisueru.telegramdrive.desktop.ui.TgDriveTheme(1) {
                androidx.compose.material3.Surface(androidx.compose.ui.Modifier.fillMaxSize(), color = androidx.compose.material3.MaterialTheme.colorScheme.surface) {
                    io.github.chibisueru.telegramdrive.shared.notes.NotesScreen(s, ui, place)
                }
            }
        }
        var t = 0L
        fun frames(n: Int = 10) = repeat(n) { scene.render(t); t += 16_000_000L; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); Thread.sleep(5) }
        frames(30)
        place.open = s.state.value.notes.first { it.id == "1" }.key
        frames(30)
        java.io.File("build/screenshots").apply { mkdirs() }.resolve("notes-desktop.png").writeBytes(scene.render(t).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes)
        scene.close()
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test
    fun thePhoneLayout() = runBlocking {
        server.notes["1"] = RemoteNote("1", "e0", "Groceries", "# Groceries\n- [ ] milk\n- [x] eggs", "Home", favorite = true, modified = 1_765_000_000, path = "/Notes/Home/Groceries.md")
        server.notes["2"] = RemoteNote("2", "e0", "Roadmap", "Roadmap\n## Q1\n1. Notes tab", "Work", modified = 1_764_000_000, path = "/Notes/Work/Roadmap.md")
        val s = store(); s.load(); s.sync()
        val ui = io.github.chibisueru.telegramdrive.shared.notes.NotesUi(desktop = false, telegram = { null }, sendLabel = "Send a copy", send = {}, import = { })
        val place = io.github.chibisueru.telegramdrive.shared.notes.NotesState()
        val scene = androidx.compose.ui.ImageComposeScene(824, 1600, androidx.compose.ui.unit.Density(2f)) {
            io.github.chibisueru.telegramdrive.desktop.ui.TgDriveTheme(1) {
                androidx.compose.material3.Surface(androidx.compose.ui.Modifier.fillMaxSize(), color = androidx.compose.material3.MaterialTheme.colorScheme.surface) {
                    io.github.chibisueru.telegramdrive.shared.notes.NotesScreen(s, ui, place)
                }
            }
        }
        var t = 0L
        fun frames(n: Int = 10) = repeat(n) { scene.render(t); t += 16_000_000L; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); Thread.sleep(5) }
        fun shot(name: String) = java.io.File("build/screenshots").apply { mkdirs() }.resolve("$name.png").writeBytes(scene.render(t).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes)
        frames(30)
        // The + button, bottom right: opens its menu.
        val fab = androidx.compose.ui.geometry.Offset(824f - 16f * 2 - 56f, 1600f - 16f * 2 - 56f)
        scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, fab, buttons = androidx.compose.ui.input.pointer.PointerButtons(isPrimaryPressed = true), button = androidx.compose.ui.input.pointer.PointerButton.Primary)
        frames(2)
        scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Release, fab, button = androidx.compose.ui.input.pointer.PointerButton.Primary)
        frames(40)
        shot("notes-phone-menu")
        place.open = s.state.value.notes.first { it.id == "1" }.key
        place.preview = true
        frames(30)
        shot("notes-phone-open")
        scene.close()
    }
}
