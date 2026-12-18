package org.freefsm.android

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.freefsm.android.storage.Cancellation
import org.freefsm.android.storage.Edit
import org.freefsm.android.storage.Submissions

/** The caller supplies a display-safe description for each locally authorized change. */
@Composable
internal fun CancellationReview(submissions: Submissions, id: UUID, describe: (Edit) -> String) =
    key(submissions, id) {
        var preview by remember { mutableStateOf<Cancellation?>(null) }
        var message by remember { mutableStateOf<Int?>(null) }
        var busy by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        fun reviewOrCancel(reviewed: Cancellation?) {
            if (busy) return
            busy = true
            scope.launch {
                try {
                    if (reviewed == null) {
                        preview = withContext(Dispatchers.IO) { submissions.cancellation(id) }
                        message = if (preview == null) R.string.cancel_unavailable else null
                    } else {
                        val cancelled = withContext(Dispatchers.IO) { submissions.cancel(reviewed) }
                        preview = null
                        message = if (cancelled) R.string.cancel_done else R.string.cancel_stale
                    }
                } catch (_: android.database.sqlite.SQLiteException) {
                    preview = null
                    message = R.string.cancel_failed
                } finally {
                    busy = false
                }
            }
        }
        Column {
            message?.let { Text(stringResource(it)) }
            if (message != R.string.cancel_done && message != R.string.cancel_unavailable) {
                TextButton(onClick = { reviewOrCancel(null) }, enabled = !busy) {
                    Text(stringResource(R.string.cancel_review))
                }
            }
        }
        preview?.let { reviewed ->
            AlertDialog(
                onDismissRequest = { if (!busy) preview = null },
                title = { Text(stringResource(R.string.cancel_question)) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text(describe(reviewed.unsubmitted))
                        if (reviewed.needsReview.isNotEmpty()) {
                            Text(stringResource(R.string.cancel_impact))
                            reviewed.needsReview.forEach { Text(describe(it)) }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { reviewOrCancel(reviewed) }, enabled = !busy) {
                        Text(stringResource(R.string.cancel_change))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { preview = null }, enabled = !busy) {
                        Text(stringResource(R.string.cancel_keep))
                    }
                },
            )
        }
    }
