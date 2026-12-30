package io.github.chibisueru.telegramdrive.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import io.github.chibisueru.telegramdrive.desktop.data.DriveFile
import io.github.chibisueru.telegramdrive.desktop.data.SortMode
import io.github.chibisueru.telegramdrive.desktop.data.sortFiles
import io.github.chibisueru.telegramdrive.shared.NaturalOrder
import io.github.chibisueru.telegramdrive.shared.music.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Counts what is read, as each byte has to come from Telegram. */
class FileBytes(private val f: File) : ByteSource {
    var total = 0L
    override val size get() = f.length()
    override suspend fun read(offset: Long, length: Int): ByteArray = java.io.RandomAccessFile(f, "r").use { r ->
        r.seek(offset)
        val out = ByteArray(minOf(length.toLong(), size - offset).toInt())
        r.readFully(out)
        total += out.size
        out
    }
}

private fun ffmpeg(vararg args: String): Boolean = runCatching {
    ProcessBuilder(listOf("ffmpeg", "-nostdin", "-v", "error", "-y") + args).redirectErrorStream(true).start().let { p -> p.inputStream.readBytes().let { if (it.isNotEmpty()) println(String(it)) }; p.waitFor() == 0 }
}.getOrDefault(false)

class FakePlatform(tracks: List<TrackFile>, dirs: List<TrackFolder> = emptyList(), data: MusicData = MusicData(), val sources: Map<String, File> = emptyMap()) : MusicPlatform {
    override val files = MutableStateFlow(tracks)
    override val folders = MutableStateFlow(dirs)
    override val data = MutableStateFlow(data)
    var syncs = 0
    override fun change(sync: Boolean, change: (MusicData) -> MusicData) { data.update(change); if (sync) syncs++ }
    var volume: Float? = 0.7f
    var lastPlayed: List<String> = emptyList()
    override val control = object : MusicControl {
        override val now = MutableStateFlow(NowPlaying())
        override fun playSongs(songs: List<Song>, start: Song?, shuffle: Boolean) {
            lastPlayed = songs.map { it.id }
            now.value = NowPlaying(lastPlayed, songs.indexOf(start).coerceAtLeast(0), playing = true, durationMs = 200_000, positionMs = 60_000, shuffle = shuffle, volume = volume, title = (start ?: songs[0]).title)
        }
        override fun stop() { now.value = NowPlaying(volume = volume) }
        override fun resume(songs: List<Song>, index: Int, positionMs: Long, shuffle: Boolean) { now.value = NowPlaying(songs.map { it.id }, index, playing = true, positionMs = positionMs, shuffle = shuffle, volume = volume) }
        override fun togglePlay() {}
        override fun next() { now.update { it.copy(index = it.index + 1) } }
        override fun previous() { now.update { it.copy(index = it.index - 1) } }
        override fun seekTo(ms: Long) {}
        override fun skipTo(index: Int) {}
        override fun toggleShuffle() {}
        override fun cycleRepeat() {}
        override fun playNext(songs: List<Song>) {}
        override fun addToQueue(songs: List<Song>) {}
        override fun removeFromQueue(index: Int) {}
    }
    override val online = MutableStateFlow(true)
    override val networkAllowed = MutableStateFlow(true)
    var opened = ArrayList<String>()
    override suspend fun open(id: String): ByteSource { opened += id; return FileBytes(sources[id] ?: error("gone")) }
    override fun trash(id: String) = files.update { l -> l.filter { it.id != id } }
    override fun untrash(id: String) {}
    override fun decode(image: ByteArray): ImageBitmap? = runCatching { org.jetbrains.skia.Image.makeFromEncoded(image).toComposeImageBitmap() }.getOrNull()
    override fun shrink(image: ByteArray): ByteArray? = image
    override val dataDir: File = Files.createTempDirectory("music").toFile()
    override val cacheDir: File = dataDir
}

fun track(id: String, name: String, folder: String? = null, at: Long = 0, liked: Boolean = false) = TrackFile(id, folder, name, "audio/mpeg", 5_000_000, at, liked)

class MusicLibraryTest {
    private val samples = Files.createTempDirectory("tags").toFile()

    @Test fun `numbers sort by value`() {
        assertEquals(listOf("2", "13", "14", "130", "1300"), listOf("130", "14", "1300", "13", "2").sortedWith(NaturalOrder))
        assertEquals(listOf("01 a", "2 b", "Track 9", "track 10", "Track 100"), listOf("Track 100", "track 10", "2 b", "Track 9", "01 a").sortedWith(NaturalOrder))
        assertEquals(listOf("x99999999999999999998", "x99999999999999999999"), listOf("x99999999999999999999", "x99999999999999999998").sortedWith(NaturalOrder))
        val files = listOf("130.mp3", "14.mp3", "13.mp3").map { DriveFile(it, null, it, "audio/mpeg", 1, 0, 1, "r") }
        assertEquals(listOf("13.mp3", "14.mp3", "130.mp3"), sortFiles(files, SortMode.NAME).map { it.name })
        // A total order, or sorting may fail on large folders.
        val r = java.util.Random(1)
        val words = List(300) { (0 until 1 + r.nextInt(5)).map { "0019aAbB -"[r.nextInt(10)] }.joinToString("") }
        for (a in words) for (b in words) assertEquals(Integer.signum(NaturalOrder.compare(a, b)), -Integer.signum(NaturalOrder.compare(b, a)))
        repeat(200_000) {
            val (a, b, c) = List(3) { words[r.nextInt(words.size)] }
            if (NaturalOrder.compare(a, b) <= 0 && NaturalOrder.compare(b, c) <= 0) assertTrue(NaturalOrder.compare(a, c) <= 0, "$a|$b|$c")
        }
    }

    @Test fun `tags of every format`() = runBlocking {
        assumeTrue("needs ffmpeg", runCatching { ProcessBuilder("ffmpeg", "-version").start().also { it.inputStream.readBytes() }.waitFor() == 0 }.getOrDefault(false))
        val wav = File(samples, "in.wav").path
        val jpg = File(samples, "c.jpg").path
        ffmpeg("-f", "lavfi", "-i", "anoisesrc=d=20:r=44100", "-ac", "2", wav)
        ffmpeg("-f", "lavfi", "-i", "testsrc=s=600x600:d=1", "-frames:v", "1", jpg)
        val meta = listOf("title" to "Živá 日本", "artist" to "The Artist", "album" to "An Album", "album_artist" to "Band", "track" to "7/12", "disc" to "2", "date" to "2019", "genre" to "Rock")
            .flatMap { (k, v) -> listOf("-metadata", "$k=$v") }.toTypedArray()
        val pic = arrayOf("-i", jpg, "-map", "0:a", "-map", "1:v", "-c:v", "copy", "-disposition:v", "attached_pic")
        val made = mapOf(
            "v23.mp3" to arrayOf(*pic, "-id3v2_version", "3", "-b:a", "192k"), "v24.mp3" to arrayOf(*pic, "-id3v2_version", "4", "-q:a", "4"),
            "cbr.mp3" to arrayOf("-write_xing", "0", "-b:a", "128k"), "a.flac" to pic, "a.ogg" to arrayOf("-c:a", "libvorbis"), "a.opus" to arrayOf("-c:a", "libopus"),
            "a.m4a" to pic, "fast.m4a" to arrayOf(*pic, "-movflags", "+faststart"), "a.wav" to arrayOf(), "a.aiff" to arrayOf("-write_id3v2", "1"),
        )
        for ((name, args) in made) {
            val f = File(samples, name)
            assertTrue(ffmpeg("-i", wav, *args, *meta, f.path), "ffmpeg $name")
            val src = FileBytes(f)
            val t = TagReader.read(src)
            println("$name ${t.title} ${t.artist} ${t.album} ${t.albumArtist} ${t.track} ${t.disc} ${t.year} ${t.genre} ${t.durationMs} cover=${t.cover?.size} read ${src.total} of ${f.length()}")
            assertEquals("Živá 日本", t.title, name); assertEquals("The Artist", t.artist, name); assertEquals("An Album", t.album, name)
            assertTrue(t.durationMs in 19_700..20_300, "$name ${t.durationMs}")
            if (name != "a.wav") { assertEquals("Band", t.albumArtist, name); assertEquals(7, t.track, name); assertEquals(2019, t.year, name) }
            assertEquals("Rock", t.genre, name)
            if (args.contains("attached_pic")) assertTrue(File(jpg).readBytes().contentEquals(t.cover), "$name cover")
        }
    }

    @Test fun `broken files don't break anything`() = runBlocking {
        val r = java.util.Random(7)
        val heads = listOf("ID3\u0004\u0000\u0000", "fLaC", "OggS", "\u0000\u0000\u0000 ftyp", "RIFF1234WAVE", "FORM1234AIFF", "")
        repeat(3000) { n ->
            val f = File(samples, "bad")
            f.writeBytes(heads[n % heads.size].toByteArray(Charsets.ISO_8859_1) + ByteArray(r.nextInt(400)).also { r.nextBytes(it) })
            // Reading fails or finds nothing, but ends.
            withTimeout(5_000) { runCatching { TagReader.read(FileBytes(f)) }.exceptionOrNull()?.let { assertTrue(it is Exception, "$it") } }
        }
    }

    @Test fun `chosen folders include their subfolders`() {
        val dirs = listOf(TrackFolder("m", null, "Music"), TrackFolder("r", "m", "Rock"), TrackFolder("d", "r", "Deep"), TrackFolder("o", null, "Other"))
        val files = listOf(track("1", "a.mp3", "m"), track("2", "b.mp3", "d"), track("3", "c.mp3", "o"), track("4", "d.mp3"))
        fun ids(vararg f: String) = Library.build(files, dirs, MusicData(f.toList())).songs.map { it.id }
        assertEquals(listOf("1", "2"), ids("m"))
        assertEquals(listOf("2"), ids("r"))
        assertEquals(listOf("2", "3"), ids("d", "o"))
        assertEquals(listOf("1", "2", "3", "4"), ids(MusicData.ROOT))
        assertEquals(emptyList(), ids("gone"))
        assertEquals(listOf("1", "2"), Library.build(files, dirs, MusicData(listOf("m"))).songsUnder("m").map { it.id })
    }

    @Test fun `albums and sorting`() {
        val files = (1..4).map { track("$it", "$it.mp3", "f") }
        val tags = mapOf(
            "1" to SongTags("B", "X", "Mix", track = 2), "2" to SongTags("A", "Y", "Mix", track = 1),
            "3" to SongTags("C", "Y", "Solo", albumArtist = "Y", year = 2000),
        )
        val l = Library.build(files, listOf(TrackFolder("f", null, "F")), MusicData(listOf("f"), tags = tags))
        assertEquals(listOf("Mix", "Solo", "Unknown album"), sortAlbums(l.albums, SortChoice(LibrarySort.NAME)).map { it.name })
        assertEquals("Various artists", l.albums.first { it.name == "Mix" }.artist)
        assertEquals(listOf("2", "1"), l.albums.first { it.name == "Mix" }.songs.map { it.id })
        assertEquals(listOf("Solo", "Mix", "Unknown album"), sortAlbums(l.albums, SortChoice(LibrarySort.NAME, true)).map { it.name })
        val dated = Library.build(files.mapIndexed { i, f -> f.copy(createdAt = listOf(5L, 1L, 3L, 9L)[i]) }, listOf(TrackFolder("f", null, "F")), MusicData(listOf("f"), tags = tags))
        assertEquals(listOf("Mix", "Solo", "Unknown album"), sortAlbums(dated.albums, SortChoice(LibrarySort.ADDED, true)).map { it.name }) // newest song: 5, 3; unknown last
        assertEquals(listOf("Solo", "Mix", "Unknown album"), sortAlbums(dated.albums, SortChoice(LibrarySort.ADDED)).map { it.name })
        assertEquals(listOf("X", "Y", "Unknown artist"), sortArtists(l.artists, SortChoice(LibrarySort.NAME)).map { it.name })
        assertEquals(listOf("4", "A", "B", "C"), sortSongs(l.songs, SortChoice(LibrarySort.TITLE)).map { it.title })
    }

    @Test fun `an album holds together when its songs name different artists`() {
        val dirs = listOf(
            TrackFolder("f", null, "Box"), TrackFolder("a", null, "Album"), TrackFolder("d1", "a", "CD 1"), TrackFolder("d2", "a", "CD 2"),
            TrackFolder("p", null, "Phone"), TrackFolder("q", null, "PC"),
        )
        val files = listOf(
            track("1", "1.opus", "f"), track("2", "2.opus", "f"), track("3", "3.opus", "f"), track("4", "4.opus", "f"),
            track("5", "5.flac", "d1"), track("6", "6.flac", "d2"),
            track("7", "7.mp3", "p"), track("8", "8.mp3", "q"),
            track("9", "9.mp3", "p"), track("10", "10.mp3", "q"),
        )
        val tags = mapOf(
            // Album artists that differ per song, a featured artist and a song with none: one album.
            "1" to SongTags("A", "Arc", "Box", albumArtist = "Arc"), "2" to SongTags("B", "Arc", "Box", albumArtist = "Arc"),
            "3" to SongTags("C", "Release", "Box", albumArtist = "Release"), "4" to SongTags("D", "Arc, Singer", "Box"),
            // Discs in folders of their own.
            "5" to SongTags("E", "Band", "Discs"), "6" to SongTags("F", "Band feat. Guest", "Discs"),
            // The same album name in two folders: joined by the album artist…
            "7" to SongTags("G", "Duo", "Shared", albumArtist = "Duo"), "8" to SongTags("H", "Duo", "Shared", albumArtist = "duo"),
            // …and kept apart without one.
            "9" to SongTags("I", "Solo", "Greatest"), "10" to SongTags("J", "Other", "Greatest"),
        )
        val l = Library.build(files, dirs, MusicData(listOf(MusicData.ROOT), tags = tags))
        fun songs(name: String) = l.albums.filter { it.name == name }.map { a -> a.songs.map { it.id }.sorted() }
        assertEquals(listOf(listOf("1", "2", "3", "4")), songs("Box"))
        assertEquals("Arc", l.albums.first { it.name == "Box" }.artist)
        assertEquals(listOf(listOf("5", "6")), songs("Discs"))
        assertEquals("Band", l.albums.first { it.name == "Discs" }.artist)
        assertEquals(listOf(listOf("7", "8")), songs("Shared"))
        assertEquals(setOf(listOf("9"), listOf("10")), songs("Greatest").toSet())
    }

    @Test fun `a folder's cover picture goes to its songs`() {
        fun pic(id: String, name: String, folder: String, size: Long = 1000) = TrackFile(id, folder, name, "image/jpeg", size, 7, false)
        val plain = listOf(
            TrackFolder("a", null, "Album"), TrackFolder("d", "a", "CD 2"), TrackFolder("x", "a", "Extras"),
            TrackFolder("b", null, "Other"), TrackFolder("n", null, "None"), TrackFolder("c", null, "Empty"),
            TrackFolder("s", null, "Scanned"), TrackFolder("ss", "s", "Booklet"), TrackFolder("t", null, "Named"),
        )
        val covers = FolderCovers.pick(listOf(
            pic("c1", "Folder.JPG", "a"), pic("c2", "cover.jpg", "a"), pic("c3", "booklet.jpg", "a"),
            pic("c4", "front.png", "b"), pic("c5", "cover.jpg", "c", size = 0), pic("c6", "cover.txt", "c"),
            pic("s1", "02-YS2-BOOK01.jpg", "ss"), pic("s2", "07-YS2-BACK.jpg", "ss"), pic("s3", "01-YS2-FRONT.jpg", "ss"),
            pic("t1", "00-ost-front_back_cover.jpg", "t"), pic("t2", "00-ost-front_cover.jpg", "t"), pic("t3", "Frontrunner.jpg", "t"),
        ), plain)
        assertEquals(mapOf("a" to "c2", "b" to "c4", "s" to "s3", "t" to "t2"), covers.mapValues { it.value.id })
        val dirs = plain.map { it.copy(cover = covers[it.id]) }
        val files = listOf(track("1", "1.mp3", "a"), track("2", "2.mp3", "d"), track("3", "3.mp3", "x"), track("4", "4.mp3", "b"), track("5", "5.mp3", "n"))
        val l = Library.build(files, dirs, MusicData(listOf(MusicData.ROOT), tags = mapOf("5" to SongTags(cover = "inside"), "4" to SongTags(cover = "inside"))))
        assertEquals("c2", l.all["1"]!!.folderCover?.id)
        assertEquals("c2", l.all["2"]!!.folderCover?.id) // disc folder: the album's cover
        assertEquals(null, l.all["3"]!!.folderCover) // any other subfolder: its own
        assertEquals(FolderCovers.key(covers["b"]!!), l.all["4"]!!.coverKey) // the folder's picture wins over the one in the file
        assertEquals("inside", l.all["5"]!!.coverKey)
    }

    @Test fun `playlists and folders merge between devices`() {
        val p = Playlist("p", "P", 1, listOf("a"))
        val base = MusicData(listOf("x"), listOf(p))
        val here = base.copy(playlists = listOf(p.copy(songs = listOf("a", "b")), Playlist("n", "Here", 2)), tags = mapOf("1" to SongTags("t")))
        val there = base.copy(folders = listOf("x", "y"), playlists = listOf(p, Playlist("t", "There", 3)), tags = mapOf("2" to SongTags("u")))
        val m = MusicData.merge(base, here, there)
        assertEquals(setOf("x", "y"), m.folders.toSet())
        assertEquals(mapOf("p" to listOf("a", "b"), "n" to emptyList(), "t" to emptyList()), m.playlists.associate { it.id to it.songs })
        assertEquals(setOf("1", "2"), m.tags.keys)
        // Deleted there, untouched here: gone. And an older app, which posts no library, deletes nothing.
        assertEquals(emptyList(), MusicData.merge(base, base, base.copy(playlists = emptyList())).playlists)
        assertEquals(here, MusicData.merge(base, here, null))
        assertEquals(here, MusicData.adopt(here, null))
        // Hearts: both sides' changes count; a version that doesn't know them takes none away.
        val hearts = base.copy(liked = listOf("1", "2"))
        assertEquals(setOf("2", "3", "4"), MusicData.merge(hearts, hearts.copy(liked = listOf("2", "3")), hearts.copy(liked = listOf("1", "2", "4"))).liked!!.toSet())
        assertEquals(hearts, MusicData.merge(hearts, hearts, hearts.copy(liked = null)))
        assertEquals(hearts, MusicData.adopt(hearts, base))
        assertTrue(MusicData.lost(hearts, base)); assertTrue(!MusicData.lost(hearts, hearts)); assertTrue(!MusicData.lost(base, base))
    }

    @Test fun `scans by itself, only when the network allows it`() = runBlocking {
        val f = File(samples, "x.wav").apply { writeBytes(ByteArray(64)) }
        val tracks = (1..25).map { track("$it", "$it.mp3") }
        val p = FakePlatform(tracks, data = MusicData(listOf(MusicData.ROOT)), sources = (tracks.map { it.id } - "9").associateWith { f })
        p.networkAllowed.value = false
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val c = MusicCenter(scope, p)
        try {
            c.start()
            delay(500)
            assertTrue(p.opened.isEmpty())
            assertTrue(c.scan.value is ScanState.Waiting)
            p.networkAllowed.value = true
            withTimeout(5_000) { while (p.data.value.tags.size < 24 || c.scan.value != ScanState.Idle) delay(20) }
            assertEquals(25, p.opened.size, "each song read once")
            assertTrue(p.syncs in 1..2)
            // The button tries the one that failed again.
            delay(200)
            c.scanNow()
            withTimeout(5_000) { while (p.opened.size < 26) delay(20) }
            // New songs are scanned when they come.
            p.files.update { it + track("new", "new.mp3") }
            delay(800)
            assertTrue("new" in p.opened)
        } finally { scope.cancel() }
    }

    @Test fun `player colors are remembered`() = runBlocking {
        val p = FakePlatform(emptyList())
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val c = MusicCenter(scope, p)
            assertTrue(c.prefs.value.coverColors, "from the album art unless told otherwise")
            c.setSort("songs", SortChoice(LibrarySort.ADDED)); c.setCoverColors(false)
            delay(500)
            val again = MusicCenter(scope, p).prefs.value
            assertTrue(!again.coverColors); assertEquals(LibrarySort.ADDED, again.sorts["songs"]?.by)
        } finally { scope.cancel() }
    }

    @Test fun `liked songs go by when they got their heart`() = runBlocking {
        // "a" and "b" were liked before times were kept, "b" after "a"; the upload dates say otherwise.
        val files = listOf(track("a", "a.mp3", at = 30), track("b", "b.mp3", at = 20), track("c", "c.mp3", at = 10))
        val p = FakePlatform(files, data = MusicData(listOf(MusicData.ROOT), liked = listOf("a", "b"), tags = files.associate { it.id to SongTags(it.id.uppercase()) }))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val c = MusicCenter(scope, p)
        suspend fun byLiking() = delay(200).let { sortSongs(c.library.value.liked, SortChoice(LibrarySort.LIKED, reversed = true)).map { it.id } }
        try {
            c.start()
            assertEquals(listOf("b", "a"), byLiking(), "earlier likes keep their order")
            c.setLiked(c.library.value.all["c"]!!, true)
            assertEquals(listOf("c", "b", "a"), byLiking(), "a new like comes first, though its song is the oldest")
            assertTrue(p.data.value.likedAt.getValue("c") > 1_000_000_000_000, "with its time")
            // Liked again: back to the top.
            c.setLiked(c.library.value.all["a"]!!, false); c.setLiked(c.library.value.all["a"]!!, true)
            assertEquals(listOf("a", "c", "b"), byLiking())
            c.setLiked(c.library.value.all["c"]!!, false)
            assertTrue("c" !in p.data.value.likedAt, "an unliked song keeps no time")
        } finally { scope.cancel() }
        // Between devices: each side's times come along, the later one when both liked a song.
        val base = MusicData(liked = listOf("a"))
        val m = MusicData.merge(base, base.copy(liked = listOf("a", "b"), likedAt = mapOf("b" to 5, "x" to 1)),
            base.copy(liked = listOf("a", "c", "b"), likedAt = mapOf("c" to 7, "b" to 9)))
        assertEquals(mapOf("b" to 9L, "c" to 7L), m.likedAt)
    }

    @Test fun `picked songs go together`() = runBlocking {
        val files = (1..4).map { track("$it", "$it.mp3", at = it.toLong()) }
        val p = FakePlatform(files, data = MusicData(listOf(MusicData.ROOT), liked = listOf("1"), playlists = listOf(Playlist("p", "Mix", 1, listOf("2"))),
            tags = files.associate { it.id to SongTags("Song ${it.id}") }))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val c = MusicCenter(scope, p)
        try {
            c.start(); delay(200)
            fun songs(vararg ids: String) = ids.map { c.library.value.all.getValue(it) }
            c.setLiked(songs("2", "3"), true)
            assertEquals(listOf("1", "2", "3"), p.data.value.liked)
            c.setLiked(songs("1", "2"), false)
            assertEquals(listOf("3"), p.data.value.liked)
            assertEquals(setOf("3"), p.data.value.likedAt.keys)
            c.addToPlaylist(c.library.value.playlists.single(), songs("1", "2", "4"))
            assertEquals(listOf("2", "1", "4"), p.data.value.playlists.single().songs, "those already in it stay where they are")
            c.removeFromPlaylist("p", songs("2", "4"))
            assertEquals(listOf("1"), p.data.value.playlists.single().songs)
            c.playNext(songs("4", "3"))
            c.delete(songs("3", "4"))
            delay(200)
            assertEquals(listOf("1", "2"), c.library.value.songs.map { it.id }.sorted())
            assertTrue(p.control.now.value.queue.none { it == "3" || it == "4" }, "and they leave the queue")
        } finally { scope.cancel() }
    }

    @Test fun `hearts and favorites are separate`() = runBlocking {
        val p = FakePlatform(listOf(track("1", "1.mp3", liked = true), track("2", "2.mp3")), data = MusicData(listOf(MusicData.ROOT), tags = mapOf("1" to SongTags(), "2" to SongTags())))
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val c = MusicCenter(scope, p)
        suspend fun liked() = delay(200).let { c.library.value.liked.map { it.id }.toSet() }
        try {
            c.start()
            assertEquals(setOf("1"), liked(), "favorites from before")
            withTimeout(8_000) { while (p.data.value.liked == null) delay(50) }
            assertEquals(listOf("1"), p.data.value.liked)
            c.setLiked(c.library.value.all["2"]!!, true)
            c.setLiked(c.library.value.all["1"]!!, false)
            assertEquals(setOf("2"), liked())
            assertEquals(listOf(true, false), p.files.value.map { it.starred }, "favorites untouched")
            // A favorite more doesn't get a heart.
            p.files.update { l -> l.map { it.copy(starred = true) } }
            assertEquals(setOf("2"), liked())
        } finally { scope.cancel() }
    }
}
