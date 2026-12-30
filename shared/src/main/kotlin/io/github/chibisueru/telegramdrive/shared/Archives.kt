package io.github.chibisueru.telegramdrive.shared

import java.io.File
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** How several items download as one file: .zip on Windows and Android, .tar.zst on Linux. */
enum class ArchiveFormat(val extension: String) { ZIP(".zip"), TAR_ZST(".tar.zst") }

/** What goes in an archive, and where: folders with everything inside, files at the top. */
object ArchivePlan {
    /** A path inside the archive: a [file] ("Trip/Day 1/beach.jpg") or a [folder] ("Trip/Day 1/"). */
    data class Entry<D, F>(val path: String, val folder: D?, val file: F?)

    /**
     * The entries for [folders] (each with its subfolders and files, empty folders too) and
     * [files], all side by side at the top. Two things at the top with the same name get
     * " (2)" and so on, as do files of the same name in one folder; "/" in names becomes "-".
     */
    fun <D, F> plan(
        folders: List<D>, files: List<F>,
        folderName: (D) -> String, fileName: (F) -> String,
        subfolders: (D) -> List<D>, filesIn: (D) -> List<F>,
    ): List<Entry<D, F>> {
        val out = ArrayList<Entry<D, F>>()
        fun clean(name: String) = name.replace('/', '-').ifBlank { "_" }
        fun freeIn(taken: MutableSet<String>, name: String): String {
            var candidate = name
            val dot = name.lastIndexOf('.').takeIf { it > 0 } ?: name.length
            var n = 2
            while (!taken.add(candidate.lowercase())) candidate = name.substring(0, dot) + " ($n)" + name.substring(dot).also { n++ }
            return candidate
        }
        fun addFolder(d: D, path: String, depth: Int) {
            out += Entry(path, d, null)
            if (depth > 100) return
            val taken = HashSet<String>()
            for (sub in subfolders(d).sortedWith(compareBy(NaturalOrder) { folderName(it) })) addFolder(sub, path + freeIn(taken, clean(folderName(sub))) + "/", depth + 1)
            for (f in filesIn(d).sortedWith(compareBy(NaturalOrder) { fileName(it) })) out += Entry(path + freeIn(taken, clean(fileName(f))), null, f)
        }
        val top = HashSet<String>()
        for (d in folders) addFolder(d, freeIn(top, clean(folderName(d))) + "/", 0)
        for (f in files) out += Entry(freeIn(top, clean(fileName(f))), null, f)
        return out
    }

    /** The archive's name: the one folder's, else the folder the items are in ("Photos"), else "Telegram Drive". */
    fun name(singleFolder: String?, commonParent: String?) = (singleFolder ?: commonParent ?: "Telegram Drive").replace('/', '-').ifBlank { "Telegram Drive" }
}

/**
 * Writes a .zip. Pictures, video, music and archives are stored as they are (they don't shrink,
 * and squeezing them is slow); everything else is compressed. Big files and archives (Zip64) are
 * fine; names are UTF-8.
 */
class ZipWriter(out: OutputStream) : AutoCloseable {
    private val zip = ZipOutputStream(out.buffered(1 shl 20)).apply { setLevel(Deflater.DEFAULT_COMPRESSION) }

    fun folder(path: String, modified: Long) {
        zip.putNextEntry(ZipEntry(path.trimEnd('/') + "/").apply { if (modified > 0) time = modified })
        zip.closeEntry()
    }

    fun file(path: String, src: File, modified: Long) {
        val entry = ZipEntry(path)
        if (modified > 0) entry.time = modified
        if (src.extension.lowercase() in STORED) {
            // Stored entries need their size and checksum up front.
            val crc = CRC32()
            src.inputStream().use { input -> val buf = ByteArray(1 shl 20); while (true) { val n = input.read(buf); if (n < 0) break; crc.update(buf, 0, n) } }
            entry.method = ZipEntry.STORED
            entry.size = src.length(); entry.compressedSize = src.length(); entry.crc = crc.value
        }
        zip.putNextEntry(entry)
        src.inputStream().use { it.copyTo(zip, 1 shl 20) }
        zip.closeEntry()
    }

    override fun close() = zip.close()

    companion object {
        private val STORED = setOf(
            "jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "avif",
            "mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp",
            "mp3", "flac", "opus", "ogg", "oga", "m4a", "aac", "wma",
            "zip", "7z", "rar", "gz", "xz", "zst", "bz2", "tgz", "apk", "jar", "docx", "xlsx", "pptx", "odt", "ods", "pdf",
        )
    }
}
