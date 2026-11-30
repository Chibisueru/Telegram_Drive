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

/** In the music player the arrow keys go through the songs, and the title bar follows the one playing. */
@OptIn(androidx.compose.ui.InternalComposeUiApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
class MusicViewerTest {
    @Test fun arrowKeysChangeSongs() {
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
            // The download button, at the right end of the title bar.
            fun download(): String? {
                val at = androidx.compose.ui.geometry.Offset(968f, 32f)
                for (type in listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release)) { scene.sendPointerEvent(type, at); settle() }
                return downloaded
            }
            fun press(k: Key) { scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown)); settle() }
            settle()
            assertEquals("a.mp3", c.music.state.value.current?.id)
            assertEquals("a.mp3", download())
            press(Key.DirectionRight)
            assertEquals("b.mp3", c.music.state.value.current?.id)
            assertEquals("b.mp3", download())
            press(Key.DirectionLeft)
            assertEquals("a.mp3", c.music.state.value.current?.id)
        } finally {
            scene.close(); c.music.stop()
        }
    }
}
