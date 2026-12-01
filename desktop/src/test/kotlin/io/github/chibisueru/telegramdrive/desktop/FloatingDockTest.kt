package io.github.chibisueru.telegramdrive.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import io.github.chibisueru.telegramdrive.desktop.ui.TgDriveTheme
import io.github.chibisueru.telegramdrive.shared.ui.DockItem
import io.github.chibisueru.telegramdrive.shared.ui.FloatingDock
import kotlin.test.Test
import kotlin.test.assertEquals

/** All of the phone's tabs are on screen, each in its third of the dock. */
class FloatingDockTest {
    @Test fun `every tab can be pressed`() = onUiThread { listOf(320, 411, 900).forEach { w ->
        var tab by mutableStateOf(-1)
        val main = Queued()
        val scene = ImageComposeScene(w, 300, Density(1f), coroutineContext = main) {
            TgDriveTheme(2) {
                Box(Modifier.fillMaxSize()) {
                    FloatingDock(listOf("Drive" to Icons.Filled.Cloud, "Music" to Icons.Filled.LibraryMusic, "Settings" to Icons.Filled.Settings).mapIndexed { i, (l, icon) -> DockItem(l, icon, tab == i) { tab = i } },
                        28.dp, Modifier.align(Alignment.BottomCenter).padding(horizontal = 24.dp).fillMaxWidth().height(80.dp))
                }
            }
        }
        var t = 0L
        fun settle() = repeat(40) { main.run(); scene.render(t).close(); t += 16_000_000L }
        settle()
        try {
            for (i in listOf(1, 2, 0)) {
                val at = Offset(24f + (w - 48f) * (i + 0.5f) / 3, 258f)
                for (type in listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release)) { scene.sendPointerEvent(type, at); settle() }
                assertEquals(i, tab, "at width $w")
            }
            System.getenv("SHOTS")?.let { java.io.File(it, "dock-$w.png").writeBytes(scene.render(t).encodeToData()!!.bytes) }
        } finally { scene.close() }
    } }
}
