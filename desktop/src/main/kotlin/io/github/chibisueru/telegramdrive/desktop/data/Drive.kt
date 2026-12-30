package io.github.chibisueru.telegramdrive.desktop.data

import dev.g000sha256.tdl.dto.MessageDocument
import io.github.chibisueru.telegramdrive.desktop.AppDirs
import io.github.chibisueru.telegramdrive.desktop.telegram.DriveProvisioner
import io.github.chibisueru.telegramdrive.desktop.telegram.Telegram
import io.github.chibisueru.telegramdrive.desktop.telegram.TgFiles
import io.github.chibisueru.telegramdrive.desktop.telegram.get
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import io.github.chibisueru.telegramdrive.shared.music.MusicData
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import io.github.chibisueru.telegramdrive.desktop.telegram.LoginStep
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

const val TRASH_DAYS = 30

/** Where a file's contents are in Telegram. */
typealias StoredDocumentRef = io.github.chibisueru.telegramdrive.desktop.telegram.StoredDocument

sealed interface SyncState {
    data object Idle : SyncState
    data object Syncing : SyncState
    data class Failed(val message: String) : SyncState
}

/**
 * The folder tree and file list. Telegram has no folders, so this index is kept locally and,
 * after every change, posted to the drive channel as a JSON document that the channel
 * description points at, exactly like the Android app does. Changes from other devices are
 * merged in before posting (a three-way merge against the last index this computer posted or
 * adopted: whatever only one side changed comes from that side; if both changed the same item,
 * this computer wins) and picked up by [refreshIfChanged].
 */
@OptIn(FlowPreview::class)
class Drive(
    private val scope: CoroutineScope,
    private val telegram: Telegram,
    private val files: TgFiles,
    private val settings: SettingsStore,
) {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = true; encodeDefaults = true }
    private val indexFile = File(AppDirs.data, "index.json")
    /** Exists while local changes haven't been posted yet (survives restarts). */
    private val pendingFile = File(AppDirs.data, "index.pending")
    /** The index as of the last post or adoption: the common ancestor for merges. */
    private val baseFile = File(AppDirs.data, "index.base.json")

    private val _index = MutableStateFlow(load())
    val index: StateFlow<DriveIndex> = _index

    private val fileLock = Any()
    /** What's in [indexFile]. Under [fileLock]. */
    private var saved: DriveIndex? = _index.value
    private val saves = Channel<Unit>(Channel.CONFLATED)

    private val syncMutex = Mutex()
    private val trigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    private val _syncState = MutableStateFlow<SyncState>(SyncState.Idle)
    val syncState: StateFlow<SyncState> = _syncState

    init {
        scope.launch(Dispatchers.IO) { for (x in saves) persist() }
        // Quitting right after a change.
        runCatching { Runtime.getRuntime().addShutdownHook(Thread { persist() }) }
        scope.launch { trigger.debounce(2_500).collect { runCatching { syncNow() } } }
        // React right away when another device posts a new index into the channel.
        scope.launch {
            combine(telegram.step, settings.flow.map { it.chatId }.distinctUntilChanged()) { step, chat -> step to chat }
                .collectLatest { (step, chatId) ->
                    if (step !is LoginStep.Ready || chatId == 0L) return@collectLatest
                    val client = runCatching { telegram.client }.getOrNull() ?: return@collectLatest
                    runCatching { client.openChat(chatId) }
                    client.newMessageUpdates.collect { u ->
                        val m = u.message
                        if (m.chatId == chatId && DriveProvisioner.isIndexMessage(m) && m.id != settings.current.indexMessageId) {
                            delay(1_000)
                            runCatching { refreshIfChanged() }
                        }
                    }
                }
        }
    }

    private fun load(): DriveIndex = runCatching { json.decodeFromString<DriveIndex>(indexFile.readText()) }.getOrDefault(DriveIndex())

    /** Saves the index as it is now. Takes a moment for a big drive: not for the window's thread. */
    private fun persist() = synchronized(fileLock) {
        val idx = _index.value
        if (idx !== saved) runCatching {
            val tmp = File(indexFile.parentFile, "index.json.tmp")
            tmp.writeText(json.encodeToString(idx))
            if (!tmp.renameTo(indexFile)) { indexFile.delete(); tmp.renameTo(indexFile) }
            saved = idx
        }
    }

    /** Applies a change locally and schedules posting it to Telegram. */
    @Synchronized
    private fun mutate(change: (DriveIndex) -> DriveIndex) {
        _index.value = change(_index.value)
        pendingFile.createNewFile()
        saves.trySend(Unit)
        trigger.tryEmit(Unit)
    }

    private fun replace(change: (DriveIndex) -> DriveIndex) {
        synchronized(this) { _index.value = change(_index.value) }
        persist()
    }

    private val hasPending get() = pendingFile.exists()

    // ---- Lookups ----

    fun liveFolders() = index.value.folders.filter { it.deletedAt == null }
    fun file(id: String) = index.value.files.firstOrNull { it.id == id }
    fun folder(id: String) = index.value.folders.firstOrNull { it.id == id }

    // ---- Paths ----
    // Telegram has no paths; these are made from folder names ("/Notes/Work/Plan.md"), for the
    // Markdown editor and the notes. The first live match wins when names repeat.

    /** "/" for the top level, else "/A/B". */
    fun pathOf(folderId: String?): String {
        if (folderId == null) return "/"
        val byId = index.value.folders.associateBy { it.id }
        val names = ArrayList<String>()
        var at = byId[folderId]
        var guard = 0
        while (at != null && guard++ < 256) { names += at.name; at = at.parentId?.let { byId[it] } }
        return "/" + names.asReversed().joinToString("/")
    }

    fun pathOfFile(f: DriveFile): String = pathOf(f.folderId).trimEnd('/') + "/" + f.name

    /** The live folder at [path]: null for the top level; throws when there's none. */
    fun folderIdAt(path: String, create: Boolean = false): String? {
        var parent: String? = null
        for (name in path.split('/').filter { it.isNotEmpty() }) {
            val found = liveFolders().firstOrNull { it.parentId == parent && it.name == name }
            parent = found?.id ?: if (create) createFolder(parent, name) else throw java.io.FileNotFoundException(path)
        }
        return parent
    }

    /** The live file at [path], if any. */
    fun fileAt(path: String): DriveFile? {
        val folder = runCatching { folderIdAt(path.substringBeforeLast('/', "")) }.getOrElse { return null }
        val name = path.substringAfterLast('/')
        return index.value.files.firstOrNull { it.deletedAt == null && it.folderId == folder && it.name == name }
    }

    /** A name not taken yet in [folderId] ("x (2).mkv" if "x.mkv" is there). */
    fun freeName(folderId: String?, name: String, alsoTaken: Collection<String> = emptyList()): String {
        val idx = index.value
        val taken = (idx.folders.filter { it.deletedAt == null && it.parentId == folderId }.map { it.name } +
            idx.files.filter { it.deletedAt == null && it.folderId == folderId }.map { it.name } + alsoTaken).map { it.lowercase() }.toSet()
        if (name.lowercase() !in taken) return name
        val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
        var n = 2
        while (true) {
            val candidate = name.substring(0, dot) + " ($n)" + name.substring(dot)
            if (candidate.lowercase() !in taken) return candidate
            n++
        }
    }

    // ---- Changes ----

    /** Returns the new folder's ID. */
    fun createFolder(parentId: String?, name: String): String {
        val id = UUID.randomUUID().toString()
        mutate { it.copy(folders = it.folders + Folder(id, parentId, name.trim(), System.currentTimeMillis())) }
        return id
    }

    fun rename(id: String, name: String) = mutate { idx ->
        idx.copy(
            folders = idx.folders.map { if (it.id == id) it.copy(name = name.trim()) else it },
            files = idx.files.map { if (it.id == id) it.copy(name = name.trim()) else it },
        )
    }

    /** Moves items; folders that would end up inside themselves are skipped. Returns how many were skipped. */
    fun move(fileIds: Collection<String>, folderIds: Collection<String>, target: String?): Int {
        var skipped = 0
        mutate { idx ->
            val movable = folderIds.filter { id -> target == null || target !in descendantsOf(id, idx.folders) }
            skipped = folderIds.size - movable.size
            idx.copy(
                folders = idx.folders.map { if (it.id in movable) it.copy(parentId = target) else it },
                files = idx.files.map { if (it.id in fileIds) it.copy(folderId = target) else it },
            )
        }
        return skipped
    }

    /**
     * Copies items into [target]; a copy next to its original gets a free name ("x (2).jpg").
     * Copies point at the same Telegram messages, so they're made at once and take no space.
     * Folders can't go into themselves and are skipped there. Returns how many were skipped.
     */
    fun copy(fileIds: Collection<String>, folderIds: Collection<String>, target: String?): Int {
        var skipped = 0
        mutate { idx ->
            val copyable = folderIds.filter { id -> target == null || target !in descendantsOf(id, idx.folders) }
            skipped = folderIds.size - copyable.size
            val now = System.currentTimeMillis()
            val live = idx.copy(folders = idx.folders.filter { it.deletedAt == null }, files = idx.files.filter { it.deletedAt == null })
            val newFolders = ArrayList<Folder>()
            val newFiles = ArrayList<DriveFile>()
            val given = HashMap<String?, MutableList<String>>()
            fun free(parent: String?, name: String): String {
                val taken = (live.folders.filter { it.parentId == parent }.map { it.name } + live.files.filter { it.folderId == parent }.map { it.name } +
                    given[parent].orEmpty()).map { it.lowercase() }.toSet()
                var out = name
                if (out.lowercase() in taken) {
                    val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
                    var n = 2
                    while (true) { out = name.substring(0, dot) + " ($n)" + name.substring(dot); if (out.lowercase() !in taken) break; n++ }
                }
                given.getOrPut(parent) { ArrayList() } += out
                return out
            }
            fun copyFolder(src: Folder, parent: String?, top: Boolean) {
                val id = UUID.randomUUID().toString()
                newFolders += Folder(id, parent, if (top) free(parent, src.name) else src.name, now)
                live.folders.filter { it.parentId == src.id }.forEach { copyFolder(it, id, false) }
                live.files.filter { it.folderId == src.id }.forEach { newFiles += it.copy(id = UUID.randomUUID().toString(), folderId = id, starred = false) }
            }
            live.files.filter { it.id in fileIds }.forEach {
                newFiles += it.copy(id = UUID.randomUUID().toString(), folderId = target, name = free(target, it.name), starred = false, createdAt = now)
            }
            live.folders.filter { it.id in copyable }.forEach { copyFolder(it, target, true) }
            idx.copy(folders = idx.folders + newFolders, files = idx.files + newFiles)
        }
        return skipped
    }

    /** The file now has new contents: a new message replaces its old one (deleted unless a copy still uses it). */
    suspend fun replaceContent(id: String, stored: StoredDocumentRef, size: Long, name: String? = null, folderId: String? = null, moveTo: Boolean = false) {
        val old = file(id) ?: throw java.io.FileNotFoundException(id)
        mutate { idx ->
            idx.copy(files = idx.files.map {
                if (it.id != id) it else it.copy(
                    messageId = stored.messageId, remoteId = stored.remoteId, thumbRemoteId = stored.thumbRemoteId, size = size,
                    createdAt = System.currentTimeMillis(), name = name ?: it.name, folderId = if (moveTo) folderId else it.folderId,
                )
            })
        }
        if (index.value.files.none { it.messageId == old.messageId }) files.deleteMessages(settings.current.chatId, listOf(old.messageId))
    }

    fun setStarred(ids: Collection<String>, starred: Boolean) = mutate { idx ->
        idx.copy(
            folders = idx.folders.map { if (it.id in ids) it.copy(starred = starred) else it },
            files = idx.files.map { if (it.id in ids) it.copy(starred = starred) else it },
        )
    }

    fun addFile(file: DriveFile) = mutate { it.copy(files = it.files + file) }

    /** Moves files and folders (with everything inside) to the trash for [TRASH_DAYS] days. */
    fun trash(fileIds: Collection<String>, folderIds: Collection<String>) = mutate { idx ->
        val now = System.currentTimeMillis()
        val tree = folderIds.flatMap { descendantsOf(it, idx.folders) }.toSet()
        val folderTree = idx.folders.filter { it.id in tree && it.deletedAt == null }.map { it.id }.toSet()
        idx.copy(
            folders = idx.folders.map { if (it.id in folderTree) it.copy(deletedAt = now, trashedRoot = it.id in folderIds) else it },
            files = idx.files.map {
                if (it.deletedAt == null && (it.id in fileIds || it.folderId in folderTree)) it.copy(deletedAt = now, trashedRoot = it.id in fileIds) else it
            },
        )
    }

    /** Takes trashed items back out. Items whose folder no longer exists go to the top level. */
    fun restore(fileIds: Collection<String>, folderIds: Collection<String>) = mutate { idx ->
        val byId = idx.folders.associateBy { it.id }
        val folders = mutableSetOf<String>()
        val files = fileIds.toMutableSet()
        for (rootId in folderIds) {
            val root = byId[rootId] ?: continue
            val batch = descendantsOf(rootId, idx.folders).filter { byId[it]?.deletedAt == root.deletedAt }
            folders += batch
            files += idx.files.filter { it.folderId in batch && it.deletedAt == root.deletedAt }.map { it.id }
        }
        var next = idx.copy(
            folders = idx.folders.map { if (it.id in folders) it.copy(deletedAt = null, trashedRoot = false) else it },
            files = idx.files.map { if (it.id in files) it.copy(deletedAt = null, trashedRoot = false) else it },
        )
        val after = next.folders.associateBy { it.id }
        fun missing(parent: String?) = parent != null && (after[parent] == null || after[parent]?.deletedAt != null)
        next = next.copy(
            folders = next.folders.map { if (it.id in folderIds && missing(it.parentId)) it.copy(parentId = null) else it },
            files = next.files.map { if (it.id in fileIds && missing(it.folderId)) it.copy(folderId = null) else it },
        )
        next
    }

    /** Deletes items for good, including their messages in Telegram. */
    suspend fun deleteForever(fileIds: Collection<String>, folderIds: Collection<String>) {
        val idx = index.value
        val tree = folderIds.flatMap { descendantsOf(it, idx.folders) }.toSet()
        val doomed = idx.files.filter { it.id in fileIds || it.folderId in tree }
        val doomedIds = doomed.map { it.id }.toSet()
        mutate { cur ->
            cur.copy(
                folders = cur.folders.filter { it.id !in tree },
                files = cur.files.filter { it.id !in doomedIds },
                purged = (cur.purged + tree + doomedIds).distinct().takeLast(MAX_PURGED),
            )
        }
        // Copies share messages: only the ones nothing points at any more go.
        val stillUsed = index.value.files.map { it.messageId }.toSet()
        val unused = doomed.map { it.messageId }.distinct().filter { it !in stillUsed }
        if (unused.isNotEmpty()) files.deleteMessages(settings.current.chatId, unused)
    }

    suspend fun emptyTrash() {
        val idx = index.value
        deleteForever(
            idx.files.filter { it.trashedRoot && it.deletedAt != null }.map { it.id },
            idx.folders.filter { it.trashedRoot && it.deletedAt != null }.map { it.id },
        )
    }

    suspend fun purgeOldTrash() {
        val cutoff = System.currentTimeMillis() - TRASH_DAYS * 24L * 60 * 60 * 1000
        val idx = index.value
        val files = idx.files.filter { it.trashedRoot && (it.deletedAt ?: Long.MAX_VALUE) < cutoff }.map { it.id }
        val folders = idx.folders.filter { it.trashedRoot && (it.deletedAt ?: Long.MAX_VALUE) < cutoff }.map { it.id }
        if (files.isNotEmpty() || folders.isNotEmpty()) deleteForever(files, folders)
    }

    fun markOpened(id: String) = settings.update { s ->
        s.copy(recent = (s.recent + (id to System.currentTimeMillis())).entries.sortedByDescending { it.value }.take(60).associate { it.toPair() })
    }

    // ---- Music library ----

    val music: StateFlow<MusicData> = _index.map { it.music ?: MusicData() }.stateIn(scope, SharingStarted.Eagerly, _index.value.music ?: MusicData())

    /** Without [sync] the change is only saved here for now. */
    @Synchronized
    fun changeMusic(sync: Boolean, change: (MusicData) -> MusicData) {
        val apply = { idx: DriveIndex -> idx.copy(music = change(idx.music ?: MusicData())) }
        if (sync) mutate(apply) else { _index.value = apply(_index.value); saves.trySend(Unit) }
    }

    /** The folder plus every folder nested below it. */
    fun descendantsOf(rootId: String, all: List<Folder>): Set<String> {
        val children = all.groupBy { it.parentId }
        val result = linkedSetOf(rootId)
        val queue = ArrayDeque(listOf(rootId))
        while (queue.isNotEmpty()) children[queue.removeFirst()].orEmpty().forEach { if (result.add(it.id)) queue += it.id }
        return result
    }

    // ---- Sync with Telegram ----

    fun requestSync() { trigger.tryEmit(Unit) }

    /** Posts the index to the channel, first merging in what other devices posted meanwhile. */
    suspend fun syncNow() = syncMutex.withLock {
        val s = settings.current
        if (!s.isConfigured) return@withLock
        _syncState.value = SyncState.Syncing
        pendingFile.delete()
        try {
            val remote = newerRemoteIndex(s.chatId, s.indexMessageId)
            remote?.let { (_, r) -> mergeRemote(r) }
            val exported = json.encodeToString(exportable(index.value))
            val out = withContext(Dispatchers.IO) {
                File(AppDirs.cache, "index").apply { mkdirs() }.resolve(DriveIndex.FILE_NAME).apply { writeText(exported) }
            }
            val sent = files.sendDocument(s.chatId, out.absolutePath, caption = "Telegram Drive index. Don't delete this message.")
            telegram.awaitReady().setChatDescription(s.chatId, DriveProvisioner.describe(indexMessageId = sent.messageId)).get()
            val superseded = listOfNotNull(s.indexMessageId.takeIf { it != 0L }, remote?.first).distinct()
            if (superseded.isNotEmpty()) files.deleteMessages(s.chatId, superseded)
            // The index first: were the base newer than it, the next merge would take the difference for deletions.
            withContext(Dispatchers.IO) { persist(); baseFile.writeText(exported) }
            settings.update { it.copy(indexMessageId = sent.messageId, lastSyncAt = System.currentTimeMillis()) }
            _syncState.value = SyncState.Idle
        } catch (e: Exception) {
            pendingFile.createNewFile()
            _syncState.value = SyncState.Failed(e.message ?: "Sync failed")
            throw e
        }
    }

    private fun exportable(idx: DriveIndex) = idx.copy(
        exportedAt = System.currentTimeMillis(), music = (idx.music ?: MusicData()).pruned(idx.files.mapTo(HashSet()) { it.id }),
    )

    /** Adopts another device's newer index, unless changes made here are still waiting to be posted. */
    suspend fun refreshIfChanged(): Boolean = syncMutex.withLock {
        val s = settings.current
        if (!s.isConfigured) return@withLock false
        if (hasPending) { requestSync(); return@withLock false }
        val (messageId, remote) = runCatching { newerRemoteIndex(s.chatId, s.indexMessageId) }.getOrNull() ?: return@withLock false
        if (hasPending) return@withLock false
        val ours = adopt(remote)
        // An older version of the app posted it, and dropped the music library: put that back.
        if (MusicData.lost(ours, remote.music)) { pendingFile.createNewFile(); requestSync() }
        saveBase(remote)
        settings.update { it.copy(indexMessageId = messageId, lastSyncAt = System.currentTimeMillis()) }
        true
    }

    private fun adopt(remote: DriveIndex): MusicData {
        var music = MusicData()
        replace { cur ->
            music = MusicData.adopt(cur.music ?: MusicData(), remote.music)
            remote.copy(purged = (cur.purged + remote.purged).distinct().takeLast(MAX_PURGED), music = music)
        }
        return music
    }

    /** Replaces the local index with the one saved in the channel. False if the channel has none yet. */
    suspend fun restoreFromTelegram(): Boolean = syncMutex.withLock {
        val s = settings.current
        val client = telegram.awaitReady()
        val messageId = DriveProvisioner.latestIndexMessageId(client, s.chatId) ?: return@withLock false
        val remote = downloadIndex(s.chatId, messageId) ?: return@withLock false
        pendingFile.delete()
        replace { cur -> remote.copy(music = MusicData.adopt(cur.music ?: MusicData(), remote.music)) }
        saveBase(remote)
        settings.update { it.copy(indexMessageId = messageId, lastSyncAt = System.currentTimeMillis()) }
        true
    }

    /** Forgets the local index (sign-out, or before restoring). */
    fun clearLocal() {
        pendingFile.delete()
        baseFile.delete()
        replace { DriveIndex() }
    }

    private suspend fun saveBase(idx: DriveIndex) = withContext(Dispatchers.IO) {
        runCatching { baseFile.writeText(json.encodeToString(idx)) }
    }

    private fun loadBase(): DriveIndex =
        runCatching { json.decodeFromString<DriveIndex>(baseFile.readText()) }.getOrDefault(DriveIndex())

    private suspend fun newerRemoteIndex(chatId: Long, known: Long): Pair<Long, DriveIndex>? {
        val messageId = DriveProvisioner.latestIndexMessageId(telegram.awaitReady(), chatId) ?: return null
        if (messageId <= known) return null
        return downloadIndex(chatId, messageId)?.let { messageId to it }
    }

    private suspend fun downloadIndex(chatId: Long, messageId: Long): DriveIndex? {
        val client = telegram.awaitReady()
        val message = runCatching { client.getMessage(chatId, messageId).get() }.getOrNull() ?: return null
        val doc = (message.content as? MessageDocument)?.document ?: return null
        if (doc.fileName != DriveIndex.FILE_NAME) return null
        val local = files.download(doc.document.remote.id, priority = 32, messageId = messageId)
        val idx = withContext(Dispatchers.IO) { runCatching { json.decodeFromString<DriveIndex>(local.readText()) }.getOrNull() }
        return idx?.takeIf { it.version == DriveIndex.FORMAT_VERSION }
    }

    /** Folds another device's newer index into ours (see the class comment). */
    private fun mergeRemote(remote: DriveIndex) {
        val base = loadBase()
        replace { cur -> merged(base, cur, remote) }
    }

    private fun merged(base: DriveIndex, cur: DriveIndex, remote: DriveIndex): DriveIndex {
        val purged = (cur.purged + remote.purged).toSet()
        val folders = merge3(base.folders.associateBy { it.id }, cur.folders.associateBy { it.id }, remote.folders.associateBy { it.id })
        val files = merge3(base.files.associateBy { it.id }, cur.files.associateBy { it.id }, remote.files.associateBy { it.id })
        return DriveIndex(
            folders = folders.values.filter { it.id !in purged },
            files = files.values.filter { it.id !in purged },
            purged = purged.toList().takeLast(MAX_PURGED),
            music = MusicData.merge(base.music, cur.music ?: MusicData(), remote.music),
        )
    }

    companion object {
        private const val MAX_PURGED = 20_000

        /**
         * Three-way merge by ID: an item one side left as it was in [base] takes the other side's
         * version (including its deletion); if both changed it, [local] wins.
         */
        fun <T> merge3(base: Map<String, T>, local: Map<String, T>, remote: Map<String, T>): Map<String, T> {
            val out = LinkedHashMap<String, T>()
            for (id in local.keys + remote.keys + base.keys) {
                val b = base[id]; val l = local[id]; val r = remote[id]
                val pick = when {
                    l == b -> r
                    r == b -> l
                    else -> l
                }
                if (pick != null) out[id] = pick
            }
            return out
        }
    }
}
