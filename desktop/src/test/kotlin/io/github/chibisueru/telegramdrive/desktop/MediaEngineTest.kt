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

    /** The box drawn around in the picture's subtitle: left, top, right, bottom as fractions, and how much of it is red. */
    private class Drawn(val left: Float, val top: Float, val right: Float, val bottom: Float, val filled: Float)

    private fun drawn(s: PlaybackState): Drawn? {
        val p = s.subtitle.singleOrNull() ?: return null
        val px = p.image!!.toPixelMap()
        var x0 = px.width; var y0 = px.height; var x1 = -1; var y1 = -1; var n = 0
        for (y in 0 until px.height) for (x in 0 until px.width) if (px[x, y].let { it.alpha > 0.9f && it.red > 0.9f && it.blue < 0.1f }) {
            x0 = minOf(x0, x); x1 = maxOf(x1, x); y0 = minOf(y0, y); y1 = maxOf(y1, y); n++
        }
        if (x1 < 0) return null
        fun fx(x: Int) = p.left + p.width * x / px.width
        fun fy(y: Int) = p.top + p.height * y / px.height
        return Drawn(fx(x0), fy(y0), fx(x1 + 1), fy(y1 + 1), n.toFloat() / ((x1 - x0 + 1) * (y1 - y0 + 1)))
    }

    private fun styled(name: String, block: (MediaEngine) -> Unit) {
        assumeTrue("samples not generated", File(dir, name).exists())
        assumeTrue("no libass", io.github.chibisueru.telegramdrive.desktop.media.AssSubtitles.create()?.also { it.close() } != null)
        val e = MediaEngine(url(name), withVideo = true)
        try { e.setVolume(0f); block(e) } finally { e.close() }
    }

    /** Styled subtitles come in the video's own font, at their place, and move. */
    @Test fun styledSubtitlesUseTheVideosFont() = styled("styled.mkv") { e ->
        // Not playing: the first frame's subtitle has to show all the same.
        val first = waitFor(e) { it.styledSubtitles && it.subtitle.isNotEmpty() }
        val d = assertNotNull(drawn(first), "subtitle on the first frame; error ${first.error}")
        assertTrue(d.filled > 0.97f, "every letter is a solid block in the video's font, filled ${d.filled}")
        assertEquals(100f / 640, d.left, 0.01f)
        assertTrue(d.top in 0.13f..0.2f, "top ${d.top}")
        // Drawn at the size it has on screen, at the same place.
        e.setDisplaySize(1920, 1080)
        val big = waitFor(e) { s -> s.subtitle.firstOrNull()?.let { it.image!!.width < it.width * 1921 && it.image!!.width > it.width * 1919 } == true }
        val bd = assertNotNull(drawn(big))
        assertEquals(d.left, bd.left, 0.01f); assertEquals(d.right, bd.right, 0.01f)
        // Moving: seek while paused, then play.
        e.seek(2_600)
        val a = assertNotNull(drawn(waitFor(e) { s -> drawn(s)?.let { it.top > 0.5f } == true }), "after seeking")
        e.play()
        val b = assertNotNull(drawn(waitFor(e) { s -> drawn(s)?.let { it.left > a.left + 0.2f } == true }))
        assertTrue(b.left > a.left + 0.2f, "moved from ${a.left} to ${b.left}")
        assertTrue(waitFor(e) { it.positionMs > 4_700 && it.subtitle.isEmpty() }.subtitle.isEmpty(), "gone after its time")
        // Back to what was already read once, then off and on again.
        e.seek(500)
        assertNotNull(drawn(waitFor(e) { s -> drawn(s)?.let { it.top < 0.3f } == true }), "after seeking back")
        val track = e.state.value.subtitleTrack
        e.selectSubtitleTrack(NO_SUBTITLES)
        Thread.sleep(400)
        assertTrue(e.state.value.subtitle.isEmpty(), "off")
        e.seek(300); e.selectSubtitleTrack(track)
        assertNotNull(drawn(waitFor(e) { drawn(it) != null }), "on again")
    }

    /** Without the font something else is used, until it's added (a font file next to the video). */
    @Test fun styledSubtitlesUseAddedFonts() = styled("styled-nofont.mkv") { e ->
        val d = assertNotNull(drawn(waitFor(e) { drawn(it) != null }))
        assertTrue(d.filled < 0.8f, "ordinary letters, filled ${d.filled}")
        e.addFont("blocks.ttf", javaClass.getResourceAsStream("/blocks.ttf")!!.readBytes())
        val f = drawn(waitFor(e) { s -> (drawn(s)?.filled ?: 0f) > 0.97f })
        assertTrue((f?.filled ?: 0f) > 0.97f, "in the added font, filled ${f?.filled}")
    }

    /** A styled subtitle file loaded next to the video. */
    @Test fun styledSubtitleFile() = styled("video.mp4") { e ->
        e.addFont("blocks.ttf", javaClass.getResourceAsStream("/blocks.ttf")!!.readBytes())
        waitFor(e) { it.frame != null }
        e.addSubtitleFile(File(dir, "styled.ass").absolutePath, "styled.ass")
        val d = assertNotNull(drawn(waitFor(e) { drawn(it) != null }))
        assertTrue(d.filled > 0.97f, "filled ${d.filled}")
    }
}
