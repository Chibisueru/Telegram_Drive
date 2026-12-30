package io.github.chibisueru.telegramdrive.shared.notes

import kotlinx.serialization.Serializable
import java.io.IOException

/**
 * Where the notes live, as the Notes tab sees it. On Telegram Drive each note is a Markdown file
 * in the drive's "Notes" folder; its category is the subfolder it's in.
 */
interface NotesApi {
    suspend fun notes(): List<RemoteNote>
    suspend fun create(title: String, content: String, category: String, favorite: Boolean, modified: Long): RemoteNote
    /** Throws [NoteChangedException] when the note isn't at [etag] any more, [NoteGoneException] when it's gone. */
    suspend fun update(id: String, etag: String, title: String, content: String, category: String, favorite: Boolean, modified: Long): RemoteNote
    /** Nothing happens when it's gone already. */
    suspend fun delete(id: String)
}

/** A note as stored: [id] is its file's ID, [etag] changes with every save, [path] is where it is. */
@Serializable
data class RemoteNote(
    val id: String,
    val etag: String = "",
    val title: String = "",
    val content: String = "",
    val category: String = "",
    val favorite: Boolean = false,
    /** Seconds. */
    val modified: Long = 0,
    val readonly: Boolean = false,
    val path: String = "",
)

/** The note changed elsewhere since [RemoteNote.etag] was read: here's how it is now. */
class NoteChangedException(val current: RemoteNote) : IOException("The note was changed elsewhere")

/** The note isn't there any more. */
class NoteGoneException : IOException("The note was deleted elsewhere")

/**
 * Text files in the drive, by path ("/Notes/Plan.md"), for the Markdown editor. Each file has a
 * version that changes whenever it's saved, so a save can say which version it replaces.
 */
interface TextFiles {
    /** The text and its version. */
    suspend fun read(path: String): Pair<String, String>
    /**
     * Saves [text] and returns the new version. With [ifVersion], fails with [TextChangedException]
     * when the file isn't at that version any more; with [create], fails with
     * [TextExistsException] when there's a file at [path] already.
     */
    suspend fun write(path: String, text: String, ifVersion: String? = null, create: Boolean = false): String
    suspend fun exists(path: String): Boolean
    suspend fun move(from: String, to: String)
}

class TextChangedException : IOException("The file was changed elsewhere")
class TextExistsException : IOException("There's a file with that name already")

/** "/a/b/c" -> "/a/b"; "/a" -> "/". */
fun parentOf(path: String): String {
    val p = path.trimEnd('/')
    val i = p.lastIndexOf('/')
    return if (i <= 0) "/" else p.substring(0, i)
}
