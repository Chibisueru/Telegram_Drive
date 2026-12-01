@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package io.github.chibisueru.telegramdrive.ui.transfers

import androidx.compose.foundation.layout.windowInsetsPadding
import io.github.chibisueru.telegramdrive.shared.ui.TransferActions
import io.github.chibisueru.telegramdrive.shared.ui.TransferLine
import io.github.chibisueru.telegramdrive.shared.ui.TransfersPage
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.setValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import io.github.chibisueru.telegramdrive.AppContainer
import io.github.chibisueru.telegramdrive.data.db.TransferEntity
import io.github.chibisueru.telegramdrive.ui.appViewModel
import io.github.chibisueru.telegramdrive.util.formatSize
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TransfersViewModel(private val c: AppContainer) : ViewModel() {
    val transfers = c.transfers.dao.all().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** True while the queue waits because "Wi-Fi only" is on and the phone isn't on Wi-Fi. */
    val waitingForWifi = combine(c.settings.flow, c.network.onWifi) { s, wifi -> s.wifiOnly && !wifi }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun cancel(id: Long) = viewModelScope.launch { c.transfers.cancel(id) }
    fun retry(id: Long) = viewModelScope.launch { c.transfers.retry(id) }
    fun remove(id: Long) = viewModelScope.launch { c.transfers.removeErrored(id) }
    fun cancelAll() = viewModelScope.launch { c.transfers.cancelAll() }
    fun clearFinished() = viewModelScope.launch { c.transfers.clearFinished() }
    fun retryAllErrored() = viewModelScope.launch { c.transfers.retryAllErrored() }
    fun clearErrored() = viewModelScope.launch { c.transfers.clearErrored() }
    fun clearCompleted() = viewModelScope.launch { c.transfers.clearCompleted() }
}

@Composable
fun TransfersScreen(onBack: () -> Unit) {
    val vm = appViewModel { c, _ -> TransfersViewModel(c) }
    val transfers by vm.transfers.collectAsStateWithLifecycle()
    val waitingForWifi by vm.waitingForWifi.collectAsStateWithLifecycle()
    // The running one first.
    val lines = transfers.sortedBy { if (it.state == TransferEntity.STATE_RUNNING) 0 else 1 }.map { t ->
        val size = if (t.size > 0) formatSize(t.size) + " · " else ""
        val (state, status) = when (t.state) {
            TransferEntity.STATE_RUNNING -> TransferLine.State.RUNNING to (if (t.upload) "Uploading" else "Downloading") + " · ${(t.progress * 100).toInt()}%"
            TransferEntity.STATE_QUEUED -> TransferLine.State.WAITING to "Waiting"
            TransferEntity.STATE_DONE -> TransferLine.State.DONE to (if (t.upload) "Uploaded" else "Saved to Downloads")
            TransferEntity.STATE_CANCELLED -> TransferLine.State.CANCELLED to "Cancelled"
            else -> TransferLine.State.FAILED to (t.error ?: "Failed")
        }
        TransferLine(t.id, t.name, size + status, t.upload, state, t.progress)
    }
    TransfersPage(
        lines,
        notice = if (waitingForWifi) "Waiting for Wi-Fi: “Wi-Fi only” is on in Settings. Transfers continue when you connect." else null,
        TransferActions(
            cancel = { vm.cancel(it) }, cancelAll = { vm.cancelAll() }, clearCompleted = { vm.clearCompleted() },
            retry = { vm.retry(it) }, retryAll = { vm.retryAllErrored() }, remove = { vm.remove(it) }, clearErrored = { vm.clearErrored() },
        ),
        onBack, Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)),
    )
}
