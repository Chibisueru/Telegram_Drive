package io.github.chibisueru.telegramdrive.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import io.github.chibisueru.telegramdrive.desktop.data.DriveFile
import io.github.chibisueru.telegramdrive.desktop.ui.TgDriveTheme
import io.github.chibisueru.telegramdrive.desktop.ui.Viewer
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The video player's keys (Space, ←/→ seek, ↑/↓ volume) keep working after a click on its
 * controls, also once the controls have hidden themselves.
 */
@OptIn(androidx.compose.ui.InternalComposeUiApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
class VideoKeysTest {
    @Test fun keysWorkAfterClickingTheControls() = onUiThread {
        assumeTrue("needs a throwaway profile (set by build.gradle.kts)", System.getProperty("tgdrive.home") != null)
        val video = File("build/media-samples/video.mp4")
        assumeTrue("samples not generated", video.exists())
        AppDirs.ensure()
        val c = AppContainer()
        c.settings.update { it.copy(videoVolume = 0.5f) }
        val file = DriveFile("v.mp4", null, "v.mp4", "video/mp4", video.length(), 0, 1, "r")
        val scene = ImageComposeScene(1000, 700, Density(1f)) {
            TgDriveTheme(0) { Viewer(c, file, listOf(file), onDownload = {}, onClose = {}, videoSource = { video.absolutePath }) }
        }
        try {
            var t = 0L
            fun settle(frames: Int = 20) = repeat(frames) { scene.render(t); t += 16_000_000L; Thread.sleep(10) }
            fun press(k: Key) { scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyDown)); scene.sendKeyEvent(KeyEvent(k, KeyEventType.KeyUp)); settle() }
            fun click(x: Float, y: Float) {
                for (type in listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release)) { scene.sendPointerEvent(type, Offset(x, y)); settle(3) }
            }
            fun playing() = c.video?.state?.value?.playing == true
            fun volumeAfter(k: Key): Float { press(k); settle(40); return c.settings.current.videoVolume }

            settle(60)
            assertTrue(playing(), "the video plays")
            assertEquals(0.45f, volumeAfter(Key.DirectionDown), 0.001f)

            // The play button, at the left end of the controls: pause, then play again.
            click(36f, 670f); assertTrue(!playing(), "the button pauses")
            click(36f, 670f); assertTrue(playing(), "the button plays")
            assertEquals(0.4f, volumeAfter(Key.DirectionDown), 0.001f)

            // ← goes back 5 s (the sample is 6 s long, so to the start).
            val before = c.video!!.state.value.positionMs
            press(Key.DirectionLeft); settle(10)
            assertTrue(c.video!!.state.value.positionMs < before, "← seeks back")
            // Still, the controls hide after 2.5 s; the keys go on working.
            val until = System.currentTimeMillis() + 3_200
            while (System.currentTimeMillis() < until) settle(1)
            assertTrue(playing(), "still playing, so the controls are hidden")
            assertEquals(0.45f, volumeAfter(Key.DirectionUp), 0.001f)
            press(Key.DirectionLeft) // back to the start, so the short sample doesn't end in between
            press(Key.Spacebar); assertTrue(!playing(), "Space pauses")
            press(Key.Spacebar); assertTrue(playing(), "Space plays")
        } finally {
            scene.close()
        }
    }
}
