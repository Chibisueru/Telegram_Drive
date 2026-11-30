package io.github.chibisueru.telegramdrive.ui.viewer

import androidx.annotation.OptIn
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import io.github.peerless2012.ass.media.AssHandler
import io.github.peerless2012.ass.media.AssHandlerConfig
import io.github.peerless2012.ass.media.kt.withAssMkvSupport
import io.github.peerless2012.ass.media.kt.withAssSupport
import io.github.peerless2012.ass.media.parser.AssSubtitleParserFactory
import io.github.peerless2012.ass.media.type.AssRenderType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import io.github.chibisueru.telegramdrive.AppContainer
import io.github.chibisueru.telegramdrive.data.db.FileEntity
import io.github.chibisueru.telegramdrive.player.TelegramDataSource
import io.github.chibisueru.telegramdrive.data.folderSortKey
import io.github.chibisueru.telegramdrive.data.sortFiles
import io.github.chibisueru.telegramdrive.util.FileKind
import io.github.chibisueru.telegramdrive.util.kindOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

sealed interface CacheState {
    data object Idle : CacheState
    data class Loading(val progress: Float) : CacheState
    data class Ready(val file: File) : CacheState
    data class Failed(val message: String) : CacheState
}

/** Subtitle files that can go with a video. */
fun isSubtitleFile(name: String) = subtitleMimeType(name) != null

private fun subtitleMimeType(name: String): String? = when (name.substringAfterLast('.', "").lowercase()) {
    "srt" -> MimeTypes.APPLICATION_SUBRIP
    "vtt" -> MimeTypes.TEXT_VTT
    "ass", "ssa" -> MimeTypes.TEXT_SSA
    "ttml", "dfxp" -> MimeTypes.APPLICATION_TTML
    else -> null
}

private const val MAX_SIDE_SUBTITLES = 8
private const val MAX_FOLDER_FONTS = 30
private const val MAX_FONT_BYTES = 30_000_000L
private val FONT_EXTENSIONS = setOf("ttf", "otf", "ttc", "otc")

/** Whether the bundled libass loads on this phone; without it subtitles get the player's basic styling. */
private val libassRuns: Boolean by lazy { runCatching { io.github.peerless2012.ass.Ass().release() }.isSuccess }

class ViewerViewModel(private val c: AppContainer, private val fileId: String) : ViewModel() {
    val file: StateFlow<FileEntity?> = c.dao.fileFlow(fileId).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        markOpened(fileId)
    }

    /** For the "Recent" view. */
    fun markOpened(id: String) = viewModelScope.launch { c.repository.markOpened(id) }

    /** Subtitle files in the opened file's folder (kept up to date by [gallery]). */
    @Volatile private var subtitleFiles: List<FileEntity> = emptyList()
    @Volatile private var fontFiles: List<FileEntity> = emptyList()

    /**
     * The files you can step through from the opened one, from its folder in that folder's sort
     * order: photos and videos (swipe between them), or the music (the play queue).
     * Null until loaded, or when the opened file is neither.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val gallery: StateFlow<List<FileEntity>?> = file
        .map { it?.takeIf { f -> f.deletedAt == null && groupOf(f) != null } }
        .distinctUntilChangedBy { it?.folderId to (it?.let(::groupOf)) }
        .flatMapLatest { opened ->
            if (opened == null) flowOf(null)
            else combine(c.dao.filesIn(opened.folderId), c.settings.flow) { files, s ->
                // Subtitle files in the folder go along with its videos (see showVideo).
                subtitleFiles = files.filter { isSubtitleFile(it.name) }
                fontFiles = files.filter { it.name.substringAfterLast('.', "").lowercase() in FONT_EXTENSIONS }
                val group = groupOf(opened)
                sortFiles(files.filter { groupOf(it) == group }, s.sortFor(folderSortKey(opened.folderId)))
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private fun groupOf(f: FileEntity): String? = when (kindOf(f.mimeType, f.name)) {
        FileKind.IMAGE, FileKind.VIDEO -> "media"
        FileKind.AUDIO -> "music"
        else -> null
    }

    /** Starts the folder's music at the opened track, unless it's already the one playing. */
    fun playMusic(tracks: List<FileEntity>, startId: String) {
        if (c.music.state.value.current?.fileId == startId) return
        c.music.play(tracks.ifEmpty { listOfNotNull(file.value) }, startId)
    }

    val music get() = c.music

    /** Gets any file (e.g. the image currently on screen) as a local file, then calls [onReady]. */
    fun withLocalFile(entity: FileEntity, onReady: (File) -> Unit) = viewModelScope.launch {
        try {
            onReady(c.files.download(entity.remoteId, priority = 32, messageId = entity.messageId))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            _events.send(e.message ?: "Download failed")
        }
    }

    private val _cache = MutableStateFlow<CacheState>(CacheState.Idle)
    val cache: StateFlow<CacheState> = _cache
    private var cacheJob: Job? = null

    private val _events = Channel<String>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    /**
     * The player of the video page on screen. Kept here (not in the composable) so playback
     * survives rotation and fullscreen toggles. Each video gets a new one: the subtitle renderer
     * holds that video's fonts and styles, and only gives them back when it's released.
     */
    private var _player: ExoPlayer? = null
    /** Draws the video's styled (ASS/SSA) subtitles; null if libass doesn't run on this phone. */
    var assHandler: AssHandler? = null
        private set
    private var fontJob: Job? = null
    private var streamingRemoteId: String? = null

    @OptIn(UnstableApi::class)
    private fun newPlayer(): ExoPlayer {
        releasePlayer()
        val ass = if (libassRuns) AssHandler(AssRenderType.OVERLAY_OPEN_GL, AssHandlerConfig(maxRenderPixels = 2560 * 1440)) else null
        val builder = ExoPlayer.Builder(c.context)
        if (ass == null) {
            builder.setMediaSourceFactory(DefaultMediaSourceFactory(c.mediaDataSourceFactory))
        } else {
            val parsers = AssSubtitleParserFactory(ass)
            builder.setMediaSourceFactory(
                DefaultMediaSourceFactory(c.mediaDataSourceFactory, DefaultExtractorsFactory().withAssMkvSupport(parsers, ass))
                    .setSubtitleParserFactory(parsers) // subtitle files next to the video
            )
            builder.setRenderersFactory(DefaultRenderersFactory(c.context).withAssSupport(ass))
        }
        return builder.setAudioAttributes(
            androidx.media3.common.AudioAttributes.Builder()
                .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            /* handleAudioFocus = */ true, // pauses the music player while a video plays
        )
        .build()
        .also {
            ass?.init(it)
            assHandler = ass
            _player = it
        }
    }

    private fun releasePlayer() {
        fontJob?.cancel()
        _player?.release()
        _player = null
        assHandler?.release()
        assHandler = null
    }

    /** Loads [entity] into the video player (if it isn't already) and starts it. */
    fun showVideo(entity: FileEntity): ExoPlayer {
        val current = _player?.takeIf { it.currentMediaItem?.mediaId == entity.id }
        val p = current ?: newPlayer()
        if (current == null) {
            // Stop fetching the video we swiped away from.
            streamingRemoteId?.takeIf { it != entity.remoteId }?.let { old -> c.scope.launch { c.files.cancelDownload(old) } }
            streamingRemoteId = entity.remoteId
            p.setMediaItem(
                MediaItem.Builder().setMediaId(entity.id).setUri(TelegramDataSource.uriFor(entity.id))
                    .setSubtitleConfigurations(sideSubtitles(entity))
                    .build()
            )
            p.prepare()
            assHandler?.let { addFolderFonts(it) }
        }
        p.playWhenReady = true
        return p
    }

    /** Pauses [fileId]'s video, unless another one has taken over already. */
    fun pauseVideo(fileId: String) { _player?.takeIf { it.currentMediaItem?.mediaId == fileId }?.pause() }

    /** Fonts in the video's folder, for styled subtitles whose video doesn't bring them. */
    @OptIn(UnstableApi::class)
    private fun addFolderFonts(ass: AssHandler) {
        val fonts = fontFiles.filter { it.size < MAX_FONT_BYTES }.take(MAX_FOLDER_FONTS)
        if (fonts.isEmpty()) return
        fontJob = viewModelScope.launch(Dispatchers.IO) {
            for (f in fonts) {
                val local = runCatching { c.files.download(f.remoteId, priority = 8, messageId = f.messageId) }.getOrNull() ?: continue
                ensureActive()
                runCatching { ass.addFont(f.name, local.readBytes()) }
            }
        }
    }

    /**
     * Subtitle files from the video's folder, offered as extra subtitle tracks. One named like
     * the video ("Movie.srt", "Movie.en.srt") is switched on by default. Files named like the
     * video come first; at most [MAX_SIDE_SUBTITLES], as the player reads each one.
     */
    private fun sideSubtitles(video: FileEntity): List<MediaItem.SubtitleConfiguration> {
        val base = video.name.substringBeforeLast('.').lowercase()
        return subtitleFiles
            .mapNotNull { f -> subtitleMimeType(f.name)?.let { f to it } }
            .sortedByDescending { (f, _) -> f.name.lowercase().startsWith(base) }
            .take(MAX_SIDE_SUBTITLES)
            .map { (f, mime) ->
                MediaItem.SubtitleConfiguration.Builder(TelegramDataSource.uriFor(f.id))
                    .setId(f.id).setMimeType(mime).setLabel(f.name)
                    .setSelectionFlags(if (f.name.lowercase().startsWith(base)) C.SELECTION_FLAG_DEFAULT else 0)
                    .build()
            }
    }

    /** Downloads the file to the cache for viewers that need the whole file (images, PDF, text). */
    fun ensureCached(onReady: ((File) -> Unit)? = null) {
        (cache.value as? CacheState.Ready)?.let { ready ->
            if (ready.file.exists()) { onReady?.invoke(ready.file); return }
        }
        if (cacheJob?.isActive == true && onReady == null) return
        val entity = file.value ?: return
        cacheJob?.cancel()
        cacheJob = viewModelScope.launch {
            _cache.value = CacheState.Loading(0f)
            try {
                val f = c.files.download(entity.remoteId, priority = 32, messageId = entity.messageId) { _cache.value = CacheState.Loading(it) }
                _cache.value = CacheState.Ready(f)
                onReady?.invoke(f)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                _cache.value = CacheState.Failed(e.message ?: "Download failed")
            }
        }
    }

    fun download(entity: FileEntity? = file.value) {
        entity ?: return
        viewModelScope.launch {
            c.repository.enqueueDownload(entity)
            _events.send("Saving to Downloads/Telegram Drive")
        }
    }

    override fun onCleared() {
        releasePlayer()
        // Stop downloading what the user no longer looks at (finished files stay cached).
        streamingRemoteId?.let { id -> c.scope.launch { c.files.cancelDownload(id) } }
        val remoteId = file.value?.remoteId
        if (remoteId != null && cacheJob?.isActive == true) c.scope.launch { c.files.cancelDownload(remoteId) }
    }
}
