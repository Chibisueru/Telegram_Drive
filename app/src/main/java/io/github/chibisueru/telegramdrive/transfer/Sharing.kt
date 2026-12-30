package io.github.chibisueru.telegramdrive.transfer

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import io.github.chibisueru.telegramdrive.data.db.DriveDao
import io.github.chibisueru.telegramdrive.telegram.TgFiles
import io.github.chibisueru.telegramdrive.util.safeFileName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * Gets drive items ready for another app (the share sheet): files are downloaded (or taken from
 * the cache), folders each zipped with everything inside.
 */
class Sharing(private val context: Context, private val dao: DriveDao, private val files: TgFiles, private val runner: TransferRunner) {
    private val shareDir = File(context.cacheDir, "share")

    class Ready(val uris: List<Uri>, val mimeTypes: List<String>)

    suspend fun prepare(folderIds: List<String>, fileIds: List<String>, onProgress: (Float) -> Unit): Ready = withContext(Dispatchers.IO) {
        // Zips of earlier shares, once the other app has surely read them.
        shareDir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 6 * 3_600_000L }?.forEach { it.deleteRecursively() }
        val all = dao.allFiles().associateBy { it.id }
        val shared = fileIds.mapNotNull { all[it] }.filter { it.deletedAt == null }
        val folders = folderIds.mapNotNull { dao.folder(it) }
        val steps = (shared.size + folders.size).coerceAtLeast(1)
        val uris = ArrayList<Uri>(); val types = ArrayList<String>()
        var step = 0
        fun part(p: Float) = onProgress(((step + p) / steps).coerceIn(0f, 0.99f))
        for (f in shared) {
            val local = try {
                files.download(f.remoteId, priority = 32, messageId = f.messageId) { part(it) }
            } catch (e: CancellationException) {
                withContext(NonCancellable) { files.cancelDownload(f.remoteId) }
                throw e
            }
            uris += uriOf(local); types += f.mimeType
            step++
        }
        for (folder in folders) {
            val zip = File(shareDir, "${UUID.randomUUID()}/${safeFileName(folder.name)}.zip")
            zip.parentFile!!.mkdirs()
            try {
                zip.outputStream().buffered().use { out -> runner.writeZip(listOf(folder.id), emptyList(), out) { part(it) } }
            } catch (e: Throwable) {
                zip.parentFile!!.deleteRecursively()
                throw e
            }
            uris += uriOf(zip); types += "application/zip"
            step++
        }
        if (uris.isEmpty()) error("They no longer exist")
        Ready(uris, types)
    }

    private fun uriOf(file: File): Uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)

    companion object {
        // The share sheet for [ready]: one item with its own type, several with what their types have in common (two kinds of picture: any picture).
        fun intent(ready: Ready, title: String): Intent {
            val type = ready.mimeTypes.distinct().singleOrNull()
                ?: ready.mimeTypes.map { it.substringBefore('/') }.distinct().singleOrNull()?.let { "$it/*" }
                ?: "*/*"
            val send = if (ready.uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, ready.uris[0])
            else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(ready.uris))
            send.setType(type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // The grant reaches every file only through ClipData.
            send.clipData = ClipData.newRawUri(null, ready.uris[0]).apply { ready.uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
            return Intent.createChooser(send, title)
        }
    }
}
