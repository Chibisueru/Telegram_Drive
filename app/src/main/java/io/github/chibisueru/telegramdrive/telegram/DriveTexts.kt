package io.github.chibisueru.telegramdrive.telegram

import dev.g000sha256.tdl.dto.ChatListMain
import dev.g000sha256.tdl.dto.ChatTypeBasicGroup
import dev.g000sha256.tdl.dto.ChatTypePrivate
import dev.g000sha256.tdl.dto.ChatTypeSupergroup
import io.github.chibisueru.telegramdrive.data.DriveRepository
import io.github.chibisueru.telegramdrive.data.IndexSync
import io.github.chibisueru.telegramdrive.data.SettingsStore
import io.github.chibisueru.telegramdrive.data.db.FileEntity
import io.github.chibisueru.telegramdrive.shared.notes.NoteChangedException
import io.github.chibisueru.telegramdrive.shared.notes.NoteGoneException
import io.github.chibisueru.telegramdrive.shared.notes.NotesApi
import io.github.chibisueru.telegramdrive.shared.notes.RemoteNote
import io.github.chibisueru.telegramdrive.shared.notes.TextChangedException
import io.github.chibisueru.telegramdrive.shared.notes.TextExistsException
import io.github.chibisueru.telegramdrive.shared.notes.TextFiles
import io.github.chibisueru.telegramdrive.shared.notes.parentOf
import io.github.chibisueru.telegramdrive.shared.ui.ChatChoice
import io.github.chibisueru.telegramdrive.shared.ui.TelegramSend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Text files in the Telegram drive, for the Markdown editor and the notes. A file's version is
 * the Telegram ID of its contents: every save posts the text as a new document in the drive
 * channel and points the file at it, so another device's save shows as a new version.
 */
class DriveTexts(
    private val cacheDir: File, private val drive: DriveRepository, private val sync: IndexSync,
    private val files: TgFiles, private val settings: SettingsStore,
) : TextFiles {
    private val lock = Mutex()
    /** Texts already fetched, by their Telegram ID (contents never change under one ID). */
    private val cache = ConcurrentHashMap<String, String>()

    /** Picks up other devices' changes first, so versions are compared against the latest. */
    private suspend fun fresh() { runCatching { sync.refreshIfChanged() } }

    suspend fun textOf(f: FileEntity): String = cache[f.remoteId] ?: run {
        val local = files.download(f.remoteId, priority = 32, messageId = f.messageId)
        withContext(Dispatchers.IO) { local.readText() }.also { cache[f.remoteId] = it }
    }

    override suspend fun read(path: String): Pair<String, String> {
        fresh()
        val f = drive.fileAt(path) ?: throw FileNotFoundException(path)
        return textOf(f) to f.remoteId
    }

    override suspend fun write(path: String, text: String, ifVersion: String?, create: Boolean): String = lock.withLock {
        fresh()
        val existing = drive.fileAt(path)
        if (create && existing != null) throw TextExistsException()
        if (ifVersion != null && existing?.remoteId != ifVersion) throw TextChangedException()
        val name = path.substringAfterLast('/')
        val stored = upload(name, text)
        if (existing != null) drive.replaceContent(existing.id, stored, text.toByteArray().size.toLong())
        else drive.addFile(
            FileEntity(
                id = UUID.randomUUID().toString(), folderId = drive.folderIdAt(parentOf(path), create = true), name = name,
                mimeType = mimeOf(name), size = text.toByteArray().size.toLong(), createdAt = System.currentTimeMillis(),
                messageId = stored.messageId, remoteId = stored.remoteId,
            ),
        )
        runCatching { sync.syncNow() }
        stored.remoteId
    }

    /** Posts [text] as a document called [name]; where Telegram keeps it. */
    suspend fun upload(name: String, text: String): StoredDocument {
        val dir = File(cacheDir, "texts/" + UUID.randomUUID()).apply { mkdirs() }
        val tmp = File(dir, name)
        try {
            withContext(Dispatchers.IO) { tmp.writeText(text) }
            return files.sendDocument(settings.current().chatId, tmp.absolutePath).also { cache[it.remoteId] = text }
        } finally {
            dir.deleteRecursively()
        }
    }

    override suspend fun exists(path: String): Boolean = drive.fileAt(path) != null

    override suspend fun move(from: String, to: String) {
        val f = drive.fileAt(from) ?: throw FileNotFoundException(from)
        if (drive.fileAt(to) != null) throw TextExistsException()
        val target = drive.folderIdAt(parentOf(to), create = true)
        if (target != f.folderId) drive.moveFile(f.id, target)
        drive.renameFile(f.id, to.substringAfterLast('/'))
        runCatching { sync.syncNow() }
    }

    companion object {
        fun mimeOf(name: String) = if (name.endsWith(".txt", ignoreCase = true)) "text/plain" else "text/markdown"
    }
}

/**
 * The Notes tab's notes, as Markdown files in the drive's "Notes" folder. A note's category is
 * the subfolder it's in ("Work/Ideas"); its title is the file name.
 */
class DriveNotesApi(private val drive: DriveRepository, private val sync: IndexSync, private val dao: io.github.chibisueru.telegramdrive.data.db.DriveDao, private val texts: DriveTexts) : NotesApi {
    private suspend fun notesFolder(): String? = runCatching { drive.folderIdAt("/$FOLDER") }.getOrNull()

    private suspend fun toNote(f: FileEntity): RemoteNote {
        val path = drive.pathOfFile(f)
        val category = parentOf(path).removePrefix("/$FOLDER").trim('/')
        return RemoteNote(
            id = f.id, etag = f.remoteId, title = f.name.substringBeforeLast('.'), content = texts.textOf(f), category = category,
            favorite = f.starred, modified = f.createdAt / 1000, path = path,
        )
    }

    override suspend fun notes(): List<RemoteNote> {
        runCatching { sync.refreshIfChanged() }
        val root = notesFolder() ?: return emptyList()
        val folders = dao.allFolders().filter { it.deletedAt == null }
        val tree = treeOf(root, folders)
        return dao.allFiles().filter { it.deletedAt == null && it.folderId in tree && isNote(it.name) }.map { toNote(it) }
    }

    private fun treeOf(root: String, all: List<io.github.chibisueru.telegramdrive.data.db.FolderEntity>): Set<String> {
        val children = all.groupBy { it.parentId }
        val out = linkedSetOf(root); val queue = ArrayDeque(listOf(root))
        while (queue.isNotEmpty()) children[queue.removeFirst()].orEmpty().forEach { if (out.add(it.id)) queue += it.id }
        return out
    }

    private suspend fun fileName(folderId: String?, title: String, except: String? = null): String {
        val base = title.replace(Regex("""[\\/:*?"<>|\n\r\t]"""), " ").trim().take(80).ifEmpty { "Untitled" } + ".md"
        val mine = except?.let { dao.file(it) }
        if (mine != null && mine.folderId == folderId && mine.name.equals(base, ignoreCase = true)) return mine.name
        return drive.freeName(folderId, base)
    }

    private suspend fun folderFor(category: String) = drive.folderIdAt("/$FOLDER" + if (category.isBlank()) "" else "/" + category.trim('/'), create = true)

    override suspend fun create(title: String, content: String, category: String, favorite: Boolean, modified: Long): RemoteNote {
        val folder = folderFor(category)
        val name = fileName(folder, title)
        val stored = texts.upload(name, content)
        val f = FileEntity(
            id = UUID.randomUUID().toString(), folderId = folder, name = name, mimeType = DriveTexts.mimeOf(name),
            size = content.toByteArray().size.toLong(), createdAt = System.currentTimeMillis(),
            messageId = stored.messageId, remoteId = stored.remoteId, starred = favorite,
        )
        drive.addFile(f)
        return toNote(f)
    }

    override suspend fun update(id: String, etag: String, title: String, content: String, category: String, favorite: Boolean, modified: Long): RemoteNote {
        runCatching { sync.refreshIfChanged() }
        val f = dao.file(id)?.takeIf { it.deletedAt == null } ?: throw NoteGoneException()
        if (f.remoteId != etag) throw NoteChangedException(toNote(f))
        val folder = folderFor(category)
        val name = fileName(folder, title, except = id)
        if (texts.textOf(f) != content) {
            val stored = texts.upload(name, content)
            drive.replaceContent(id, stored, content.toByteArray().size.toLong(), name = name, folderId = folder, moveTo = true)
        } else {
            if (f.folderId != folder) drive.moveFile(id, folder)
            if (f.name != name) drive.renameFile(id, name)
        }
        if (f.starred != favorite) drive.setStarred(listOf(id), emptyList(), favorite)
        sync.requestSync()
        return toNote(dao.file(id)!!)
    }

    override suspend fun delete(id: String) {
        val f = dao.file(id)?.takeIf { it.deletedAt == null } ?: return
        drive.trash(listOf(f.id), emptyList())
    }

    companion object {
        const val FOLDER = "Notes"
        fun isNote(name: String) = name.substringAfterLast('.', "").lowercase() in setOf("md", "markdown", "txt")
    }
}

/** "Send to a Telegram chat": copies of drive files, sent as files (not forwards) to a chat. */
class DriveSend(private val telegram: Telegram, private val dao: io.github.chibisueru.telegramdrive.data.db.DriveDao, private val settings: SettingsStore) : TelegramSend {
    override suspend fun chats(query: String): List<ChatChoice> {
        val c = telegram.awaitReady()
        val drive = settings.current().chatId
        val me = runCatching { c.getMe().get().id }.getOrNull()
        val ids = if (query.isEmpty()) {
            runCatching { c.loadChats(ChatListMain(), 60).get() }
            c.getChats(ChatListMain(), 60).get().chatIds.toList()
        } else {
            (c.searchChats(query, null, 30).get().chatIds.toList() +
                runCatching { c.searchChatsOnServer(query, null, 30).get().chatIds.toList() }.getOrDefault(emptyList())).distinct()
        }
        return ids.filter { it != drive }.mapNotNull { id ->
            val chat = runCatching { c.getChat(id).get() }.getOrNull() ?: return@mapNotNull null
            val kind = when (val t = chat.type) {
                is ChatTypePrivate -> if (t.userId == me) ChatChoice.Kind.SAVED else ChatChoice.Kind.PERSON
                is ChatTypeBasicGroup -> ChatChoice.Kind.GROUP
                is ChatTypeSupergroup -> if (t.isChannel) ChatChoice.Kind.CHANNEL else ChatChoice.Kind.GROUP
                else -> ChatChoice.Kind.PERSON
            }
            val canSend = chat.permissions.canSendBasicMessages || kind == ChatChoice.Kind.CHANNEL || kind == ChatChoice.Kind.SAVED
            if (!canSend && kind == ChatChoice.Kind.GROUP) return@mapNotNull null
            ChatChoice(id, if (kind == ChatChoice.Kind.SAVED) "Saved Messages" else chat.title.ifBlank { "Chat" }, kind)
        }.sortedBy { if (it.kind == ChatChoice.Kind.SAVED) 0 else 1 }
    }

    override suspend fun send(chatId: Long, fileIds: Collection<String>, folderIds: Collection<String>): Int {
        val c = telegram.awaitReady()
        val live = dao.allFolders().filter { it.deletedAt == null }
        val children = live.groupBy { it.parentId }
        val tree = HashSet<String>()
        val queue = ArrayDeque(folderIds.toList())
        while (queue.isNotEmpty()) { val id = queue.removeFirst(); if (tree.add(id)) children[id].orEmpty().forEach { queue += it.id } }
        val messages = dao.allFiles().filter { it.deletedAt == null && (it.id in fileIds || it.folderId in tree) }
            .sortedBy { it.name.lowercase() }.map { it.messageId }.distinct()
        val from = settings.current().chatId
        runCatching { c.openChat(chatId) }
        for (batch in messages.chunked(100)) {
            c.forwardMessages(chatId = chatId, fromChatId = from, messageIds = batch.toLongArray(), sendCopy = true, removeCaption = true).get()
        }
        return messages.size
    }
}
