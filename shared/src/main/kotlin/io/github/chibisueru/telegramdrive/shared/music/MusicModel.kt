package io.github.chibisueru.telegramdrive.shared.music

import io.github.chibisueru.telegramdrive.shared.NaturalOrder
import kotlinx.serialization.Serializable

val audioExtensions = setOf("mp3", "flac", "opus", "ogg", "oga", "m4a", "m4b", "aac", "wav", "wave", "alac", "aif", "aiff", "mka", "amr", "3ga", "weba", "mid", "midi")

// ---- Kept in the drive index, so every device has it ----

/** The music library's own data. `null` in an index means it was written by a version without it. */
@Serializable
data class MusicData(
    /** Drive folders to look for music in (with everything inside); [ROOT] is the whole drive. */
    val folders: List<String> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    /** Tags read so far, by file ID. */
    val tags: Map<String, SongTags> = emptyMap(),
    /** Songs with a heart. Null when written by a version whose hearts were the drive's favorites. */
    val liked: List<String>? = null,
) {
    val isEmpty get() = folders.isEmpty() && playlists.isEmpty() && tags.isEmpty() && liked.isNullOrEmpty()

    companion object {
        const val ROOT = "root"

        /**
         * Folds another device's data into this device's, both having started from [base]: what
         * one side changed is taken from it; if both changed the same playlist, [local] wins.
         */
        fun merge(base: MusicData?, local: MusicData, remote: MusicData?): MusicData {
            if (remote == null) return local
            val b = base ?: MusicData()
            val playlists = merge3(b.playlists.associateBy { it.id }, local.playlists.associateBy { it.id }, remote.playlists.associateBy { it.id })
            val folders = merge3(b.folders.associateWith { it }, local.folders.associateWith { it }, remote.folders.associateWith { it })
            // Tags come from the files, which never change: whatever either side has read counts.
            val liked = when {
                remote.liked == null -> local.liked
                local.liked == null -> remote.liked
                else -> merge3(b.liked.orEmpty().associateWith { it }, local.liked.associateWith { it }, remote.liked.associateWith { it }).keys.toList()
            }
            return MusicData(folders.keys.toList(), playlists.values.toList(), local.tags + remote.tags, liked)
        }

        /** This device changed nothing: takes [remote], keeping tags only read here so far. */
        fun adopt(local: MusicData, remote: MusicData?): MusicData = if (remote == null) local else remote.copy(tags = local.tags + remote.tags, liked = remote.liked ?: local.liked)

        /** [remote] was posted by an older version, which dropped some of what's here. */
        fun lost(local: MusicData, remote: MusicData?) = if (remote == null) !local.isEmpty else remote.liked == null && local.liked != null

        private fun <T> merge3(base: Map<String, T>, local: Map<String, T>, remote: Map<String, T>): Map<String, T> {
            val out = LinkedHashMap<String, T>()
            for (id in local.keys + remote.keys) {
                val pick = if (local[id] == base[id]) remote[id] else local[id]
                if (pick != null) out[id] = pick
            }
            return out
        }
    }

    /** Without what belongs to files that are gone. */
    fun pruned(fileIds: Set<String>) = copy(tags = tags.filterKeys { it in fileIds }, liked = liked?.filter { it in fileIds })
}

@Serializable
data class Playlist(val id: String, val name: String, val createdAt: Long, val songs: List<String> = emptyList())

@Serializable
data class SongTags(
    val title: String? = null, val artist: String? = null, val album: String? = null, val albumArtist: String? = null,
    val track: Int = 0, val disc: Int = 0, val year: Int = 0, val genre: String? = null, val durationMs: Long = 0,
    /** Names the cover picture; songs with the same picture share it. */
    val cover: String? = null,
)

// ---- What the screens show ----

/** A music file in the drive. */
data class TrackFile(val id: String, val folderId: String?, val name: String, val mimeType: String, val size: Long, val createdAt: Long, val starred: Boolean)
data class TrackFolder(val id: String, val parentId: String?, val name: String)

data class Song(val file: TrackFile, val tags: SongTags?, val liked: Boolean = false) {
    val id get() = file.id
    val title: String = tags?.title ?: file.name.substringBeforeLast('.')
    val artist get() = tags?.artist
    val album get() = tags?.album
    val albumArtist get() = tags?.albumArtist ?: tags?.artist
    val durationMs get() = tags?.durationMs ?: 0
}

data class Album(val key: String, val name: String, val artist: String?, val year: Int, val songs: List<Song>)
data class Artist(val key: String, val name: String, val songs: List<Song>)

/** Everything in the library, worked out from the drive. */
class Library(
    /** Every music file in the drive, also outside the chosen folders. */
    val all: Map<String, Song> = emptyMap(),
    /** The music in the chosen folders. */
    val songs: List<Song> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    /** The chosen folders. */
    val roots: List<String> = emptyList(),
    val folders: Map<String, TrackFolder> = emptyMap(),
    val loaded: Boolean = false,
) {
    val liked: List<Song> by lazy { all.values.filter { it.liked } }
    private val byFolder by lazy { all.values.groupBy { it.file.folderId } }
    private val children by lazy { folders.values.groupBy { it.parentId } }

    fun songsOf(p: Playlist) = p.songs.mapNotNull { all[it] }
    fun subfolders(id: String): List<TrackFolder> = children[id.takeIf { it != MusicData.ROOT }].orEmpty()
    fun songsIn(id: String): List<Song> = byFolder[id.takeIf { it != MusicData.ROOT }].orEmpty()
    fun songsUnder(id: String): List<Song> =
        if (id == MusicData.ROOT) all.values.toList() else withSubfolders(listOf(id), folders.values).flatMap { byFolder[it].orEmpty() }
    fun folderName(id: String) = if (id == MusicData.ROOT) "My Drive" else folders[id]?.name ?: "Folder"
    /** "My Drive / Music / Rock" */
    fun path(id: String?): String {
        val parts = ArrayList<String>()
        var cur = id?.let { folders[it] }
        while (cur != null && parts.size < 100) { parts.add(0, cur.name); cur = cur.parentId?.let { folders[it] } }
        return (listOf("My Drive") + parts).joinToString(" / ")
    }

    companion object {
        fun withSubfolders(ids: Collection<String>, folders: Collection<TrackFolder>): Set<String> {
            val children = folders.groupBy { it.parentId }
            val out = ids.toCollection(LinkedHashSet())
            val queue = ArrayDeque(ids)
            while (queue.isNotEmpty()) children[queue.removeFirst()].orEmpty().forEach { if (out.add(it.id)) queue += it.id }
            return out
        }

        fun build(files: List<TrackFile>, folders: List<TrackFolder>, data: MusicData): Library {
            val liked = data.liked?.toSet()
            val all = files.associate { it.id to Song(it, data.tags[it.id], if (liked == null) it.starred else it.id in liked) }
            val byId = folders.associateBy { it.id }
            val roots = data.folders.filter { it == MusicData.ROOT || it in byId }
            val everything = MusicData.ROOT in roots
            val included = if (everything) emptySet() else withSubfolders(roots, folders)
            val songs = if (everything) all.values.toList() else all.values.filter { it.file.folderId in included }
            // Compilations: one album, also when its songs name different artists.
            val albums = songs.filter { it.album != null }
                .groupBy { it.album!!.lowercase() + "\u0000" + (it.tags?.albumArtist?.lowercase() ?: ("folder:" + it.file.folderId)) }
                .map { (key, list) ->
                    val artists = list.mapNotNull { it.albumArtist }.distinctBy { it.lowercase() }
                    Album(key, list.first().album!!, if (artists.size > 1) "Various artists" else artists.firstOrNull(),
                        list.maxOf { it.tags?.year ?: 0 }, list.sortedWith(trackOrder))
                }
            val unknownAlbum = songs.filter { it.album == null }
            val artists = songs.groupBy { it.artist?.lowercase().orEmpty() }
                .map { (key, list) -> Artist(key, list.first().artist ?: "Unknown artist", list) }
            return Library(
                all, songs,
                if (unknownAlbum.isEmpty()) albums else albums + Album("", "Unknown album", null, 0, unknownAlbum),
                artists, data.playlists, roots, byId, loaded = true,
            )
        }

        private val trackOrder = compareBy<Song> { it.tags?.disc ?: 0 }.thenBy { it.tags?.track ?: 0 }.thenBy(NaturalOrder) { it.file.name }
    }
}

enum class LibrarySort(val label: String) {
    CUSTOM("Own order"), TRACK("Track number"), TITLE("Title"), ARTIST("Artist"), ALBUM("Album"), FILE("File name"),
    ADDED("Date added"), DURATION("Length"), NAME("Name"), YEAR("Year"), COUNT("Number of songs"),
}

@Serializable
data class SortChoice(val by: LibrarySort, val reversed: Boolean = false)

/** Songs (and such) without the thing sorted by come last, whichever way round. */
private fun <T> named(value: (T) -> String?, reversed: Boolean): Comparator<T> {
    val order = if (reversed) NaturalOrder.reversed() else NaturalOrder
    return Comparator { a, b ->
        val x = value(a); val y = value(b)
        if (x == null || y == null) (x == null).compareTo(y == null) else order.compare(x, y)
    }
}
private fun <T> measured(value: (T) -> Long, reversed: Boolean): Comparator<T> = if (reversed) compareByDescending(value) else compareBy(value)

fun sortSongs(list: List<Song>, s: SortChoice): List<Song> {
    val title = compareBy<Song, String>(NaturalOrder) { it.title }
    val track = compareBy<Song> { it.tags?.disc ?: 0 }.thenBy { it.tags?.track ?: 0 }
    return when (s.by) {
        LibrarySort.CUSTOM, LibrarySort.TRACK -> if (s.reversed) list.reversed() else list
        LibrarySort.ARTIST -> list.sortedWith(named<Song>({ it.artist }, s.reversed).then(named({ it.album }, false)).then(track).then(title))
        LibrarySort.ALBUM -> list.sortedWith(named<Song>({ it.album }, s.reversed).then(track).then(title))
        LibrarySort.FILE -> list.sortedWith(named({ it.file.name }, s.reversed))
        LibrarySort.ADDED -> list.sortedWith(measured<Song>({ it.file.createdAt }, s.reversed).then(title))
        LibrarySort.DURATION -> list.sortedWith(measured<Song>({ it.durationMs }, s.reversed).then(title))
        else -> list.sortedWith(named({ it.title }, s.reversed))
    }
}

fun sortAlbums(list: List<Album>, s: SortChoice): List<Album> {
    val name = named<Album>({ it.name }, s.reversed && s.by == LibrarySort.NAME)
    return list.sortedWith(
        compareBy<Album> { it.key.isEmpty() }.then(
            when (s.by) {
                LibrarySort.ARTIST -> named<Album>({ it.artist }, s.reversed).then(name)
                LibrarySort.YEAR -> measured<Album>({ it.year.toLong() }, s.reversed).then(name)
                LibrarySort.COUNT -> measured<Album>({ it.songs.size.toLong() }, s.reversed).then(name)
                else -> name
            },
        ),
    )
}

fun sortArtists(list: List<Artist>, s: SortChoice): List<Artist> {
    val name = named<Artist>({ it.name }, s.reversed && s.by == LibrarySort.NAME)
    return list.sortedWith(compareBy<Artist> { it.key.isEmpty() }.then(if (s.by == LibrarySort.COUNT) measured<Artist>({ it.songs.size.toLong() }, s.reversed).then(name) else name))
}

fun sortPlaylists(list: List<Playlist>, s: SortChoice): List<Playlist> = list.sortedWith(
    when (s.by) {
        LibrarySort.ADDED -> measured({ it.createdAt }, s.reversed)
        LibrarySort.COUNT -> measured({ it.songs.size.toLong() }, s.reversed)
        else -> named({ it.name }, s.reversed)
    },
)

/** The order songs play in when shuffled: [current] first, if given. */
fun <T> shuffled(list: List<T>, current: T?): List<T> =
    if (current == null) list.shuffled() else { val i = list.indexOf(current); listOf(current) + list.filterIndexed { n, _ -> n != i }.shuffled() }
