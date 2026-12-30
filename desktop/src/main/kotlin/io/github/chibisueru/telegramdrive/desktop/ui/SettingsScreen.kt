package io.github.chibisueru.telegramdrive.desktop.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.SnackbarHostState
import io.github.chibisueru.telegramdrive.shared.ui.Choice
import io.github.chibisueru.telegramdrive.shared.ui.SettingsState
import io.github.chibisueru.telegramdrive.shared.ui.SettingRow
import io.github.chibisueru.telegramdrive.shared.ui.SettingGroup
import io.github.chibisueru.telegramdrive.shared.ui.SettingPage
import io.github.chibisueru.telegramdrive.shared.ui.SettingsPages
import io.github.chibisueru.telegramdrive.shared.music.PlayerColorsChoice
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Sync
import io.github.chibisueru.telegramdrive.shared.music.MusicFoldersDialog
import io.github.chibisueru.telegramdrive.shared.music.ScanState
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.chibisueru.telegramdrive.desktop.AppContainer
import io.github.chibisueru.telegramdrive.desktop.AppDirs
import io.github.chibisueru.telegramdrive.desktop.data.SyncState
import io.github.chibisueru.telegramdrive.desktop.data.formatSize
import io.github.chibisueru.telegramdrive.desktop.data.openUrl
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun SettingsScreen(c: AppContainer, state: SettingsState, onSignedOut: () -> Unit, onDuplicates: () -> Unit = {}) {
    val dupes by c.musicCenter.duplicates.collectAsState()
    val s by c.settings.flow.collectAsState()
    val idx by c.drive.index.collectAsState()
    val sync by c.drive.syncState.collectAsState()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }
    var musicFolders by remember { mutableStateOf(false) }

    val snackbar = remember { SnackbarHostState() }
    val onMessage: (String) -> Unit = { text -> scope.launch { snackbar.showSnackbar(text) } }
    fun run(done: String, block: suspend () -> Unit) = scope.launch {
        busy = true
        try { block(); onMessage(done) } catch (e: Exception) { onMessage(e.message ?: "Something went wrong") }
        busy = false
    }

    val look by SystemLookWatcher.look.collectAsState()
    val library by c.musicCenter.library.collectAsState()
    val scan by c.musicCenter.scan.collectAsState()
    val quit = LocalQuit.current
    val live = idx.files.filter { it.deletedAt == null }
    val syncText = when (val st = sync) {
        SyncState.Syncing -> "Saving…"
        is SyncState.Failed -> "Last attempt failed: ${st.message}"
        SyncState.Idle -> if (s.lastSyncAt > 0) "Last saved " + DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(s.lastSyncAt)) else "Not saved yet"
    }
    val pages = listOf(
        SettingPage("Look", listOf(
            SettingGroup("Colors", listOf(
                SettingRow(Icons.Filled.DarkMode, "Theme", below = { Choice(listOf("System", "Light", "Dark"), s.themeMode, Modifier.widthIn(max = 520.dp)) { i -> c.settings.update { it.copy(themeMode = i) } } }),
                SettingRow(Icons.Filled.ColorLens, "Use system accent color",
                    if (look.palette != null) "Colors follow your desktop's color scheme" else if (look.accent != null) "Colors follow your desktop's accent color" else "Your desktop doesn't set an accent color, so the app's own Telegram blue is used",
                    checked = s.systemAccent) { c.settings.update { it.copy(systemAccent = !it.systemAccent) } },
                SettingRow(Icons.Filled.LibraryMusic, "Music player colors", "From each song's album art, or the same as everywhere else in the app",
                    below = { PlayerColorsChoice(c.musicCenter, "App colors", Modifier.widthIn(max = 520.dp)) }),
            )),
        )),
        SettingPage("Music", listOf(
            SettingGroup("Library", listOf(
                SettingRow(Icons.Filled.FolderOpen, "Music folders", if (library.roots.isEmpty()) "Not chosen yet" else library.roots.joinToString { library.folderName(it) }) { musicFolders = true },
                SettingRow(Icons.Filled.Sync, "Scan songs", when (val st = scan) {
                    is ScanState.Running -> "Reading titles, artists and covers: ${st.done} of ${st.total}"
                    is ScanState.Waiting -> st.reason
                    ScanState.Idle -> "Reads titles, artists and covers of new songs. Happens by itself, too."
                }) { c.musicCenter.scanNow(); c.musicCenter.message.value?.let { onMessage(it.text); c.musicCenter.message.value = null } },
                SettingRow(Icons.Filled.ContentCopy, "Duplicates", dupes.let { g -> if (g.isEmpty()) "No songs look like copies" else "${g.size} to look at: keep one, keep all as one, or not the same" }) { onDuplicates() },
            )),
        )),
        SettingPage("Files", listOf(
            SettingGroup("Downloads", listOf(
                SettingRow(Icons.Filled.Folder, "Save downloads to", s.downloadFolder.absolutePath) {
                    Pickers.pickFolder("Save downloads to", s.downloadFolder)?.let { dir -> c.settings.update { it.copy(downloadDir = dir.absolutePath) } }
                },
                SettingRow(Icons.Filled.CleaningServices, "Clear cache", "Deletes thumbnails and files opened on this computer. Nothing is deleted from Telegram.", enabled = !busy) {
                    run("Cache cleared") { c.files.clearCache(); java.io.File(AppDirs.cache, "open").deleteRecursively() }
                },
            )),
        )),
        SettingPage("App", listOf(
            SettingGroup("Background", listOf(
                SettingRow(Icons.Filled.PushPin, "Keep running when the window is closed", "Uploads, downloads and music go on. Open the app again from its tray icon or the app menu.",
                    checked = s.keepRunning) { c.settings.update { it.copy(keepRunning = !it.keepRunning) } },
                SettingRow(Icons.Filled.PowerSettingsNew, "Quit Telegram Drive", if (AppDirs.isMac) "⌘Q" else "Ctrl+Q") { quit() },
            )),
            SettingGroup("About", listOf(
                SettingRow(Icons.Filled.Code, "Telegram Drive ${AppDirs.version}", "Source code and updates on GitHub") { openUrl("https://github.com/Chibisueru/Telegram_Drive") },
            )),
        )),
        SettingPage("Account", listOf(
            SettingGroup("Telegram", listOf(
                SettingRow(Icons.Filled.AccountCircle, s.accountName.ifBlank { "Telegram account" }, "Files are stored in the private channel “${s.chatTitle}”"),
                SettingRow(Icons.Filled.Storage, "${live.size} files · ${formatSize(live.sumOf { it.size })}", "Telegram stores them for free. Up to 2 GB per file (4 GB with Premium)."),
            )),
            SettingGroup("Sync", listOf(
                SettingRow(Icons.Filled.CloudSync, "Save folder structure to Telegram now", "${syncText.removeSuffix("…")}${if (syncText.endsWith("…")) "…" else "."} This happens automatically after every change.", enabled = !busy, error = sync is SyncState.Failed) {
                    run("Index saved to Telegram") { c.drive.syncNow() }
                },
                SettingRow(Icons.Filled.CloudDownload, "Reload from Telegram", "Replaces the folder structure on this computer with the latest one saved in the channel.", enabled = !busy) { confirm = "restore" },
            )),
            SettingGroup("Session", listOf(
                SettingRow(Icons.AutoMirrored.Filled.Logout, "Sign out", "Ends this session. Your files stay in Telegram.", danger = true, enabled = !busy) { confirm = "signout" },
            )),
        )),
    )
    SettingsPages(pages, state, busy, snackbar)

    if (musicFolders) MusicFoldersDialog(c.musicCenter) { musicFolders = false }
    when (confirm) {
        "restore" -> ConfirmDialog("Reload from Telegram?", "Changes made on this computer that haven't been saved yet will be lost.", "Reload", { confirm = null }) {
            run("Drive reloaded from Telegram") { if (!c.drive.restoreFromTelegram()) error("No saved index found in the channel") }
        }
        "signout" -> ConfirmDialog("Sign out?", "You'll need to log in again to use the drive on this computer. Your files stay in Telegram.", "Sign out", { confirm = null }) {
            scope.launch {
                busy = true
                c.transfers.cancelAll()
                c.music.stop()
                runCatching { c.telegram.logOut() }
                c.settings.clearConnection()
                c.drive.clearLocal()
                busy = false
                onSignedOut()
            }
        }
    }
}
