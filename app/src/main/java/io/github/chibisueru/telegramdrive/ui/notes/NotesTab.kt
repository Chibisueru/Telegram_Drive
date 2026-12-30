package io.github.chibisueru.telegramdrive.ui.notes

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import io.github.chibisueru.telegramdrive.container
import io.github.chibisueru.telegramdrive.shared.notes.Note
import io.github.chibisueru.telegramdrive.shared.notes.NotesScreen
import io.github.chibisueru.telegramdrive.shared.notes.NotesState
import io.github.chibisueru.telegramdrive.shared.notes.NotesUi
import java.io.File
import java.util.UUID

/** The Notes tab on the phone: "Send a copy" through the share sheet, and importing text files. */
@Composable
fun NotesTab(state: NotesState) {
    val context = LocalContext.current
    val c = context.container
    val importing = remember { mutableStateOf<((List<Pair<String, String>>) -> Unit)?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val done = importing.value ?: return@rememberLauncherForActivityResult
        importing.value = null
        done(uris.mapNotNull { uri ->
            runCatching {
                val name = context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cur ->
                    if (cur.moveToFirst()) cur.getString(0) else null
                } ?: "Imported note.md"
                val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().takeIf { b -> b.size < 5_000_000 }?.decodeToString() } ?: return@runCatching null
                name to text
            }.getOrNull()
        })
    }
    val ui = remember {
        NotesUi(
            desktop = false,
            telegram = { if (c.online) c.send else null },
            onSent = { msg -> android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show() },
            sendLabel = "Send a copy",
            send = { notes -> context.startActivity(sendIntent(context, notes)) },
            import = { done ->
                importing.value = done
                c.appLock.allowExternalActivity()
                picker.launch(arrayOf("text/*"))
            },
            backHandler = { enabled, onBack -> BackHandler(enabled, onBack) },
        )
    }
    // Below the status bar and clear of a camera cutout, like the other tabs.
    NotesScreen(c.notes, ui, state, androidx.compose.ui.Modifier.windowInsetsPadding(
        androidx.compose.foundation.layout.WindowInsets.safeDrawing.only(androidx.compose.foundation.layout.WindowInsetsSides.Top + androidx.compose.foundation.layout.WindowInsetsSides.Horizontal)))
}

/** One note: its text (pastes straight into a chat) and its .md file. Several: their .md files. */
private fun sendIntent(context: android.content.Context, notes: List<Note>): Intent {
    val dir = File(context.cacheDir, "share/${UUID.randomUUID()}").apply { mkdirs() }
    val taken = HashSet<String>()
    val uris = notes.map { n ->
        var name = n.shownTitle.replace(Regex("""[\\/:*?"<>|]"""), " ").trim().ifEmpty { "Note" }
        var i = 2
        while (!taken.add(name.lowercase())) name = "${n.shownTitle} ${i++}"
        val f = File(dir, "$name.md").apply { writeText(n.content) }
        FileProvider.getUriForFile(context, "${context.packageName}.files", f)
    }
    val send = if (notes.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        .putExtra(Intent.EXTRA_TEXT, notes[0].content).putExtra(Intent.EXTRA_SUBJECT, notes[0].shownTitle).setType("text/plain")
    else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris)).setType("text/markdown")
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    return Intent.createChooser(send, if (notes.size == 1) "Send “${notes[0].shownTitle}”" else "Send ${notes.size} notes")
}
