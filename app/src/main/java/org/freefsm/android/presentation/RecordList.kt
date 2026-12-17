package org.freefsm.android.presentation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.freefsm.android.R

sealed interface RecordListState<out T> {
    data object Loading : RecordListState<Nothing>
    data object Failed : RecordListState<Nothing>
    data class Available<T>(val records: List<T>) : RecordListState<T>

    /** Only authorized records from a completed snapshot, with a regionally formatted sync time. */
    data class Cached<T>(
        val records: List<T>,
        val lastSync: String,
        val updating: Boolean
    ) : RecordListState<T> {
        init { require(lastSync.isNotBlank()) }
    }
}

/** Supply [onClearFilters] only while filters are active. [content] receives non-empty results. */
@Composable
fun <T> RecordList(
    state: RecordListState<T>,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onClearFilters: (() -> Unit)? = null,
    content: @Composable (List<T>) -> Unit
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val records = when (state) {
            RecordListState.Loading -> {
                Text(stringResource(R.string.record_list_loading))
                return@Column
            }
            RecordListState.Failed -> {
                Text(stringResource(R.string.record_list_failed))
                Button(onClick = onRetry) { Text(stringResource(R.string.record_list_retry)) }
                return@Column
            }
            is RecordListState.Available -> state.records
            is RecordListState.Cached -> {
                val status = if (state.updating) R.string.record_list_updating else R.string.record_list_cached
                Text(stringResource(status))
                Text(stringResource(R.string.record_list_last_sync, state.lastSync))
                state.records
            }
        }
        when {
            records.isNotEmpty() -> content(records)
            onClearFilters == null -> Text(stringResource(R.string.record_list_empty))
            else -> {
                Text(stringResource(R.string.record_list_no_matches))
                Button(onClick = onClearFilters) {
                    Text(stringResource(R.string.record_list_clear_filters))
                }
            }
        }
    }
}
