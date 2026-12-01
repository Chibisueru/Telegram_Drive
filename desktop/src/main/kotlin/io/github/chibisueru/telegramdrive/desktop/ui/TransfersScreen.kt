@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.chibisueru.telegramdrive.desktop.ui

import io.github.chibisueru.telegramdrive.shared.ui.TransferActions
import io.github.chibisueru.telegramdrive.shared.ui.TransferLine
import io.github.chibisueru.telegramdrive.shared.ui.TransfersPage
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import io.github.chibisueru.telegramdrive.desktop.AppContainer
import io.github.chibisueru.telegramdrive.desktop.data.formatSize
import io.github.chibisueru.telegramdrive.desktop.data.openWithSystem
import io.github.chibisueru.telegramdrive.desktop.transfer.TransferState

@Composable
fun TransfersScreen(c: AppContainer, onBack: () -> Unit) {
    val list by c.transfers.list.collectAsState()
    val lines = (list.filter { it.active } + list.filter { !it.active }.reversed()).map { t ->
        val (state, status) = when (t.state) {
            TransferState.QUEUED -> TransferLine.State.WAITING to "Waiting"
            TransferState.RUNNING -> TransferLine.State.RUNNING to "${if (t.upload) "Uploading" else "Downloading"} · ${(t.progress * 100).toInt()} % of ${formatSize(t.size)}"
            TransferState.DONE -> TransferLine.State.DONE to (if (t.upload) "Uploaded" else "Saved to ${t.savedTo?.parentFile?.absolutePath ?: "Downloads"}")
            TransferState.FAILED -> TransferLine.State.FAILED to (t.error ?: "Failed")
            TransferState.CANCELLED -> TransferLine.State.CANCELLED to "Cancelled"
        }
        TransferLine(t.id, t.name, status, t.upload, state, t.progress, canOpen = t.savedTo != null)
    }
    TransfersPage(
        lines, notice = null,
        TransferActions(
            cancel = c.transfers::cancel, cancelAll = c.transfers::cancelAll, clearCompleted = c.transfers::clearCompleted,
            retry = c.transfers::retry, retryAll = c.transfers::retryAllErrored, remove = c.transfers::removeErrored, clearErrored = c.transfers::clearErrored,
            open = { id -> list.firstOrNull { it.id == id }?.savedTo?.parentFile?.let { runCatching { openWithSystem(it) } } },
        ),
        onBack,
    )
}
