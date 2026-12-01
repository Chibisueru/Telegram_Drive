@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package io.github.chibisueru.telegramdrive.shared.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.chibisueru.telegramdrive.shared.music.LocalBottomSpace
import io.github.chibisueru.telegramdrive.shared.music.LocalMusicUi
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * Pages to swipe between, kept in step with [page], which can also change some other way (a button,
 * the back key). [onPage]: swiped to another one.
 */
@Composable
fun rememberPages(page: Int, count: Int, onPage: (Int) -> Unit): PagerState {
    val pager = rememberPagerState(page) { count }
    val current by rememberUpdatedState(page)
    val report by rememberUpdatedState(onPage)
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage }.drop(1).collect { if (it != current) report(it) } }
    LaunchedEffect(page) { if (pager.targetPage != page) pager.animateScrollToPage(page) }
    return pager
}

class TransferLine(
    val id: Long, val name: String, val status: String, val upload: Boolean, val state: State,
    val progress: Float = 0f,
    /** It's a saved file whose folder can be shown. */
    val canOpen: Boolean = false,
) {
    enum class State { WAITING, RUNNING, DONE, FAILED, CANCELLED }
    val active get() = state == State.WAITING || state == State.RUNNING
}

class TransferActions(
    val cancel: (Long) -> Unit, val cancelAll: () -> Unit, val clearCompleted: () -> Unit,
    val retry: (Long) -> Unit, val retryAll: () -> Unit, val remove: (Long) -> Unit, val clearErrored: () -> Unit,
    val open: (Long) -> Unit = {},
)

/** Running, finished and failed transfers, each on its own page. [notice]: why the running ones wait. */
@Composable
fun TransfersPage(lines: List<TransferLine>, notice: String?, actions: TransferActions, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val pages = listOf(lines.filter { it.active }, lines.filter { it.state == TransferLine.State.DONE }, lines.filter { !it.active && it.state != TransferLine.State.DONE })
    val labels = listOf("Active", "Completed", "Errored")
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp).height(64.dp).padding(start = 4.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack, IconButtonDefaults.shapes()) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back to Drive") }
            Text("Transfers", style = MaterialTheme.typography.displaySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 4.dp))
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)) {
            items(pages.indices.toList()) { i -> Bubble("${labels[i]} · ${pages[i].size}", pager.targetPage == i) { scope.launch { pager.animateScrollToPage(i) } } }
        }
        val shown = pager.targetPage.coerceIn(pages.indices)
        val any = pages[shown].isNotEmpty()
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (shown) {
                0 -> FilledTonalButton(actions.cancelAll, ButtonDefaults.shapes(), enabled = any) { Icon(Icons.Filled.Close, null, Modifier.size(18.dp)); Text("  Cancel all") }
                1 -> FilledTonalButton(actions.clearCompleted, ButtonDefaults.shapes(), enabled = any) { Icon(Icons.Filled.Close, null, Modifier.size(18.dp)); Text("  Clear all") }
                else -> {
                    Button(actions.retryAll, ButtonDefaults.shapes(), enabled = any) { Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp)); Text("  Retry all") }
                    FilledTonalButton(actions.clearErrored, ButtonDefaults.shapes(), enabled = any) { Icon(Icons.Filled.Close, null, Modifier.size(18.dp)); Text("  Clear all") }
                }
            }
        }
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
            val list = pages[page]
            val listState = rememberLazyListState()
            if (list.isEmpty()) when (page) {
                0 -> Nothing(Icons.Outlined.SwapVert, "Nothing in progress", "Uploads and downloads show up here while they run.")
                1 -> Nothing(Icons.Filled.CheckCircle, "No completed transfers", "Finished uploads and downloads are listed here.")
                else -> Nothing(Icons.Filled.Error, "No errors", "Transfers that fail or are cancelled are listed here, ready to retry.")
            } else Box(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp + LocalBottomSpace.current)) {
                    if (page == 0 && notice != null) item(key = "notice") {
                        Row(Modifier.padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.WifiOff, null, tint = MaterialTheme.colorScheme.error)
                            Text(notice, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    itemsIndexed(list, key = { _, t -> t.id }) { i, t -> TransferRow(t, i == 0, i == list.lastIndex, actions) }
                }
                LocalMusicUi.current.listScrollbar(this, listState)
            }
        }
    }
}

@Composable
private fun Nothing(icon: ImageVector, title: String, text: String) {
    Column(Modifier.fillMaxSize().padding(32.dp).padding(bottom = LocalBottomSpace.current), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        ShapedIcon(icon, MaterialShapes.Cookie9Sided, 128.dp, MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 24.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun TransferRow(t: TransferLine, first: Boolean, last: Boolean, actions: TransferActions) {
    val c = MaterialTheme.colorScheme
    val running = t.state == TransferLine.State.RUNNING
    val errored = t.state == TransferLine.State.FAILED || t.state == TransferLine.State.CANCELLED
    val bg by animateColorAsState(if (running) c.surfaceContainerHigh else c.surfaceContainer)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 1.5.dp).clip(groupShape(first, last, running)).background(bg)
            .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val icon = when {
            errored -> Icons.Filled.Error
            t.state == TransferLine.State.DONE -> Icons.Filled.CheckCircle
            t.upload -> Icons.Filled.Upload
            else -> Icons.Filled.Download
        }
        when {
            t.state == TransferLine.State.FAILED -> ShapedIcon(icon, MaterialShapes.Cookie4Sided, 48.dp, c.errorContainer, c.onErrorContainer)
            t.state == TransferLine.State.DONE -> ShapedIcon(icon, MaterialShapes.Cookie9Sided, 48.dp, c.primaryContainer, c.onPrimaryContainer)
            else -> ShapedIcon(icon, MaterialShapes.Cookie6Sided, 48.dp, c.secondaryContainer, c.onSecondaryContainer)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(t.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
            Text(t.status, style = MaterialTheme.typography.bodyMedium, color = if (t.state == TransferLine.State.FAILED) c.error else c.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (running) LinearWavyProgressIndicator(progress = { t.progress }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        }
        @Composable
        fun act(icon: ImageVector, label: String, onClick: () -> Unit) = IconButton(onClick, IconButtonDefaults.shapes()) { Icon(icon, label) }
        when {
            t.active -> act(Icons.Filled.Close, "Cancel") { actions.cancel(t.id) }
            errored -> {
                act(Icons.Filled.Refresh, "Retry") { actions.retry(t.id) }
                act(Icons.Filled.Close, "Remove from the list") { actions.remove(t.id) }
            }
            t.canOpen -> act(Icons.Filled.FolderOpen, "Open folder") { actions.open(t.id) }
        }
    }
}
