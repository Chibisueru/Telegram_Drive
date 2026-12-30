@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.chibisueru.telegramdrive.ui

import androidx.compose.material.icons.automirrored.filled.StickyNote2
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import io.github.chibisueru.telegramdrive.shared.music.bottomSpace
import io.github.chibisueru.telegramdrive.shared.music.dockOnSide
import io.github.chibisueru.telegramdrive.shared.music.sideSpace
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import io.github.chibisueru.telegramdrive.shared.music.PlayerStack
import io.github.chibisueru.telegramdrive.shared.ui.DockItem
import io.github.chibisueru.telegramdrive.shared.ui.FloatingDock
import androidx.compose.runtime.CompositionLocalProvider
import io.github.chibisueru.telegramdrive.shared.music.LocalBottomSpace
import io.github.chibisueru.telegramdrive.shared.music.PlayerSheet
import androidx.compose.animation.core.spring
import androidx.compose.animation.scaleIn
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.chibisueru.telegramdrive.container
import io.github.chibisueru.telegramdrive.ui.browser.BrowserScreen
import io.github.chibisueru.telegramdrive.ui.browser.MoveDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.chibisueru.telegramdrive.ui.settings.SettingsScreen
import io.github.chibisueru.telegramdrive.ui.transfers.TransfersScreen
import kotlinx.coroutines.flow.MutableStateFlow

enum class Tab(val label: String, val selectedIcon: ImageVector, val icon: ImageVector) {
    FILES("Drive", Icons.Filled.Cloud, Icons.Outlined.Cloud),
    MUSIC("Music", Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic),
    NOTES("Notes", Icons.AutoMirrored.Filled.StickyNote2, Icons.AutoMirrored.Outlined.StickyNote2),
    /** Opened from the Drive tab. */
    TRANSFERS("Transfers", Icons.Filled.Download, Icons.Outlined.Download),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings),
}

/**
 * The three main sections, with a floating dock at the bottom; on a phone held sideways the dock
 * is a rail down the left side and the pages move over to make room.
 */
@Composable
fun MainScreen(
    requestedTab: MutableStateFlow<Tab?>,
    sharedFiles: MutableStateFlow<List<Uri>>,
    onOpenFile: (String) -> Unit,
    openPlayer: MutableStateFlow<Boolean>,
    onSignedOut: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOfTab(Tab.FILES) }
    val requested by requestedTab.collectAsStateWithLifecycle()
    LaunchedEffect(requested) {
        requested?.let { tab = it; requestedTab.value = null }
    }
    val context = LocalContext.current
    val c = context.container
    val holder = androidx.lifecycle.viewmodel.compose.viewModel { LibraryHolder() }
    val library = holder.state
    androidx.activity.compose.BackHandler(tab == Tab.TRANSFERS) { tab = Tab.FILES }
    val shared by sharedFiles.collectAsStateWithLifecycle()
    val folders by c.dao.liveFoldersFlow().collectAsStateWithLifecycle(emptyList())

    // "Share → Telegram Drive": ask where to put the files, then copy and queue them.
    if (shared.isNotEmpty()) {
        MoveDialog(
            title = if (shared.size == 1) "Upload 1 file to…" else "Upload ${shared.size} files to…",
            folders = folders,
            confirmLabel = "Upload here",
            onDismiss = { sharedFiles.value = emptyList() },
        ) { folderId ->
            val uris = shared
            sharedFiles.value = emptyList()
            tab = Tab.TRANSFERS
            Toast.makeText(context, "Preparing ${uris.size} file${if (uris.size == 1) "" else "s"}…", Toast.LENGTH_SHORT).show()
            c.scope.launch {
                val queued = runCatching { c.repository.importShared(uris, folderId) }.getOrDefault(0)
                if (queued < uris.size) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "${uris.size - queued} file(s) couldn't be read", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    val player = androidx.compose.runtime.remember { PlayerSheet() }
    val wantsPlayer by openPlayer.collectAsStateWithLifecycle()
    LaunchedEffect(wantsPlayer) { if (wantsPlayer) { openPlayer.value = false; player.open() } }
    io.github.chibisueru.telegramdrive.ui.music.WithMusicUi {
    BoxWithConstraints(Modifier.fillMaxSize()) {
    val side = dockOnSide(maxWidth, maxHeight)
    // The dock and the small player float: what's on the pages goes on behind them.
    CompositionLocalProvider(LocalBottomSpace provides bottomSpace(c.musicCenter, dock = true, side = side)) {
    Box(Modifier.fillMaxSize()) {
        // Sideways, the pages start right of the rail (which already keeps clear of a camera cutout there).
        val pages = if (side) Modifier.padding(start = sideSpace()).consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start)) else Modifier
        AnimatedContent(tab, pages, transitionSpec = { (fadeIn() + scaleIn(spring(0.7f, 400f), initialScale = 0.94f)) togetherWith fadeOut() }, label = "tab") { current ->
            when (current) {
                Tab.FILES -> BrowserScreen(onOpenFile = onOpenFile, onTransfers = { tab = Tab.TRANSFERS })
                Tab.MUSIC -> io.github.chibisueru.telegramdrive.ui.music.MusicTab(library)
                Tab.NOTES -> io.github.chibisueru.telegramdrive.ui.notes.NotesTab(holder.notes)
                Tab.TRANSFERS -> TransfersScreen(onBack = { tab = Tab.FILES })
                Tab.SETTINGS -> SettingsScreen(holder.settings, onSignedOut = onSignedOut,
                    onDuplicates = { library.pages = emptyList(); library.open(io.github.chibisueru.telegramdrive.shared.music.LibraryPage.DuplicatesPage); tab = Tab.MUSIC })
            }
        }
        PlayerStack(c.musicCenter, player, side = side) { topCorner, modifier ->
            FloatingDock(Tab.entries.filter { it != Tab.TRANSFERS }.map { t ->
                val on = tab == t || (t == Tab.FILES && tab == Tab.TRANSFERS)
                DockItem(t.label, if (on) t.selectedIcon else t.icon, on) { tab = t }
            }, topCorner, modifier, vertical = side)
        }
        // A Markdown file from the drive, open for writing: over everything, the dock too.
        val editing by c.editingNote.collectAsStateWithLifecycle()
        editing?.let { note ->
            fun close() { c.editingNote.value = null; c.scope.launch { note.close(); c.indexSync.requestSync() } }
            androidx.activity.compose.BackHandler { close() }
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
                io.github.chibisueru.telegramdrive.shared.notes.DriveNoteScreen(note, wide = false, onClose = ::close)
            }
        }
    }
    }
    }
    }
}

/** Keeps your place in the music library and the settings. */
class LibraryHolder : androidx.lifecycle.ViewModel() {
    val state = io.github.chibisueru.telegramdrive.shared.music.LibraryState()
    val settings = io.github.chibisueru.telegramdrive.shared.ui.SettingsState()
    val notes = io.github.chibisueru.telegramdrive.shared.notes.NotesState()
}

private fun mutableStateOfTab(initial: Tab) = androidx.compose.runtime.mutableStateOf(initial)
