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
import kotlin.test.assertTrue

/**
 * The video player's keys (Space, ←/→ seek, ↑/↓ volume) keep working after a click on its
 * controls, also once the controls have hidden themselves.
 */
@OptIn(androidx.compose.ui.InternalComposeUiApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
class VideoKeysTest {
    @Test fun keysWorkAfterClickingTheControls() = onUiThread {
        assumeTrue("needs a throwaway profile (set by build.gradle.kts)", System.getProperty("tgdrive.home") != null)
        val video = File("build/media-samples/long.mp4")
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
            // The player reacts on its own thread: keep rendering until it has (slow CI machines need a while).
            fun eventually(message: String, ok: () -> Boolean) {
                val until = System.currentTimeMillis() + 3_000
                while (!ok() && System.currentTimeMillis() < until) settle(1)
                assertTrue(ok(), message)
            }
            fun volumeAfter(k: Key, expected: Float) { press(k); eventually("volume $expected") { kotlin.math.abs(c.settings.current.videoVolume - expected) < 0.001f } }

            settle(60)
            eventually("the video plays") { playing() }
            volumeAfter(Key.DirectionDown, 0.45f)

            // The play button, at the left end of the controls: pause, then play again.
            click(36f, 670f); eventually("the button pauses") { !playing() }
            click(36f, 670f); eventually("the button plays") { playing() }
            volumeAfter(Key.DirectionDown, 0.4f)

            // → goes ahead 5 s, ← back again.
            press(Key.DirectionRight)
            eventually("→ seeks ahead") { c.video!!.state.value.positionMs >= 5_000 }
            val before = c.video!!.state.value.positionMs
            press(Key.DirectionLeft)
            eventually("← seeks back") { c.video!!.state.value.positionMs < before }
            // Still, the controls hide after 2.5 s; the keys go on working.
            val until = System.currentTimeMillis() + 3_200
            while (System.currentTimeMillis() < until) settle(1)
            assertTrue(playing(), "still playing, so the controls are hidden")
            volumeAfter(Key.DirectionUp, 0.45f)
            press(Key.Spacebar); eventually("Space pauses") { !playing() }
            press(Key.Spacebar); eventually("Space plays") { playing() }
        } finally {
            scene.close()
        }
    }
}
