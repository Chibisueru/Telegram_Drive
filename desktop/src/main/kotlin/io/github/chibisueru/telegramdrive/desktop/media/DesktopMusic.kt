package io.github.chibisueru.telegramdrive.desktop.media

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import io.github.chibisueru.telegramdrive.desktop.AppContainer
import io.github.chibisueru.telegramdrive.desktop.AppDirs
import io.github.chibisueru.telegramdrive.desktop.data.FileKind
import io.github.chibisueru.telegramdrive.desktop.data.kindOf
import io.github.chibisueru.telegramdrive.desktop.telegram.LoginStep
import io.github.chibisueru.telegramdrive.desktop.telegram.get
import io.github.chibisueru.telegramdrive.shared.music.ByteSource
import io.github.chibisueru.telegramdrive.shared.music.FolderCovers
import io.github.chibisueru.telegramdrive.shared.music.MusicData
import io.github.chibisueru.telegramdrive.shared.music.MusicPlatform
import io.github.chibisueru.telegramdrive.shared.music.TrackFile
import io.github.chibisueru.telegramdrive.shared.music.TrackFolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.Surface
import java.io.IOException
import java.io.RandomAccessFile

/** The music library's way to the drive, Telegram and the player. */
class DesktopMusic(private val c: AppContainer) : MusicPlatform {
    override val files = c.drive.index.map { idx ->
        idx.files.filter { it.deletedAt == null && kindOf(it.mimeType, it.name) == FileKind.AUDIO }
            .map { TrackFile(it.id, it.folderId, it.name, it.mimeType, it.size, it.createdAt, it.starred) }
    }.distinctUntilChanged()
    override val folders = c.drive.index.map { idx ->
        val plain = idx.folders.filter { it.deletedAt == null }.map { TrackFolder(it.id, it.parentId, it.name) }
        val covers = FolderCovers.pick(idx.files.filter { it.deletedAt == null }.map { TrackFile(it.id, it.folderId, it.name, it.mimeType, it.size, it.createdAt, it.starred) }, plain)
        plain.map { it.copy(cover = covers[it.id]) }
    }.distinctUntilChanged()
    override val data = c.drive.music
    override fun change(sync: Boolean, change: (MusicData) -> MusicData) = c.drive.changeMusic(sync, change)
    override val control get() = c.music
    override val online = c.telegram.step.map { it is LoginStep.Ready && c.settings.current.isConfigured }
    override val networkAllowed = flowOf(true)

    override suspend fun open(id: String): ByteSource {
        val file = c.drive.file(id) ?: throw IOException("The file is gone")
        val client = c.telegram.awaitReady()
        val td = c.files.resolve(file.remoteId, file.messageId)
        return object : ByteSource {
            override val size = file.size
            override suspend fun read(offset: Long, length: Int): ByteArray = withContext(Dispatchers.IO) {
                val want = minOf(length.toLong(), size - offset).toInt()
                if (want <= 0) return@withContext ByteArray(0)
                // Downloads just this part of the file.
                val f = client.downloadFile(td.id, 4, offset, want.toLong(), true).get()
                val have = if (f.local.isDownloadingCompleted) size - offset else client.getFileDownloadedPrefixSize(td.id, offset).get().size
                if (have < want) throw IOException("Part of the file didn't arrive")
                RandomAccessFile(f.local.path, "r").use { raf -> raf.seek(offset); ByteArray(want).also { raf.readFully(it) } }
            }
        }
    }

    override fun trash(id: String) = c.drive.trash(listOf(id), emptyList())
    override fun untrash(id: String) = c.drive.restore(listOf(id), emptyList())
    override fun download(ids: List<String>) = c.transfers.download(ids)

    override fun decode(image: ByteArray): ImageBitmap? = runCatching { Image.makeFromEncoded(image).toComposeImageBitmap() }.getOrNull()

    override fun shrink(image: ByteArray): ByteArray? = runCatching {
        val img = Image.makeFromEncoded(image)
        val scale = minOf(1f, SIZE / minOf(img.width, img.height))
        val w = (img.width * scale).toInt().coerceAtLeast(1)
        val h = (img.height * scale).toInt().coerceAtLeast(1)
        Surface.makeRasterN32Premul(w, h).use { s ->
            s.canvas.clear(-1)
            s.canvas.drawImageRect(img, Rect.makeWH(img.width.toFloat(), img.height.toFloat()), Rect.makeWH(w.toFloat(), h.toFloat()), SamplingMode.MITCHELL, null, true)
            s.makeImageSnapshot().encodeToData(EncodedImageFormat.JPEG, 85)?.bytes
        }
    }.getOrNull()

    override val dataDir get() = AppDirs.data
    override val cacheDir get() = AppDirs.cache

    private companion object { const val SIZE = 500f }
}
