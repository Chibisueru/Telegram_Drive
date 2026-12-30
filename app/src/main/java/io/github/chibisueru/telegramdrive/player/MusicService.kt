package io.github.chibisueru.telegramdrive.player

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.common.MediaMetadata
import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import io.github.chibisueru.telegramdrive.R
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import io.github.chibisueru.telegramdrive.MainActivity
import io.github.chibisueru.telegramdrive.container

/**
 * Plays music from the drive in the background, streamed straight from Telegram. Media3 shows
 * the media notification and lock screen controls; the app talks to it through a MediaController.
 */
@OptIn(UnstableApi::class)
class MusicService : MediaSessionService() {
    private var session: MediaSession? = null
    private val scope = MainScope()
    /** The playing song's file ID, for the heart button. */
    private val currentId = MutableStateFlow<String?>(null)

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(applicationContext.container.mediaDataSourceFactory))
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true) // pause when headphones are unplugged
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java)
                .putExtra(MainActivity.EXTRA_OPEN_MUSIC, true)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // Tracks without tags show their file name in the notification and on the lock screen.
        setMediaNotificationProvider(object : DefaultMediaNotificationProvider(this) {
            override fun getNotificationContentTitle(metadata: MediaMetadata): CharSequence? = metadata.title ?: metadata.displayTitle
            override fun getNotificationContentText(metadata: MediaMetadata): CharSequence? =
                metadata.artist ?: metadata.albumArtist ?: metadata.albumTitle
        }.apply { setSmallIcon(R.drawable.ic_stat_drive) })
        session = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .setCallback(object : MediaSession.Callback {
                // Controllers don't pass URIs along; rebuild each track's stream address from its ID.
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(
                    mediaItems.map { it.buildUpon().setUri(TelegramDataSource.uriFor(it.mediaId)).build() }.toMutableList()
                )

                // The notification and lock screen may use the heart button.
                override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
                    MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(
                            MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(LIKE).build()
                        )
                        .build()

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle,
                ): ListenableFuture<SessionResult> {
                    if (customCommand.customAction == LIKE.customAction) {
                        val center = applicationContext.container.musicCenter
                        val song = currentId.value?.let { center.library.value.all[it] }
                        if (song != null) center.setLiked(song, !song.liked)
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
            })
            .build()
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                currentId.value = player.currentMediaItem?.mediaId
            }
        })
        currentId.value = player.currentMediaItem?.mediaId
        // The heart follows the song's liked state, whether it changes here or in the app.
        scope.launch {
            val center = applicationContext.container.musicCenter
            combine(currentId, center.library) { id, library -> id?.let { library.all[it] }?.liked }
                .distinctUntilChanged()
                .collect { liked -> session?.setMediaButtonPreferences(heart(liked)) }
        }
    }

    private companion object {
        val LIKE = SessionCommand("io.github.chibisueru.telegramdrive.LIKE", Bundle.EMPTY)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** Swiping the app away stops the music unless it's playing. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    /** The heart button for a song that is [liked], none when the song isn't in the music library. */
    private fun heart(liked: Boolean?): List<CommandButton> = if (liked == null) emptyList() else listOf(
        CommandButton.Builder(if (liked) CommandButton.ICON_HEART_FILLED else CommandButton.ICON_HEART_UNFILLED)
            .setDisplayName(if (liked) "Remove from Liked" else "Like")
            .setSessionCommand(LIKE)
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()
    )

    override fun onDestroy() {
        scope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}
