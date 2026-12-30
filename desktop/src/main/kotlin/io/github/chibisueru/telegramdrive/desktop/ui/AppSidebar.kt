package io.github.chibisueru.telegramdrive.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ContextMenuArea
import androidx.compose.foundation.ContextMenuItem
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FolderShared
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.chibisueru.telegramdrive.desktop.AppContainer
import io.github.chibisueru.telegramdrive.desktop.Tab
import io.github.chibisueru.telegramdrive.desktop.data.SortMode
import io.github.chibisueru.telegramdrive.desktop.data.sortFolders

/**
 * The window's one sidebar, in three parts with a line between each:
 *  1. Drive, Music and Settings side by side;
 *  2. folders pinned here (right-click a folder → Pin to sidebar, or drag one onto this part);
 *  3. the drive's places and its folder tree.
 * Anything in parts 2 and 3 opens in Drive, whichever tab is showing.
 */
@Composable
fun AppSidebar(c: AppContainer, state: BrowserState, tab: Tab, onTab: (Tab) -> Unit, modifier: Modifier) {
    val idx by c.drive.index.collectAsState()
    val settings by c.settings.flow.collectAsState()
    val drag = state.drag
    val live = remember(idx.folders) { idx.folders.filter { it.deletedAt == null } }
    val byId = remember(live) { live.associateBy { it.id } }
    val pinned = remember(settings.pinned, byId) { settings.pinned.mapNotNull { byId[it] } }
    val children = remember(live) { live.groupBy { it.parentId }.mapValues { (_, v) -> sortFolders(v, SortMode.NAME) } }
    val rows = remember(children, state.expanded) {
        buildList {
            fun add(parent: String?, depth: Int) {
                children[parent]?.forEach { f -> add(f to depth); if (f.id in state.expanded) add(f.id, depth + 1) }
            }
            add(null, 1)
        }
    }
    val onDrive = tab == Tab.FILES || tab == Tab.TRANSFERS
    val atDrive = onDrive && state.special == null && !state.searching
    fun inDrive(block: () -> Unit) { block(); if (!onDrive) onTab(Tab.FILES) }
    // While folders that aren't pinned yet are dragged, a spot to drop them on shows in the pinned part.
    val pinnable = drag.items.filterIsInstance<DriveItem.Dir>().any { it.id !in settings.pinned }
    val listState = remember { LazyListState() }

    // Over the backdrop the sidebar lets a little of it through, like frosted glass.
    val sidebarColor = MaterialTheme.colorScheme.surfaceContainerLow.let { if (io.github.chibisueru.telegramdrive.shared.ui.LocalHexBackdrop.current) it.copy(alpha = 0.72f) else it }
    Column(modifier.background(sidebarColor)) {
        // ---- 1. The app's tabs ----
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(Tab.FILES, Tab.MUSIC, Tab.NOTES, Tab.SETTINGS).forEach { t ->
                val on = tab == t || (t == Tab.FILES && tab == Tab.TRANSFERS)
                TabButton(if (on) t.selectedIcon else t.icon, t.label, on, Modifier.weight(1f)) { onTab(t) }
            }
        }
        Gap()

        Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 12.dp)) {
                // ---- 2. Pinned folders ----
                item(key = "pinned-title") { SectionTitle("Pinned") }
                items(pinned, key = { "pin-" + it.id }) { f ->
                    ContextMenuArea(items = {
                        listOf(
                            ContextMenuItem("Open") { inDrive { state.openFolder(f.id) } },
                            ContextMenuItem("Unpin from sidebar") { state.unpin(f.id) },
                        )
                    }) {
                        SidebarRow(
                            if (f.shared) Icons.Outlined.FolderShared else if (atDrive && state.folderId == f.id) Icons.Outlined.FolderOpen else Icons.Outlined.Folder, f.name, 0,
                            current = atDrive && state.folderId == f.id,
                            drop = rememberFolderDrop(c, state, drag, f.id, f.name),
                        ) { inDrive { state.openFolder(f.id) } }
                    }
                }
                if (pinned.isEmpty() || pinnable) item(key = "pin-here") {
                    val spot = rememberDropSpot(
                        drag, label = { "Pin to sidebar" },
                        accepts = { ids -> ids != null && state.itemsById(ids).any { it is DriveItem.Dir && !state.isPinned(it.id) } },
                        onItems = { ids -> state.pin(state.itemsById(ids).filterIsInstance<DriveItem.Dir>().map { it.id }) },
                        onFiles = null,
                    )
                    PinSpot(spot, dragging = pinnable)
                }
                item(key = "gap") { Gap() }

                // ---- 3. The drive: places, then the folder tree ----
                item(key = "places") {
                    Column {
                        SidebarRow(Icons.Outlined.Cloud, "My Drive", 0, atDrive && state.folderId == null,
                            drop = rememberFolderDrop(c, state, drag, null, "My Drive")) { inDrive { state.openFolder(null) } }
                        SidebarRow(Icons.Outlined.StarOutline, "Favorites", 0, onDrive && state.special == Special.FAVORITES && !state.searching,
                            drop = rememberDropSpot(drag, label = { "Add to Favorites" }, accepts = { it != null && state.itemsById(it).any { i -> !i.starred } },
                                onItems = { ids -> state.setStarred(state.itemsById(ids), true) }, onFiles = null)) { inDrive { state.openSpecial(Special.FAVORITES) } }
                        SidebarRow(Icons.Filled.History, "Recent", 0, onDrive && state.special == Special.RECENT && !state.searching) { inDrive { state.openSpecial(Special.RECENT) } }
                        SidebarRow(Icons.Outlined.Delete, "Trash", 0, onDrive && state.special == Special.TRASH && !state.searching,
                            drop = rememberDropSpot(drag, label = { "Move to trash" }, accepts = { it != null },
                                onItems = { ids -> state.trash(state.itemsById(ids)) }, onFiles = null)) { inDrive { state.openSpecial(Special.TRASH) } }
                        SectionTitle("Folders", Modifier.padding(top = 8.dp))
                    }
                }
                items(rows, key = { it.first.id }) { (f, depth) ->
                    val open = f.id in state.expanded
                    val hasChildren = !children[f.id].isNullOrEmpty()
                    val toggle = { state.expanded = if (open) state.expanded - f.id else state.expanded + f.id }
                    ContextMenuArea(items = {
                        listOf(
                            ContextMenuItem("Open") { inDrive { state.openFolder(f.id) } },
                            if (state.isPinned(f.id)) ContextMenuItem("Unpin from sidebar") { state.unpin(f.id) }
                            else ContextMenuItem("Pin to sidebar") { state.pin(listOf(f.id)) },
                        )
                    }) {
                        SidebarRow(
                            if (f.shared) Icons.Outlined.FolderShared else if (atDrive && state.folderId == f.id) Icons.Outlined.FolderOpen else Icons.Outlined.Folder, f.name, depth,
                            current = atDrive && state.folderId == f.id,
                            expander = if (hasChildren) open to toggle else null,
                            drop = rememberFolderDrop(c, state, drag, f.id, f.name, onLinger = if (hasChildren && !open) ({ state.expanded = state.expanded + f.id }) else null),
                        ) { inDrive { state.openFolder(f.id) } }
                    }
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(listState), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
        }
        // ---- What's in the drive (Telegram has no limit), always in view ----
        val idx by c.drive.index.collectAsState()
        val live = remember(idx) { idx.files.filter { it.deletedAt == null } }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            "${live.size} file${if (live.size == 1) "" else "s"} · ${io.github.chibisueru.telegramdrive.desktop.data.formatSize(live.sumOf { it.size })}\nNo storage limit on Telegram",
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 12.dp + io.github.chibisueru.telegramdrive.shared.music.LocalBottomSpace.current),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** A line between two parts, with room on both sides. */
@Composable
private fun Gap() = HorizontalDivider(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier.padding(start = 12.dp, bottom = 4.dp), style = MaterialTheme.typography.labelMedium,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** One of the three tabs: an icon whose pill pops up when it's chosen, and its name under it. */
@Composable
private fun TabButton(icon: ImageVector, label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val color by animateColorAsState(if (selected) c.onSecondaryContainer else c.onSurfaceVariant)
    val pill by animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.6f, stiffness = 450f))
    Column(
        modifier.height(60.dp).clip(RoundedCornerShape(16.dp))
            .background(if (hovered && !selected) c.surfaceContainerHighest else Color.Transparent)
            .hoverable(hover).clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.size(52.dp, 30.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.fillMaxSize().graphicsLayer { scaleX = 0.4f + 0.6f * pill; scaleY = scaleX; alpha = pill.coerceIn(0f, 1f) }
                    .background(c.secondaryContainer, RoundedCornerShape(50)),
            )
            Icon(icon, label, Modifier.size(21.dp).scale(1f + 0.08f * pill), tint = color)
        }
        Text(
            label, Modifier.padding(top = 3.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelMedium, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) c.onSurface else c.onSurfaceVariant,
        )
    }
}

/** Where folders are dropped to pin them; with nothing pinned yet, it says how. */
@Composable
private fun PinSpot(spot: DropSpot, dragging: Boolean) {
    val c = MaterialTheme.colorScheme
    val hot = spot.hovered
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp).then(spot.modifier)
            .clip(RoundedCornerShape(14.dp))
            .background(if (hot) c.primaryContainer else Color.Transparent)
            .border(1.dp, if (hot || dragging) c.primary else c.outlineVariant, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (hot) Icons.Filled.PushPin else Icons.Outlined.PushPin, null, Modifier.size(18.dp), tint = if (hot) c.onPrimaryContainer else c.onSurfaceVariant)
        Text(
            if (dragging) "Drop here to pin" else "Drag a folder here, or right-click one, to pin it",
            Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodySmall,
            color = if (hot) c.onPrimaryContainer else c.onSurfaceVariant,
        )
    }
}

@Composable
internal fun SidebarRow(
    icon: ImageVector, label: String, depth: Int, current: Boolean,
    expander: Pair<Boolean, () -> Unit>? = null, drop: DropSpot? = null, onClick: () -> Unit,
) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val hot = drop?.hovered == true
    Row(
        Modifier.fillMaxWidth().height(if (depth == 0) 40.dp else 32.dp)
            .then(drop?.modifier ?: Modifier)
            .clip(RoundedCornerShape(50))
            .background(when {
                hot -> MaterialTheme.colorScheme.primaryContainer
                current -> MaterialTheme.colorScheme.secondaryContainer
                hovered -> MaterialTheme.colorScheme.surfaceContainerHighest
                else -> Color.Transparent
            })
            .hoverable(hover).clickable(onClick = onClick)
            .padding(start = if (depth == 0) 12.dp else (depth * 14).dp - 6.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (depth > 0) Box(Modifier.size(22.dp).clip(RoundedCornerShape(50)).then(if (expander != null) Modifier.clickable { expander.second() } else Modifier), contentAlignment = Alignment.Center) {
            if (expander != null) {
                val turn by animateFloatAsState(if (expander.first) 90f else 0f)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, if (expander.first) "Collapse" else "Expand", Modifier.size(18.dp).rotate(turn),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Icon(icon, null, Modifier.padding(start = 2.dp).size(if (depth == 0) 22.dp else 19.dp),
            tint = if (current || hot) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            label, Modifier.padding(start = 10.dp).weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = if (depth == 0) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium,
            fontWeight = if (current) FontWeight.SemiBold else null,
            color = if (current || hot) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
        )
    }
}
