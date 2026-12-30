package io.github.chibisueru.telegramdrive.shared.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A Telegram chat files can be sent to. */
data class ChatChoice(val id: Long, val title: String, val kind: Kind) {
    enum class Kind(val label: String) { PERSON("Person"), GROUP("Group"), CHANNEL("Channel"), SAVED("Your own chat") }
}

/** What "Send to a Telegram chat" needs from the app. */
interface TelegramSend {
    /** Recent chats when [query] is empty, else the ones whose names match. */
    suspend fun chats(query: String): List<ChatChoice>
    /**
     * Sends copies of these drive files (and everything in these folders) to [chatId]. They go as
     * the files themselves, not as forwards, so the drive's private channel isn't shown.
     * Returns how many files were sent.
     */
    suspend fun send(chatId: Long, fileIds: Collection<String>, folderIds: Collection<String>): Int
}

/**
 * Picks a chat and sends [what] there: [fileIds] and [folderIds] are drive items, [label] names
 * them for the title ("“Plan.md”", "3 items").
 */
@Composable
fun SendToChatDialog(
    telegram: TelegramSend,
    label: String,
    fileIds: Collection<String>,
    folderIds: Collection<String>,
    onDismiss: () -> Unit,
    onSent: (String) -> Unit = {},
) {
    var query by remember { mutableStateOf("") }
    var chats by remember { mutableStateOf<List<ChatChoice>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf<ChatChoice?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(query) {
        if (query.isNotEmpty()) delay(250)
        runCatching { telegram.chats(query.trim()) }
            .onSuccess { chats = it; error = null }
            .onFailure { error = it.message ?: "Couldn't load your chats" }
    }
    val c = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = { if (sending == null) onDismiss() },
        title = { Text("Send $label to…", maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, enabled = sending == null,
                    leadingIcon = { Icon(Icons.Filled.Search, null) }, placeholder = { Text("Search chats") },
                    shape = CircleShape,
                )
                Box(Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 380.dp)) {
                    val list = chats
                    when {
                        error != null -> Text(error ?: "", color = c.error, modifier = Modifier.padding(8.dp))
                        list == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                        list.isEmpty() -> Text("No chats found", color = c.onSurfaceVariant, modifier = Modifier.padding(8.dp))
                        else -> LazyColumn {
                            items(list, key = { it.id }) { chat ->
                                Row(
                                    Modifier.fillMaxWidth().clickable(enabled = sending == null) {
                                        sending = chat
                                        scope.launch {
                                            runCatching { telegram.send(chat.id, fileIds, folderIds) }
                                                .onSuccess { n ->
                                                    onSent(if (n == 0) "Nothing to send" else "Sent ${if (n == 1) "1 file" else "$n files"} to ${chat.title}")
                                                    onDismiss()
                                                }
                                                .onFailure { error = "Couldn't send: ${it.message ?: "no connection"}"; sending = null }
                                        }
                                    }.padding(horizontal = 8.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(Modifier.size(40.dp), shape = CircleShape, color = c.primaryContainer, contentColor = c.onPrimaryContainer) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                when (chat.kind) {
                                                    ChatChoice.Kind.PERSON -> Icons.Filled.Person
                                                    ChatChoice.Kind.GROUP -> Icons.Filled.Groups
                                                    ChatChoice.Kind.CHANNEL -> Icons.Filled.Campaign
                                                    ChatChoice.Kind.SAVED -> Icons.AutoMirrored.Filled.Send
                                                }, null, Modifier.size(22.dp),
                                            )
                                        }
                                    }
                                    Column(Modifier.weight(1f).padding(start = 14.dp)) {
                                        Text(chat.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(chat.kind.label, style = MaterialTheme.typography.bodySmall, color = c.onSurfaceVariant)
                                    }
                                    if (sending == chat) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onDismiss, enabled = sending == null) { Text("Cancel") } },
    )
}
