package io.github.chibisueru.telegramdrive.desktop

import io.github.chibisueru.telegramdrive.desktop.data.Drive
import io.github.chibisueru.telegramdrive.desktop.data.SettingsStore
import io.github.chibisueru.telegramdrive.desktop.telegram.LoginStep
import io.github.chibisueru.telegramdrive.desktop.telegram.Telegram
import io.github.chibisueru.telegramdrive.desktop.telegram.TgFiles
import io.github.chibisueru.telegramdrive.desktop.transfer.Transfers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Everything the app shares, created once at start. */
class AppContainer {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsStore()
    val telegram = Telegram(scope)
    val files = TgFiles(telegram).also { f -> f.chatId = { settings.current.chatId } }
    val drive = Drive(scope, telegram, files, settings)
    val transfers = Transfers(scope, drive, files, settings)
    /** Feeds the built-in players straight from Telegram. */
    val stream = io.github.chibisueru.telegramdrive.desktop.media.StreamServer(telegram, files)
    val music = io.github.chibisueru.telegramdrive.desktop.media.Music(
        scope, stream, settings.current.volume, saveVolume = { v -> settings.update { it.copy(volume = v) } }, fileFor = { id -> drive.file(id) },
    )
    /** The music library. */
    val musicCenter = io.github.chibisueru.telegramdrive.shared.music.MusicCenter(scope, io.github.chibisueru.telegramdrive.desktop.media.DesktopMusic(this))

    /** This computer's name, put after a kept copy of a note ("Plan (from Laptop)"). */
    val deviceName: String = runCatching { java.net.InetAddress.getLocalHost().hostName }.getOrNull()?.substringBefore('.')?.ifBlank { null } ?: "this computer"
    /** Signed in, with a drive channel: the drive can be read and written. */
    val online: Boolean get() = settings.current.isConfigured && telegram.step.value is LoginStep.Ready
    /** Markdown files in the drive, for the editor. */
    val texts = io.github.chibisueru.telegramdrive.desktop.telegram.DriveTexts(drive, files, settings)
    /** Sends drive files to other Telegram chats. */
    val send = io.github.chibisueru.telegramdrive.desktop.telegram.DriveSend(telegram, drive, settings)
    private val notesApi = io.github.chibisueru.telegramdrive.desktop.telegram.DriveNotesApi(drive, texts)
    /** Notes (files in the drive's Notes folder), kept here too so they work offline. */
    val notes = io.github.chibisueru.telegramdrive.shared.notes.NotesStore(
        scope, java.io.File(AppDirs.data, "notes.json"),
        api = { if (online) notesApi else null }, device = deviceName,
    )

    /** The video on screen, if any: pauses when its window goes away. */
    @Volatile var video: io.github.chibisueru.telegramdrive.desktop.media.MediaEngine? = null

    init {
        val s = settings.current
        if (s.isConfigured) telegram.resume(s.apiId, s.apiHash)
        scope.launch { notes.load() }
        musicCenter.start()
        scope.launch {
            var purged = false
            // Pick up changes made on phones or other computers, every 30 seconds (new index posts trigger a refresh right away, see Drive).
            while (true) {
                telegram.step.first { it is LoginStep.Ready }
                if (settings.current.isConfigured) {
                    if (!purged) { purged = true; runCatching { drive.purgeOldTrash() } }
                    runCatching { drive.refreshIfChanged() }
                    runCatching { notes.sync() }
                }
                delay(30_000)
            }
        }
    }

    /** Called when the window gets focus: check right away instead of waiting for the next minute. */
    fun refreshSoon() {
        if (settings.current.isConfigured && telegram.step.value is LoginStep.Ready) {
            scope.launch { runCatching { drive.refreshIfChanged() }; runCatching { notes.sync() } }
        }
    }
}
