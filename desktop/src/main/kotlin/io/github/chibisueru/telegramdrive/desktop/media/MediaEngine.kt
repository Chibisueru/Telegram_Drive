package io.github.chibisueru.telegramdrive.desktop.media

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.bytedeco.ffmpeg.avcodec.AVCodec
import org.bytedeco.ffmpeg.avcodec.AVCodecContext
import org.bytedeco.ffmpeg.avcodec.AVPacket
import org.bytedeco.ffmpeg.avcodec.AVSubtitle
import org.bytedeco.ffmpeg.avformat.AVFormatContext
import org.bytedeco.ffmpeg.avformat.AVIOInterruptCB
import org.bytedeco.ffmpeg.avformat.AVStream
import org.bytedeco.ffmpeg.avutil.AVChannelLayout
import org.bytedeco.ffmpeg.avutil.AVDictionary
import org.bytedeco.ffmpeg.avutil.AVDictionaryEntry
import org.bytedeco.ffmpeg.avutil.AVFrame
import org.bytedeco.ffmpeg.global.avcodec.*
import org.bytedeco.ffmpeg.global.avformat.*
import org.bytedeco.ffmpeg.global.avutil.*
import org.bytedeco.ffmpeg.global.swresample.*
import org.bytedeco.ffmpeg.global.swscale.*
import org.bytedeco.ffmpeg.swresample.SwrContext
import org.bytedeco.ffmpeg.swscale.SwsContext
import org.bytedeco.ffmpeg.swscale.SwsFilter
import org.bytedeco.javacpp.BytePointer
import org.bytedeco.javacpp.DoublePointer
import org.bytedeco.javacpp.IntPointer
import org.bytedeco.javacpp.Pointer
import org.bytedeco.javacpp.PointerPointer
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.IRect
import org.jetbrains.skia.ImageInfo
import java.util.Locale
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import kotlin.math.roundToInt

/** An audio or subtitle track the viewer can pick. */
data class MediaTrack(val id: Int, val label: String)

/** One piece of the subtitle on screen: text, or a picture placed on the video (fractions of the frame). */
data class SubtitlePart(
    val text: String? = null,
    val image: ImageBitmap? = null,
    val left: Float = 0f, val top: Float = 0f, val width: Float = 0f, val height: Float = 0f,
)

/** What a player screen shows. */
data class PlaybackState(
    val playing: Boolean = false,
    val buffering: Boolean = true,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    /** The current video frame (video only). */
    val frame: ImageBitmap? = null,
    /** The picture's shape as it should be shown (pixel aspect applied, before [rotation]). */
    val videoWidth: Int = 0,
    val videoHeight: Int = 0,
    /** Clockwise degrees to turn the picture (phones record portrait video as rotated landscape). */
    val rotation: Int = 0,
    /** From the file's tags. */
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    /** Embedded cover art (music). */
    val cover: ImageBitmap? = null,
    val audioTracks: List<MediaTrack> = emptyList(),
    val audioTrack: Int = -1,
    val subtitleTracks: List<MediaTrack> = emptyList(),
    /** [NO_SUBTITLES] when they're off. */
    val subtitleTrack: Int = NO_SUBTITLES,
    val subtitle: List<SubtitlePart> = emptyList(),
    /** The subtitle on is a styled one, drawn with its own fonts (see [AssSubtitles]). */
    val styledSubtitles: Boolean = false,
    val ended: Boolean = false,
    val error: String? = null,
)

const val NO_SUBTITLES = -1

/**
 * Plays one video or audio file with FFmpeg, built like ffplay:
 *
 * - a **reader** thread pulls compressed packets from the file into per-stream queues, up to
 *   [MAX_AHEAD_US] ahead, so short gaps in Telegram's download don't interrupt playback;
 * - a **video decoder** turns packets into frames (scaled to at most the screen's size);
 * - an **audio** thread decodes the sound and plays it; its position is the clock;
 * - a **presenter** shows each frame when the clock reaches it.
 *
 * When a queue runs dry (the download is slower than the video), playback pauses with
 * [PlaybackState.buffering] until a few seconds are buffered, instead of carrying on with sound
 * and no picture. Audio and subtitle tracks can be switched while playing.
 */
class MediaEngine(
    private val url: String,
    private val withVideo: Boolean,
    private val onEnded: () -> Unit = {},
) {
    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state

    // ---- Shared state, guarded by [lock] ----
    private val lock = Object()
    /** Bumped on every seek: anything queued or decoded for an older generation is dropped. */
    private var gen = 0
    private var paused = false
    private var buffering = true
    /** Set after playback had to stop for data: wait for more before going on. */
    private var rebuffer = false
    private var ended = false
    private var eof = false
    /** Each stream's last packet handed on (µs), so a read that broke off can carry on after it. */
    private val lastPushedUs = HashMap<Int, Long>()
    /** Reads that broke off before the end and were picked up again, in a row. */
    private var resumes = 0
    /** Just after picking a read up again: per stream, packets up to here were handed on already. */
    private val skipUpTo = HashMap<Int, Long>()
    private var seekRequestUs = -1L
    private var pendingAudio: Int? = null
    private var pendingSubtitle: Int? = null
    /** Where the last seek went: decoders drop what comes before it. */
    private var startUs = 0L
    private val audioPackets = PacketQueue()
    private val videoPackets = PacketQueue()
    private val frames = ArrayDeque<VideoFrame>()
    private var frameCap = 8
    private var videoDrained = false
    private var audioDone = false
    private var cues = ArrayList<Cue>()
    private var externalCues: List<Cue> = emptyList()
    /** Styled subtitles. Stays null until the first one, or when libass isn't available. */
    @Volatile private var ass: AssSubtitles? = null
    private var assTried = false
    private val fonts = ArrayList<Pair<String, ByteArray>>() // seen before [ass] was needed
    private val subBitmaps = SubtitleBitmaps()
    /** The frame on screen: gets its subtitle later if that wasn't ready in time. */
    private var shownFrame: VideoFrame? = null
    /** Bumped when subtitles drawn so far are out of date (other track, size or fonts). */
    private var subsGen = 0
    /** The size the picture has on screen, in pixels: subtitles are drawn at it, to be sharp. */
    private var displaySize = 0 to 0
    /** The video's own size, before any pixel aspect. */
    @Volatile private var storedSize = 0 to 0
    /** The loaded subtitle file is a styled one. */
    private var externalStyled = false
    private val replaced = ArrayDeque<StyledSubtitle>()
    private val freeBitmaps = ArrayDeque<Bitmap>()
    private val shownBitmaps = ArrayDeque<Bitmap>()

    @Volatile private var closed = false
    @Volatile private var volume = 1f
    @Volatile private var hasAudio = false
    @Volatile private var hasVideo = false
    @Volatile private var audioIndex = -1
    @Volatile private var subtitleIndex = NO_SUBTITLES
    @Volatile private var out: AudioOut? = null
    // Audio clock: the line's frame counter, anchored at the first sample written after a flush.
    @Volatile private var audioClockValid = false
    @Volatile private var audioBaseUs = 0L
    @Volatile private var audioFramesAtBase = 0L
    private val wall = WallClock()

    private var fmt: AVFormatContext? = null
    private val streams = ArrayList<AVStream>()
    private var startTimeUs = 0L
    private var videoIndex = -1
    private val interrupt = object : AVIOInterruptCB.Callback_Pointer() {
        override fun call(p: Pointer?): Int = if (closed) 1 else 0
    }
    private val threads = ArrayList<Thread>()

    init {
        threads += Thread({ readLoop() }, "media-reader").apply { isDaemon = true; start() }
    }

    fun play() {
        synchronized(lock) { paused = false; syncWall(); lock.notifyAll() }
        _state.update { it.copy(playing = true) }
    }

    fun pause() {
        synchronized(lock) { paused = true; syncWall(); lock.notifyAll() }
        _state.update { it.copy(playing = false) }
    }

    fun toggle() {
        val s = _state.value
        if (s.ended) { seek(0); play() } else if (s.playing) pause() else play()
    }

    fun seek(ms: Long) {
        synchronized(lock) {
            seekRequestUs = ms.coerceAtLeast(0) * 1000
            ended = false
            lock.notifyAll()
        }
        out?.flush() // lets the audio thread out of a blocking write at once
        _state.update { it.copy(positionMs = ms.coerceAtLeast(0), ended = false, buffering = true) }
    }

    /** Applied to the samples as they're decoded: heard within ~0.15 s for music. */
    /** 0 to 1, and up to [MAX_VOLUME] to boost quiet files (soft-limited so loud parts don't crackle). */
    fun setVolume(v: Float) { volume = v.coerceIn(0f, MAX_VOLUME) }

    /** Switches the audio track (a stream id from [PlaybackState.audioTracks]). */
    fun selectAudioTrack(id: Int) {
        if (id == audioIndex) return
        synchronized(lock) {
            pendingAudio = id
            seekRequestUs = clockUs().coerceAtLeast(0) // re-read from here with the new track
            lock.notifyAll()
        }
        out?.flush()
        _state.update { it.copy(audioTrack = id) }
    }

    /**
     * Shows the subtitle track [id] ([NO_SUBTITLES] for none). Embedded tracks re-read from the
     * current position so lines that were already passed in the buffer aren't missed.
     */
    fun selectSubtitleTrack(id: Int) {
        val external = id >= EXTERNAL_BASE
        synchronized(lock) {
            if (id == NO_SUBTITLES || external) {
                cues = ArrayList()
                pendingSubtitle = id
            } else {
                pendingSubtitle = id
                seekRequestUs = clockUs().coerceAtLeast(0)
                out?.flush()
            }
            lock.notifyAll()
        }
        _state.update { it.copy(subtitleTrack = id, subtitle = emptyList()) }
    }

    /**
     * Loads a subtitle file (SRT, ASS/SSA, WebVTT…) from disk, adds it to the tracks as [label]
     * and shows it. Runs FFmpeg on the file in the background; [onResult] says if it worked.
     */
    fun addSubtitleFile(path: String, label: String, onResult: (Boolean) -> Unit = {}) {
        Thread({
            synchronized(lock) { externalStyled = false }
            val loaded = runCatching { readSubtitleFile(path) }.getOrNull()?.takeIf { it.isNotEmpty() }
            onResult(loaded != null)
            if (loaded == null || closed) return@Thread
            synchronized(lock) { externalCues = loaded }
            val id = EXTERNAL_BASE
            _state.update { s ->
                s.copy(subtitleTracks = s.subtitleTracks.filter { it.id < EXTERNAL_BASE } + MediaTrack(id, label))
            }
            selectSubtitleTrack(id)
        }, "subtitle-file").apply { isDaemon = true; start() }
    }

    fun close() {
        closed = true
        synchronized(lock) { lock.notifyAll() }
        runCatching { out?.flush() }
    }

    // ---- Clock ----

    private fun clockUs(): Long {
        val o = out
        return if (o != null && audioClockValid && !audioDone) audioBaseUs + (o.position - audioFramesAtBase) * 1_000_000L / SAMPLE_RATE
        else wall.now()
    }

    /** The wall clock runs whenever the sound isn't the clock and playback is going. Call under [lock]. */
    private fun syncWall() {
        val run = !paused && !buffering && !ended && (!hasAudio || audioDone)
        if (run) wall.resume() else wall.pause()
    }

    /** A font for styled subtitles, besides the video's own and the installed ones. */
    fun addFont(name: String, data: ByteArray) {
        synchronized(lock) { ass ?: fonts.add(name to data) }
        ass?.let { it.addFont(name, data); redrawSubtitles() }
    }

    /** Tells the engine how large the picture is on screen. */
    fun setDisplaySize(w: Int, h: Int) {
        synchronized(lock) {
            if (w <= 0 || h <= 0 || displaySize == w to h) return
            displaySize = w to h
        }
        redrawSubtitles()
    }

    private fun redrawSubtitles() = synchronized(lock) { subsGen++; lock.notifyAll() }

    // ---- Reader ----

    private fun readLoop() {
        av_log_set_level(AV_LOG_ERROR)
        val f = avformat_alloc_context()
        fmt = f
        val pkt = av_packet_alloc()
        var subCtx: AVCodecContext? = null
        try {
            f.interrupt_callback().callback(interrupt)
            val opts = AVDictionary(null)
            av_dict_set(opts, "rw_timeout", "60000000", 0) // µs: Telegram may need a moment for a new position
            val opened = avformat_open_input(f, url, null, opts)
            av_dict_free(opts)
            if (opened < 0) throw IllegalStateException("can't open (${errorText(opened)})")
            if (avformat_find_stream_info(f, null as PointerPointer<*>?) < 0) throw IllegalStateException("can't read the file's streams")
            startTimeUs = f.start_time().takeIf { it != AV_NOPTS_VALUE } ?: 0L
            for (i in 0 until f.nb_streams()) streams += f.streams(i)
            setUpStreams(f)
            subCtx = subtitleIndex.takeIf { it >= 0 }?.let { openDecoder(streams[it], 1) }
            if (hasVideo) {
                readAttachedFonts()
                startStyledTrack(subtitleIndex)
            }

            if (hasAudio) threads += Thread({ audioLoop() }, "media-audio").apply { isDaemon = true; start() }
            if (hasVideo) {
                threads += Thread({ videoDecodeLoop() }, "media-video").apply { isDaemon = true; start() }
                threads += Thread({ presentLoop() }, "media-present").apply { isDaemon = true; start() }
                threads += Thread({ subtitleLoop() }, "media-subtitles").apply { isDaemon = true; start() }
            } else if (!hasAudio) throw IllegalStateException("no sound or picture in this file")

            while (!closed) {
                var seekUs = -1L
                var newAudio: Int? = null
                var newSub: Int? = null
                synchronized(lock) {
                    while (!closed && seekRequestUs < 0 && pendingSubtitle == null && (eof || queuesFull())) lock.wait(50)
                    seekUs = seekRequestUs; seekRequestUs = -1
                    newAudio = pendingAudio; pendingAudio = null
                    newSub = pendingSubtitle; pendingSubtitle = null
                }
                if (closed) break
                newAudio?.let { id ->
                    streams.getOrNull(audioIndex)?.discard(AVDISCARD_ALL)
                    streams[id].discard(AVDISCARD_DEFAULT)
                    audioIndex = id
                }
                newSub?.let { id ->
                    streams.getOrNull(subtitleIndex)?.discard(AVDISCARD_ALL)
                    subCtx?.let { avcodec_free_context(it) }
                    subCtx = null
                    subtitleIndex = id
                    if (id in streams.indices) {
                        streams[id].discard(AVDISCARD_DEFAULT)
                        subCtx = openDecoder(streams[id], 1)
                        startStyledTrack(id)
                    }
                    redrawSubtitles()
                }
                if (seekUs >= 0) {
                    av_seek_frame(f, -1, seekUs + startTimeUs, AVSEEK_FLAG_BACKWARD)
                    subCtx?.let { avcodec_flush_buffers(it) }
                    synchronized(lock) {
                        gen++
                        audioPackets.clear(); videoPackets.clear()
                        frames.forEach { recycle(it.bitmap) }; frames.clear()
                        cues = ArrayList()
                        eof = false; ended = false; videoDrained = false; audioDone = false
                        lastPushedUs.clear(); skipUpTo.clear(); resumes = 0
                        startUs = seekUs
                        buffering = true; rebuffer = false
                        audioClockValid = false
                        wall.set(seekUs)
                        syncWall()
                        lock.notifyAll()
                    }
                    continue
                }
                val r = av_read_frame(f, pkt)
                if (r < 0) {
                    if (closed) break
                    // The stream broke off well before the end (a dropped connection reads like the
                    // end of the file): go back to where it stopped and carry on, rather than ending
                    // the track early. Packets already handed on are skipped (see [push]).
                    val durationUs = f.duration().takeIf { it != AV_NOPTS_VALUE } ?: 0L
                    val readUs = lastPushedUs.values.maxOrNull() ?: -1L
                    if (!eof && durationUs > 0 && readUs >= 0 && readUs < durationUs - 2_000_000 && resumes < 5) {
                        resumes++
                        Thread.sleep(400L * resumes)
                        if (closed) break
                        skipUpTo.clear(); skipUpTo.putAll(lastPushedUs)
                        av_seek_frame(f, -1, readUs + startTimeUs, AVSEEK_FLAG_BACKWARD)
                        continue
                    }
                    // End of the file: play out what's buffered.
                    synchronized(lock) { eof = true; lock.notifyAll() }
                    continue
                }
                resumes = 0
                val si = pkt.stream_index()
                when {
                    si == videoIndex && hasVideo -> push(videoPackets, pkt, si)
                    si == audioIndex && hasAudio -> push(audioPackets, pkt, si)
                    si == subtitleIndex && subCtx != null -> {
                        addStyledLine(si, pkt, streams[si], startTimeUs)
                        decodeSubtitle(subCtx!!, pkt, streams[si], toExternal = null)
                        av_packet_unref(pkt)
                    }
                    else -> av_packet_unref(pkt)
                }
            }
        } catch (_: InterruptedException) {
        } catch (e: Throwable) {
            // Includes native-library errors, so the player shows a message instead of freezing.
            if (!closed) _state.update { it.copy(error = e.message ?: e.javaClass.simpleName, buffering = false, playing = false) }
        } finally {
            closed = true
            synchronized(lock) { lock.notifyAll() }
            runCatching { out?.flush() }
            threads.filter { it !== Thread.currentThread() }.forEach { runCatching { it.join(2_000) } }
            synchronized(lock) {
                audioPackets.clear(); videoPackets.clear()
                frames.forEach { it.bitmap.close() }; frames.clear()
                freeBitmaps.forEach { it.close() }; freeBitmaps.clear()
            }
            synchronized(lock) { ass.also { ass = null } }?.close()
            subCtx?.let { avcodec_free_context(it) }
            av_packet_free(pkt)
            avformat_close_input(f)
        }
    }

    private fun push(q: PacketQueue, pkt: AVPacket, si: Int) {
        val p = av_packet_alloc()
        av_packet_move_ref(p, pkt)
        val ts = p.pts().takeIf { it != AV_NOPTS_VALUE } ?: p.dts()
        val us = if (ts == AV_NOPTS_VALUE) -1 else toUs(ts, streams[si]) - startTimeUs
        // After picking a broken-off read up again: what was already handed on isn't played twice.
        skipUpTo[si]?.let { upTo ->
            if (us in 0..upTo) { av_packet_free(p); return }
            skipUpTo.remove(si)
        }
        if (us >= 0 && us > (lastPushedUs[si] ?: -1L)) lastPushedUs[si] = us
        synchronized(lock) { q.add(p, us); lock.notifyAll() }
    }

    /** True when the reader should wait: each stream has plenty queued, or memory says stop. Under [lock]. */
    private fun queuesFull(): Boolean {
        if (audioPackets.bytes + videoPackets.bytes > MAX_BYTES) return true
        val a = !hasAudio || audioPackets.durationUs(startUs) >= MAX_AHEAD_US
        val v = !hasVideo || videoPackets.durationUs(startUs) >= MAX_AHEAD_US
        return a && v
    }

    private fun setUpStreams(f: AVFormatContext) {
        var video = -1
        val audio = ArrayList<MediaTrack>()
        val subs = ArrayList<MediaTrack>()
        var defaultSub = NO_SUBTITLES
        var coverStream: AVStream? = null
        streams.forEachIndexed { i, st ->
            st.discard(AVDISCARD_ALL)
            val par = st.codecpar()
            val attachedPic = st.disposition() and AV_DISPOSITION_ATTACHED_PIC != 0
            when (par.codec_type()) {
                AVMEDIA_TYPE_VIDEO -> if (attachedPic) { if (coverStream == null) coverStream = st }
                    else if (withVideo && avcodec_find_decoder(par.codec_id()) != null &&
                        (video < 0 || (st.disposition() and AV_DISPOSITION_DEFAULT != 0 && streams[video].disposition() and AV_DISPOSITION_DEFAULT == 0))) video = i
                AVMEDIA_TYPE_AUDIO -> if (avcodec_find_decoder(par.codec_id()) != null) audio += MediaTrack(i, trackLabel(st, audio.size + 1, isAudio = true))
                AVMEDIA_TYPE_SUBTITLE -> if (avcodec_find_decoder(par.codec_id()) != null) {
                    subs += MediaTrack(i, trackLabel(st, subs.size + 1, isAudio = false))
                    if (defaultSub < 0 && st.disposition() and (AV_DISPOSITION_DEFAULT or AV_DISPOSITION_FORCED) != 0) defaultSub = i
                }
            }
        }
        videoIndex = video
        val bestAudio = av_find_best_stream(f, AVMEDIA_TYPE_AUDIO, -1, video, null as AVCodec?, 0)
        audioIndex = bestAudio.takeIf { b -> audio.any { it.id == b } } ?: audio.firstOrNull()?.id ?: -1
        subtitleIndex = if (video >= 0) defaultSub else NO_SUBTITLES
        hasAudio = audioIndex >= 0
        hasVideo = video >= 0
        listOf(videoIndex, audioIndex, subtitleIndex).filter { it >= 0 }.forEach { streams[it].discard(AVDISCARD_DEFAULT) }

        // Tags can sit on the file (MP3, MP4, FLAC) or on the audio stream (Ogg: Opus, Vorbis).
        fun tag(key: String): String? = listOfNotNull(streams.getOrNull(audioIndex)?.metadata(), f.metadata())
            .firstNotNullOfOrNull { d -> av_dict_get(d, key, null as AVDictionaryEntry?, 0)?.value()?.string?.takeIf(String::isNotBlank) }
        var w = 0; var h = 0; var rotation = 0
        if (video >= 0) {
            val par = streams[video].codecpar()
            val sar = par.sample_aspect_ratio()
            w = if (sar.num() > 0 && sar.den() > 0) (par.width() * sar.num().toDouble() / sar.den()).roundToInt() else par.width()
            h = par.height()
            storedSize = par.width() to par.height()
            val matrix = av_packet_side_data_get(par.coded_side_data(), par.nb_coded_side_data(), AV_PKT_DATA_DISPLAYMATRIX)
            if (matrix != null && !matrix.isNull && matrix.data() != null) {
                val deg = av_display_rotation_get(IntPointer(matrix.data()))
                if (!deg.isNaN()) rotation = (((-deg / 90).roundToInt() * 90) % 360 + 360) % 360
            }
        }
        val cover = if (!withVideo) coverStream?.let { runCatching { decodeCover(it) }.getOrNull() } else null
        _state.update {
            it.copy(
                durationMs = (f.duration().takeIf { d -> d != AV_NOPTS_VALUE } ?: 0L).coerceAtLeast(0) / 1000,
                title = tag("title"),
                artist = tag("artist") ?: tag("album_artist"),
                album = tag("album"),
                cover = cover,
                videoWidth = w, videoHeight = h, rotation = rotation,
                audioTracks = audio, audioTrack = audioIndex,
                subtitleTracks = subs, subtitleTrack = subtitleIndex,
                playing = !paused,
            )
        }
    }

    private fun trackLabel(st: AVStream, n: Int, isAudio: Boolean): String {
        val meta = st.metadata()
        fun tag(k: String) = av_dict_get(meta, k, null as AVDictionaryEntry?, 0)?.value()?.string?.trim()?.takeIf(String::isNotBlank)
        val language = tag("language")?.lowercase()?.takeIf { it != "und" }?.let { code ->
            Locale.of(iso3to2[code] ?: code).getDisplayLanguage(Locale.getDefault()).takeIf { it.isNotBlank() && it != code } ?: code
        }
        val title = tag("title") ?: tag("handler_name")?.takeUnless { it.contains("Handler", ignoreCase = true) }
        val par = st.codecpar()
        val extra = buildList {
            add(avcodec_get_name(par.codec_id()).string.uppercase().replace("_", " "))
            if (isAudio) when (val ch = par.ch_layout().nb_channels()) {
                1 -> add("mono"); 2 -> add("stereo"); 6 -> add("5.1"); 8 -> add("7.1"); else -> if (ch > 0) add("$ch ch")
            }
            if (st.disposition() and AV_DISPOSITION_FORCED != 0) add("forced")
            if (st.disposition() and AV_DISPOSITION_HEARING_IMPAIRED != 0) add("SDH")
        }.joinToString(" · ")
        val name = listOfNotNull(language, title?.takeIf { it != language }).joinToString(" – ").ifBlank { "Track $n" }
        return "$name ($extra)"
    }

    // ---- Audio ----

    private fun audioLoop() {
        val o: AudioOut = openAudioOut()
        out = o
        var ctx: AVCodecContext? = null
        var ctxStream = -1
        val frame = av_frame_alloc()
        var swr: SwrContext? = null
        var swrKey = ""
        var outBuf = BytePointer(0L)
        val outPtrs = PointerPointer<BytePointer>(1L)
        var bytes = ByteArray(0)
        var myGen = -1
        var drainSent = false
        var lastPublish = 0L
        try {
            while (!closed) {
                var pkt: AVPacket? = null
                var drain = false
                var finish = false
                var flush = false
                var notifyEnd = false
                synchronized(lock) {
                    while (!closed) {
                        if (gen != myGen) {
                            myGen = gen; flush = true; drainSent = false
                            o.flush()
                        }
                        updateBuffering()
                        if (paused || buffering || ended) {
                            if (o.isRunning) o.stop()
                            lock.wait(20)
                            continue
                        }
                        audioPackets.poll()?.let { pkt = it; return@synchronized }
                        if (eof && !drainSent) { drain = true; drainSent = true; return@synchronized }
                        if (eof && drainSent && !audioDone) { finish = true; return@synchronized }
                        notifyEnd = checkEnded()
                        if (notifyEnd) return@synchronized
                        lock.wait(20)
                    }
                }
                if (closed) break
                if (notifyEnd) { onEnded(); continue }
                if (flush || ctxStream != audioIndex) {
                    if (ctxStream != audioIndex) {
                        ctx?.let { avcodec_free_context(it) }
                        ctxStream = audioIndex
                        ctx = streams.getOrNull(ctxStream)?.let { openDecoder(it, 0) }
                    } else ctx?.let { avcodec_flush_buffers(it) }
                    swr?.let { swr_free(it) }; swr = null; swrKey = ""
                }
                if (finish) {
                    if (!o.isRunning) o.start()
                    o.drain() // let the last sound play out
                    synchronized(lock) {
                        if (gen == myGen) {
                            // From here a longer video goes on by the wall clock.
                            wall.set(clockUs()); audioDone = true; syncWall()
                            lock.notifyAll()
                        }
                    }
                    continue
                }
                val c = ctx
                if (c == null) { pkt?.let { av_packet_free(it) }; continue }
                avcodec_send_packet(c, pkt) // null drains the decoder
                pkt?.let { av_packet_free(it) }
                val st = streams[ctxStream]
                while (!closed && avcodec_receive_frame(c, frame) == 0) {
                    val n = frame.nb_samples()
                    val rate = frame.sample_rate().takeIf { it > 0 } ?: SAMPLE_RATE
                    val ts = frame.best_effort_timestamp()
                    val ptsUs = if (ts == AV_NOPTS_VALUE) -1 else toUs(ts, st) - startTimeUs
                    val durUs = n * 1_000_000L / rate
                    if (ptsUs >= 0 && ptsUs + durUs < startUs) { av_frame_unref(frame); continue } // before the seek target
                    // Resample to 48 kHz 16-bit stereo for the sound card.
                    val key = "${frame.format()}/$rate/${frame.ch_layout().nb_channels()}"
                    if (swr == null || key != swrKey) {
                        swr?.let { swr_free(it) }
                        val outLayout = AVChannelLayout().also { av_channel_layout_default(it, 2) }
                        val pp = PointerPointer<SwrContext>(1L).put(0L, null as Pointer?) // must start empty, or FFmpeg reuses what it points to
                        swr_alloc_set_opts2(pp, outLayout, AV_SAMPLE_FMT_S16, SAMPLE_RATE, frame.ch_layout(), frame.format(), rate, 0, null)
                        swr = SwrContext(pp.get(0)).also { swr_init(it) }
                        swrKey = key
                    }
                    val maxOut = swr_get_out_samples(swr, n).coerceAtLeast(n) + 256
                    if (outBuf.capacity() < maxOut * 4L) { outBuf.close(); outBuf = BytePointer(maxOut * 4L) }
                    outPtrs.put(0L, outBuf)
                    val got = swr_convert(swr, outPtrs, maxOut, frame.extended_data(), n)
                    av_frame_unref(frame)
                    if (got <= 0) continue
                    val len = got * 4
                    if (bytes.size < len) bytes = ByteArray(len)
                    outBuf.position(0).get(bytes, 0, len)
                    val v = volume
                    if (v < 0.999f || v > 1.001f) {
                        // Volume in software: works on every sound system and applies right away.
                        val gain = v * v // perceptual curve: the slider's middle sounds like half as loud
                        val boost = v > 1f
                        for (i in 0 until len step 2) {
                            var s = ((bytes[i].toInt() and 0xFF) or (bytes[i + 1].toInt() shl 8)) * gain
                            if (boost) s = softLimit(s)
                            val si = s.toInt().coerceIn(-32768, 32767)
                            bytes[i] = si.toByte(); bytes[i + 1] = (si shr 8).toByte()
                        }
                    }
                    synchronized(lock) {
                        if (gen != myGen) return@synchronized
                        if (!audioClockValid) {
                            audioBaseUs = if (ptsUs >= 0) ptsUs else startUs
                            audioFramesAtBase = o.position
                            audioClockValid = true
                        }
                    }
                    if (gen != myGen) break
                    if (!o.isRunning && !paused) o.start()
                    o.write(bytes, 0, len) // blocks while the output buffer is full, which paces decoding
                    val now = System.currentTimeMillis()
                    if (now - lastPublish > 100 && !hasVideo) { lastPublish = now; publishPosition() }
                }
                if (drain) synchronized(lock) { lock.notifyAll() }
            }
        } catch (_: InterruptedException) {
        } catch (e: Throwable) {
            if (!closed) _state.update { it.copy(error = e.message ?: e.javaClass.simpleName, buffering = false, playing = false) }
        } finally {
            runCatching { o.stop(); o.close() }
            ctx?.let { avcodec_free_context(it) }
            swr?.let { swr_free(it) }
            av_frame_free(frame)
            outBuf.close()
        }
    }

    private fun openAudioOut(): AudioOut {
        val bufferBytes = if (hasVideo) VIDEO_BUFFER_BYTES else MUSIC_BUFFER_BYTES
        if (System.getProperty("tgdrive.noaudio") == null) runCatching {
            val format = AudioFormat(SAMPLE_RATE.toFloat(), 16, 2, true, false)
            val line = AudioSystem.getSourceDataLine(format)
            line.open(format, bufferBytes)
            return SoundCardOut(line)
        }
        // No usable sound device (or tests): keep time as if the sound were playing.
        return SilentOut(bufferBytes / 4L)
    }

    /**
     * Decides whether playback has to wait for data. Called under [lock] by the threads that
     * consume it. Stops when a queue runs dry; goes on once enough is buffered (more after a
     * stall, so it doesn't stutter), or when nothing more can be read anyway.
     */
    private fun updateBuffering() {
        val before = buffering
        if (!buffering) {
            if (eof || ended) return
            val audioStarved = hasAudio && !audioDone && audioPackets.isEmpty()
            // Little audio queued too, so this isn't just a sparse video track (a still picture).
            val videoStarved = hasVideo && videoPackets.isEmpty() && frames.isEmpty() && !videoDrained &&
                (!hasAudio || audioPackets.durationUs(startUs) < 1_000_000)
            if (audioStarved || videoStarved) { buffering = true; rebuffer = true }
        } else {
            val need = when {
                rebuffer -> if (hasVideo) REBUFFER_VIDEO_US else REBUFFER_MUSIC_US
                hasVideo -> START_VIDEO_US
                else -> START_MUSIC_US
            }
            val a = audioPackets.durationUs(startUs)
            val v = videoPackets.durationUs(startUs)
            val enough = eof || queuesFull() ||
                ((!hasAudio || audioDone || a >= need) && (!hasVideo || v >= need || a >= MAX_AHEAD_US / 2))
            val picture = !hasVideo || frames.isNotEmpty() || videoDrained
            if (enough && picture) buffering = false
        }
        if (before != buffering) {
            syncWall()
            val b = buffering
            _state.update { it.copy(buffering = b) }
            lock.notifyAll()
        }
    }

    /** Under [lock]: true once everything has played (the caller then calls [onEnded]). */
    private fun checkEnded(): Boolean {
        if (ended || !eof) return false
        val audioOk = !hasAudio || audioDone
        val videoOk = !hasVideo || (videoDrained && frames.isEmpty() && videoPackets.isEmpty())
        if (!audioOk || !videoOk) return false
        ended = true; paused = true
        syncWall()
        val end = _state.value.durationMs.takeIf { it > 0 } ?: (clockUs() / 1000)
        _state.update { it.copy(ended = true, playing = false, buffering = false, positionMs = end) }
        lock.notifyAll()
        return true
    }

    private fun publishPosition() {
        val pos = if (buffering && !audioClockValid) startUs else clockUs()
        val p = !paused
        _state.update { it.copy(positionMs = (pos / 1000).coerceAtLeast(0), playing = p) }
    }

    // ---- Video ----

    private fun videoDecodeLoop() {
        val st = streams[videoIndex]
        val ctx = openDecoder(st, 0) ?: run {
            synchronized(lock) { videoDrained = true; lock.notifyAll() }
            return
        }
        val frame = av_frame_alloc()
        var sws: SwsContext? = null
        // swscale looks at four planes; the unused ones must be empty.
        val dstPtrs = PointerPointer<BytePointer>(4L).also { p -> for (i in 0L until 4) p.put(i, null as Pointer?) }
        val dstStride = IntPointer(0, 0, 0, 0)
        var myGen = -1
        var drainSent = false
        var dstW = 0; var dstH = 0; var srcKey = ""
        val frameUs = st.avg_frame_rate().let { if (it.num() > 0 && it.den() > 0) 1_000_000L * it.den() / it.num() else 40_000L }
        try {
            while (!closed) {
                var pkt: AVPacket? = null
                var flush = false
                var drain = false
                synchronized(lock) {
                    while (!closed) {
                        if (gen != myGen) { myGen = gen; flush = true; drainSent = false }
                        if (frames.size < frameCap) {
                            videoPackets.poll()?.let { pkt = it; return@synchronized }
                            if (eof && !drainSent) { drain = true; drainSent = true; return@synchronized }
                        }
                        lock.wait(20)
                    }
                }
                if (closed) break
                if (flush) { avcodec_flush_buffers(ctx); ctx.skip_frame(AVDISCARD_DEFAULT) }
                avcodec_send_packet(ctx, pkt)
                pkt?.let { av_packet_free(it) }
                while (!closed && avcodec_receive_frame(ctx, frame) == 0) {
                    val ts = frame.best_effort_timestamp()
                    val ptsUs = if (ts == AV_NOPTS_VALUE) -1 else toUs(ts, st) - startTimeUs
                    val behindUs = if (ptsUs >= 0 && audioClockValid && !buffering) clockUs() - ptsUs else 0L
                    // Too slow to keep up (a big video on a slow computer): skip frames that
                    // nothing refers to until it catches up, and don't convert late ones.
                    ctx.skip_frame(if (behindUs > 500_000) AVDISCARD_NONREF else AVDISCARD_DEFAULT)
                    val beforeTarget = ptsUs >= 0 && ptsUs + frameUs / 2 < startUs
                    val late = behindUs > 100_000 && synchronized(lock) { frames.isNotEmpty() }
                    if (beforeTarget || late || gen != myGen) { av_frame_unref(frame); continue }
                    val w = frame.width(); val h = frame.height()
                    val key = "$w/$h/${frame.format()}"
                    if (key != srcKey) {
                        srcKey = key
                        val (tw, th) = targetSize(w, h, frame.sample_aspect_ratio().let { if (it.num() > 0 && it.den() > 0) it.num().toDouble() / it.den() else 1.0 })
                        dstW = tw; dstH = th
                        synchronized(lock) { frameCap = (FRAME_MEMORY / (tw.toLong() * th * 4)).toInt().coerceIn(3, 24) }
                    }
                    sws = sws_getCachedContext(sws, w, h, frame.format(), dstW, dstH, AV_PIX_FMT_BGRA, SWS_BILINEAR,
                        null as SwsFilter?, null as SwsFilter?, null as DoublePointer?)
                    val bmp = obtainBitmap(dstW, dstH)
                    val pix = bmp.peekPixels() ?: run { av_frame_unref(frame); bmp.close(); null } ?: continue
                    val dst = RawBytes(pix.addr, bmp.rowBytes.toLong() * dstH)
                    dstPtrs.put(0L, dst)
                    dstStride.put(0L, bmp.rowBytes) // 0L: a plain 0 would pick put(vararg Int) and write [0, rowBytes]
                    sws_scale(sws, frame.data(), frame.linesize(), 0, h, dstPtrs, dstStride)
                    av_frame_unref(frame)
                    bmp.notifyPixelsChanged()
                    synchronized(lock) {
                        if (gen == myGen) frames.addLast(VideoFrame(ptsUs.coerceAtLeast(startUs), bmp)) else recycle(bmp)
                        lock.notifyAll()
                    }
                }
                if (drain) synchronized(lock) { if (gen == myGen) videoDrained = true; lock.notifyAll() }
            }
        } catch (_: InterruptedException) {
        } catch (e: Throwable) {
            if (!closed) _state.update { it.copy(error = e.message ?: e.javaClass.simpleName, buffering = false, playing = false) }
        } finally {
            avcodec_free_context(ctx)
            av_frame_free(frame)
            sws?.let { sws_freeContext(it) }
        }
    }

    /** The picture's size on screen: pixel aspect applied, no larger than the biggest monitor. */
    private fun targetSize(w: Int, h: Int, sar: Double): Pair<Int, Int> {
        val dispW = w * sar
        val scale = minOf(1.0, maxScreen.first / dispW, maxScreen.second / h.toDouble())
        fun even(x: Double) = ((x / 2).roundToInt() * 2).coerceAtLeast(2)
        return even(dispW * scale) to even(h * scale)
    }

    private fun presentLoop() {
        var shownGen = -1
        var lastPublish = 0L
        var shownCue: List<Cue>? = null
        var shownSub: StyledSubtitle? = null
        while (!closed) {
            var show: VideoFrame? = null
            var notifyEnd = false
            synchronized(lock) {
                updateBuffering()
                val head = frames.firstOrNull()
                if (shownGen != gen && head != null) {
                    // The first picture after opening or seeking shows at once, even while paused.
                    show = frames.removeFirst(); shownGen = gen
                } else if (!paused && !buffering && !ended && head != null) {
                    val now = clockUs()
                    if (head.ptsUs <= now + 4_000) {
                        // Show the latest frame that's due; drop any before it that are too late.
                        var f = frames.removeFirst()
                        while (frames.isNotEmpty() && frames.first().ptsUs <= now) { recycle(f.bitmap); f = frames.removeFirst() }
                        show = f
                    } else lock.wait(((head.ptsUs - now) / 1000).coerceIn(1, 10))
                } else {
                    notifyEnd = checkEnded()
                    if (!notifyEnd) lock.wait(10)
                }
                if (show != null) lock.notifyAll()
            }
            if (notifyEnd) { onEnded(); continue }
            show?.let { f ->
                synchronized(lock) {
                    shownBitmaps.addLast(f.bitmap)
                    // Compose may still be drawing the last couple of frames; reuse older ones.
                    while (shownBitmaps.size > SHOWN_KEEP) recycle(shownBitmaps.removeFirst())
                }
                val img = f.bitmap.asComposeImageBitmap()
                val sub = synchronized(lock) { shownFrame = f; f.subtitle.takeIf { f.subtitleGen == subsGen } }
                if (sub != null) {
                    shownSub = sub
                    _state.update { it.copy(frame = img, subtitle = listOfNotNull(sub.picture?.part)) }
                } else _state.update { it.copy(frame = img) }
            }
            // The frame's subtitle may come after it: at the start, after a seek, while paused.
            val styled = synchronized(lock) { styledTrack() != null }
            if (styled) {
                val late = synchronized(lock) { shownFrame?.let { f -> f.subtitle.takeIf { f.subtitleGen == subsGen } } }
                if (late != null && late !== shownSub) {
                    shownSub = late
                    _state.update { it.copy(subtitle = listOfNotNull(late.picture?.part)) }
                }
                shownCue = null
            } else if (shownSub != null) {
                shownSub = null
                _state.update { it.copy(subtitle = emptyList()) }
            }
            if (styled != _state.value.styledSubtitles) _state.update { it.copy(styledSubtitles = styled) }
            val now = System.currentTimeMillis()
            if (now - lastPublish > 100) {
                lastPublish = now
                publishPosition()
                // Subtitles on screen now.
                val t = clockUs()
                val active = synchronized(lock) {
                    val list = if (subtitleIndex >= EXTERNAL_BASE) externalCues else cues
                    if (list === cues) cues.removeAll { it.endUs < t - 2_000_000 }
                    list.filter { t >= it.startUs && t < it.endUs }
                }
                if (!styled && active != shownCue) {
                    shownCue = active
                    _state.update { it.copy(subtitle = active.flatMap(Cue::parts)) }
                }
            }
        }
    }

    private fun obtainBitmap(w: Int, h: Int): Bitmap {
        synchronized(lock) {
            while (freeBitmaps.isNotEmpty()) {
                val b = freeBitmaps.removeFirst()
                if (b.width == w && b.height == h) return b
                b.close()
            }
        }
        return scaleTarget(w, h)
    }

    /** Under [lock]. */
    private fun recycle(b: Bitmap) {
        if (closed) b.close() else freeBitmaps.addLast(b)
    }

    // ---- Subtitles ----

    /** The fonts inside the file (Matroska attachments). */
    private fun readAttachedFonts() {
        for (st in streams) {
            val par = st.codecpar()
            if (par.codec_type() != AVMEDIA_TYPE_ATTACHMENT || par.extradata_size() <= 0) continue
            fun tag(k: String) = av_dict_get(st.metadata(), k, null as AVDictionaryEntry?, 0)?.value()?.string.orEmpty()
            val name = tag("filename")
            val mime = tag("mimetype").lowercase()
            if ("font" !in mime && "opentype" !in mime && !isFontFile(name)) continue
            val data = ByteArray(par.extradata_size()).also { par.extradata().position(0).get(it) }
            addFont(name.ifEmpty { "font${st.index()}" }, data)
        }
    }

    private fun styledRenderer(): AssSubtitles? = synchronized(lock) {
        if (!assTried && !closed) {
            assTried = true
            ass = AssSubtitles.create()?.also { a -> fonts.forEach { (n, d) -> a.addFont(n, d) } }
            fonts.clear()
        }
        ass
    }

    private fun startStyledTrack(id: Int) {
        val st = streams.getOrNull(id) ?: return
        if (st.codecpar().codec_id() != AV_CODEC_ID_ASS && st.codecpar().codec_id() != AV_CODEC_ID_SSA) return
        val a = styledRenderer() ?: return
        if (!a.hasTrack(id)) a.newTrack(id, extradata(st))
    }

    private fun extradata(st: AVStream): ByteArray {
        val par = st.codecpar()
        return ByteArray(par.extradata_size().coerceAtLeast(0)).also { if (it.isNotEmpty()) par.extradata().position(0).get(it) }
    }

    private fun addStyledLine(track: Int, pkt: AVPacket, st: AVStream, videoStartUs: Long) {
        val a = ass ?: return
        if (pkt.pts() == AV_NOPTS_VALUE || pkt.size() <= 0 || !a.hasTrack(track)) return
        val data = ByteArray(pkt.size()).also { pkt.data().position(0).get(it) }
        a.addLine(track, data, (toUs(pkt.pts(), st) - videoStartUs) / 1000, toUs(pkt.duration(), st) / 1000)
    }

    /** The styled track on now, if it is one. Under [lock]. */
    private fun styledTrack(): Int? = subtitleIndex.takeIf { id ->
        id >= 0 && (id < EXTERNAL_BASE || externalStyled) && ass?.hasTrack(id) == true
    }

    /**
     * Draws the styled subtitles for frames waiting to be shown, ahead of time, so heavy ones
     * don't hold up the picture and signs still move exactly with it.
     */
    private fun subtitleLoop() {
        var last: StyledSubtitle? = null
        try {
            while (!closed) {
                var frame: VideoFrame? = null
                var track = 0
                var size = 0 to 0
                var wanted = 0
                val sideways = _state.value.rotation.let { it == 90 || it == 270 }
                synchronized(lock) {
                    wanted = subsGen
                    val t = styledTrack()
                    fun VideoFrame.due() = subtitleGen != wanted
                    if (t != null) {
                        track = t
                        frame = shownFrame?.takeIf { it.due() } ?: frames.firstOrNull { it.due() }
                    }
                    if (frame == null) lock.wait(50) else {
                        val b = frame!!.bitmap
                        val natural = if (sideways) b.height to b.width else b.width to b.height
                        size = displaySize.takeIf { it.first > 0 } ?: natural
                    }
                }
                val f = frame ?: continue
                val a = ass ?: break
                val (w, h) = size
                val (vw, vh) = storedSize.let { if (sideways) it.second to it.first else it }
                val r = a.render(track, f.ptsUs / 1000, w, h, vw, vh)
                val result = if (!r.changed && last != null) last!!
                else StyledSubtitle(r.drawing?.let { subBitmaps.picture(it, w, h) })
                if (result !== last) {
                    last?.let { old -> replaced.addLast(old) }
                    last = result
                }
                synchronized(lock) {
                    f.subtitle = result; f.subtitleGen = wanted
                    // Pictures no frame uses any more.
                    val used = HashSet<StyledSubtitle>()
                    frames.forEach { it.subtitle?.let(used::add) }
                    shownFrame?.subtitle?.let(used::add)
                    replaced.removeAll { old -> (old !in used).also { gone -> if (gone) old.picture?.let(subBitmaps::retire) } }
                    lock.notifyAll()
                }
            }
        } catch (_: InterruptedException) {
        } catch (e: Throwable) {
            // Carry on without styling.
            System.err.println("Styled subtitles stopped: $e")
            synchronized(lock) { externalStyled = false; ass.also { ass = null } }?.close()
        }
    }

    private fun decodeSubtitle(ctx: AVCodecContext, pkt: AVPacket, st: AVStream, toExternal: MutableList<Cue>?) {
        val sub = AVSubtitle()
        val got = IntArray(1)
        if (avcodec_decode_subtitle2(ctx, sub, got, pkt) < 0 || got[0] == 0) return
        try {
            val base = if (pkt.pts() != AV_NOPTS_VALUE) toUs(pkt.pts(), st) - startTimeUs
            else if (sub.pts() != AV_NOPTS_VALUE) sub.pts() - startTimeUs else return
            val start = base + sub.start_display_time().toLong() * 1000
            val endMs = sub.end_display_time().toLong() and 0xFFFFFFFFL
            val end = when {
                endMs in 1 until 0xFFFFFFFFL -> base + endMs * 1000
                pkt.duration() > 0 -> base + toUs(pkt.duration(), st)
                else -> Long.MAX_VALUE // until the next one
            }
            val parts = ArrayList<SubtitlePart>()
            val texts = ArrayList<String>()
            for (i in 0 until sub.num_rects()) {
                val r = sub.rects(i) ?: continue
                when (r.type()) {
                    SUBTITLE_ASS -> r.ass()?.string?.let(::assText)?.let(texts::add)
                    SUBTITLE_TEXT -> r.text()?.string?.trim()?.takeIf(String::isNotEmpty)?.let(texts::add)
                    SUBTITLE_BITMAP -> bitmapPart(r, ctx)?.let(parts::add)
                }
            }
            if (texts.isNotEmpty()) parts.add(0, SubtitlePart(text = texts.joinToString("\n")))
            val cue = Cue(start, end, parts)
            if (toExternal != null) {
                toExternal.lastOrNull()?.let { if (it.endUs == Long.MAX_VALUE) toExternal[toExternal.lastIndex] = it.copy(endUs = start) }
                if (parts.isNotEmpty()) toExternal += cue
            } else synchronized(lock) {
                // A picture subtitle with no end lasts until the next one (or an empty "clear" event).
                cues.replaceAll { if (it.endUs == Long.MAX_VALUE && it.startUs < start) it.copy(endUs = start) else it }
                if (parts.isNotEmpty()) cues += cue
            }
        } finally {
            avsubtitle_free(sub)
        }
    }

    private fun bitmapPart(r: org.bytedeco.ffmpeg.avcodec.AVSubtitleRect, ctx: AVCodecContext): SubtitlePart? {
        val w = r.w(); val h = r.h()
        if (w <= 0 || h <= 0) return null
        val frameW = ctx.width().takeIf { it > 0 } ?: _state.value.videoWidth.takeIf { it > 0 } ?: return null
        val frameH = ctx.height().takeIf { it > 0 } ?: _state.value.videoHeight.takeIf { it > 0 } ?: return null
        val stride = r.linesize(0)
        val idx = ByteArray(stride * h).also { r.data(0).position(0).get(it) }
        val colors = r.nb_colors().coerceIn(0, 256)
        val palette = IntArray(colors).also { IntPointer(r.data(1)).get(it) } // 0xAARRGGBB
        val px = ByteArray(w * h * 4)
        for (y in 0 until h) for (x in 0 until w) {
            val c = palette.getOrElse(idx[y * stride + x].toInt() and 0xFF) { 0 }
            val o = (y * w + x) * 4
            px[o] = c.toByte(); px[o + 1] = (c shr 8).toByte(); px[o + 2] = (c shr 16).toByte(); px[o + 3] = (c ushr 24).toByte()
        }
        val bmp = Bitmap().apply {
            allocPixels(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL))
            installPixels(px)
            setImmutable()
        }
        return SubtitlePart(image = bmp.asComposeImageBitmap(),
            left = r.x().toFloat() / frameW, top = r.y().toFloat() / frameH, width = w.toFloat() / frameW, height = h.toFloat() / frameH)
    }

    private fun readSubtitleFile(path: String): List<Cue> {
        val f = avformat_alloc_context()
        val pkt = av_packet_alloc()
        var ctx: AVCodecContext? = null
        try {
            if (avformat_open_input(f, path, null, null as AVDictionary?) < 0) return emptyList()
            avformat_find_stream_info(f, null as PointerPointer<*>?)
            val i = (0 until f.nb_streams()).firstOrNull { f.streams(it).codecpar().codec_type() == AVMEDIA_TYPE_SUBTITLE } ?: return emptyList()
            val st = f.streams(i)
            ctx = openDecoder(st, 1) ?: return emptyList()
            val list = ArrayList<Cue>()
            val id = st.codecpar().codec_id()
            val styled = (id == AV_CODEC_ID_ASS || id == AV_CODEC_ID_SSA) && hasVideo
            if (styled) styledRenderer()?.newTrack(EXTERNAL_BASE, extradata(st))
            while (av_read_frame(f, pkt) >= 0) {
                if (pkt.stream_index() == i) {
                    if (styled) addStyledLine(EXTERNAL_BASE, pkt, st, 0)
                    decodeSubtitleExternal(ctx, pkt, st, list, startTimeUs)
                }
                av_packet_unref(pkt)
            }
            synchronized(lock) { externalStyled = styled; subsGen++ }
            return list.sortedBy { it.startUs }
        } finally {
            ctx?.let { avcodec_free_context(it) }
            av_packet_free(pkt)
            avformat_close_input(f)
        }
    }

    private fun decodeSubtitleExternal(ctx: AVCodecContext, pkt: AVPacket, st: AVStream, list: MutableList<Cue>, videoStartUs: Long) {
        val before = list.size
        decodeSubtitle(ctx, pkt, st, list)
        // decodeSubtitle subtracts the video's start time; a separate file's times are already from 0.
        if (videoStartUs != 0L) for (k in before until list.size) list[k] = list[k].let { it.copy(startUs = it.startUs + videoStartUs, endUs = if (it.endUs == Long.MAX_VALUE) it.endUs else it.endUs + videoStartUs) }
    }

    private fun decodeCover(st: AVStream): ImageBitmap? {
        val ctx = openDecoder(st, 1) ?: return null
        val frame = av_frame_alloc()
        try {
            if (avcodec_send_packet(ctx, st.attached_pic()) < 0 || avcodec_receive_frame(ctx, frame) < 0) return null
            val w = frame.width(); val h = frame.height()
            val bmp = scaleTarget(w, h)
            val pix = bmp.peekPixels() ?: return null
            val sws = sws_getContext(w, h, frame.format(), w, h, AV_PIX_FMT_BGRA, SWS_BILINEAR, null as SwsFilter?, null as SwsFilter?, null as DoublePointer?)
            val dst = PointerPointer<BytePointer>(4L).also { p -> for (i in 1L until 4) p.put(i, null as Pointer?) }
                .put(0L, RawBytes(pix.addr, bmp.rowBytes.toLong() * h))
            sws_scale(sws, frame.data(), frame.linesize(), 0, h, dst, IntPointer(bmp.rowBytes, 0, 0, 0))
            sws_freeContext(sws)
            bmp.notifyPixelsChanged()
            bmp.setImmutable()
            return bmp.asComposeImageBitmap()
        } finally {
            av_frame_free(frame)
            avcodec_free_context(ctx)
        }
    }

    // ---- Helpers ----

    private fun openDecoder(st: AVStream, threads: Int): AVCodecContext? {
        val codec = avcodec_find_decoder(st.codecpar().codec_id()) ?: return null
        val ctx = avcodec_alloc_context3(codec)
        avcodec_parameters_to_context(ctx, st.codecpar())
        ctx.pkt_timebase(st.time_base())
        ctx.thread_count(threads) // 0: one per core
        if (avcodec_open2(ctx, codec, null as AVDictionary?) < 0) { avcodec_free_context(ctx); return null }
        return ctx
    }

    private fun toUs(ts: Long, st: AVStream): Long {
        val tb = st.time_base()
        return (ts.toDouble() * tb.num() / tb.den() * 1_000_000).toLong()
    }

    private fun errorText(code: Int): String {
        val buf = BytePointer(256L)
        av_strerror(code, buf, 256)
        return buf.string.also { buf.close() }
    }

    private class VideoFrame(val ptsUs: Long, val bitmap: Bitmap) {
        /** Its styled subtitle once drawn, good while [subtitleGen] is the current [subsGen]. Under [lock]. */
        var subtitle: StyledSubtitle? = null
        var subtitleGen = -1
    }
    /** Styled subtitles as drawn for one or more frames; no picture means there are none right then. */
    private class StyledSubtitle(val picture: SubtitleBitmaps.Picture?)
    private data class Cue(val startUs: Long, val endUs: Long, val parts: List<SubtitlePart>)

    /** Compressed packets waiting for a decoder, with the time span they cover. */
    private class PacketQueue {
        private val q = ArrayDeque<Pair<AVPacket, Long>>()
        var bytes = 0L; private set
        private var lastUs = -1L
        fun add(p: AVPacket, us: Long) { q.addLast(p to us); bytes += p.size(); if (us > lastUs) lastUs = us }
        fun poll(): AVPacket? = q.removeFirstOrNull()?.let { (p, _) -> bytes -= p.size(); if (q.isEmpty()) lastUs = -1; p }
        fun isEmpty() = q.isEmpty()
        /** How much playing time is queued from [from] on. */
        fun durationUs(from: Long): Long {
            val first = q.firstOrNull { it.second >= 0 }?.second ?: return 0
            return (lastUs - maxOf(first, from)).coerceAtLeast(0)
        }
        fun clear() { q.forEach { av_packet_free(it.first) }; q.clear(); bytes = 0; lastUs = -1 }
    }

    /** Points FFmpeg at memory Skia owns, so frames are scaled straight into the bitmap. */
    private class RawBytes(addr: Long, size: Long) : BytePointer() {
        init { address = addr; capacity = size; limit = size }
    }

    /** A clock for when the sound isn't driving time. */
    private class WallClock {
        private var baseUs = 0L
        private var baseNs = 0L
        private var running = false
        @Synchronized fun now(): Long = if (running) baseUs + (System.nanoTime() - baseNs) / 1000 else baseUs
        @Synchronized fun set(us: Long) { baseUs = us; baseNs = System.nanoTime() }
        @Synchronized fun pause() { if (running) { baseUs = now(); running = false } }
        @Synchronized fun resume() { if (!running) { baseNs = System.nanoTime(); running = true } }
    }

    /** Where decoded sound goes. */
    private interface AudioOut {
        /** Sample frames played so far. */
        val position: Long
        val isRunning: Boolean
        fun write(b: ByteArray, off: Int, len: Int)
        fun start(); fun stop(); fun flush(); fun drain(); fun close()
    }

    private class SoundCardOut(private val line: SourceDataLine) : AudioOut {
        override val position get() = line.longFramePosition
        override val isRunning get() = line.isRunning
        override fun write(b: ByteArray, off: Int, len: Int) { line.write(b, off, len) }
        override fun start() = line.start()
        override fun stop() = line.stop()
        override fun flush() = line.flush()
        override fun drain() = line.drain()
        override fun close() = line.close()
    }

    /** Behaves like a sound card with a buffer of [bufferFrames], in silence. */
    private class SilentOut(private val bufferFrames: Long) : AudioOut {
        private var written = 0L
        private var posAtMark = 0L
        private var markNs = 0L
        private var running = false
        @Volatile private var flushes = 0
        @Volatile private var closed = false
        override val position: Long @Synchronized get() = pos()
        override val isRunning: Boolean @Synchronized get() = running
        private fun pos(): Long {
            if (!running) return posAtMark
            val p = posAtMark + (System.nanoTime() - markNs) * SAMPLE_RATE / 1_000_000_000L
            if (p >= written) { posAtMark = written; markNs = System.nanoTime(); return written } // ran dry
            return p
        }
        override fun write(b: ByteArray, off: Int, len: Int) {
            val f = flushes
            synchronized(this) { written += len / 4 }
            while (!closed && f == flushes && synchronized(this) { written - pos() } > bufferFrames) Thread.sleep(5)
        }
        @Synchronized override fun start() { if (!running) { markNs = System.nanoTime(); running = true } }
        @Synchronized override fun stop() { if (running) { posAtMark = pos(); running = false } }
        @Synchronized override fun flush() { val p = pos(); written = p; posAtMark = p; markNs = System.nanoTime(); flushes++ }
        override fun drain() {
            val f = flushes
            while (!closed && f == flushes && synchronized(this) { written - pos() } > 0) Thread.sleep(5)
        }
        override fun close() { closed = true }
    }

    /** Boosted sound: as is up to 70 % of full scale, above that bent smoothly towards full scale instead of clipping. */
    private fun softLimit(x: Float): Float {
        val a = kotlin.math.abs(x)
        if (a <= KNEE) return x
        val bent = KNEE + (32767f - KNEE) * kotlin.math.tanh((a - KNEE) / (32767f - KNEE))
        return if (x < 0) -bent else bent
    }

    companion object {
        /** The highest volume: 2 = 200 %. */
        const val MAX_VOLUME = 2f
        private const val KNEE = 32767f * 0.7f
        fun isFontFile(name: String) = name.substringAfterLast('.', "").lowercase() in setOf("ttf", "otf", "ttc", "otc")

        /**
         * Row length for a picture FFmpeg writes. Its fast conversions write whole blocks of
         * pixels, beyond the end of a row: without room there, the last row (of a 600 pixel wide
         * cover, say) damaged whatever came after the bitmap in memory, and the app crashed or
         * froze some time later.
         */
        internal fun paddedRowBytes(w: Int) = (w * 4 + 63) / 64 * 64 + 128

        /** With a spare row: Skia leaves out the padding after the last one. */
        internal fun scaleTarget(w: Int, h: Int): Bitmap {
            val bmp = Bitmap()
            Bitmap().use { whole ->
                check(whole.allocPixels(ImageInfo(w, h + 1, ColorType.BGRA_8888, ColorAlphaType.OPAQUE), paddedRowBytes(w))) { "no memory for the picture" }
                check(whole.extractSubset(bmp, IRect.makeWH(w, h))) // (shares the memory, which lives as long as either does)
            }
            return bmp
        }

        private const val SAMPLE_RATE = 48_000
        /** 16-bit stereo: 4 bytes per frame. 0.15 s of sound for music (volume changes are heard quickly), 0.25 s for video. */
        private const val MUSIC_BUFFER_BYTES = SAMPLE_RATE * 4 * 15 / 100
        private const val VIDEO_BUFFER_BYTES = SAMPLE_RATE * 4 / 4
        /** How far ahead the reader fills the packet queues, and the memory it may use for them. */
        private const val MAX_AHEAD_US = 20_000_000L
        private const val MAX_BYTES = 128L * 1024 * 1024
        /** Buffered before starting (after opening or seeking), and after running dry. */
        private const val START_VIDEO_US = 1_000_000L
        private const val START_MUSIC_US = 300_000L
        private const val REBUFFER_VIDEO_US = 3_000_000L
        private const val REBUFFER_MUSIC_US = 1_000_000L
        /** Memory for decoded frames waiting to be shown. */
        private const val FRAME_MEMORY = 192L * 1024 * 1024
        private const val SHOWN_KEEP = 3
        /** Track ids for subtitle files loaded next to the video. */
        private const val EXTERNAL_BASE = 100_000

        /** The largest monitor, in pixels: frames are never decoded to more than that. */
        private val maxScreen: Pair<Double, Double> by lazy {
            runCatching {
                val devices = java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices
                val w = devices.maxOf { it.displayMode.width }; val h = devices.maxOf { it.displayMode.height }
                maxOf(w, h).toDouble() to minOf(w, h).toDouble()
            }.getOrNull()?.takeIf { it.first >= 640 } ?: (3840.0 to 2160.0)
        }

        /** "jpn" → "ja": files tag tracks with 3-letter codes, Java names languages by 2-letter ones. */
        private val iso3to2: Map<String, String> by lazy {
            Locale.getISOLanguages().associateBy { runCatching { Locale.of(it).isO3Language }.getOrDefault(it) } +
                mapOf("fre" to "fr", "ger" to "de", "dut" to "nl", "chi" to "zh", "cze" to "cs", "gre" to "el", "per" to "fa", "rum" to "ro", "slo" to "sk", "alb" to "sq", "arm" to "hy", "baq" to "eu", "bur" to "my", "geo" to "ka", "ice" to "is", "mac" to "mk", "may" to "ms", "wel" to "cy", "tib" to "bo")
        }

        /** The text of an ASS event ("ReadOrder,Layer,Style,Name,MarginL,MarginR,MarginV,Effect,Text") without styling codes. */
        private fun assText(event: String): String? {
            val text = event.split(',', limit = 9).getOrNull(8) ?: event
            return text.replace(Regex("""\{[^}]*\}"""), "")
                .replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ")
                .trim().takeIf { it.isNotEmpty() }
        }
    }
}
