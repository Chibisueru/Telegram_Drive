package io.github.chibisueru.telegramdrive.desktop

import androidx.compose.ui.graphics.toPixelMap
import io.github.chibisueru.telegramdrive.desktop.media.MediaEngine
import io.github.chibisueru.telegramdrive.desktop.media.NO_SUBTITLES
import io.github.chibisueru.telegramdrive.desktop.media.PlaybackState
import io.github.chibisueru.telegramdrive.desktop.media.RangeServer
import io.github.chibisueru.telegramdrive.desktop.media.RangeSource
import org.junit.AfterClass
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Plays real files through [MediaEngine] over HTTP with byte ranges, the way the app's stream
 * server serves Telegram files. Needs the samples made in build/media-samples (see the README)
 * and an audio device, so it is skipped elsewhere. Playback is muted.
 */
class MediaEngineTest {
    companion object {
        private val dir = File("build/media-samples")
        private var server: RangeServer? = null
        private val port get() = server!!.port

        /** The app's own HTTP range server, reading local files instead of Telegram. */
        @BeforeClass @JvmStatic fun start() {
            if (!dir.isDirectory) return
            server = RangeServer { path ->
                // "/slow/<bytes per second>/<name>" serves the file at that speed, like a slow download.
                val slow = Regex("""/slow/(\d+)/(.+)""").matchEntire(path)
                val bps = slow?.groupValues?.get(1)?.toLong() ?: 0L
                val f = File(dir, slow?.groupValues?.get(2) ?: path.trimStart('/'))
                if (!f.isFile) null else object : RangeSource {
                    val raf = RandomAccessFile(f, "r")
                    override val size = f.length()
                    override val contentType = "application/octet-stream"
                    override fun read(pos: Long, buf: ByteArray, max: Int): Int {
                        val n = if (bps > 0) minOf(max.toLong(), bps / 20).toInt() else max
                        if (bps > 0) Thread.sleep(n * 1000L / bps)
                        raf.seek(pos); return raf.read(buf, 0, n)
                    }
                    override fun close() = raf.close()
                }
            }
        }

        @AfterClass @JvmStatic fun stop() { server?.close() }
    }

    private fun url(name: String) = "http://127.0.0.1:$port/$name"

    private fun waitFor(e: MediaEngine, timeoutMs: Long = 8_000, cond: (PlaybackState) -> Boolean): PlaybackState {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val s = e.state.value
            if (cond(s) || s.error != null) return s
            Thread.sleep(50)
        }
        return e.state.value
    }

    private fun playMusic(name: String, expectTitle: String?, expectCover: Boolean) {
        assumeTrue("samples not generated", File(dir, name).exists())
        val e = MediaEngine(url(name), withVideo = false)
        try {
            e.setVolume(0f)
            e.play()
            val s = waitFor(e) { it.positionMs > 800 }
            assertNull(s.error, "$name: ${s.error}")
            assertTrue(s.positionMs > 800, "$name should be playing, position ${s.positionMs}")
            assertTrue(s.durationMs in 5_500..6_500, "$name duration ${s.durationMs}")
            if (expectTitle != null) assertEquals(expectTitle, s.title)
            if (expectCover) assertNotNull(waitFor(e) { it.cover != null }.cover, "$name cover art")
            // Seeking over HTTP ranges, then playing to the end.
            e.seek(4_500)
            val after = waitFor(e) { it.positionMs >= 4_600 }
            assertTrue(after.positionMs >= 4_600, "$name seek, position ${after.positionMs}, error ${after.error}")
            assertTrue(waitFor(e) { it.ended }.ended, "$name should reach the end")
        } finally {
            e.close()
        }
    }

    /** Seeking should be heard quickly (the output buffer is short and music seeks skip exact-frame decoding). */
    @Test fun seekIsQuick() {
        assumeTrue("samples not generated", File(dir, "tone.flac").exists())
        val e = MediaEngine(url("tone.flac"), withVideo = false)
        try {
            e.setVolume(0f)
            e.play()
            waitFor(e) { it.positionMs > 500 }
            val times = listOf(4_000L, 1_000L, 3_000L).map { target ->
                val t0 = System.currentTimeMillis()
                e.seek(target)
                // Playing from the new spot: the clock has moved past the target.
                waitFor(e) { !it.buffering && it.positionMs in (target + 50)..(target + 1_500) }
                System.currentTimeMillis() - t0
            }
            println("seek times: $times ms")
            assertTrue(times.all { it < 700 }, "seeks took $times ms")
        } finally {
            e.close()
        }
    }

    @Test fun mp3() = playMusic("tone.mp3", "Tone MP3", expectCover = true)
    @Test fun flac() = playMusic("tone.flac", "Tone FLAC", expectCover = true)
    @Test fun opus() = playMusic("tone.opus", "Tone Opus", expectCover = false)
    @Test fun vorbis() = playMusic("tone.ogg", "Tone Vorbis", expectCover = false)
    @Test fun aac() = playMusic("tone.m4a", "Tone AAC", expectCover = false)
    @Test fun wav() = playMusic("tone.wav", null, expectCover = false)

    private fun playVideo(name: String) {
        assumeTrue("samples not generated", File(dir, name).exists())
        val e = MediaEngine(url(name), withVideo = true)
        try {
            e.setVolume(0f)
            e.play()
            val s = waitFor(e) { it.frame != null && it.positionMs > 800 }
            assertNull(s.error, "$name: ${s.error}")
            assertNotNull(s.frame, "$name should show frames: error ${s.error}, buffering ${s.buffering}, pos ${s.positionMs}, playing ${s.playing}")
            assertEquals(640, s.videoWidth)
            assertEquals(360, s.videoHeight)
            // The picture really arrived (not an empty bitmap): the test pattern is colorful everywhere.
            val px = waitFor(e) { it.positionMs > 1_200 }.frame!!.toPixelMap()
            val lit = (1..9).count { i -> px[px.width * i / 10, px.height / 3].let { c -> c.red + c.green + c.blue > 0.3f } }
            assertTrue(lit >= 7, "$name: frame looks blank ($lit of 9 samples lit)")
            e.seek(4_000)
            val after = waitFor(e) { it.positionMs >= 4_200 }
            assertTrue(after.positionMs >= 4_200, "$name seek, position ${after.positionMs}, error ${after.error}")
        } finally {
            e.close()
        }
    }

    /** Audio tracks and subtitles: listed, switched while playing, and a subtitle file added. */
    @Test fun tracksAndSubtitles() {
        assumeTrue("samples not generated", File(dir, "tracks.mkv").exists())
        val e = MediaEngine(url("tracks.mkv"), withVideo = true)
        try {
            e.setVolume(0f)
            e.play()
            val s = waitFor(e) { it.subtitle.isNotEmpty() }
            assertNull(s.error)
            assertEquals(2, s.audioTracks.size, "audio tracks ${s.audioTracks}")
            assertTrue(s.audioTracks[1].label.contains("Commentary"), s.audioTracks[1].label)
            assertEquals(1, s.subtitleTracks.size, "subtitle tracks ${s.subtitleTracks}")
            assertEquals(s.subtitleTracks[0].id, s.subtitleTrack, "the default subtitle track is on")
            assertEquals("Hello first line", s.subtitle.first().text) // italics tags removed

            e.selectAudioTrack(s.audioTracks[1].id)
            val from = e.state.value.positionMs
            val switched = waitFor(e) { it.positionMs > from + 800 && !it.buffering }
            assertNull(switched.error)
            assertEquals(s.audioTracks[1].id, switched.audioTrack)
            assertTrue(switched.positionMs > from + 800, "keeps playing after switching audio, position ${switched.positionMs}")

            e.selectSubtitleTrack(NO_SUBTITLES)
            assertTrue(waitFor(e, 2_000) { it.subtitle.isEmpty() }.subtitle.isEmpty(), "subtitles off")
            e.seek(3_600)
            var loaded: Boolean? = null
            e.addSubtitleFile(File(dir, "subs.srt").absolutePath, "subs.srt") { loaded = it }
            val external = waitFor(e) { it.subtitle.any { p -> p.text == "Second line" } }
            assertEquals(true, loaded)
            assertEquals("Second line", external.subtitle.firstOrNull()?.text)
            assertTrue(external.subtitleTracks.any { it.label == "subs.srt" && it.id == external.subtitleTrack })
        } finally {
            e.close()
        }
    }

    /** Phones store portrait video as landscape pixels plus a rotation tag. */
    @Test fun rotation() {
        assumeTrue("samples not generated (needs ffmpeg 7+)", File(dir, "rotated.mp4").exists())
        val e = MediaEngine(url("rotated.mp4"), withVideo = true)
        try {
            e.setVolume(0f)
            e.play()
            val s = waitFor(e) { it.frame != null }
            assertNull(s.error)
            assertEquals(270, s.rotation) // tagged 90° counterclockwise = turn 270° clockwise
        } finally {
            e.close()
        }
    }

    /**
     * A download a bit slower than the video needs: playback stops to buffer now and then, and
     * plays at the full frame rate in between. (It used to carry on with the sound and drop every
     * late frame, leaving a black or frozen picture.)
     */
    @Test fun slowDownloadBuffersInsteadOfDroppingFrames() {
        val f = File(dir, "video.mp4")
        assumeTrue("samples not generated", f.exists())
        val bps = f.length() * 1000 / 6_000 * 85 / 100 // 85 % of the video's bitrate (6 s long)
        val e = MediaEngine("http://127.0.0.1:$port/slow/$bps/video.mp4", withVideo = true)
        val frames = java.util.concurrent.atomic.AtomicInteger()
        val watcher = Thread {
            var last: Any? = null
            while (!Thread.currentThread().isInterrupted) {
                val fr = e.state.value.frame
                if (fr != null && fr !== last) { last = fr; frames.incrementAndGet() }
                try { Thread.sleep(2) } catch (_: InterruptedException) { break }
            }
        }.apply { isDaemon = true; start() }
        try {
            e.setVolume(0f)
            e.play()
            Thread.sleep(8_000)
            val s = e.state.value
            assertNull(s.error)
            assertTrue(s.positionMs > 2_000, "should be playing, position ${s.positionMs}")
            val fps = frames.get() * 1000.0 / s.positionMs
            println("slow download: position ${s.positionMs} ms, ${frames.get()} frames, %.1f fps".format(fps))
            assertTrue(fps > 24, "frames should keep up with the sound (30 fps video): %.1f fps".format(fps))
        } finally {
            watcher.interrupt()
            e.close()
        }
    }

    @Test fun h264Mp4() = playVideo("video.mp4")
    @Test fun vp9WebM() = playVideo("video.webm")
    @Test fun matroska() = playVideo("video.mkv")
}
