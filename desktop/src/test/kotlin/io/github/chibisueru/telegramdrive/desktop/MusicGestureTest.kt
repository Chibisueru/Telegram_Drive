package io.github.chibisueru.telegramdrive.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import io.github.chibisueru.telegramdrive.shared.ui.DockItem
import io.github.chibisueru.telegramdrive.shared.ui.FloatingDock
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.unit.Density
import io.github.chibisueru.telegramdrive.desktop.ui.TgDriveTheme
import io.github.chibisueru.telegramdrive.shared.music.*
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** On the desktop's own UI thread, as in the app: Compose keeps some of its books there by itself. */
internal fun onUiThread(block: () -> Unit) {
    var failure: Throwable? = null
    javax.swing.SwingUtilities.invokeAndWait { try { block() } catch (e: Throwable) { failure = e } }
    failure?.let { throw it }
}

/** Like Android's main thread: what's launched waits for its turn. */
internal class Queued : CoroutineDispatcher() {
    private val q = java.util.concurrent.ConcurrentLinkedQueue<Runnable>()
    override fun dispatch(context: CoroutineContext, block: Runnable) { q += block }
    fun run() { repeat(q.size) { q.poll()?.run() } }
}

/** Pulling the player and its queue up and down, and swiping between the library's pages. */
class MusicGestureTest {
    @Test fun gestures() = onUiThread {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val p = FakePlatform((1..80).map { track("$it", "$it.mp3") }, data = MusicData(listOf(MusicData.ROOT)))
        val center = MusicCenter(scope, p)
        while (!center.library.value.loaded) Thread.sleep(5)
        val sheet = PlayerSheet()
        var dockCorner = 0f
        var pressed = ""
        p.volume = null
        val state = LibraryState()
        val main = Queued()
        val scene = ImageComposeScene(400, 800, Density(1f), coroutineContext = main) {
            TgDriveTheme(0) {
                Box(Modifier.fillMaxSize()) {
                    LibraryScreen(center, state)
                    PlayerStack(center, sheet) { corner, m -> dockCorner = corner.value; FloatingDock(listOf("A", "B").map { DockItem(it, Icons.Filled.Cloud, false) { pressed = it } }, corner, m) }
                }
            }
        }
        var t = 0L
        fun frame() { main.run(); scene.render(t).close() }
        fun settle(n: Int = 90) = repeat(n) { frame(); t += 16_000_000L; Thread.sleep(1) }
        fun drag(from: Offset, to: Offset, hold: Boolean = false, steps: Int = 20) {
            fun send(type: PointerEventType, at: Offset) { scene.sendPointerEvent(type, at, timeMillis = t / 1_000_000, type = PointerType.Touch); frame(); t += 16_000_000L }
            send(PointerEventType.Press, from)
            for (i in 1..steps) send(PointerEventType.Move, from + (to - from) * (i / steps.toFloat()))
            if (hold) repeat(15) { send(PointerEventType.Move, to) }
            // The last movement and letting go often come together, before anything queued has run.
            scene.sendPointerEvent(PointerEventType.Move, to - (to - from) * 0.001f, timeMillis = t / 1_000_000, type = PointerType.Touch)
            scene.sendPointerEvent(PointerEventType.Release, to, timeMillis = t / 1_000_000, type = PointerType.Touch)
            settle()
        }
        try {
            settle()
            // Nothing plays: nothing to pull up.
            drag(Offset(200f, 750f), Offset(200f, 300f))
            assertEquals(0f, sheet.expand.value)
            assertEquals(28f, dockCorner, 0.5f)
            center.control.playSongs(center.library.value.songs, center.library.value.songs[3], shuffle = false)
            settle()

            val mini = Offset(140f, 674f) // above the dock (712 to 792)
            drag(mini, mini - Offset(0f, 14f), hold = true)
            if (sheet.expand.value == 1f) drag(Offset(200f, 250f), Offset(200f, 400f), hold = true) // (no further than a click)
            assertEquals(0f, sheet.expand.value)
            // A short pull is enough, and it's always all the way up afterwards, however far it went.
            for (far in listOf(60f, 120f, 450f)) {
                drag(mini, mini - Offset(0f, far), hold = true)
                assertEquals(1f, sheet.expand.value, "pulled up $far")
                assertEquals(0f, sheet.queue.value, "only the player, not the queue")
                drag(Offset(200f, 250f), Offset(200f, 250f + far), hold = true)
                assertEquals(0f, sheet.expand.value, "pulled down $far")
            }
            drag(mini, mini - Offset(0f, 45f), steps = 2)
            assertEquals(1f, sheet.expand.value, "flicked up")
            drag(Offset(200f, 300f), Offset(200f, 230f), hold = true)
            assertEquals(1f, sheet.queue.value, "a short pull up on the player brings the queue")
            // The list scrolls without putting the queue away...
            drag(Offset(200f, 600f), Offset(200f, 300f), hold = true)
            assertEquals(1f, sheet.queue.value)
            // ...and pulled down from its top it does.
            repeat(4) { if (sheet.queue.value == 1f) drag(Offset(200f, 250f), Offset(200f, 780f), hold = true) }
            assertEquals(0f, sheet.queue.value, "queue pulled down")
            assertEquals(1f, sheet.expand.value, "the player stays")
            drag(Offset(200f, 250f), Offset(200f, 700f), hold = true)
            assertEquals(0f, sheet.expand.value, "player pulled down")
            // A click opens it too.
            drag(mini, mini, steps = 1)
            assertEquals(1f, sheet.expand.value, "clicked")
            drag(Offset(200f, 250f), Offset(200f, 700f), hold = true)

            // The dock's other corners, and its tabs; a pull on it opens the player as well.
            assertEquals(10f, dockCorner, 0.5f)
            drag(Offset(300f, 750f), Offset(300f, 750f), steps = 1); assertEquals("B", pressed)
            drag(Offset(300f, 750f), Offset(300f, 690f), hold = true); assertEquals(1f, sheet.expand.value)
            drag(Offset(200f, 250f), Offset(200f, 700f), hold = true); assertEquals(0f, sheet.expand.value)
            // Sideways: a nudge does nothing, a short swipe changes the song, a long one stops the music.
            fun at() = center.control.now.value.index
            val was = at()
            drag(mini, mini + Offset(45f, 0f), hold = true); assertEquals(was, at())
            drag(mini + Offset(60f, 0f), mini - Offset(30f, 0f), hold = true); assertEquals(was + 1, at(), "next")
            drag(mini, mini + Offset(90f, 0f), hold = true); assertEquals(was, at(), "previous")
            assertEquals(0f, sheet.expand.value)
            drag(mini - Offset(80f, 0f), mini + Offset(150f, 0f), hold = true)
            assertEquals(null, center.control.now.value.currentId, "pulled off")
            drag(Offset(335f, 674f), Offset(335f, 674f), steps = 1)
            assertEquals(was, at(), "undone")
            assertEquals(60_000L, center.control.now.value.positionMs)
            settle()

            assertEquals(LibraryTab.SONGS, state.tab)
            val order = listOf(LibraryTab.ALBUMS, LibraryTab.ARTISTS, LibraryTab.PLAYLISTS, LibraryTab.FOLDERS, LibraryTab.LIKED)
            for (tab in order) { drag(Offset(350f, 450f), Offset(50f, 450f)); assertEquals(tab, state.tab) }
            drag(Offset(50f, 450f), Offset(350f, 450f))
            assertEquals(LibraryTab.FOLDERS, state.tab)
            // Scrolling songs doesn't change the page.
            repeat(4) { drag(Offset(50f, 450f), Offset(350f, 450f)) }
            drag(Offset(200f, 600f), Offset(200f, 300f))
            assertEquals(LibraryTab.SONGS, state.tab)
            assertEquals(0f, sheet.expand.value)
            assertTrue(sheet.queue.value == 0f)
        } finally { scene.close(); scope.cancel() }
    }
}
