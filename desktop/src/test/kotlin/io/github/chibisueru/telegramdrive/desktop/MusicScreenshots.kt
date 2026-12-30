package io.github.chibisueru.telegramdrive.desktop

import androidx.compose.foundation.layout.padding

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import io.github.chibisueru.telegramdrive.desktop.ui.TgDriveTheme
import io.github.chibisueru.telegramdrive.desktop.ui.desktopMusicUi
import io.github.chibisueru.telegramdrive.shared.music.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.jetbrains.skia.EncodedImageFormat
import java.io.File

/** Pictures of the music library with made-up music, phone and desktop sized: -PshotMode=music */
internal fun musicScreenshots(out: File) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val dirs = listOf(TrackFolder("m", null, "Music"), TrackFolder("r", "m", "Rock"), TrackFolder("l", "m", "Live"), TrackFolder("d", null, "Documents"), TrackFolder("p", null, "Podcasts"))
    val tracks = (1..140).map { track("$it", "$it.mp3", listOf("m", "r", "l")[it % 3], it * 86_400_000L, liked = it % 9 == 0) }
    val tags = tracks.associate { t -> t.id to SongTags("${t.id} Example Song", listOf("First Artist", "Second Artist", "Third Artist")[t.id.toInt() % 3], "Album ${t.id.toInt() / 12}", track = t.id.toInt() % 12 + 1, year = 2010 + t.id.toInt() % 12, genre = "Rock", durationMs = 180_000L + t.id.toInt() * 700) }
    val p = FakePlatform(tracks, dirs, MusicData(listOf("m"), listOf(Playlist("a", "Road trip", 1, listOf("1", "2", "3")), Playlist("b", "Evening", 2, listOf("9"))), tags))
    val center = MusicCenter(scope, p)
    center.library.let { l -> while (!l.value.loaded) Thread.sleep(10) }

    fun shot(name: String, w: Int, h: Int, theme: Int, clicks: List<Offset> = emptyList(), content: @Composable () -> Unit) {
        val scene = ImageComposeScene(w, h, Density(if (w < 900 || name.startsWith("side")) 2f else 1.25f)) {
            TgDriveTheme(theme) { CompositionLocalProvider(LocalMusicUi provides desktopMusicUi) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { content() } } }
        }
        var t = 0L
        fun settle() = repeat(30) { scene.render(t); t += 40_000_000L; Thread.sleep(10) }
        settle()
        for (at in clicks) { for (type in listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release)) scene.sendPointerEvent(type, at); settle() }
        File(out, "$name.png").writeBytes(scene.render(t).encodeToData(EncodedImageFormat.PNG)!!.bytes)
        scene.close()
        println("wrote $name.png")
    }
    fun library(tab: LibraryTab, page: LibraryPage? = null) = LibraryState().also { it.tab = tab; page?.let(it::open) }
    for (tab in LibraryTab.entries) shot("music-${tab.name.lowercase()}", 800, 1600, 2) { LibraryScreen(center, library(tab)) }
    val more = Offset(750f, 420f)
    shot("music-sheet", 800, 1600, 2, listOf(more)) { LibraryScreen(center, library(LibraryTab.SONGS)) }
    shot("music-sheet-info", 800, 1600, 1, listOf(more, Offset(580f, 872f))) { LibraryScreen(center, library(LibraryTab.SONGS)) }
    shot("music-sort", 800, 1600, 1, listOf(Offset(756f, 270f))) { LibraryScreen(center, library(LibraryTab.SONGS)) }
    shot("music-picker", 800, 1600, 1) { MusicFoldersDialog(center) {} }
    shot("music-album", 800, 1600, 1) { LibraryScreen(center, library(LibraryTab.ALBUMS, LibraryPage.AlbumPage(center.library.value.albums[1].key))) }
    shot("music-folder", 800, 1600, 1) { LibraryScreen(center, library(LibraryTab.FOLDERS, LibraryPage.FolderPage("m"))) }
    p.volume = null
    p.control.playSongs(center.library.value.songs, center.library.value.songs[8], false)
    fun sheet(queue: Float = 0f) = PlayerSheet(1f).also { kotlinx.coroutines.runBlocking { it.queue.snapTo(queue) } }
    shot("music-player", 800, 1600, 2) { PlayerStack(center, sheet()) }
    shot("music-queue", 800, 1600, 2) { PlayerStack(center, sheet(1f)) }
    p.volume = 0.7f
    p.control.playSongs(center.library.value.songs, center.library.value.songs[8], false)
    shot("music-mini-wide", 1280, 800, 2) { androidx.compose.foundation.layout.Box { LibraryScreen(center, library(LibraryTab.ALBUMS)); PlayerStack(center, PlayerSheet()) } }
    shot("music-player-desk", 900, 1000, 2) { PlayerStack(center, sheet()) }
    shot("music-player-wide", 1280, 800, 1) { PlayerStack(center, sheet()) }
    p.volume = null
    p.control.playSongs(center.library.value.songs, center.library.value.songs[8], false)
    fun dock(selected: Int, corner: androidx.compose.ui.unit.Dp) = listOf("Drive" to Icons.Filled.Cloud, "Music" to Icons.Filled.LibraryMusic, "Settings" to Icons.Filled.Settings).mapIndexed { i, (l, icon) -> io.github.chibisueru.telegramdrive.shared.ui.DockItem(l, icon, i == selected) {} } to corner
    @Composable
    fun Phone(at: Float, c: MusicCenter = center) = androidx.compose.foundation.layout.Box {
        LibraryScreen(c, library(LibraryTab.SONGS))
        PlayerStack(c, PlayerSheet(at)) { corner, m -> dock(1, corner).let { (items, r) -> io.github.chibisueru.telegramdrive.shared.ui.FloatingDock(items, r, m) } }
    }
    for (pct in listOf(0, 25, 60, 100)) shot("stack-$pct", 800, 1600, 2) { Phone(pct / 100f) }
    // A phone held sideways (892 × 412 dp): the dock is a rail on the left, the pages move over.
    @Composable
    fun Sideways(at: Float, tab: LibraryTab = LibraryTab.SONGS) = androidx.compose.foundation.layout.Box {
        androidx.compose.foundation.layout.Box(Modifier.padding(start = io.github.chibisueru.telegramdrive.shared.music.sideSpace())) { LibraryScreen(center, library(tab)) }
        PlayerStack(center, PlayerSheet(at), side = true) { corner, m -> dock(1, corner).let { (items, r) -> io.github.chibisueru.telegramdrive.shared.ui.FloatingDock(items, r, m, vertical = true) } }
    }
    for (pct in listOf(0, 50, 100)) shot("side-$pct", 1784, 824, 2) { Sideways(pct / 100f) }
    shot("side-albums", 1784, 824, 1) { Sideways(0f, LibraryTab.ALBUMS) }
    // The same phone less its status and navigation bars, which the screenshots have none of.
    shot("side-full-bars", 1784, 736, 2) { Sideways(1f) }
    shot("stack-light", 800, 1600, 1) { Phone(0f) }
    // Covers of different colors.
    val green = FakePlatform(tracks, dirs, MusicData(listOf("m"), emptyList(), tags))
    green.volume = null
    val greenCenter = MusicCenter(scope, green).also { while (!it.library.value.loaded) Thread.sleep(10) }
    for ((name, rgb) in listOf("green" to 0xFF2E8B57, "yellow" to 0xFFD8C800, "blue" to 0xFF1B4F9C)) {
        val img = org.jetbrains.skia.Surface.makeRasterN32Premul(200, 200).apply { canvas.clear(rgb.toInt()); canvas.drawCircle(100f, 100f, 50f, org.jetbrains.skia.Paint().apply { color = 0xFF111111.toInt() }) }.makeImageSnapshot().toComposeImageBitmap()
        green.control.playSongs(greenCenter.library.value.songs, greenCenter.library.value.songs[8], false)
        (green.control.now as kotlinx.coroutines.flow.MutableStateFlow).value = green.control.now.value.copy(cover = img)
        shot("stack-$name", 800, 1600, if (name == "blue") 1 else 2) { Phone(0f, greenCenter) }
        shot("stack-$name-full", 800, 1600, if (name == "blue") 1 else 2) { Phone(1f, greenCenter) }
    }
    greenCenter.setCoverColors(false)
    shot("stack-appcolors", 800, 1600, 2) { Phone(0f, greenCenter) }
    shot("stack-appcolors-full", 800, 1600, 2) { Phone(1f, greenCenter) }
    p.control.stop()
    shot("stack-none", 800, 1600, 2) { Phone(0f) }
    shot("side-none", 1784, 824, 2) { Sideways(0f) }
    shot("music-songs-wide", 1280, 800, 1) { LibraryScreen(center, library(LibraryTab.SONGS)) }
    val empty = MusicCenter(scope, FakePlatform(tracks, dirs)).also { while (!it.library.value.loaded) Thread.sleep(10) }
    shot("music-empty", 800, 1600, 1) { LibraryScreen(empty, library(LibraryTab.SONGS)) }
}
