package io.github.chibisueru.telegramdrive.shared.music

import io.github.chibisueru.telegramdrive.shared.NaturalOrder
import kotlinx.serialization.Serializable

val audioExtensions = setOf("mp3", "flac", "opus", "ogg", "oga", "m4a", "m4b", "aac", "wav", "wave", "alac", "aif", "aiff", "mka", "amr", "3ga", "weba", "mid", "midi")

// ---- Kept in the drive index, so every device has it ----

/** The music library's own data. `null` in an index means it was written by a version without it. */
@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@kotlinx.serialization.KeepGeneratedSerializer
@Serializable(with = MusicData.Serializer::class)
data class MusicData(
    /** Drive folders to look for music in (with everything inside); [ROOT] is the whole drive. */
    val folders: List<String> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    /** Tags read so far, by file ID. */
    val tags: Map<String, SongTags> = emptyMap(),
    /** Songs with a heart. Null when written by a version whose hearts were the drive's favorites. */
    val liked: List<String>? = null,
    /**
     * When each song got its heart (ms), for likes since this was kept. Earlier likes have none;
     * [liked] is in the order they were given, which stands in for the time.
     */
    val likedAt: Map<String, Long> = emptyMap(),
    /** What was decided about duplicates. */
    val dupes: DupeDecisions = DupeDecisions(),
    /** Fields a newer version wrote that this one doesn't know; written back as they came. */
    @kotlinx.serialization.Transient val extra: kotlinx.serialization.json.JsonObject = NoExtra,
) {
    object Serializer : KeepUnknown<MusicData>(generatedSerializer(), { it.extra }, { v, e -> v.copy(extra = e) })
    val isEmpty get() = folders.isEmpty() && playlists.isEmpty() && tags.isEmpty() && liked.isNullOrEmpty() && dupes.isEmpty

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
            // The later time when both sides liked a song (it was unliked and liked again on one).
            val times = (local.likedAt.keys + remote.likedAt.keys).associateWith { maxOf(local.likedAt[it] ?: 0, remote.likedAt[it] ?: 0) }
            // Fields only a newer version knows: the other device's as they are now, over this one's.
            return MusicData(folders.keys.toList(), playlists.values.toList(), local.tags + remote.tags, liked,
                times.filterKeys { liked == null || it in liked }, DupeDecisions.merge3(b.dupes, local.dupes, remote.dupes).copy(extra = remote.dupes.extra),
                kotlinx.serialization.json.JsonObject(local.extra + remote.extra))
        }

        /** This device changed nothing: takes [remote], keeping tags only read here so far. */
        fun adopt(local: MusicData, remote: MusicData?): MusicData = if (remote == null) local else remote.copy(tags = local.tags + remote.tags, liked = remote.liked ?: local.liked, likedAt = local.likedAt + remote.likedAt)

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
    fun pruned(fileIds: Set<String>) = copy(tags = tags.filterKeys { it in fileIds }, liked = liked?.filter { it in fileIds }, likedAt = likedAt.filterKeys { it in fileIds }, dupes = dupes.pruned(fileIds))
}

@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@kotlinx.serialization.KeepGeneratedSerializer
@Serializable(with = Playlist.Serializer::class)
data class Playlist(
    val id: String, val name: String, val createdAt: Long, val songs: List<String> = emptyList(),
    @kotlinx.serialization.Transient val extra: kotlinx.serialization.json.JsonObject = NoExtra,
) {
    object Serializer : KeepUnknown<Playlist>(generatedSerializer(), { it.extra }, { v, e -> v.copy(extra = e) })
}

@OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@kotlinx.serialization.KeepGeneratedSerializer
@Serializable(with = SongTags.Serializer::class)
data class SongTags(
    val title: String? = null, val artist: String? = null, val album: String? = null, val albumArtist: String? = null,
    val track: Int = 0, val disc: Int = 0, val year: Int = 0, val genre: String? = null, val durationMs: Long = 0,
    /** Names the cover picture; songs with the same picture share it. */
    val cover: String? = null,
    @kotlinx.serialization.Transient val extra: kotlinx.serialization.json.JsonObject = NoExtra,
) {
    object Serializer : KeepUnknown<SongTags>(generatedSerializer(), { it.extra }, { v, e -> v.copy(extra = e) })
}

// ---- What the screens show ----

/** A music file in the drive. */
data class TrackFile(val id: String, val folderId: String?, val name: String, val mimeType: String, val size: Long, val createdAt: Long, val starred: Boolean)
/** [cover]: the folder's cover picture (cover.jpg and the like), if it has one. */
data class TrackFolder(val id: String, val parentId: String?, val name: String, val cover: TrackFile? = null)

/**
 * Cover pictures that sit next to the songs: cover.jpg, folder.jpg, front.jpg…, and failing those a
 * picture with "front" or "cover" in its name ("01-YS2-FRONT.jpg", "Front cover.jpg"), also in a
 * scans folder (Scans, Booklet, Artwork…) inside the album's folder.
 */
object FolderCovers {
    private val names = listOf("cover", "folder", "front", "album", "albumart")
    private val types = setOf("jpg", "jpeg", "png", "webp")
    private val scanFolders = setOf("scans", "scan", "booklet", "artwork", "art", "covers", "cover", "images", "bk")
    private val notFront = setOf("back", "rear", "inside", "inlay", "disc", "disk", "obi", "spine", "case", "tray")
    private val separators = Regex("[^\\p{L}\\p{N}]+")
    private const val MAX_SIZE = 20L * 1024 * 1024
    /** Disc folders ("CD1", "Disc 2") use the album folder's cover when they have none of their own. */
    val DISC = Regex("""(cd|dis[ck])[ ._-]*\d+.*""", RegexOption.IGNORE_CASE)

    /** How good a cover [name] makes (lower is better); null for a picture that isn't one. */
    private fun rank(name: String): Int? {
        val base = name.substringBeforeLast('.').lowercase()
        names.indexOf(base).takeIf { it >= 0 }?.let { return it }
        val words = base.split(separators).toSet()
        val front = "front" in words
        val cover = "cover" in words
        if (!front && !cover) return null
        return 10 + (if (front && cover) 0 else if (front) 1 else 2) + (if (words.any { it in notFront }) 10 else 0)
    }

    /** The cover picture of each folder, by folder ID, out of [files] (any files of the drive). */
    fun pick(files: List<TrackFile>, folders: List<TrackFolder>): Map<String, TrackFile> {
        val byId = folders.associateBy { it.id }
        return files.asSequence()
            .filter { it.size in 1..MAX_SIZE && it.name.substringAfterLast('.').lowercase() in types }
            .mapNotNull { f ->
                val r = rank(f.name) ?: return@mapNotNull null
                val home = f.folderId?.let { byId[it] } ?: return@mapNotNull null
                // A picture in Scans/ stands for the album folder around it, after the album's own pictures.
                val parent = home.parentId
                if (home.name.lowercase() in scanFolders && parent != null) Triple(parent, f, r + 100)
                else Triple(home.id, f, r)
            }
            .groupBy({ it.first }) { it }
            .mapValues { (_, list) -> list.minWith(compareBy({ it.third }, { it.second.name })).second }
    }

    /** Names the picture in the cover cache; changes when the file does. */
    fun key(f: TrackFile) = "f" + "${f.id}_${f.createdAt}_${f.size}".replace(Regex("[^A-Za-z0-9_]"), "_")
}

data class Song(
    val file: TrackFile, val tags: SongTags?, val liked: Boolean = false, val folderCover: TrackFile? = null,
    /** Orders the liked songs by when they got their heart: the time (ms), or for likes from before times were kept, their place in the list. */
    val likedRank: Long = 0,
    /** Kept as one with this song (it's the best of them): the other files, which may play instead. */
    val copies: List<TrackFile> = emptyList(),
) {
    val id get() = file.id
    /** This song's file and its copies' (all go when it's deleted). */
    val fileIds: List<String> get() = listOf(file.id) + copies.map { it.id }
    /** Names the picture shown for the song: its folder's cover picture, otherwise the one inside the song. */
    val coverKey: String? get() = folderCover?.let { FolderCovers.key(it) } ?: tags?.cover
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
    /** For each file kept as one with others, the song that stands for them all. */
    private val standIn: Map<String, String> = emptyMap(),
) {
    val liked: List<Song> by lazy { all.values.filter { it.liked && it.id !in standIn } }
    /** The song as the library shows it: a copy kept as one with others is that one song. */
    fun shown(id: String): Song? = all[standIn[id] ?: id]
    /** Copies kept as one, not shown by themselves. */
    fun isHiddenCopy(id: String) = id in standIn
    private val byFolder by lazy { all.values.groupBy { it.file.folderId } }
    private val children by lazy { folders.values.groupBy { it.parentId } }

    fun songsOf(p: Playlist) = p.songs.mapNotNull { shown(it) }.distinctBy { it.id }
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
            val byId = folders.associateBy { it.id }
            fun coverOf(folderId: String?): TrackFile? {
                val f = folderId?.let { byId[it] } ?: return null
                return f.cover ?: f.takeIf { FolderCovers.DISC.matches(it.name) }?.parentId?.let { byId[it]?.cover }
            }
            val place = data.liked?.withIndex()?.associate { (i, id) -> id to i.toLong() }.orEmpty()
            val raw = files.associate {
                it.id to Song(it, data.tags[it.id], if (liked == null) it.starred else it.id in liked, coverOf(it.folderId),
                    likedRank = data.likedAt[it.id] ?: place[it.id] ?: 0)
            }
            // Kept as one: the best copy stands for the rest, liked if any of them is.
            val standIn = HashMap<String, String>()
            val all = HashMap(raw)
            for (g in data.dupes.merged) {
                val copies = g.mapNotNull { raw[it] }
                if (copies.size < 2) continue
                val best = Duplicates.best(copies)
                copies.forEach { if (it.id != best.id) standIn[it.id] = best.id }
                all[best.id] = best.copy(liked = copies.any { it.liked }, likedRank = copies.maxOf { it.likedRank }, copies = copies.filter { it.id != best.id }.map { it.file })
            }
            fun shown(s: Song) = all.getValue(standIn[s.id] ?: s.id)
            val roots = data.folders.filter { it == MusicData.ROOT || it in byId }
            val everything = MusicData.ROOT in roots
            val included = if (everything) emptySet() else withSubfolders(roots, folders)
            val inFolders = if (everything) raw.values.toList() else raw.values.filter { it.file.folderId in included }
            val songs = inFolders.map(::shown).distinctBy { it.id }
            // An album whose songs are all copies kept as one with others' folds into theirs; one partly kept stays whole.
            val albums = groupAlbums(inFolders) { id -> byId[id] }.filter { list -> !list.all { it.id in standIn } }.map { list ->
                Album(list.first().album!!.lowercase() + "\u0000" + list.minOf { it.id }, list.first().album!!, albumArtistOf(list),
                    list.maxOf { it.tags?.year ?: 0 }, list.sortedWith(trackOrder).map(::shown).distinctBy { it.id })
            }
            val unknownAlbum = songs.filter { it.album == null }
            val artists = songs.groupBy { it.artist?.lowercase().orEmpty() }
                .map { (key, list) -> Artist(key, list.first().artist ?: "Unknown artist", list) }
            return Library(
                all, songs,
                if (unknownAlbum.isEmpty()) albums else albums + Album("", "Unknown album", null, 0, unknownAlbum),
                artists, data.playlists, roots, byId, loaded = true, standIn = standIn,
            )
        }

        /**
         * Songs with the same album name make one album when they sit in the same folder (disc
         * folders, "CD 2", count as the album's folder) or name the same album artist. Album
         * artist tags often differ from song to song (each song's own artist, or none on some),
         * so the folder holds an album together; the album artist joins its discs and copies
         * spread over folders.
         */
        private fun groupAlbums(songs: List<Song>, folder: (String) -> TrackFolder?): List<List<Song>> {
            fun home(s: Song): String {
                val f = s.file.folderId?.let(folder) ?: return "root"
                return (if (FolderCovers.DISC.matches(f.name)) f.parentId else f.id) ?: "root"
            }
            return songs.filter { it.album != null }.groupBy { it.album!!.lowercase() }.values.flatMap { same ->
                // Union-find over the songs of one album name, joined by folder and by album artist.
                val parent = IntArray(same.size) { it }
                fun root(i: Int): Int { var r = i; while (parent[r] != r) r = parent[r]; parent[i] = r; return r }
                fun join(keyOf: (Song) -> String?) {
                    val first = HashMap<String, Int>()
                    same.forEachIndexed { i, s -> keyOf(s)?.let { k -> first[k]?.let { parent[root(i)] = root(it) } ?: first.put(k, i) } }
                }
                join { home(it) }
                join { it.tags?.albumArtist?.lowercase() }
                same.indices.groupBy { root(it) }.values.map { ids -> ids.map { same[it] } }
            }
        }

        private val featuring = Regex(""",\s|;\s*|\s+(feat\.?|ft\.|featuring)\s+""", RegexOption.IGNORE_CASE)

        /** The album artist most of its songs name (a song's own first artist when it names none); "Various artists" if none does. */
        private fun albumArtistOf(list: List<Song>): String? {
            val names = list.mapNotNull { s -> s.tags?.albumArtist ?: s.artist?.split(featuring)?.first()?.trim()?.takeIf { it.isNotEmpty() } }
            if (names.isEmpty()) return null
            val (top, count) = names.groupBy { it.lowercase() }.values.map { it.first() to it.size }.maxBy { it.second }
            return if (count * 2 > list.size) top else "Various artists"
        }

        private val trackOrder = compareBy<Song> { it.tags?.disc ?: 0 }.thenBy { it.tags?.track ?: 0 }.thenBy(NaturalOrder) { it.file.name }
    }
}

/** A part of an artist's page: one of their albums, their songs without one, or the songs they're on in others' albums. */
data class ArtistSection(val key: String, val title: String, val album: Album?, val songs: List<Song>) {
    val appearsOn get() = key == ArtistSection.APPEARS_ON
    companion object { const val APPEARS_ON = "appears-on"; const val NO_ALBUM = "no-album" }
}

/**
 * An artist's songs by album: their own albums newest first ([oldestFirst]: the other way),
 * songs without an album, then "Appears on": their songs on albums that are someone else's.
 */
fun artistSections(artist: Artist, albums: List<Album>, oldestFirst: Boolean = false): List<ArtistSection> {
    val ids = artist.songs.map { it.id }.toSet()
    val theirs = albums.filter { a -> a.key.isNotEmpty() && a.songs.any { it.id in ids } }
    fun own(a: Album) = a.artist == null || a.artist.equals(artist.name, ignoreCase = true)
    val newest = compareByDescending<Album> { it.year }.thenByDescending { a -> a.songs.maxOf { it.file.createdAt } }.thenBy(NaturalOrder) { it.name }
    val order = if (oldestFirst) newest.reversed() else newest
    val sections = theirs.filter(::own).sortedWith(order).map { a -> ArtistSection(a.key, a.name, a, a.songs.filter { it.id in ids }) }.toMutableList()
    val placed = theirs.flatMap { it.songs }.map { it.id }.toSet()
    val loose = artist.songs.filter { it.id !in placed }.sortedWith(compareBy(NaturalOrder) { it.title })
    if (loose.isNotEmpty()) sections += ArtistSection(ArtistSection.NO_ALBUM, "Other songs", null, loose)
    val guest = theirs.filter { !own(it) }.sortedWith(order).flatMap { a -> a.songs.filter { it.id in ids } }
    if (guest.isNotEmpty()) sections += ArtistSection(ArtistSection.APPEARS_ON, "Appears on", null, guest)
    return sections
}

enum class LibrarySort(val label: String) {
    CUSTOM("Own order"), TRACK("Track number"), TITLE("Title"), ARTIST("Artist"), ALBUM("Album"), FILE("File name"),
    ADDED("Date added"), DURATION("Length"), NAME("Name"), YEAR("Year"), COUNT("Number of songs"), LIKED("Date liked"),
    ;
    /** Sorts that start newest (or biggest) first. */
    val descending get() = this == ADDED || this == COUNT || this == LIKED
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
        LibrarySort.LIKED -> list.sortedWith(measured<Song>({ it.likedRank }, s.reversed).then(title))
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
                // When its newest song came: an album added to comes up again.
                LibrarySort.ADDED -> measured<Album>({ a -> a.songs.maxOf { it.file.createdAt } }, s.reversed).then(name)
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
