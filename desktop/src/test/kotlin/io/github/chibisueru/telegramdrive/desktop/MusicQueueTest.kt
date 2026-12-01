package io.github.chibisueru.telegramdrive.desktop

import io.github.chibisueru.telegramdrive.desktop.data.DriveFile
import io.github.chibisueru.telegramdrive.shared.music.RepeatMode
import io.github.chibisueru.telegramdrive.shared.music.Song
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/** The queue: shuffling, repeat, adding and removing songs. (Nothing is heard: there's no Telegram.) */
class MusicQueueTest {
    @Test fun queue() {
        assumeTrue("needs a throwaway profile (set by build.gradle.kts)", System.getProperty("tgdrive.home") != null)
        AppDirs.ensure()
        val c = AppContainer()
        val ids = (1..30).map { "q$it" }
        ids.forEach { c.drive.addFile(DriveFile(it, null, "$it.mp3", "audio/mpeg", 1000, 0, 1, "r")) }
        val songs = ids.map { Song(track(it, "$it.mp3"), null) }
        val m = c.music
        fun queue() = m.state.value.queue.map { it.id }
        fun current() = m.state.value.current?.id
        try {
            m.playSongs(songs, songs[4], shuffle = false)
            assertEquals("q5", current()); assertEquals(ids, queue())
            // Shuffle keeps the song playing and plays every other one once; off again restores the order.
            m.toggleShuffle()
            assertEquals("q5", current()); assertEquals("q5", queue().first())
            assertEquals(ids.toSet(), queue().toSet()); assertNotEquals(ids, queue())
            m.playNext(listOf(songs[0]))
            assertEquals("q1", queue()[1])
            m.removeFromQueue(1)
            m.toggleShuffle()
            assertEquals("q5", current()); assertEquals(ids, queue())
            m.next(); assertEquals("q6", current())
            m.playNext(listOf(songs[19])); assertEquals("q20", queue()[6])
            m.next(); assertEquals("q20", current())
            m.addToQueue(listOf(songs[2])); assertEquals("q3", queue().last())
            m.removeFromQueue(0); assertEquals("q20", current())
            m.removeFromQueue(m.state.value.index); assertEquals("q7", current())
            m.cycleRepeat(); assertEquals(RepeatMode.ALL, m.state.value.repeat)
            m.playSongs(songs, null, shuffle = true)
            assertTrue(m.state.value.shuffle); assertEquals(ids.toSet(), queue().toSet()); assertEquals(0, m.state.value.index)
            // From the drive: in order.
            m.play(listOf(c.drive.file("q1")!!, c.drive.file("q2")!!), "q2")
            assertFalse(m.state.value.shuffle); assertEquals("q2", current())
            m.removeFromQueue(1); m.removeFromQueue(0)
            assertFalse(m.state.value.active)
            m.addToQueue(songs.take(2)); assertEquals("q1", current())
            // Undoing a stop: the same queue, in the order it had.
            m.playSongs(songs, songs[4], shuffle = true)
            val order = queue()
            m.stop(); assertFalse(m.state.value.active)
            m.resume(order.map { id -> songs.first { it.id == id } }, 0, 0, shuffle = true)
            assertEquals(order, queue()); assertEquals("q5", current()); assertTrue(m.state.value.shuffle)
            m.toggleShuffle(); assertEquals(ids, queue())
        } finally { m.stop() }
    }
}
