package io.github.chibisueru.telegramdrive.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import io.github.chibisueru.telegramdrive.desktop.data.DriveFile
import io.github.chibisueru.telegramdrive.desktop.ui.TgDriveTheme
import io.github.chibisueru.telegramdrive.desktop.ui.Viewer
import org.junit.Test
import org.junit.Assume.assumeTrue
import kotlin.test.assertEquals

/** In the music player the arrow keys go through the files of the folder, and the viewer follows the song playing. */
@OptIn(androidx.compose.ui.InternalComposeUiApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
class MusicViewerTest {
    @Test fun arrowKeysChangeFiles() = onUiThread {
        assumeTrue("needs a throwaway profile (set by build.gradle.kts)", System.getProperty("tgdrive.home") != null)
        AppDirs.ensure()
        val c = AppContainer()
        fun file(id: String, mime: String) = DriveFile(id, null, id, mime, 1000, 0, 1, "r")
        val files = listOf(file("a.mp3", "audio/mpeg"), file("cover.jpg", "image/jpeg"), file("b.mp3", "audio/mpeg"))
        var downloaded: String? = null
        val scene = ImageComposeScene(1000, 700, Density(1f)) { TgDriveTheme(0) { Viewer(c, files[0], files, onDownload = { downloaded = it.id }, onClose = {}) } }
        try {
            var t = 0L
            fun settle() = repeat(20) { scene.render(t); t += 16_000_000L; Thread.sleep(10) }
            fun click(x: Float, y: Float) {
                val at = androidx.compose.ui.geometry.Offset(x, y)
                for (type in listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release)) { scene.sendPointerEvent(type, at); settle() }
            }
            // The download button, at the right end of the title bar.
            fun download(): String? {
                click(968f, 32f)
                return downloaded
            }
            fun press(k: Key) { scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown)); settle() }
            settle()
            assertEquals("a.mp3", c.music.state.value.current?.id)
            assertEquals("a.mp3", download())
            press(Key.DirectionRight)
            assertEquals("cover.jpg", download())
            press(Key.DirectionRight)
            assertEquals("b.mp3", c.music.state.value.current?.id)
            assertEquals("b.mp3", download())
            // The player moving on by itself takes the viewer along.
            c.music.next(); settle()
            assertEquals("a.mp3", c.music.state.value.current?.id)
            assertEquals("a.mp3", download())
            // The next button, at the right edge of the window.
            click(960f, 378f)
            assertEquals("cover.jpg", download())
        } finally {
            scene.close(); c.music.stop()
        }
    }
}
