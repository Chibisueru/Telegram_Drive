@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.chibisueru.telegramdrive.shared.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.chibisueru.telegramdrive.shared.music.LocalBottomSpace
import io.github.chibisueru.telegramdrive.shared.music.LocalMusicUi
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** One setting. With [checked] it's a switch, which [onClick] turns. [below]: something to choose from, under it. */
class SettingRow(
    val icon: ImageVector, val title: String, val subtitle: String? = null,
    val checked: Boolean? = null, val enabled: Boolean = true, val danger: Boolean = false, val error: Boolean = false,
    val below: (@Composable () -> Unit)? = null, val onClick: (() -> Unit)? = null,
)
class SettingGroup(val title: String, val rows: List<SettingRow>)
class SettingPage(val label: String, val groups: List<SettingGroup>)

/** Remembers the page while other parts of the app are open. */
class SettingsState { var page by mutableStateOf(0) }

/** The settings, on pages to swipe between like the music library's. */
@Composable
fun SettingsPages(pages: List<SettingPage>, state: SettingsState, busy: Boolean, snackbar: SnackbarHostState, modifier: Modifier = Modifier) {
    val pager = rememberPagerState(state.page.coerceIn(pages.indices)) { pages.size }
    val scope = rememberCoroutineScope()
    val tabs = remember { LazyListState(maxOf(0, state.page - 1)) }
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.drop(1).collect { state.page = it; scope.launch { tabs.animateScrollToItem(maxOf(0, it - 1)) } }
    }
    BoxWithConstraints(modifier.fillMaxSize()) {
        // Short (a phone held sideways): the title and the pages' bubbles share one row.
        val short = maxHeight < SHORT_PAGE
        Column(Modifier.fillMaxSize()) {
            @Composable
            fun Bubbles(m: Modifier) = LazyRow(state = tabs, contentPadding = PaddingValues(horizontal = if (short) 4.dp else 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = m) {
                itemsIndexed(pages) { i, p -> Bubble(p.label, pager.currentPage == i) { scope.launch { pager.animateScrollToPage(i) } } }
            }
            if (short) Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Settings", style = MaterialTheme.typography.titleLarge, maxLines = 1, modifier = Modifier.padding(end = 8.dp))
                Bubbles(Modifier.weight(1f))
                if (busy) LoadingIndicator(Modifier.size(36.dp))
            } else {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp).height(64.dp).padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Settings", style = MaterialTheme.typography.displaySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (busy) LoadingIndicator(Modifier.size(44.dp))
                }
                Bubbles(Modifier.padding(top = 6.dp, bottom = 6.dp))
            }
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { i ->
                val listState = rememberLazyListState()
                Box(Modifier.fillMaxSize()) {
                    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp + LocalBottomSpace.current)) {
                        pages[i].groups.filter { it.rows.isNotEmpty() }.forEach { g ->
                            item { Text(g.title, Modifier.padding(start = 24.dp, top = 12.dp, bottom = 8.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary) }
                            itemsIndexed(g.rows, key = { _, r -> g.title + "/" + r.title }) { n, r -> Setting(r, n == 0, n == g.rows.lastIndex) }
                        }
                    }
                    LocalMusicUi.current.listScrollbar(this, listState)
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = LocalBottomSpace.current))
    }
}

@Composable
private fun Setting(r: SettingRow, first: Boolean, last: Boolean) {
    val c = MaterialTheme.colorScheme
    val on = r.checked == true
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 1.5.dp).clip(groupShape(first, last, false)).background(c.surfaceContainer)
            .then(
                when {
                    r.onClick == null -> Modifier
                    r.checked != null -> Modifier.toggleable(r.checked, enabled = r.enabled, role = Role.Switch) { r.onClick.invoke() }
                    else -> Modifier.clickable(enabled = r.enabled, onClick = r.onClick)
                },
            )
            .alpha(if (r.enabled) 1f else 0.5f).padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            when {
                r.danger -> ShapedIcon(r.icon, MaterialShapes.Cookie4Sided, 46.dp, c.errorContainer, c.onErrorContainer)
                // A switch that's on stands out.
                else -> {
                    val box by animateColorAsState(if (on) c.primary else c.secondaryContainer)
                    val mark by animateColorAsState(if (on) c.onPrimary else c.onSecondaryContainer)
                    Box(Modifier.size(46.dp).clip(morphShape(on, MaterialShapes.Cookie6Sided, MaterialShapes.Cookie9Sided)).background(box), contentAlignment = Alignment.Center) {
                        Icon(r.icon, null, Modifier.fillMaxSize(0.52f), tint = mark)
                    }
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(r.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = if (r.danger) c.error else c.onSurface)
                if (r.subtitle != null) Text(r.subtitle, style = MaterialTheme.typography.bodyMedium, color = if (r.error) c.error else c.onSurfaceVariant)
            }
            // (The whole row turns it.)
            if (r.checked != null) Switch(r.checked, null, enabled = r.enabled, thumbContent = if (on) ({ Icon(Icons.Filled.Check, null, Modifier.size(SwitchDefaults.IconSize)) }) else null)
        }
        if (r.below != null) Box(Modifier.fillMaxWidth().padding(top = 12.dp, start = 2.dp)) { r.below.invoke() }
    }
}

/** A few things to choose one of: the chosen one is filled and squarer. */
@Composable
fun Choice(options: List<String>, selected: Int, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    val c = MaterialTheme.colorScheme
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            val source = remember { MutableInteractionSource() }
            val corner by animateDpAsState(if (on) 14.dp else 22.dp, spring(dampingRatio = 0.5f, stiffness = 400f))
            val bg by animateColorAsState(if (on) c.primary else c.surfaceContainerHighest)
            val fg by animateColorAsState(if (on) c.onPrimary else c.onSurfaceVariant)
            Text(
                label, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).bouncy(source).clip(RoundedCornerShape(corner.coerceAtLeast(0.dp))).background(bg)
                    .clickable(source, ripple(), role = Role.RadioButton) { onPick(i) }.semantics { this.selected = on }.padding(horizontal = 8.dp, vertical = 12.dp),
            )
        }
    }
}

/** Pages shorter than this (a phone held sideways) put their header in one row. */
val SHORT_PAGE = 480.dp
