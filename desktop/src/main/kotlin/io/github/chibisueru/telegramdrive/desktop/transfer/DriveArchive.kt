package io.github.chibisueru.telegramdrive.desktop.transfer

import com.github.luben.zstd.ZstdOutputStream
import io.github.chibisueru.telegramdrive.desktop.AppDirs
import io.github.chibisueru.telegramdrive.desktop.data.Drive
import io.github.chibisueru.telegramdrive.desktop.data.DriveFile
import io.github.chibisueru.telegramdrive.desktop.data.Folder
import io.github.chibisueru.telegramdrive.desktop.data.safeFileName
import io.github.chibisueru.telegramdrive.shared.ArchiveFormat
import io.github.chibisueru.telegramdrive.shared.ArchivePlan
import io.github.chibisueru.telegramdrive.shared.ZipWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import java.io.File
import java.util.Date

/** This computer's archive: .zip on Windows, where it opens by itself; .tar.zst elsewhere. */
val localArchiveFormat get() = if (AppDirs.isWindows) ArchiveFormat.ZIP else ArchiveFormat.TAR_ZST

/** "Photos" → "Photos.tar.zst" (or "Photos.zip"). */
fun archiveName(name: String, format: ArchiveFormat = localArchiveFormat) = safeFileName(name) + format.extension

/**
 * Drive folders and files saved as one archive: each folder with its files and subfolders (empty
 * ones too) inside, as in the drive, and the files beside them. A .tar.zst opens with `tar -xf`
 * and most archive managers; a .zip anywhere.
 */
object DriveArchive {
    /**
     * Writes the archive into [dir] ("Photos (2).zip" if the name is taken) and returns it.
     * [fetch] gets a file's bytes onto this computer (from Telegram), reporting 0..1.
     */
    suspend fun write(
        drive: Drive, fetch: suspend (DriveFile, (Float) -> Unit) -> File, folderIds: List<String>, fileIds: List<String>, name: String, format: ArchiveFormat,
        dir: File, onProgress: (Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val idx = drive.index.value
        val liveFolders = idx.folders.filter { it.deletedAt == null }
        val byId = liveFolders.associateBy { it.id }
        val folders = folderIds.mapNotNull { byId[it] }
        val topFiles = fileIds.mapNotNull { drive.file(it) }.filter { it.deletedAt == null }
        if (folders.isEmpty() && topFiles.isEmpty()) error("They no longer exist")
        val children = liveFolders.groupBy { it.parentId }
        val filesByFolder = idx.files.filter { it.deletedAt == null }.groupBy { it.folderId }
        val plan = ArchivePlan.plan(folders, topFiles, Folder::name, DriveFile::name, { children[it.id].orEmpty() }, { filesByFolder[it.id].orEmpty() })
        val total = plan.sumOf { it.file?.size ?: 0 }.coerceAtLeast(1)

        dir.mkdirs()
        val dest = freeFile(dir, name, format)
        val part = File(dir, ".${dest.name}.part")
        val temp = File(dir, ".${dest.name}.download")
        var done = 0L
        /** Each entry, with the file's bytes on this computer (null for a folder). */
        suspend fun each(write: (ArchivePlan.Entry<Folder, DriveFile>, File?) -> Unit) {
            for (e in plan) {
                currentCoroutineContext().ensureActive()
                val f = e.file
                if (f == null) { write(e, null); continue }
                // Telegram keeps what it downloads in its own cache, so nothing needs cleaning up here.
                val src = fetch(f) { p -> onProgress(((done + p * f.size) / total).toFloat().coerceIn(0f, 0.99f)) }
                write(e, src)
                done += f.size
                onProgress((done.toFloat() / total).coerceIn(0f, 0.99f))
            }
        }
        fun timeOf(e: ArchivePlan.Entry<Folder, DriveFile>) = e.file?.createdAt ?: e.folder?.createdAt ?: 0
        try {
            when (format) {
                ArchiveFormat.ZIP -> ZipWriter(part.outputStream()).use { zip ->
                    each { e, src -> if (src == null) zip.folder(e.path, timeOf(e)) else zip.file(e.path, src, timeOf(e)) }
                }
                ArchiveFormat.TAR_ZST -> ZstdOutputStream(part.outputStream().buffered(1 shl 20), 3).use { zstd ->
                    // Uses the cores while big folders compress; media hardly shrinks, so it's quick anyway.
                    runCatching { zstd.setWorkers(Runtime.getRuntime().availableProcessors().coerceIn(1, 8)) }
                    TarArchiveOutputStream(zstd).use { tar ->
                        tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                        tar.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)
                        each { e, src ->
                            val entry = TarArchiveEntry(e.path)
                            if (timeOf(e) > 0) entry.setModTime(Date(timeOf(e)))
                            if (src != null) entry.size = src.length()
                            tar.putArchiveEntry(entry)
                            src?.inputStream()?.use { it.copyTo(tar, 1 shl 20) }
                            tar.closeArchiveEntry()
                        }
                    }
                }
            }
            if (!part.renameTo(dest)) error("Couldn't save ${dest.name}")
            dest
        } catch (e: Throwable) {
            part.delete(); temp.delete()
            throw e
        }
    }

    /** [dir]/"Name.tar.zst", or "Name (2).tar.zst" and so on if that exists. */
    private fun freeFile(dir: File, name: String, format: ArchiveFormat): File {
        val base = safeFileName(name)
        var candidate = File(dir, base + format.extension)
        var n = 2
        while (candidate.exists()) candidate = File(dir, "$base ($n)${format.extension}").also { n++ }
        return candidate
    }
}
