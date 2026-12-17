package org.freefsm.android.diagnostics

import android.app.Application
import android.os.Build
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.IOException
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.freefsm.android.R
import org.freefsm.android.regional.rememberRegionalValues

internal sealed interface Inspection {
    data object Closed : Inspection
    data object Loading : Inspection
    data object Unavailable : Inspection
    data class Ready(val build: Long, val events: List<Diagnostic>) : Inspection
}

internal class DiagnosticsViewModel(private val app: Application) : AndroidViewModel(app) {
    private val inspection = MutableStateFlow<Inspection>(Inspection.Closed)
    val state = inspection.asStateFlow()
    private var read: Job? = null

    fun open() {
        read?.cancel()
        inspection.value = Inspection.Loading
        read = viewModelScope.launch {
            inspection.value = withContext(Dispatchers.IO) {
                try {
                    val build = app.packageManager.getPackageInfo(app.packageName, 0).longVersionCode
                    Inspection.Ready(build, DiagnosticHistory(app.noBackupFilesDir).recent())
                } catch (_: IOException) {
                    Inspection.Unavailable
                }
            }
        }
    }

    fun close() {
        read?.cancel()
        inspection.value = Inspection.Closed
    }
}

@Composable
internal fun DiagnosticsButton() {
    val model = viewModel<DiagnosticsViewModel>()
    val state by model.state.collectAsStateWithLifecycle()
    val title = stringResource(R.string.diagnostics)
    Button(onClick = model::open) { Text(title) }
    if (state == Inspection.Closed) return
    AlertDialog(
        onDismissRequest = model::close,
        title = { Text(title) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                when (val current = state) {
                    Inspection.Closed -> Unit
                    Inspection.Loading -> item { Text(stringResource(R.string.diagnostics_loading)) }
                    Inspection.Unavailable -> item {
                        Text(stringResource(R.string.diagnostics_error))
                        Button(onClick = model::open) { Text(stringResource(R.string.diagnostics_retry)) }
                    }
                    is Inspection.Ready -> {
                        item {
                            Text(stringResource(R.string.diagnostics_device, current.build, Build.VERSION.SDK_INT))
                        }
                        if (current.events.isEmpty()) item { Text(stringResource(R.string.diagnostics_empty)) }
                        items(current.events) { event -> DiagnosticRow(event) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = model::close) { Text(stringResource(R.string.diagnostics_close)) }
        }
    )
}

@Composable
private fun DiagnosticRow(event: Diagnostic) {
    val label = when (event.failure) {
        Failure.Connection -> R.string.failure_connection
        Failure.Authorization -> R.string.failure_authorization
        Failure.Sync -> R.string.failure_sync
        Failure.Transfer -> R.string.failure_transfer
        Failure.Migration -> R.string.failure_migration
    }
    val values = rememberRegionalValues()
    val utc = event.time.atOffset(ZoneOffset.UTC)
    Text(
        stringResource(
            R.string.diagnostics_event, stringResource(label), values.date(utc.toLocalDate()),
            values.time(utc.toLocalTime(), DateFormat.is24HourFormat(LocalContext.current)), event.retries
        )
    )
}
