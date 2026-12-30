package io.github.chibisueru.telegramdrive.shared.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/** Something the + button makes or brings in. */
data class AddAction(val label: String, val icon: ImageVector, val onClick: () -> Unit)

/**
 * The + button at the bottom right: opens upward into a labelled menu of [actions] (the first
 * nearest the button), and turns into ✕ while open. A tap outside closes it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AddButton(actions: List<AddAction>, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        if (open) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.18f))
            .clickable(remember { MutableInteractionSource() }, indication = null) { open = false })
        FloatingActionButtonMenu(
            expanded = open,
            button = {
                ToggleFloatingActionButton(
                    checked = open, onCheckedChange = { open = it },
                    modifier = Modifier.semantics { contentDescription = if (open) "Close" else "New" },
                ) {
                    Icon(rememberVectorPainter(if (checkedProgress > 0.5f) Icons.Filled.Close else Icons.Filled.Add), null, Modifier.animateIcon({ checkedProgress }))
                }
            },
            modifier = modifier.align(Alignment.BottomEnd),
        ) {
            // The menu lists top down; the first action goes next to the button.
            actions.asReversed().forEach { a ->
                FloatingActionButtonMenuItem(onClick = { open = false; a.onClick() }, text = { Text(a.label) }, icon = { Icon(a.icon, null) })
            }
        }
    }
}
