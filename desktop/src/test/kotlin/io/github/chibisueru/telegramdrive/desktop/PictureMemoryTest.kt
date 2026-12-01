package io.github.chibisueru.telegramdrive.desktop

import io.github.chibisueru.telegramdrive.desktop.data.DriveFile
import io.github.chibisueru.telegramdrive.desktop.data.DriveIndex
import io.github.chibisueru.telegramdrive.desktop.media.MediaEngine
import kotlinx.serialization.json.Json
import org.bytedeco.ffmpeg.global.avutil.*
import org.bytedeco.ffmpeg.global.swscale.*
import org.bytedeco.ffmpeg.swscale.SwsFilter
import org.bytedeco.javacpp.BytePointer
import org.bytedeco.javacpp.DoublePointer
import org.bytedeco.javacpp.IntPointer
import org.bytedeco.javacpp.Pointer
import org.bytedeco.javacpp.PointerPointer
import org.junit.Assume.assumeTrue
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

class PictureMemoryTest {
    /** FFmpeg must not write past the end of a cover or video frame, whatever its size. */
    @Test fun `scaling stays inside the picture`() {
        val guard = 4096
        val bad = ArrayList<String>()
        val sizes = (1..130) + (290..310) + (497..515) + (595..610) + listOf(638, 640, 641, 700, 720, 800, 999, 1000, 1001, 1280, 1400, 1417, 1500, 1919)
        for (fmt in listOf(AV_PIX_FMT_YUVJ420P, AV_PIX_FMT_YUVJ422P, AV_PIX_FMT_YUVJ444P, AV_PIX_FMT_YUV420P, AV_PIX_FMT_NV12, AV_PIX_FMT_YUV420P10LE, AV_PIX_FMT_P010LE, AV_PIX_FMT_RGB24, AV_PIX_FMT_RGBA, AV_PIX_FMT_PAL8, AV_PIX_FMT_GRAY8))
            for (w in sizes) for (h in listOf(w, w + 1)) {
                val f = av_frame_alloc(); f.width(w); f.height(h); f.format(fmt)
                check(av_frame_get_buffer(f, 0) >= 0)
                for (dw in setOf(w, maxOf(1, w * 2 / 3), w + 30)) {
                    val dh = maxOf(1, h * dw / w)
                    val row = MediaEngine.paddedRowBytes(dw)
                    val size = row.toLong() * dh
                    val mem = BytePointer(size + guard)
                    Pointer.memset(mem.position(size), 0x5A, guard.toLong()); mem.position(0)
                    val sws = sws_getContext(w, h, fmt, dw, dh, AV_PIX_FMT_BGRA, SWS_BILINEAR, null as SwsFilter?, null as SwsFilter?, null as DoublePointer?)
                    if (sws != null) {
                        val dst = PointerPointer<BytePointer>(4L).also { p -> for (i in 1L until 4) p.put(i, null as Pointer?) }.put(0L, mem)
                        sws_scale(sws, f.data(), f.linesize(), 0, h, dst, IntPointer(row, 0, 0, 0))
                        sws_freeContext(sws)
                        val after = ByteArray(guard)
                        mem.position(size).get(after); mem.position(0)
                        if (after.any { it.toInt() != 0x5A }) bad += "$fmt ${w}x$h -> ${dw}x$dh"
                    }
                    mem.close()
                }
                av_frame_free(f)
            }
        assertEquals(emptyList(), bad)
    }

    /** The bitmaps really have the memory the test above allows for. */
    @Test fun `bitmaps have room behind the last row`() {
        for (w in listOf(1, 2, 300, 500, 600, 1000, 1919)) MediaEngine.scaleTarget(w, w).use { b ->
            assertEquals(w to w, b.width to b.height)
            assertEquals(MediaEngine.paddedRowBytes(w), b.rowBytes)
            assertEquals(w + 1, b.pixelRef!!.height)
            assertEquals(b.peekPixels()!!.addr % 4, 0)
        }
    }

    /** Changes are saved soon after they're made, though not by the thread that makes them. */
    @Test fun `index is saved in the background`() {
        assumeTrue("needs a throwaway profile (set by build.gradle.kts)", System.getProperty("tgdrive.home") != null)
        AppDirs.ensure()
        val c = AppContainer()
        c.drive.clearLocal()
        val id = "saved-${System.nanoTime()}"
        repeat(50) { c.drive.addFile(DriveFile("$id-$it", null, "x", "a/b", 1, 0, 1, "r")) }
        val file = File(AppDirs.data, "index.json")
        fun onDisk() = runCatching { Json { ignoreUnknownKeys = true }.decodeFromString<DriveIndex>(file.readText()).files.count { it.id.startsWith(id) } }.getOrDefault(0)
        val end = System.currentTimeMillis() + 5_000
        while (onDisk() < 50 && System.currentTimeMillis() < end) Thread.sleep(20)
        assertEquals(50, onDisk())
    }
}
