@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.chibisueru.telegramdrive.ui.music

import io.github.chibisueru.telegramdrive.shared.music.PlayerStack
import androidx.compose.material3.CircularWavyProgressIndicator
import io.github.chibisueru.telegramdrive.shared.music.PlayerSheet
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.chibisueru.telegramdrive.container
import io.github.chibisueru.telegramdrive.shared.music.LibraryScreen
import io.github.chibisueru.telegramdrive.shared.music.LibraryState
import io.github.chibisueru.telegramdrive.shared.music.LocalMusicUi
import io.github.chibisueru.telegramdrive.shared.music.MusicUi
import io.github.chibisueru.telegramdrive.ui.components.VerticalScrollbar

private val androidMusicUi = MusicUi(
    backHandler = { enabled, onBack -> BackHandler(enabled, onBack) },
    listScrollbar = { VerticalScrollbar(it, Modifier.align(Alignment.CenterEnd)) },
    gridScrollbar = { VerticalScrollbar(it, Modifier.align(Alignment.CenterEnd)) },
)

@Composable
fun MusicTab(state: LibraryState) {
    CompositionLocalProvider(LocalMusicUi provides androidMusicUi) { LibraryScreen(LocalContext.current.container.musicCenter, state, Modifier.statusBarsPadding()) }
}

@Composable
fun WithMusicUi(content: @Composable () -> Unit) = CompositionLocalProvider(LocalMusicUi provides androidMusicUi, content = content)

/** The player as a screen of its own, for a song opened from the drive. */
@Composable
fun FullPlayer(onBack: () -> Unit) = WithMusicUi {
    PlayerStack(LocalContext.current.container.musicCenter, remember { PlayerSheet(1f) }, small = false, onClosed = onBack)
}

/** Opens Transfers; shows how many are running and how far they are. */
@Composable
fun TransfersButton(onClick: () -> Unit) {
    val c = LocalContext.current.container
    val list by remember { c.transfers.dao.all() }.collectAsStateWithLifecycle(emptyList())
    val active = list.filter { it.active }
    IconButton(onClick = onClick) {
        BadgedBox(badge = { if (active.isNotEmpty()) Badge { Text("${active.size}") } }) {
            Box(contentAlignment = Alignment.Center) {
                if (active.isNotEmpty()) CircularWavyProgressIndicator(progress = { active.map { it.progress }.average().toFloat() }, modifier = Modifier.size(38.dp))
                Icon(Icons.Outlined.SwapVert, "Transfers", Modifier.size(if (active.isNotEmpty()) 18.dp else 24.dp))
            }
        }
    }
}
