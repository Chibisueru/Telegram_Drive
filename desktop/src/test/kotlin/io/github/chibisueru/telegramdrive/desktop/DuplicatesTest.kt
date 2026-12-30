package io.github.chibisueru.telegramdrive.desktop

import io.github.chibisueru.telegramdrive.shared.music.DupeDecisions
import io.github.chibisueru.telegramdrive.shared.music.Duplicates
import io.github.chibisueru.telegramdrive.shared.music.Library
import io.github.chibisueru.telegramdrive.shared.music.MusicData
import io.github.chibisueru.telegramdrive.shared.music.Playlist
import io.github.chibisueru.telegramdrive.shared.music.SongTags
import io.github.chibisueru.telegramdrive.shared.music.TrackFile
import io.github.chibisueru.telegramdrive.shared.music.TrackFolder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DuplicatesTest {
    private val folders = listOf(TrackFolder("m", null, "Music"), TrackFolder("phone", "m", "Phone"), TrackFolder("pc", "m", "PC"),
        TrackFolder("pa", "phone", "Album"), TrackFolder("ca", "pc", "Album"))
    private fun file(id: String, folder: String, ext: String, size: Long) = TrackFile(id, folder, "$id.$ext", "audio/$ext", size, 0, false)
    private fun tags(title: String, ms: Long, artist: String = "Band", album: String = "Album", track: Int = 1) = SongTags(title, artist, album, track = track, durationMs = ms)

    /** An album twice: Opus on the phone side, FLAC on the PC side; and some look-alikes. */
    private val files = listOf(
        file("o1", "pa", "opus", 4_000_000), file("f1", "ca", "flac", 30_000_000),
        file("o2", "pa", "opus", 4_100_000), file("f2", "ca", "flac", 31_000_000),
        file("r1", "pa", "opus", 4_000_000), file("r2", "ca", "flac", 30_000_000),
        file("l1", "pa", "opus", 4_000_000), file("l2", "ca", "flac", 30_000_000),
        file("x1", "pa", "mp3", 5_000_000), file("x2", "ca", "mp3", 5_000_000),
    )
    private val data = MusicData(listOf("m"), tags = mapOf(
        "o1" to tags("Opening", 200_000, track = 1), "f1" to tags("Opening", 201_500, track = 1),
        "o2" to tags("Second", 180_000, "Band feat. Guest", track = 2), "f2" to tags("Second", 180_300, track = 2),
        // An edition word apart: only a possible duplicate.
        "r1" to tags("Third", 240_000, track = 3), "r2" to tags("Third (Remastered 2011)", 240_000, track = 3),
        // Live: another recording, never matched.
        "l1" to tags("Fourth", 220_000, track = 4), "l2" to tags("Fourth (Live)", 260_000, track = 4),
        // Same name, other length: possible.
        "x1" to tags("Fifth", 300_000, track = 5), "x2" to tags("Fifth", 100_000, track = 5),
    ))

    private fun lib(d: MusicData = data) = Library.build(files, folders, d)

    @Test fun `finds duplicates and possible ones`() {
        val groups = Duplicates.find(lib().all.values, DupeDecisions())
        val exact = groups.filter { it.exact }.map { it.ids }.toSet()
        val possible = groups.filter { !it.exact }.map { it.ids }.toSet()
        assertEquals(setOf(setOf("o1", "f1"), setOf("o2", "f2")), exact, "within 2 s, “feat.” left aside")
        assertEquals(setOf(setOf("r1", "r2"), setOf("x1", "x2")), possible, "“Remastered” only makes a possible one; “Live” none")
    }

    @Test fun `keeping all as one makes one song and folds the album`() {
        val merged = data.copy(dupes = DupeDecisions().merge(listOf("o1", "f1")).merge(listOf("o2", "f2")))
        val l = lib(merged)
        assertEquals(listOf("f1", "f2"), l.songs.filter { it.title in setOf("Opening", "Second") }.map { it.id }.sorted(), "the FLAC stands for each")
        assertEquals(listOf("o1"), l.all.getValue("f1").copies.map { it.id })
        assertEquals("f1", l.shown("o1")!!.id)
        // Only partly kept as one: both albums stay, whole.
        assertEquals(2, l.albums.count { it.name == "Album" })
        val all = merged.copy(dupes = listOf("r1" to "r2", "l1" to "l2", "x1" to "x2").fold(merged.dupes) { d, (a, b) -> d.merge(listOf(a, b)) })
        val folded = lib(all).albums.filter { it.name == "Album" }
        assertEquals(1, folded.size, "every song kept as one: one album")
        assertEquals(5, folded.single().songs.size)
        assertTrue(Duplicates.find(lib(all).all.values, all.dupes).isEmpty(), "and nothing left to look at")
    }

    @Test fun `likes and playlists count for every copy`() {
        val d = data.copy(liked = listOf("o1"), playlists = listOf(Playlist("p", "Mix", 0, listOf("o1", "f1", "x1"))), dupes = DupeDecisions().merge(listOf("o1", "f1")))
        val l = lib(d)
        assertTrue(l.all.getValue("f1").liked, "liked through its copy")
        assertEquals(listOf("f1"), l.liked.map { it.id }.filter { it in setOf("o1", "f1") })
        assertEquals(listOf("f1", "x1"), l.songsOf(l.playlists.single()).map { it.id }, "the copy in a playlist is the one song, once")
    }

    @Test fun `not duplicates stays until a new copy joins`() {
        val d = DupeDecisions().dismiss(listOf("o1", "f1"))
        assertTrue(Duplicates.find(lib().all.values, d).none { "o1" in it.ids })
        val third = files + file("o3", "pc", "mp3", 6_000_000)
        val l = Library.build(third, folders, data.copy(tags = data.tags + ("o3" to tags("Opening", 200_500))))
        assertEquals(setOf("o1", "f1", "o3"), Duplicates.find(l.all.values, d).single { "o1" in it.ids }.ids)
    }

    @Test fun `decisions merge between devices`() {
        val base = DupeDecisions().merge(listOf("a", "b"))
        val local = base.merge(listOf("c", "d"))
        val remote = base.unmerge(listOf("a", "b")).dismiss(listOf("e", "f"))
        val m = DupeDecisions.merge3(base, local, remote)
        assertEquals(listOf(listOf("c", "d")), m.merged, "one side's new one stays, the other side's undo too")
        assertEquals(listOf(listOf("e", "f")), m.notDupes)
        assertEquals(DupeDecisions(merged = listOf(listOf("c", "d"))), m.pruned(setOf("c", "d")))
        assertTrue(DupeDecisions(merged = listOf(listOf("a", "b"))).pruned(setOf("a")).isEmpty, "a group of one means nothing")
    }

    @Test fun `rules for many at once`() {
        val l = lib()
        val groups = Duplicates.find(l.all.values, DupeDecisions())
        val exact = groups.filter { it.exact }
        val under = { s: io.github.chibisueru.telegramdrive.shared.music.Song, f: String -> generateSequence(s.file.folderId) { l.folders[it]?.parentId }.any { it == f } }
        assertEquals(2, Duplicates.apply(Duplicates.Rule.LosslessPairs, exact, under).count { it.keepAll })
        val pc = Duplicates.apply(Duplicates.Rule.KeepIn("pc", "PC"), exact, under)
        assertEquals(setOf("o1", "o2"), pc.flatMap { it.trashed }.map { it.id }.toSet())
        assertEquals(setOf("f1", "f2"), Duplicates.apply(Duplicates.Rule.KeepSmallest, exact, under).flatMap { it.trashed }.map { it.id }.toSet())
        assertEquals(setOf("o1", "o2"), Duplicates.apply(Duplicates.Rule.KeepBest, exact, under).flatMap { it.trashed }.map { it.id }.toSet())
    }
}
