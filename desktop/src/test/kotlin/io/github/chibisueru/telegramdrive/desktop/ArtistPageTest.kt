package io.github.chibisueru.telegramdrive.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import io.github.chibisueru.telegramdrive.desktop.ui.TgDriveTheme
import io.github.chibisueru.telegramdrive.desktop.ui.desktopMusicUi
import io.github.chibisueru.telegramdrive.shared.music.ArtistSection
import io.github.chibisueru.telegramdrive.shared.music.Library
import io.github.chibisueru.telegramdrive.shared.music.LibraryPage
import io.github.chibisueru.telegramdrive.shared.music.LibraryScreen
import io.github.chibisueru.telegramdrive.shared.music.LibraryState
import io.github.chibisueru.telegramdrive.shared.music.LocalMusicUi
import io.github.chibisueru.telegramdrive.shared.music.MusicCenter
import io.github.chibisueru.telegramdrive.shared.music.MusicData
import io.github.chibisueru.telegramdrive.shared.music.SongTags
import io.github.chibisueru.telegramdrive.shared.music.TrackFolder
import io.github.chibisueru.telegramdrive.shared.music.artistSections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlin.test.Test
import kotlin.test.assertEquals

/** An artist's page: their albums newest first, closed until opened, then what they're on elsewhere. */
@OptIn(androidx.compose.ui.InternalComposeUiApi::class)
class ArtistPageTest {
    private val folders = listOf(TrackFolder("old", null, "Old"), TrackFolder("new", null, "New"), TrackFolder("hits", null, "Hits"), TrackFolder("misc", null, "Misc"))
    private val files = listOf(
        track("o1", "o1.mp3", "old", at = 1), track("o2", "o2.mp3", "old", at = 1),
        track("n1", "n1.mp3", "new", at = 2), track("n2", "n2.mp3", "new", at = 2), track("n3", "n3.mp3", "new", at = 2),
        track("h1", "h1.mp3", "hits", at = 3), track("h2", "h2.mp3", "hits", at = 3),
        track("x1", "x1.mp3", "misc", at = 4),
    )
    private val data = MusicData(listOf(MusicData.ROOT), tags = mapOf(
        "o1" to SongTags("Old One", "Band", "Old Days", track = 1, year = 2010), "o2" to SongTags("Old Two", "Band", "Old Days", track = 2, year = 2010),
        "n1" to SongTags("New One", "Band", "New Days", track = 1, year = 2020), "n2" to SongTags("New Two", "Band", "New Days", track = 2, year = 2020),
        "n3" to SongTags("New Three", "Band", "New Days", track = 3, year = 2020),
        // A compilation: the band is on it once, the album is someone else's.
        "h1" to SongTags("Hit", "Band", "Hits 2021", albumArtist = "Various Artists", track = 4, year = 2021),
        "h2" to SongTags("Other Hit", "Someone", "Hits 2021", albumArtist = "Various Artists", track = 5, year = 2021),
        "x1" to SongTags("Demo", "Band"),
    ))

    @Test fun `sections in order`() {
        val l = Library.build(files, folders, data)
        val band = l.artists.single { it.name == "Band" }
        val s = artistSections(band, l.albums)
        assertEquals(listOf("New Days", "Old Days", "Other songs", "Appears on"), s.map { it.title })
        assertEquals(listOf("n1", "n2", "n3"), s[0].songs.map { it.id }, "in track order")
        assertEquals(listOf("h1"), s.last().songs.map { it.id }, "only the band's own song on the compilation")
        assertEquals(listOf("Old Days", "New Days"), artistSections(band, l.albums, oldestFirst = true).map { it.title }.take(2))
        assertEquals(ArtistSection.APPEARS_ON, s.last().key)
    }

    @Test fun `closed until opened`() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val p = FakePlatform(files, folders, data)
        val c = MusicCenter(scope, p)
        while (!c.library.value.loaded) Thread.sleep(10)
        val band = c.library.value.artists.single { it.name == "Band" }
        val state = LibraryState().also { it.open(LibraryPage.ArtistPage(band.key)) }
        val scene = ImageComposeScene(900, 900, Density(1f)) {
            TgDriveTheme(1) { CompositionLocalProvider(LocalMusicUi provides desktopMusicUi) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) { LibraryScreen(c, state) } } }
        }
        var t = 0L
        fun settle() = repeat(40) { scene.render(t); t += 16_000_000L; Thread.sleep(5) }
        fun click(x: Float, y: Float) {
            for (type in listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release))
                scene.sendPointerEvent(type, Offset(x, y), buttons = PointerButtons(isPrimaryPressed = type == PointerEventType.Press))
            settle()
        }
        try {
            settle()
            System.getenv("ARTIST_SHOT")?.let { java.io.File("$it-closed.png").writeBytes(scene.render(t).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes) }
            assertEquals(emptySet(), state.opened.values.flatten().toSet(), "all closed")
            click(400f, 163f) // the first section's header: “New Days”
            assertEquals(setOf("New Days"), state.opened.values.flatten().map { k -> c.library.value.albums.first { it.key == k }.name }.toSet())
            System.getenv("ARTIST_SHOT")?.let { java.io.File("$it-open.png").writeBytes(scene.render(t).encodeToData(org.jetbrains.skia.EncodedImageFormat.PNG)!!.bytes) }
            click(400f, 163f)
            assertEquals(emptySet(), state.opened.values.flatten().toSet(), "and closed again")
        } finally { scene.close(); scope.cancel() }
    }
}
