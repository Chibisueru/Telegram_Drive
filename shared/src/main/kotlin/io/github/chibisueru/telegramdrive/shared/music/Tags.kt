package io.github.chibisueru.telegramdrive.shared.music

import java.io.ByteArrayOutputStream
import java.util.Base64

/** Part of a file, read from wherever it is. */
interface ByteSource {
    val size: Long
    /** Up to [length] bytes from [offset]; fewer only at the end of the file. */
    suspend fun read(offset: Long, length: Int): ByteArray
}

/** What a music file says about itself. */
class RawTags(
    val title: String? = null, val artist: String? = null, val album: String? = null, val albumArtist: String? = null,
    val track: Int = 0, val disc: Int = 0, val year: Int = 0, val genre: String? = null,
    val durationMs: Long = 0, val cover: ByteArray? = null,
)

/**
 * Reads the tags of MP3 (ID3), FLAC, Ogg Vorbis, Opus, M4A/MP4, WAV and AIFF files from as few
 * bytes as it can: the files are in Telegram, and only the parts read are downloaded.
 */
object TagReader {
    private const val BLOCK = 128 * 1024
    private const val MAX_TAG = 12 * 1024 * 1024

    suspend fun read(source: ByteSource): RawTags {
        val r = Reader(source)
        val head = r.at(0, 16)
        if (head.size < 12) return RawTags()
        return when {
            head.ascii(0, 3) == "ID3" -> id3File(r, head)
            head.ascii(0, 4) == "fLaC" -> flac(r, 0)
            head.ascii(0, 4) == "OggS" -> ogg(r)
            head.ascii(4, 4) == "ftyp" -> mp4(r)
            head.ascii(0, 4) == "RIFF" && head.ascii(8, 4) == "WAVE" -> chunks(r, littleEndian = true)
            head.ascii(0, 4) == "FORM" && head.ascii(8, 3) == "AIF" -> chunks(r, littleEndian = false)
            else -> mp3(r, 0, Builder())
        }
    }

    /** Keeps the last part read, so neighbouring small reads don't each go to Telegram. */
    private class Reader(val source: ByteSource) {
        val size get() = source.size
        private var start = 0L
        private var buf = ByteArray(0)
        suspend fun at(offset: Long, length: Int): ByteArray {
            if (offset < 0 || offset >= size || length <= 0) return ByteArray(0)
            val want = minOf(length.toLong(), size - offset).toInt()
            if (offset < start || offset + want > start + buf.size) {
                buf = source.read(offset, minOf(maxOf(want, BLOCK).toLong(), size - offset).toInt())
                start = offset
            }
            val from = (offset - start).toInt()
            return buf.copyOfRange(from, minOf(from + want, buf.size))
        }
    }

    private class Builder {
        var title: String? = null; var artist: String? = null; var album: String? = null; var albumArtist: String? = null
        var track = 0; var disc = 0; var year = 0; var genre: String? = null; var durationMs = 0L
        var cover: ByteArray? = null
        private var frontCover = false
        fun picture(type: Int, data: ByteArray) {
            if (data.isEmpty() || (cover != null && (frontCover || type != 3))) return
            cover = data
            frontCover = type == 3
        }
        fun build() = RawTags(title.tidy(), artist.tidy(), album.tidy(), albumArtist.tidy(), track, disc, year, genre.tidy(), durationMs, cover)
        private fun String?.tidy() = this?.trim { it <= ' ' || it == '\u0000' || it == '﻿' }?.ifEmpty { null }
    }

    // ---- MP3 / ID3 ----

    private suspend fun id3File(r: Reader, head: ByteArray): RawTags {
        val b = Builder()
        val size = syncsafe(head, 6)
        id3(r.at(0, 10 + minOf(size, MAX_TAG)), b)
        val after = 10L + size + if (head[5].toInt() and 0x10 != 0) 10 else 0
        // Some FLAC files carry an ID3 tag in front.
        if (r.at(after, 4).let { it.size == 4 && it.ascii(0, 4) == "fLaC" }) return flac(r, after, b)
        return mp3(r, after, b)
    }

    private suspend fun mp3(r: Reader, offset: Long, b: Builder): RawTags {
        val data = r.at(offset, 64 * 1024)
        for (i in 0 until data.size - 4) {
            if (data.u(i) != 0xFF || data.u(i + 1) and 0xE0 != 0xE0) continue
            val version = data.u(i + 1) shr 3 and 3 // 0 = 2.5, 2 = 2, 3 = 1
            val layer = data.u(i + 1) shr 1 and 3 // 1 = III, 2 = II, 3 = I
            val rateIndex = data.u(i + 2) shr 4
            val freqIndex = data.u(i + 2) shr 2 and 3
            if (version == 1 || layer == 0 || rateIndex == 0 || rateIndex == 15 || freqIndex == 3) continue
            val table = when {
                version == 3 && layer == 3 -> intArrayOf(0, 32, 64, 96, 128, 160, 192, 224, 256, 288, 320, 352, 384, 416, 448)
                version == 3 && layer == 2 -> intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 384)
                version == 3 -> intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
                layer == 3 -> intArrayOf(0, 32, 48, 56, 64, 80, 96, 112, 128, 144, 160, 176, 192, 224, 256)
                else -> intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
            }
            val bitrate = table[rateIndex] * 1000
            val freq = intArrayOf(44100, 48000, 32000)[freqIndex] shr (if (version == 3) 0 else if (version == 2) 1 else 2)
            val samples = if (layer == 3) 384 else if (layer == 2 || version == 3) 1152 else 576
            val padding = data.u(i + 2) shr 1 and 1
            val frame = if (layer == 3) (12 * bitrate / freq + padding) * 4 else samples / 8 * bitrate / freq + padding
            // A real frame is followed by another one.
            val next = i + frame
            if (next + 1 < data.size && (data.u(next) != 0xFF || data.u(next + 1) and 0xE0 != 0xE0)) continue
            val end = minOf(data.size, i + 200)
            fun find(tag: String) = (i until end - 12).firstOrNull { data.ascii(it, 4) == tag }
            val xing = find("Xing") ?: find("Info")
            val vbri = find("VBRI")
            val frames = when {
                xing != null && data.u(xing + 7) and 1 == 1 -> data.be32(xing + 8)
                vbri != null && vbri + 18 <= data.size -> data.be32(vbri + 14)
                else -> 0L
            }
            b.durationMs = if (frames > 0) frames * samples * 1000 / freq else (r.size - offset - i) * 8000 / bitrate
            break
        }
        if (b.title == null && b.artist == null && r.size > 128) {
            val v1 = r.at(r.size - 128, 128)
            if (v1.size == 128 && v1.ascii(0, 3) == "TAG") {
                fun text(at: Int, n: Int) = String(v1, at, n, Charsets.ISO_8859_1).substringBefore('\u0000')
                b.title = text(3, 30); b.artist = text(33, 30); b.album = b.album ?: text(63, 30)
                if (b.year == 0) b.year = year(text(93, 4))
                if (b.track == 0 && v1[125].toInt() == 0) b.track = v1.u(126)
            }
        }
        return b.build()
    }

    /** An ID3v2 tag, its header included. */
    private fun id3(tag: ByteArray, b: Builder) {
        if (tag.size < 10 || tag.ascii(0, 3) != "ID3") return
        val version = tag.u(3)
        val flags = tag.u(5)
        var d = tag.copyOfRange(10, minOf(tag.size, 10 + syncsafe(tag, 6)))
        if (flags and 0x80 != 0 && version < 4) d = unsync(d)
        var p = 0
        if (version >= 3 && flags and 0x40 != 0 && d.size > 4) p = if (version == 4) syncsafe(d, 0) else d.be32(0).toInt() + 4
        val head = if (version == 2) 6 else 10
        while (p >= 0 && p + head <= d.size && d[p].toInt() != 0) {
            val id = d.ascii(p, if (version == 2) 3 else 4)
            val size = when (version) {
                2 -> (d.u(p + 3) shl 16) or (d.u(p + 4) shl 8) or d.u(p + 5)
                4 -> syncsafe(d, p + 4).let { safe ->
                    // Some programs write plain sizes; the next frame tells.
                    val plain = d.be32(p + 4).toInt()
                    if (safe != plain && plain > 0 && frameAt(d, p + 10L + plain) && !frameAt(d, p + 10L + safe)) plain else safe
                }
                else -> d.be32(p + 4).toInt()
            }
            if (size < 0 || p + head + size.toLong() > d.size) break
            var body = d.copyOfRange(p + head, p + head + size)
            if (version == 4) {
                val f = d.u(p + 9)
                if (f and 0x0C != 0) body = ByteArray(0) // compressed or encrypted
                if (f and 1 != 0 && body.size >= 4) body = body.copyOfRange(4, body.size)
                if (f and 2 != 0) body = unsync(body)
            } else if (version == 3 && d.u(p + 9) and 0xC0 != 0) body = ByteArray(0)
            frame(id, body, version, b)
            p += head + size
        }
    }

    private fun frameAt(d: ByteArray, at: Long): Boolean {
        if (at == d.size.toLong()) return true
        if (at + 4 > d.size) return false
        val p = at.toInt()
        return d[p].toInt() == 0 || (0..3).all { d[p + it].toInt().toChar().let { c -> c in 'A'..'Z' || c in '0'..'9' } }
    }

    private fun frame(id: String, body: ByteArray, version: Int, b: Builder) {
        if (body.size < 2) return
        when (id) {
            "TIT2", "TT2" -> b.title = id3Text(body)
            "TPE1", "TP1" -> b.artist = id3Text(body)
            "TPE2", "TP2" -> b.albumArtist = id3Text(body)
            "TALB", "TAL" -> b.album = id3Text(body)
            "TRCK", "TRK" -> b.track = number(id3Text(body))
            "TPOS", "TPA" -> b.disc = number(id3Text(body))
            "TYER", "TYE", "TDRC", "TDOR" -> if (b.year == 0) b.year = year(id3Text(body))
            "TCON", "TCO" -> b.genre = id3Text(body).replace(Regex("\\(\\d+\\)"), "").takeIf { g -> g.isNotBlank() && !g.all { it.isDigit() } }
            "APIC", "PIC" -> {
                val enc = body.u(0)
                var p = if (version == 2) 4 else body.indexOfZero(1) + 1
                if (p <= 0 || p >= body.size) return
                val type = body.u(p++)
                // The description, then the picture.
                p = if (enc == 1 || enc == 2) {
                    var q = p
                    while (q + 1 < body.size && (body[q].toInt() != 0 || body[q + 1].toInt() != 0)) q += 2
                    q + 2
                } else body.indexOfZero(p) + 1
                if (p in 1 until body.size) b.picture(type, body.copyOfRange(p, body.size))
            }
        }
    }

    private fun id3Text(body: ByteArray): String {
        val cs = when (body.u(0)) { 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; 3 -> Charsets.UTF_8; else -> Charsets.ISO_8859_1 }
        return String(body, 1, body.size - 1, cs).split('\u0000').map { it.trim().trim('﻿') }.filter { it.isNotEmpty() }.joinToString(", ")
    }

    private fun unsync(d: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(d.size)
        var i = 0
        while (i < d.size) {
            out.write(d[i].toInt())
            if (d.u(i) == 0xFF && i + 1 < d.size && d[i + 1].toInt() == 0) i++
            i++
        }
        return out.toByteArray()
    }

    // ---- FLAC, Ogg ----

    private suspend fun flac(r: Reader, offset: Long, b: Builder = Builder()): RawTags {
        var p = offset + 4
        while (true) {
            val h = r.at(p, 4)
            if (h.size < 4) break
            val type = h.u(0) and 0x7F
            val len = (h.u(1) shl 16) or (h.u(2) shl 8) or h.u(3)
            when (type) {
                0 -> r.at(p + 4, len).takeIf { it.size >= 18 }?.let { streamInfo(it, 0, b) }
                4 -> if (len <= MAX_TAG) vorbisComment(r.at(p + 4, len), 0, b)
                6 -> if (len <= MAX_TAG) flacPicture(r.at(p + 4, len), b)
            }
            p += 4 + len
            if (h.u(0) and 0x80 != 0) break
        }
        return b.build()
    }

    private fun streamInfo(d: ByteArray, at: Int, b: Builder) {
        val rate = (d.u(at + 10) shl 12) or (d.u(at + 11) shl 4) or (d.u(at + 12) shr 4)
        val total = ((d.u(at + 13) and 0xF).toLong() shl 32) or d.be32(at + 14)
        if (rate > 0) b.durationMs = total * 1000 / rate
    }

    private fun flacPicture(d: ByteArray, b: Builder) {
        if (d.size < 32) return
        val type = d.be32(0).toInt()
        var p = 8 + d.be32(4)
        if (p + 4 > d.size) return
        p += 4 + d.be32(p.toInt()) + 16
        if (p + 4 > d.size) return
        val len = d.be32(p.toInt())
        if (p + 4 + len > d.size) return
        b.picture(type, d.copyOfRange((p + 4).toInt(), (p + 4 + len).toInt()))
    }

    private fun vorbisComment(d: ByteArray, at: Int, b: Builder) {
        if (at + 8 > d.size) return
        var p = at + 4 + d.le32(at)
        if (p + 4 > d.size) return
        val count = d.le32(p.toInt())
        p += 4
        val seen = HashMap<String, MutableList<String>>()
        for (n in 0 until count) {
            if (p + 4 > d.size) break
            val len = d.le32(p.toInt())
            p += 4
            if (p + len > d.size) break
            val entry = String(d, p.toInt(), len.toInt(), Charsets.UTF_8)
            p += len
            val eq = entry.indexOf('=')
            if (eq > 0) seen.getOrPut(entry.substring(0, eq).uppercase()) { mutableListOf() } += entry.substring(eq + 1)
        }
        fun get(vararg keys: String) = keys.firstNotNullOfOrNull { seen[it] }?.filter { it.isNotBlank() }?.joinToString(", ")?.ifEmpty { null }
        get("TITLE")?.let { b.title = it }
        get("ARTIST")?.let { b.artist = it }
        get("ALBUM")?.let { b.album = it }
        get("ALBUMARTIST", "ALBUM ARTIST", "ALBUM_ARTIST")?.let { b.albumArtist = it }
        get("TRACKNUMBER", "TRACK")?.let { b.track = number(it) }
        get("DISCNUMBER", "DISC")?.let { b.disc = number(it) }
        get("DATE", "YEAR", "ORIGINALDATE")?.let { b.year = year(it) }
        get("GENRE")?.let { b.genre = it }
        seen["METADATA_BLOCK_PICTURE"]?.forEach { p64 -> runCatching { flacPicture(Base64.getMimeDecoder().decode(p64), b) } }
    }

    private suspend fun ogg(r: Reader): RawTags {
        val b = Builder()
        // The first two packets of the first stream: what it is, and its comments.
        val packets = ArrayList<ByteArray>()
        var packet = ByteArrayOutputStream()
        var pos = 0L
        var serial = -1L
        while (packets.size < 2 && pos < MAX_TAG) {
            val h = r.at(pos, 27)
            if (h.size < 27 || h.ascii(0, 4) != "OggS") break
            val segs = h.u(26)
            val table = r.at(pos + 27, segs)
            if (table.size < segs) break
            val bodySize = table.sumOf { it.toInt() and 0xFF }
            val s = h.le32(14)
            if (serial < 0) serial = s
            if (s == serial) {
                val body = r.at(pos + 27 + segs, bodySize)
                var p = 0
                for (t in table) {
                    val n = minOf(t.toInt() and 0xFF, body.size - p)
                    packet.write(body, p, n)
                    p += n
                    if (t.toInt() and 0xFF < 255) { packets += packet.toByteArray(); packet = ByteArrayOutputStream() }
                }
            }
            pos += 27 + segs + bodySize
        }
        val first = packets.getOrNull(0) ?: return b.build()
        var rate = 0L
        var skip = 0L
        when {
            first.size >= 16 && first.ascii(1, 6) == "vorbis" -> {
                rate = first.le32(12)
                packets.getOrNull(1)?.let { vorbisComment(it, 7, b) }
            }
            first.size >= 12 && first.ascii(0, 8) == "OpusHead" -> {
                rate = 48_000
                skip = (first.u(10) or (first.u(11) shl 8)).toLong()
                packets.getOrNull(1)?.let { vorbisComment(it, 8, b) }
            }
            first.size >= 35 && first.ascii(1, 4) == "FLAC" -> {
                streamInfo(first, 17, b)
                packets.getOrNull(1)?.let { vorbisComment(it, 4, b) }
            }
        }
        if (rate > 0) {
            val tailAt = maxOf(0, r.size - 65_536)
            val tail = r.at(tailAt, 65_536)
            val last = (tail.size - 14 downTo 0).firstOrNull { tail[it] == 'O'.code.toByte() && tail.ascii(it, 4) == "OggS" }
            if (last != null) {
                val granule = tail.le32(last + 6) or (tail.le32(last + 10) shl 32)
                if (granule > skip) b.durationMs = (granule - skip) * 1000 / rate
            }
        }
        return b.build()
    }

    // ---- MP4 ----

    private suspend fun mp4(r: Reader): RawTags {
        val b = Builder()
        var p = 0L
        while (p + 8 <= r.size) {
            val h = r.at(p, 16)
            if (h.size < 8) break
            var size = h.be32(0)
            if (size == 1L && h.size == 16) size = (h.be32(8) shl 32) or h.be32(12)
            if (size == 0L) size = r.size - p
            if (size < 8) break
            if (h.ascii(4, 4) == "moov") {
                if (size <= MAX_TAG * 2) boxes(r.at(p, size.toInt()), 8, size.toInt(), b)
                break
            }
            p += size
        }
        return b.build()
    }

    private fun boxes(d: ByteArray, from: Int, to: Int, b: Builder) {
        var p = from
        val end = minOf(to, d.size)
        while (p + 8 <= end) {
            val size = d.be32(p)
            if (size < 8 || p + size > end) break
            val next = (p + size).toInt()
            when (String(d, p + 4, 4, Charsets.ISO_8859_1)) {
                "mvhd" -> if (next - p >= 32) {
                    val long = d[p + 8].toInt() == 1
                    val scale = d.be32(p + if (long) 28 else 20)
                    val dur = if (long) (if (next - p >= 40) (d.be32(p + 32) shl 32) or d.be32(p + 36) else 0) else d.be32(p + 24)
                    if (scale > 0) b.durationMs = dur * 1000 / scale
                }
                "udta", "ilst" -> boxes(d, p + 8, next, b)
                // A "full" box in MP4; QuickTime files leave the version out.
                "meta" -> boxes(d, if (p + 16 <= next && d.ascii(p + 12, 4) == "hdlr") p + 8 else p + 12, next, b)
                "©nam" -> b.title = mp4Text(d, p, next)
                "©ART" -> b.artist = mp4Text(d, p, next)
                "aART" -> b.albumArtist = mp4Text(d, p, next)
                "©alb" -> b.album = mp4Text(d, p, next)
                "©day" -> b.year = year(mp4Text(d, p, next).orEmpty())
                "©gen" -> b.genre = mp4Text(d, p, next)
                "trkn" -> mp4Data(d, p, next)?.let { if (it.size >= 4) b.track = (it.u(2) shl 8) or it.u(3) }
                "disk" -> mp4Data(d, p, next)?.let { if (it.size >= 4) b.disc = (it.u(2) shl 8) or it.u(3) }
                "covr" -> mp4Data(d, p, next)?.let { b.picture(3, it) }
            }
            p = next
        }
    }

    /** What's in the "data" box inside an iTunes tag. */
    private fun mp4Data(d: ByteArray, box: Int, end: Int): ByteArray? {
        if (box + 24 > end || d.ascii(box + 12, 4) != "data") return null
        val stop = minOf(box + 8 + d.be32(box + 8), end.toLong()).toInt()
        return if (stop >= box + 24) d.copyOfRange(box + 24, stop) else null
    }

    private fun mp4Text(d: ByteArray, box: Int, end: Int) = mp4Data(d, box, end)?.let { String(it, Charsets.UTF_8) }

    // ---- WAV, AIFF ----

    private suspend fun chunks(r: Reader, littleEndian: Boolean): RawTags {
        val b = Builder()
        var p = 12L
        var byteRate = 0L
        while (p + 8 <= r.size) {
            val h = r.at(p, 8)
            if (h.size < 8) break
            val len = if (littleEndian) h.le32(4) else h.be32(4)
            val small = len <= MAX_TAG
            when (h.ascii(0, 4)) {
                "fmt " -> r.at(p + 8, 16).let { if (it.size >= 12) byteRate = it.le32(8) }
                "data" -> if (byteRate > 0) b.durationMs = minOf(len, r.size - p) * 1000 / byteRate
                "COMM" -> r.at(p + 8, 18).let { if (it.size == 18) {
                    // The rate is an 80-bit float.
                    val exp = (((it.u(8) and 0x7F) shl 8) or it.u(9)) - 16383
                    val rate = if (exp in 0..31) it.be32(10) shr (31 - exp) else 0L
                    if (rate > 0) b.durationMs = it.be32(2) * 1000 / rate
                } }
                "id3 ", "ID3 " -> if (small) id3(r.at(p + 8, len.toInt()), b)
                "LIST" -> if (small) {
                    val d = r.at(p + 8, len.toInt())
                    if (d.size > 4 && d.ascii(0, 4) == "INFO") {
                        var q = 4
                        while (q + 8 <= d.size) {
                            val n = d.le32(q + 4)
                            if (q + 8 + n > d.size) break
                            val text = String(d, q + 8, n.toInt(), Charsets.UTF_8).substringBefore('\u0000')
                            when (d.ascii(q, 4)) {
                                "INAM" -> b.title = b.title ?: text
                                "IART" -> b.artist = b.artist ?: text
                                "IPRD" -> b.album = b.album ?: text
                                "ICRD" -> if (b.year == 0) b.year = year(text)
                                "IGNR" -> b.genre = b.genre ?: text
                                "IPRT", "ITRK" -> if (b.track == 0) b.track = number(text)
                            }
                            q += 8 + n.toInt() + (n.toInt() and 1)
                        }
                    }
                }
            }
            p += 8 + len + (len and 1)
        }
        return b.build()
    }

    // ---- Bytes ----

    private fun ByteArray.u(i: Int) = this[i].toInt() and 0xFF
    private fun ByteArray.be32(i: Int): Long = (u(i).toLong() shl 24) or (u(i + 1).toLong() shl 16) or (u(i + 2).toLong() shl 8) or u(i + 3).toLong()
    private fun ByteArray.le32(i: Int): Long = u(i).toLong() or (u(i + 1).toLong() shl 8) or (u(i + 2).toLong() shl 16) or (u(i + 3).toLong() shl 24)
    private fun ByteArray.ascii(i: Int, n: Int) = if (i + n <= size) String(this, i, n, Charsets.ISO_8859_1) else ""
    private fun ByteArray.indexOfZero(from: Int): Int { for (i in from until size) if (this[i].toInt() == 0) return i; return -1 }
    private fun syncsafe(d: ByteArray, i: Int) = ((d.u(i) and 0x7F) shl 21) or ((d.u(i + 1) and 0x7F) shl 14) or ((d.u(i + 2) and 0x7F) shl 7) or (d.u(i + 3) and 0x7F)
    private fun number(s: String) = s.trim().takeWhile { it.isDigit() }.take(5).toIntOrNull() ?: 0
    private fun year(s: String) = Regex("\\d{4}").find(s)?.value?.toInt() ?: 0
}
