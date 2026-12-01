package io.github.chibisueru.telegramdrive.desktop

import io.github.chibisueru.telegramdrive.shared.ui.SettingsState
import io.github.chibisueru.telegramdrive.shared.music.bottomSpace
import io.github.chibisueru.telegramdrive.shared.music.PlayerStack
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.spring
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowDecoration
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.isTraySupported
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.chibisueru.telegramdrive.desktop.background.LinuxTray
import io.github.chibisueru.telegramdrive.desktop.background.SingleInstance
import io.github.chibisueru.telegramdrive.desktop.data.DriveFile
import io.github.chibisueru.telegramdrive.desktop.ui.BrowserScreen
import io.github.chibisueru.telegramdrive.desktop.ui.BrowserState
import io.github.chibisueru.telegramdrive.desktop.ui.ConfirmDialog
import io.github.chibisueru.telegramdrive.desktop.ui.Pickers
import io.github.chibisueru.telegramdrive.desktop.ui.SettingsScreen
import io.github.chibisueru.telegramdrive.desktop.ui.SetupScreen
import io.github.chibisueru.telegramdrive.desktop.ui.TgDriveTheme
import io.github.chibisueru.telegramdrive.desktop.ui.TransfersScreen
import io.github.chibisueru.telegramdrive.desktop.ui.UiMessage
import io.github.chibisueru.telegramdrive.desktop.ui.Viewer
import io.github.chibisueru.telegramdrive.desktop.ui.desktopMusicUi
import io.github.chibisueru.telegramdrive.desktop.ui.upload
import io.github.chibisueru.telegramdrive.shared.music.LibraryScreen
import io.github.chibisueru.telegramdrive.shared.music.LibraryState
import io.github.chibisueru.telegramdrive.shared.music.LocalMusicUi
import io.github.chibisueru.telegramdrive.shared.music.PlayerSheet
import java.awt.Dimension
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import java.awt.datatransfer.DataFlavor
import java.awt.dnd.DnDConstants
import java.awt.dnd.DropTarget
import java.awt.dnd.DropTargetAdapter
import java.awt.dnd.DropTargetDragEvent
import java.awt.dnd.DropTargetDropEvent
import java.awt.dnd.DropTargetEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.io.File

enum class Tab(val label: String, val selectedIcon: ImageVector, val icon: ImageVector) {
    FILES("Drive", Icons.Filled.Cloud, Icons.Outlined.Cloud),
    MUSIC("Music", Icons.Filled.LibraryMusic, Icons.Outlined.LibraryMusic),
    /** Opened from the Drive tab. */
    TRANSFERS("Transfers", Icons.Filled.Download, Icons.Outlined.Download),
    SETTINGS("Settings", Icons.Filled.Settings, Icons.Outlined.Settings),
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class) // WindowDecoration
fun main(args: Array<String>) {
    // `TelegramDrive --selftest-media <file or URL>`: checks the built-in player decodes it (muted).
    if (args.firstOrNull() == "--selftest-media") return mediaSelfTest(args.drop(1))
    // `TelegramDrive --selftest-telegram`: checks Telegram's native library loads.
    if (args.firstOrNull() == "--selftest-telegram") {
        dev.g000sha256.tdl.TdlClient.create()
        println("OK   TDLib")
        kotlin.system.exitProcess(0)
    }
    AppDirs.ensure()
    // Asked to come (back) on screen: by the tray icon, or by the app being started again.
    val show = Channel<Unit>(Channel.CONFLATED)
    val quit = Channel<Unit>(Channel.CONFLATED)
    if (!SingleInstance.acquire { show.trySend(Unit) }) return
    setLinuxWindowClass("telegram-drive")
    val c = AppContainer()
    io.github.chibisueru.telegramdrive.desktop.ui.SystemLookWatcher.start(c.scope)
    val iconBytes = AppContainer::class.java.getResourceAsStream("/icon.png")?.use { it.readBytes() }
    val icon = iconBytes?.let { BitmapPainter(org.jetbrains.skia.Image.makeFromEncoded(it).toComposeImageBitmap()) }
    val linuxTray = if (AppDirs.isWindows || AppDirs.isMac) null else LinuxTray(
        iconBytes?.let { javax.imageio.ImageIO.read(it.inputStream()) },
        onOpen = { show.trySend(Unit) }, onQuit = { quit.trySend(Unit) },
    ).also { it.start() }
    if (AppDirs.isMac) runCatching {
        // The Quit menu item and Cmd+Q ask about running transfers first; clicking the Dock icon
        // brings back a closed window.
        val desktop = java.awt.Desktop.getDesktop()
        desktop.setQuitHandler { _, response -> response.cancelQuit(); quit.trySend(Unit) }
        desktop.addAppEventListener(java.awt.desktop.AppReopenedListener { show.trySend(Unit) })
    }

    application {
        val settings by c.settings.flow.collectAsState()
        var askQuit by remember { mutableStateOf(false) }
        val windowState = rememberWindowState(size = DpSize(1180.dp, 780.dp))
        var visible by remember { mutableStateOf(true) }
        var awtWindow by remember { mutableStateOf<java.awt.Window?>(null) }
        var explained by remember { mutableStateOf(false) }
        val linuxTrayShown = linuxTray?.shown?.collectAsState()?.value
        // The X11 or Windows tray, where that's what there is.
        val awtTray = isTraySupported && (linuxTray == null || linuxTrayShown == false)
        val trayState = rememberTrayState()

        fun showWindow() {
            visible = true
            windowState.isMinimized = false
            awtWindow?.run { toFront(); requestFocus() }
        }
        fun requestQuit() {
            if (c.transfers.activeCount > 0) { showWindow(); askQuit = true } else exitApplication()
        }
        fun close() {
            if (!c.settings.current.keepRunning) return requestQuit()
            c.video?.pause()
            if (windowState.placement == WindowPlacement.Fullscreen) windowState.placement = WindowPlacement.Floating
            val inTray = awtTray || linuxTrayShown == true
            // Without a tray icon, stay in the taskbar where the desktop has one to minimize to.
            if (!inTray && canMinimize()) { windowState.isMinimized = true; return }
            visible = false
            if (!explained) {
                explained = true
                val text = if (inTray) "Transfers and music go on. Quit from the tray icon." else "Transfers and music go on. Start the app again to see it; quit with Ctrl+Q."
                if (awtTray) trayState.sendNotification(Notification("Telegram Drive is still running", text))
                else linuxTray?.notify("Telegram Drive is still running", text)
            }
        }
        LaunchedEffect(Unit) { for (x in show) showWindow() }
        LaunchedEffect(Unit) { for (x in quit) requestQuit() }
        val running = c.transfers.list.collectAsState().value.count { it.active }
        val status = when (running) { 0 -> ""; 1 -> "1 transfer in progress"; else -> "$running transfers in progress" }
        // (Not on the window's thread: it talks to the desktop.)
        LaunchedEffect(status) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { linuxTray?.setStatus(status) } }
        if (awtTray && icon != null) Tray(
            icon = icon,
            state = trayState,
            tooltip = if (status.isEmpty()) "Telegram Drive" else "Telegram Drive: $status",
            onAction = { showWindow() },
            menu = {
                Item("Open Telegram Drive", onClick = { showWindow() })
                Item(status.ifEmpty { "No transfers in progress" }, enabled = false, onClick = {})
                Separator()
                Item("Quit", onClick = { requestQuit() })
            },
        )

        Window(
            onCloseRequest = { close() },
            visible = visible,
            onPreviewKeyEvent = { e ->
                when {
                    e.type != KeyEventType.KeyDown -> false
                    e.isCtrlPressed && e.key == Key.Q -> { requestQuit(); true }
                    e.key == Key.Escape -> io.github.chibisueru.telegramdrive.desktop.ui.EscapeStack.goBack()
                    else -> false
                }
            },
            title = "Telegram Drive",
            icon = icon,
            state = windowState,
            // Java waits for a decorated window to be put in a frame, which these desktops don't do: it
            // ignored the size they gave it, or put its own back. (They draw no title bars here either.)
            decoration = if (tilingDesktop) WindowDecoration.Undecorated(resizerThickness = 0.dp) else WindowDecoration.SystemDefault,
        ) {
            val browser = remember { BrowserState(c) }
            var dragging by remember { mutableStateOf(false) }
            DisposableEffect(window) {
                window.minimumSize = Dimension(820, 560)
                awtWindow = window
                Pickers.owner = window
                val focusListener = object : WindowAdapter() {
                    override fun windowGainedFocus(e: WindowEvent?) {
                        c.refreshSoon()
                        c.scope.launch { io.github.chibisueru.telegramdrive.desktop.ui.SystemLookWatcher.refresh() }
                    }
                }
                window.addWindowFocusListener(focusListener)
                // Drop files or folders from the file manager onto the window to upload them.
                window.dropTarget = DropTarget(window, DnDConstants.ACTION_COPY, object : DropTargetAdapter() {
                    override fun dragEnter(e: DropTargetDragEvent) {
                        dragging = e.isDataFlavorSupported(DataFlavor.javaFileListFlavor) && c.settings.current.isConfigured
                    }
                    override fun dragExit(e: DropTargetEvent) { dragging = false }
                    override fun drop(e: DropTargetDropEvent) {
                        dragging = false
                        if (!c.settings.current.isConfigured) { e.rejectDrop(); return }
                        e.acceptDrop(DnDConstants.ACTION_COPY)
                        @Suppress("UNCHECKED_CAST")
                        val files = runCatching { e.transferable.getTransferData(DataFlavor.javaFileListFlavor) as List<File> }.getOrNull().orEmpty()
                        e.dropComplete(files.isNotEmpty())
                        if (files.isNotEmpty()) upload(c, browser, files)
                    }
                }, true)
                onDispose { window.removeWindowFocusListener(focusListener) }
            }

            val fullscreenControl = remember(windowState) {
                io.github.chibisueru.telegramdrive.desktop.ui.FullscreenControl(
                    isFullscreen = { windowState.placement == androidx.compose.ui.window.WindowPlacement.Fullscreen },
                    set = { on ->
                        windowState.placement = if (on) androidx.compose.ui.window.WindowPlacement.Fullscreen
                        else androidx.compose.ui.window.WindowPlacement.Floating
                    },
                )
            }
            androidx.compose.runtime.CompositionLocalProvider(io.github.chibisueru.telegramdrive.desktop.ui.LocalFullscreen provides fullscreenControl,
                io.github.chibisueru.telegramdrive.desktop.ui.LocalQuit provides { requestQuit() }) {
            TgDriveTheme(settings.themeMode, settings.systemAccent) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                    App(c, browser)
                    if (dragging) DropOverlay()
                }
                if (askQuit) ConfirmDialog(
                    "Quit Telegram Drive?",
                    "${c.transfers.activeCount} transfer(s) are still running and will be cancelled.",
                    "Quit", { askQuit = false },
                ) { exitApplication() }
            }
            }
        }
    }
}

@Composable
internal fun App(c: AppContainer, browser: BrowserState) {
    val lost by c.telegram.sessionLost.collectAsState()
    var connected by remember { mutableStateOf(c.settings.current.isConfigured) }
    LaunchedEffect(lost) { if (lost) connected = false }
    if (!connected) {
        SetupScreen(c, onConnected = { browser.openFolder(null); connected = true })
        return
    }
    var tab by remember { mutableStateOf(Tab.FILES) }
    val library = remember { LibraryState() }
    val settingsState = remember { SettingsState() }
    val player = remember { PlayerSheet() }

    CompositionLocalProvider(LocalMusicUi provides desktopMusicUi) {
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().padding(bottom = bottomSpace(c.musicCenter, dock = false))) {
    Box(Modifier.weight(1f).fillMaxWidth()) {
        Row(Modifier.fillMaxSize()) {
            NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxHeight()) {
                Spacer(Modifier.size(12.dp))
                Tab.entries.filter { it != Tab.TRANSFERS }.forEach { t ->
                    NavigationRailItem(
                        selected = tab == t || (t == Tab.FILES && tab == Tab.TRANSFERS),
                        onClick = { tab = t },
                        icon = {
                            Icon(if (tab == t) t.selectedIcon else t.icon, t.label)
                        },
                        label = { Text(t.label) },
                        modifier = Modifier.padding(vertical = 4.dp),
                    )
                }
            }
            VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            AnimatedContent(tab, transitionSpec = { (fadeIn() + scaleIn(spring(0.7f, 400f), initialScale = 0.94f)) togetherWith fadeOut() }, modifier = Modifier.weight(1f)) { current ->
                when (current) {
                    Tab.FILES -> BrowserScreen(c, browser, onTransfers = { tab = Tab.TRANSFERS })
                    Tab.MUSIC -> LibraryScreen(c.musicCenter, library)
                    Tab.TRANSFERS -> {
                        desktopMusicUi.backHandler(true) { tab = Tab.FILES }
                        TransfersScreen(c, onBack = { tab = Tab.FILES })
                    }
                    Tab.SETTINGS -> SettingsScreen(
                        c, settingsState,
                        onSignedOut = { tab = Tab.FILES; connected = false },
                    )
                }
            }
        }
        browser.viewing?.let { (file, siblings) ->
            Viewer(
                c, file, siblings,
                onDownload = { f: DriveFile ->
                    c.transfers.download(listOf(f.id))
                    browser.message = UiMessage("Saving “${f.name}”. Progress is in Transfers.")
                },
                onClose = { browser.viewing = null },
            )
        }
    }
    }
    // Small player while music plays; click it or pull it up for the whole one.
    PlayerStack(c.musicCenter, player)
    }
    }
}

@Composable
private fun DropOverlay() {
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)).padding(16.dp)
            .border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(24.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Outlined.CloudUpload, null, Modifier.size(72.dp), tint = MaterialTheme.colorScheme.primary)
            Text("Drop to upload to the open folder", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Tiling Wayland compositors and window managers: they size windows themselves and have nowhere to minimize one to. */
private val tilingDesktop: Boolean by lazy {
    !AppDirs.isWindows && !AppDirs.isMac && System.getenv("XDG_CURRENT_DESKTOP").orEmpty().lowercase().split(':')
        .any { it in setOf("niri", "sway", "hyprland", "river", "dwl", "mango", "i3", "bspwm") }
}

private fun canMinimize() = !tilingDesktop && (AppDirs.isWindows || AppDirs.isMac || !System.getenv("XDG_CURRENT_DESKTOP").isNullOrBlank())

/**
 * On Linux the dock matches windows to their .desktop file by WM_CLASS; Java's default is the
 * main class name, which would show a generic icon. All Linux packages install
 * telegram-drive.desktop with StartupWMClass=telegram-drive.
 */
private fun setLinuxWindowClass(name: String) {
    if (AppDirs.isWindows || AppDirs.isMac) return
    runCatching {
        val toolkit = java.awt.Toolkit.getDefaultToolkit()
        val field = toolkit.javaClass.getDeclaredField("awtAppClassName")
        field.isAccessible = true
        field.set(toolkit, name)
    }
}

private fun mediaSelfTest(targets: List<String>) {
    var failed = false
    for (t in targets) {
        val video = t.substringAfterLast('.').lowercase() in setOf("mp4", "mkv", "webm", "mov", "avi", "m4v")
        val engine = io.github.chibisueru.telegramdrive.desktop.media.MediaEngine(t, withVideo = video)
        engine.setVolume(0f)
        engine.play()
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline && engine.state.value.positionMs < 1_000 && engine.state.value.error == null) Thread.sleep(50)
        val s = engine.state.value
        // Files called "styled…" have subtitles that need libass.
        val styled = video && File(t).name.startsWith("styled")
        val ok = s.error == null && s.positionMs >= 1_000 && (!video || s.frame != null) &&
            (!styled || (s.styledSubtitles && s.subtitle.any { it.image != null }))
        if (!ok) failed = true
        println("${if (ok) "OK  " else "FAIL"} $t duration=${s.durationMs}ms position=${s.positionMs}ms frame=${s.frame != null} title=${s.title} video=${s.videoWidth}x${s.videoHeight} styledSubtitles=${s.styledSubtitles} error=${s.error}")
        engine.close()
    }
    kotlin.system.exitProcess(if (failed) 1 else 0)
}
