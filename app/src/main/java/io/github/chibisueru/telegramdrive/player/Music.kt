package io.github.chibisueru.telegramdrive.player

import android.content.ComponentName
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import io.github.chibisueru.telegramdrive.data.db.FileEntity
import io.github.chibisueru.telegramdrive.shared.music.MusicControl
import io.github.chibisueru.telegramdrive.shared.music.NowPlaying
import io.github.chibisueru.telegramdrive.shared.music.RepeatMode
import io.github.chibisueru.telegramdrive.shared.music.Song
import io.github.chibisueru.telegramdrive.shared.music.SongTags
import io.github.chibisueru.telegramdrive.shared.music.shuffled
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * The app's handle on [MusicService]: starts tracks, exposes [now] for the player screen and the
 * mini player. All Media3 calls happen on the main thread.
 */
/** [coverFor]: the song's cover picture on this phone, for the notification and lock screen. */
class Music(
    private val context: Context,
    private val tagsFor: (String) -> SongTags? = { null },
    private val coverFor: (String) -> android.net.Uri? = { null },
) : MusicControl {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null
    private var connecting: Job? = null
    private var ticker: Job? = null
    private var artworkFor: ByteArray? = null
    private var artwork: ImageBitmap? = null
    /** Shuffling reorders the queue itself, so it shows what really plays next; this is how it was before. */
    private var shuffle = false
    private var unshuffled: List<MediaItem> = emptyList()

    private val _now = MutableStateFlow(NowPlaying())
    override val now: StateFlow<NowPlaying> = _now

    private suspend fun connect(): MediaController {
        controller?.let { if (it.isConnected) return it }
        val token = SessionToken(context, ComponentName(context, MusicService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        val c = suspendCancellableCoroutine { cont ->
            future.addListener({
                try { cont.resume(future.get()) } catch (e: Exception) { cont.resumeWithException(e) }
            }, ContextCompat.getMainExecutor(context))
            cont.invokeOnCancellation { MediaController.releaseFuture(future) }
        }
        c.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = publish()
            override fun onPlayerError(error: PlaybackException) {
                _now.value = _now.value.copy(error = error.message ?: "Can't play this file")
            }
        })
        controller = c
        publish()
        return c
    }

    /** Reconnects to music that's already playing (e.g. after the app was reopened). */
    fun attach() {
        if (controller?.isConnected == true || connecting?.isActive == true) return
        connecting = scope.launch { runCatching { connect() } }
    }

    private fun item(id: String, name: String): MediaItem {
        val tags = tagsFor(id)
        return MediaItem.Builder()
            .setMediaId(id)
            .setUri(TelegramDataSource.uriFor(id))
            // The name is only a fallback. What the library hasn't read yet comes from the file while it plays.
            .setMediaMetadata(
                MediaMetadata.Builder().setDisplayTitle(name.substringBeforeLast('.'))
                    .apply { tags?.title?.let { setTitle(it) }; tags?.artist?.let { setArtist(it) }; tags?.album?.let { setAlbumTitle(it) } }
                    // Replaces the picture inside the file (the folder's cover.jpg wins).
                    .apply { coverFor(id)?.let { setArtworkUri(it) } }
                    .build(),
            )
            .build()
    }
    private fun Song.item() = item(id, file.name)

    /** Plays [tracks] (a folder's music, in its sort order), starting at [startId]. */
    fun play(tracks: List<FileEntity>, startId: String) =
        start(tracks.map { item(it.id, it.name) }, tracks.indexOfFirst { it.id == startId }.coerceAtLeast(0), shuffled = false)

    override fun playSongs(songs: List<Song>, start: Song?, shuffle: Boolean) {
        if (songs.isEmpty()) return
        val first = songs.firstOrNull { it.id == start?.id }
        if (!shuffle) return start(songs.map { it.item() }, songs.indexOf(first).coerceAtLeast(0), shuffled = false)
        unshuffled = songs.map { it.item() }
        start(shuffled(unshuffled, unshuffled.firstOrNull { it.mediaId == first?.id }), 0, shuffled = true)
    }

    override fun resume(songs: List<Song>, index: Int, positionMs: Long, shuffle: Boolean) = start(songs.map { it.item() }, index, shuffle, positionMs)

    private fun start(items: List<MediaItem>, index: Int, shuffled: Boolean, positionMs: Long = 0) {
        scope.launch {
            val c = runCatching { connect() }.getOrElse { _now.value = NowPlaying(error = it.message); return@launch }
            shuffle = shuffled
            _now.value = _now.value.copy(error = null)
            c.setMediaItems(items, index, positionMs)
            c.prepare()
            c.play()
        }
    }

    override fun togglePlay() = withController { if (it.isPlaying) it.pause() else { if (it.playbackState == Player.STATE_ENDED) it.seekTo(0, 0); it.play() } }
    override fun next() = withController { if (it.hasNextMediaItem()) it.seekToNextMediaItem() else if (it.mediaItemCount > 0) it.seekTo(0, 0) }
    /** Restarts the track if it's past the first few seconds, else goes to the previous one. */
    override fun previous() = withController { it.seekToPrevious() }
    override fun seekTo(ms: Long) = withController { it.seekTo(ms) }
    override fun skipTo(index: Int) = withController { if (index < it.mediaItemCount) { it.seekTo(index, 0); it.play() } }
    override fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    /** Shuffles what's in the queue behind the song playing, or puts everything back in order. */
    override fun toggleShuffle() = withController { c ->
        if (c.mediaItemCount == 0) return@withController
        val items = (0 until c.mediaItemCount).map { c.getMediaItemAt(it) }
        val at = c.currentMediaItemIndex
        val current = items[at]
        if (!shuffle) {
            unshuffled = items
            arrange(c, emptyList(), items.filterIndexed { i, _ -> i != at }.shuffled())
        } else {
            // Songs added or removed meanwhile stay so.
            val left = items.map { it.mediaId }.toSet()
            val known = unshuffled.map { it.mediaId }.toSet()
            val order = unshuffled.filter { it.mediaId in left } + items.filter { it.mediaId !in known }
            val i = order.indexOfFirst { it.mediaId == current.mediaId }
            arrange(c, order.take(i.coerceAtLeast(0)), order.drop(i + 1))
        }
        shuffle = !shuffle
    }

    /** Puts [before] and [after] around the song playing, without interrupting it. */
    private fun arrange(c: MediaController, before: List<MediaItem>, after: List<MediaItem>) {
        val at = c.currentMediaItemIndex
        if (at + 1 < c.mediaItemCount) c.removeMediaItems(at + 1, c.mediaItemCount)
        if (at > 0) c.removeMediaItems(0, at)
        if (after.isNotEmpty()) c.addMediaItems(1, after)
        if (before.isNotEmpty()) c.addMediaItems(0, before)
    }

    override fun playNext(songs: List<Song>) = insert(songs) { it.currentMediaItemIndex + 1 }
    override fun addToQueue(songs: List<Song>) = insert(songs) { it.mediaItemCount }
    private fun insert(songs: List<Song>, at: (MediaController) -> Int) = withController { c ->
        if (c.mediaItemCount == 0) start(songs.map { it.item() }, 0, shuffled = false)
        else c.addMediaItems(at(c), songs.map { it.item() })
    }

    override fun removeFromQueue(index: Int) = withController { c ->
        when {
            index !in 0 until c.mediaItemCount -> Unit
            c.mediaItemCount == 1 -> { c.stop(); c.clearMediaItems() }
            else -> c.removeMediaItem(index)
        }
    }

    /** Stops the music and closes the notification. */
    override fun stop() = withController {
        it.stop()
        it.clearMediaItems()
    }

    private fun withController(block: (MediaController) -> Unit) {
        // (Media3 wants its own thread.)
        scope.launch { runCatching { block(connect()); publish() } }
    }

    private fun publish() {
        val c = controller ?: return
        val queue = (0 until c.mediaItemCount).map { c.getMediaItemAt(it) }
        if (queue.isEmpty()) shuffle = false
        val meta = c.mediaMetadata
        val art = meta.artworkData
        if (!art.contentEquals(artworkFor)) {
            artworkFor = art
            artwork = art?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() }
        }
        val index = if (queue.isEmpty()) -1 else c.currentMediaItemIndex
        val id = queue.getOrNull(index)?.mediaId
        _now.value = _now.value.copy(
            queue = queue.map { it.mediaId },
            index = index,
            title = meta.title?.toString() ?: meta.displayTitle?.toString().orEmpty(),
            artist = (meta.artist ?: meta.albumArtist)?.toString(),
            album = meta.albumTitle?.toString(),
            cover = artwork,
            playing = c.isPlaying,
            buffering = c.playbackState == Player.STATE_BUFFERING,
            positionMs = c.currentPosition.coerceAtLeast(0),
            durationMs = c.duration.takeIf { it > 0 } ?: 0,
            repeat = when (c.repeatMode) { Player.REPEAT_MODE_ALL -> RepeatMode.ALL; Player.REPEAT_MODE_ONE -> RepeatMode.ONE; else -> RepeatMode.OFF },
            shuffle = shuffle,
            error = _now.value.error?.takeIf { id == _now.value.currentId && c.playerError != null },
        )
        // Move the seek bar while playing.
        if (c.isPlaying && ticker?.isActive != true) {
            ticker = scope.launch {
                while (isActive && controller?.isPlaying == true) {
                    controller?.let { _now.value = _now.value.copy(positionMs = it.currentPosition.coerceAtLeast(0)) }
                    delay(500)
                }
            }
        }
    }
}
