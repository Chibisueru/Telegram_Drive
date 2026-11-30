package io.github.chibisueru.telegramdrive.desktop.media

import androidx.compose.ui.graphics.asComposeImageBitmap
import com.sun.jna.Callback
import com.sun.jna.Library
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import java.io.File

/** The parts of libass's C API used here (ass/ass.h). */
private interface LibassApi : Library {
    fun ass_library_init(): Pointer?
    fun ass_library_done(lib: Pointer)
    fun ass_set_extract_fonts(lib: Pointer, extract: Int)
    fun ass_set_message_cb(lib: Pointer, cb: MessageCallback, data: Pointer?)
    fun ass_add_font(lib: Pointer, name: String, data: ByteArray, size: Int)
    fun ass_renderer_init(lib: Pointer): Pointer?
    fun ass_renderer_done(renderer: Pointer)
    fun ass_set_frame_size(renderer: Pointer, w: Int, h: Int)
    fun ass_set_storage_size(renderer: Pointer, w: Int, h: Int)
    fun ass_set_cache_limits(renderer: Pointer, glyphs: Int, bitmapMb: Int)
    fun ass_set_fonts(renderer: Pointer, defaultFont: String?, defaultFamily: String?, provider: Int, config: String?, update: Int)
    fun ass_new_track(lib: Pointer): Pointer?
    fun ass_free_track(track: Pointer)
    fun ass_process_codec_private(track: Pointer, data: ByteArray, size: Int)
    fun ass_process_chunk(track: Pointer, data: ByteArray, size: Int, startMs: Long, durationMs: Long)
    fun ass_render_frame(renderer: Pointer, track: Pointer, nowMs: Long, change: IntByReference): Pointer?

    fun interface MessageCallback : Callback {
        fun message(level: Int, format: Pointer?, args: Pointer?, data: Pointer?)
    }
}

/**
 * Draws styled (ASS/SSA) subtitles with libass, the renderer mpv and VLC use: the video's own
 * fonts, colors, positions, karaoke and animation. One per player; calls may come from any thread.
 */
class AssSubtitles private constructor(private val api: LibassApi) {
    private val lock = Any()
    private var lib: Pointer? = api.ass_library_init() ?: error("libass didn't start")
    private var renderer: Pointer? = null
    private val tracks = java.util.concurrent.ConcurrentHashMap<Int, Pointer>()
    private var fontsChanged = true
    private var frameSize = 0 to 0

    init {
        api.ass_set_message_cb(lib!!, quiet, null)
        api.ass_set_extract_fonts(lib!!, 1) // fonts inside a subtitle file
    }

    fun addFont(name: String, data: ByteArray): Unit = synchronized(lock) {
        val l = lib ?: return
        api.ass_add_font(l, name, data, data.size)
        fontsChanged = true
    }

    /** Starts (or restarts) track [id] with the styles in [header]. */
    fun newTrack(id: Int, header: ByteArray): Unit = synchronized(lock) {
        val l = lib ?: return
        tracks.remove(id)?.let(api::ass_free_track)
        val t = api.ass_new_track(l) ?: return
        api.ass_process_codec_private(t, header, header.size)
        tracks[id] = t
        fontsChanged = true // the header may bring some
    }

    /** Never waits for a drawing in progress. */
    fun hasTrack(id: Int) = tracks.containsKey(id)

    /** Adds a line. Reading the same one again (after seeking back) does nothing: lines are numbered. */
    fun addLine(id: Int, data: ByteArray, startMs: Long, durationMs: Long): Unit = synchronized(lock) {
        tracks[id]?.let { api.ass_process_chunk(it, data, data.size, startMs, durationMs) }
    }

    /** A piece of the picture to draw over the video: premultiplied BGRA pixels. */
    class Drawing(val x: Int, val y: Int, val w: Int, val h: Int, val bgra: ByteArray)

    /** What [render] found: nothing new since the last call, or what to show now (null: nothing). */
    class Result(val changed: Boolean, val drawing: Drawing?)

    /** Track [id]'s subtitles at [timeMs], for a [w]×[h] picture of a video that is [videoW]×[videoH]. */
    fun render(id: Int, timeMs: Long, w: Int, h: Int, videoW: Int, videoH: Int): Result = synchronized(lock) {
        val l = lib ?: return Result(true, null)
        val track = tracks[id] ?: return Result(true, null)
        val r = renderer ?: (api.ass_renderer_init(l) ?: return Result(true, null)).also {
            renderer = it
            api.ass_set_cache_limits(it, 10_000, 128)
        }
        if (fontsChanged) {
            fontsChanged = false
            api.ass_set_fonts(r, null, "sans-serif", FONTS_AUTODETECT, null, 1)
        }
        if (frameSize != w to h) {
            frameSize = w to h
            api.ass_set_frame_size(r, w, h)
        }
        api.ass_set_storage_size(r, videoW, videoH)
        val change = IntByReference()
        val first = api.ass_render_frame(r, track, timeMs, change)
        if (change.value == 0) return Result(false, null)
        Result(true, first?.let { blend(it, w, h) })
    }

    /** Puts libass's pieces (one-color masks, bottom to top) together into one picture. */
    private fun blend(first: Pointer, frameW: Int, frameH: Int): Drawing? {
        var left = frameW; var top = frameH; var right = 0; var bottom = 0
        var p: Pointer? = first
        while (p != null) {
            val w = p.getInt(0); val h = p.getInt(4)
            val x = p.getInt(OFF_X); val y = p.getInt(OFF_Y)
            if (w > 0 && h > 0 && p.getInt(OFF_COLOR) and 0xFF != 0xFF) {
                left = minOf(left, x); top = minOf(top, y); right = maxOf(right, x + w); bottom = maxOf(bottom, y + h)
            }
            p = p.getPointer(OFF_NEXT)
        }
        left = left.coerceAtLeast(0); top = top.coerceAtLeast(0)
        right = right.coerceAtMost(frameW); bottom = bottom.coerceAtMost(frameH)
        val outW = right - left; val outH = bottom - top
        if (outW <= 0 || outH <= 0) return null
        val out = ByteArray(outW * outH * 4)
        p = first
        while (p != null) {
            val w = p.getInt(0); val h = p.getInt(4); val stride = p.getInt(8)
            val color = p.getInt(OFF_COLOR) // RRGGBBTT, T = transparency
            val opacity = 255 - (color and 0xFF)
            if (w > 0 && h > 0 && opacity > 0) {
                val cr = color ushr 24; val cg = (color shr 16) and 0xFF; val cb = (color shr 8) and 0xFF
                val mask = p.getPointer(OFF_BITMAP).getByteArray(0, stride * (h - 1) + w) // the last row may be short
                val dx = p.getInt(OFF_X) - left; val dy = p.getInt(OFF_Y) - top
                for (y in maxOf(0, -dy) until minOf(h, outH - dy)) {
                    var m = y * stride + maxOf(0, -dx)
                    var o = ((y + dy) * outW + maxOf(0, dx)) * 4
                    for (x in maxOf(0, -dx) until minOf(w, outW - dx)) {
                        val v = mask[m++].toInt() and 0xFF
                        if (v != 0) {
                            val a = (v * opacity + 127) / 255
                            val inv = 255 - a
                            out[o] = ((cb * a + (out[o].toInt() and 0xFF) * inv + 127) / 255).toByte()
                            out[o + 1] = ((cg * a + (out[o + 1].toInt() and 0xFF) * inv + 127) / 255).toByte()
                            out[o + 2] = ((cr * a + (out[o + 2].toInt() and 0xFF) * inv + 127) / 255).toByte()
                            out[o + 3] = (a + ((out[o + 3].toInt() and 0xFF) * inv + 127) / 255).toByte()
                        }
                        o += 4
                    }
                }
            }
            p = p.getPointer(OFF_NEXT)
        }
        return Drawing(left, top, outW, outH, out)
    }

    fun close(): Unit = synchronized(lock) {
        val l = lib ?: return
        lib = null
        tracks.values.forEach(api::ass_free_track)
        tracks.clear()
        renderer?.let(api::ass_renderer_done)
        renderer = null
        api.ass_library_done(l)
    }

    companion object {
        private const val FONTS_AUTODETECT = 1
        // Where ASS_Image's fields are (64-bit): int w, h, stride; uchar *bitmap; uint32 color; int dst_x, dst_y; ASS_Image *next.
        private const val OFF_BITMAP = 16L
        private const val OFF_COLOR = 24L
        private const val OFF_X = 28L
        private const val OFF_Y = 32L
        private const val OFF_NEXT = 40L
        /** libass logs to stderr by default. Kept here so it isn't garbage collected. */
        private val quiet = LibassApi.MessageCallback { _, _, _, _ -> }

        /** The bundled libass (see packaging/libass), or on Linux the installed one. Null if there's none. */
        private val api: LibassApi? by lazy {
            val bundled = System.getProperty("compose.application.resources.dir")
                ?.let { dir -> listOf("libass.so", "ass.dll", "libass.dylib").map { File(dir, it) }.firstOrNull(File::isFile) }
            val options = mapOf(Library.OPTION_STRING_ENCODING to "UTF-8")
            listOfNotNull(bundled?.absolutePath, "libass.so.9").firstNotNullOfOrNull { name ->
                try {
                    Native.load(name, LibassApi::class.java, options)
                } catch (e: Throwable) {
                    System.err.println("Can't load $name: ${e.message}")
                    null
                }
            }
        }

        /** Null when libass isn't available: subtitles show as plain text then. */
        fun create(): AssSubtitles? = runCatching { api?.let(::AssSubtitles) }.getOrNull()
    }
}

/** Turns [AssSubtitles.Drawing]s into pictures for the screen, reusing the memory of old ones. */
internal class SubtitleBitmaps {
    private class Retired(val bitmap: Bitmap, val at: Long)
    private val retired = ArrayDeque<Retired>()

    class Picture(val bitmap: Bitmap, val part: SubtitlePart)

    @Synchronized
    fun picture(d: AssSubtitles.Drawing, frameW: Int, frameH: Int): Picture {
        // Sizes in steps, so animated subtitles (a new picture every frame) can share bitmaps.
        val w = (d.w + STEP - 1) / STEP * STEP
        val h = (d.h + STEP - 1) / STEP * STEP
        val now = System.currentTimeMillis()
        val old = retired.firstOrNull { it.bitmap.width == w && it.bitmap.height == h && now - it.at > IN_USE_MS }
        if (old != null) retired.remove(old)
        val bmp = old?.bitmap ?: Bitmap().apply { allocPixels(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.PREMUL)) }
        val pix = bmp.peekPixels() ?: error("no pixels")
        val target = Pointer(pix.addr)
        target.clear(bmp.rowBytes.toLong() * h)
        for (y in 0 until d.h) target.write(bmp.rowBytes.toLong() * y, d.bgra, y * d.w * 4, d.w * 4)
        bmp.notifyPixelsChanged()
        return Picture(bmp, SubtitlePart(
            image = bmp.asComposeImageBitmap(),
            left = d.x.toFloat() / frameW, top = d.y.toFloat() / frameH,
            width = w.toFloat() / frameW, height = h.toFloat() / frameH,
        ))
    }

    /** [p] isn't on screen any more (or, drawn a moment ago, soon won't be). */
    @Synchronized
    fun retire(p: Picture) {
        retired.addLast(Retired(p.bitmap, System.currentTimeMillis()))
        while (retired.size > KEEP) retired.removeFirst() // freed by the garbage collector once nothing draws it
    }

    private companion object {
        const val STEP = 128
        const val KEEP = 12
        const val IN_USE_MS = 150
    }
}
