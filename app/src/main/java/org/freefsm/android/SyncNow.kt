package org.freefsm.android

import android.app.Application
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.freefsm.android.storage.SyncResult

internal class SyncViewModel(app: Application) : AndroidViewModel(app) {
    private val sync = (app as FreeFsmApplication).sync
    private val message = MutableStateFlow<Int?>(null)
    val status = message.asStateFlow()

    fun refresh() {
        message.value = R.string.sync_running
        viewModelScope.launch {
            message.value = when (sync.reconcile(manual = true)) {
                SyncResult.Unpaired -> R.string.not_connected
                SyncResult.Offline -> R.string.sync_offline
                SyncResult.Waiting -> R.string.sync_waiting
                SyncResult.Review -> R.string.sync_review
                SyncResult.ReviewAndRetry -> R.string.sync_review_retry
                SyncResult.Pending -> R.string.sync_pending
                SyncResult.Finished -> R.string.sync_finished
                SyncResult.Failed -> R.string.sync_failed
            }
        }
    }
}

@Composable
internal fun SyncNow(model: SyncViewModel = viewModel()) {
    val status by model.status.collectAsStateWithLifecycle()
    Button(onClick = model::refresh, enabled = status != R.string.sync_running) {
        Text(stringResource(R.string.sync_now))
    }
    status?.let { Text(stringResource(it)) }
}
