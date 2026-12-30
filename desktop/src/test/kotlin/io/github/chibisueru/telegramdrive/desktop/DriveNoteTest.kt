package io.github.chibisueru.telegramdrive.desktop

import io.github.chibisueru.telegramdrive.shared.notes.DriveNote
import io.github.chibisueru.telegramdrive.shared.notes.NotesStore
import io.github.chibisueru.telegramdrive.shared.notes.TextChangedException
import io.github.chibisueru.telegramdrive.shared.notes.TextExistsException
import io.github.chibisueru.telegramdrive.shared.notes.TextFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.util.concurrent.ConcurrentHashMap
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** A Markdown file in the drive, written from the app, against drive files that check versions like Telegram Drive's do. */
class DriveNoteTest {
    private val files = ConcurrentHashMap<String, Pair<String, String>>() // path -> (text, version)
    private var version = 0
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val drive = object : TextFiles {
        override suspend fun read(path: String) = files[path] ?: throw java.io.FileNotFoundException(path)
        override suspend fun write(path: String, text: String, ifVersion: String?, create: Boolean): String {
            val now = files[path]
            if (create && now != null) throw TextExistsException()
            if (ifVersion != null && now?.second != ifVersion) throw TextChangedException()
            return stamp().also { files[path] = text to it }
        }
        override suspend fun exists(path: String) = files.containsKey(path)
        override suspend fun move(from: String, to: String) { files[to] = files.remove(from)!! }
    }

    @AfterTest fun stop() { scope.cancel() }

    @Synchronized private fun stamp() = "v${++version}"

    /** Someone else changes the file. */
    private fun elsewhere(path: String, text: String) { files[path] = text to stamp() }

    @Test
    fun writesMergesAndKeepsBoth() = runBlocking {
        val path = DriveNote.createIn(drive, "/Docs")
        assertEquals("/Docs/New note.md", path)
        assertEquals("/Docs/New note 2.md", DriveNote.createIn(drive, "/Docs"), "a name that's taken isn't overwritten")

        val note = DriveNote(scope, { drive }, path, "Laptop")
        note.load()
        note.edit("Trip\n- tickets\n- hotel\n- bags"); note.save()
        assertEquals("Trip\n- tickets\n- hotel\n- bags", files[path]!!.first)
        assertFalse(note.dirty)

        // Changed elsewhere on another line: put together.
        elsewhere(path, "Trip\n- tickets\n- hotel\n- bags packed")
        note.edit("Trip\n- train tickets\n- hotel\n- bags"); note.save()
        assertEquals("Trip\n- train tickets\n- hotel\n- bags packed", files[path]!!.first)
        assertEquals("Trip\n- train tickets\n- hotel\n- bags packed", note.text)
        assertNull(note.conflict)

        // The same line: waits.
        elsewhere(path, "Trip\n- train tickets\n- hostel\n- bags packed")
        note.edit("Trip\n- train tickets\n- camping\n- bags packed"); note.save()
        assertEquals("Trip\n- train tickets\n- hostel\n- bags packed", note.conflict)
        assertEquals("Trip\n- train tickets\n- hostel\n- bags packed", files[path]!!.first, "nothing overwritten")

        note.resolve(NotesStore.Keep.BOTH)
        Thread.sleep(500)
        assertEquals("Trip\n- train tickets\n- camping\n- bags packed", files["/Docs/New note (from Laptop).md"]!!.first)
        assertEquals("Trip\n- train tickets\n- hostel\n- bags packed", note.text)

        // Closing a "New note" names it after its title.
        note.close()
        assertEquals("/Docs/Trip.md", note.path)
        assertEquals("Trip\n- train tickets\n- hostel\n- bags packed", files["/Docs/Trip.md"]!!.first)
    }
}
