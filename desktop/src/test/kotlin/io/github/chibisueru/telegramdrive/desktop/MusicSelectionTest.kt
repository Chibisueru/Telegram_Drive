package io.github.chibisueru.telegramdrive.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.unit.Density
import io.github.chibisueru.telegramdrive.desktop.ui.TgDriveTheme
import io.github.chibisueru.telegramdrive.desktop.ui.desktopMusicUi
import io.github.chibisueru.telegramdrive.shared.music.LibraryScreen
import io.github.chibisueru.telegramdrive.shared.music.LibraryState
import io.github.chibisueru.telegramdrive.shared.music.LibraryTab
import io.github.chibisueru.telegramdrive.shared.music.LocalMusicUi
import io.github.chibisueru.telegramdrive.shared.music.MusicCenter
import io.github.chibisueru.telegramdrive.shared.music.MusicData
import io.github.chibisueru.telegramdrive.shared.music.MusicUi
import io.github.chibisueru.telegramdrive.shared.music.SongTags
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Picking songs and albums in the music library, with a mouse and with taps. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class MusicSelectionTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val tracks = (1..12).map { track("$it", "$it.mp3", "m", at = it.toLong()) }
    private val platform = FakePlatform(tracks, listOf(io.github.chibisueru.telegramdrive.shared.music.TrackFolder("m", null, "Music")),
        MusicData(listOf("m"), tags = tracks.associate { t -> t.id to SongTags("Song ${t.id.padStart(2, '0')}", "Artist", "Album ${(t.id.toInt() - 1) / 4}", track = t.id.toInt()) }))
    private val center = MusicCenter(scope, platform).also { c -> while (!c.library.value.loaded) Thread.sleep(10) }

    private class Screen(ui: MusicUi, val state: LibraryState, center: MusicCenter) {
        val scene = ImageComposeScene(1000, 900, Density(1f)) {
            TgDriveTheme(1) { CompositionLocalProvider(LocalMusicUi provides ui) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { LibraryScreen(center, state) } } }
        }
        var t = 0L
        fun settle(n: Int = 20) = repeat(n) { scene.render(t); t += 16_000_000L; Thread.sleep(5) }
        fun send(type: PointerEventType, at: Offset, down: Boolean, keys: PointerKeyboardModifiers = PointerKeyboardModifiers(), type2: PointerType = PointerType.Mouse) {
            scene.sendPointerEvent(type, at, type = type2, buttons = if (down) PointerButtons(isPrimaryPressed = true) else PointerButtons(), keyboardModifiers = keys,
                button = PointerButton.Primary.takeIf { type != PointerEventType.Move })
            settle(3)
        }
        /** Clicks with Ctrl or Shift held, as the window hears them: key down, click, key up. */
        fun click(at: Offset, keys: PointerKeyboardModifiers = PointerKeyboardModifiers()) {
            val key = when { keys.isCtrlPressed -> Key.CtrlLeft; keys.isShiftPressed -> Key.ShiftLeft; else -> null }
            key?.let { scene.sendKeyEvent(KeyEvent(it, KeyEventType.KeyDown, isCtrlPressed = keys.isCtrlPressed, isShiftPressed = keys.isShiftPressed)) }
            send(PointerEventType.Move, at, false, keys); send(PointerEventType.Press, at, true, keys); send(PointerEventType.Release, at, false, keys)
            key?.let { scene.sendKeyEvent(KeyEvent(it, KeyEventType.KeyUp)) }
            settle(3)
        }
        fun touch(at: Offset, long: Boolean) {
            send(PointerEventType.Press, at, true, type2 = PointerType.Touch)
            if (long) repeat(20) { scene.render(t); t += 50_000_000L; Thread.sleep(50) }
            send(PointerEventType.Release, at, false, type2 = PointerType.Touch)
        }
    }

    // Song rows: the first at y 205, 66 px apart; x 120 is on a song's name, x 700 past it.
    private fun row(i: Int) = 205f + 66f * i
    private val ctrl = PointerKeyboardModifiers(isCtrlPressed = true)
    private val shift = PointerKeyboardModifiers(isShiftPressed = true)

    @Test fun mouse() {
        val s = Screen(desktopMusicUi, LibraryState().also { it.tab = LibraryTab.SONGS }, center)
        try {
            s.settle(40)
            s.click(Offset(120f, row(0)), ctrl)
            s.click(Offset(120f, row(2)), ctrl)
            assertEquals(setOf("1", "3"), s.state.picked.ids, "Ctrl-clicks pick")
            s.click(Offset(120f, row(4)), shift)
            assertEquals(setOf("3", "4", "5"), s.state.picked.ids, "Shift picks a range from the last Ctrl-click")
            // The box, from the empty end of a row.
            s.send(PointerEventType.Move, Offset(700f, row(5)), false); s.send(PointerEventType.Press, Offset(700f, row(5)), true)
            for (i in 1..6) s.send(PointerEventType.Move, Offset(700f, row(5) + 22f * i), true)
            s.send(PointerEventType.Release, Offset(700f, row(7)), false)
            assertEquals(setOf("6", "7", "8"), s.state.picked.ids, "the box picks what it touches")
            assertTrue(platform.control.now.value.currentId == null, "and plays nothing")
            // A plain click plays, and lets go.
            s.click(Offset(120f, row(1)))
            assertEquals("2", platform.control.now.value.currentId)
            assertTrue(s.state.picked.isEmpty)
        } finally { s.scene.close() }
    }

    @Test fun touchAndAlbums() {
        val s = Screen(MusicUi(), LibraryState().also { it.tab = LibraryTab.SONGS }, center)
        try {
            s.settle(40)
            s.touch(Offset(120f, row(0)), long = true)
            assertEquals(setOf("1"), s.state.picked.ids, "a long press starts picking")
            s.touch(Offset(120f, row(1)), long = false)
            assertEquals(setOf("1", "2"), s.state.picked.ids, "then a tap adds")
            assertTrue(platform.control.now.value.currentId == null, "and nothing plays")
        } finally { s.scene.close() }
        // Albums: picking one picks its songs.
        val a = Screen(desktopMusicUi, LibraryState().also { it.tab = LibraryTab.ALBUMS }, center)
        try {
            a.settle(40)
            // Tiles at x 92, 256, 420 and y 250.
            a.click(Offset(92f, 250f), ctrl)
            a.click(Offset(420f, 250f), ctrl)
            assertEquals(2, a.state.picked.size)
            a.click(Offset(816f, 144f)) // Play, in the selection bar
            assertEquals(listOf("1", "2", "3", "4", "9", "10", "11", "12"), platform.control.now.value.queue, "an album plays all its songs, in order")
            assertTrue(a.state.picked.isEmpty, "and lets go")
            // A box from the empty space beside them picks all three.
            a.send(PointerEventType.Move, Offset(700f, 420f), false); a.send(PointerEventType.Press, Offset(700f, 420f), true)
            for (i in 1..8) a.send(PointerEventType.Move, Offset(700f - 80f * i, 420f - 25f * i), true)
            a.send(PointerEventType.Release, Offset(60f, 220f), false)
            assertEquals(3, a.state.picked.size)
        } finally { a.scene.close() }
    }

    @kotlin.test.AfterTest fun stop() = scope.cancel()
}
