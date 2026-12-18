package org.freefsm.android.diagnostics

import android.app.Application
import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.freefsm.android.R

internal sealed interface Inspection {
    data object Closed : Inspection
    data object Loading : Inspection
    data object Unavailable : Inspection
    data class Ready(val report: DiagnosticReport, val notice: Int? = null, val saving: Boolean = false) : Inspection
}

internal class DiagnosticsViewModel(private val app: Application) : AndroidViewModel(app) {
    private val inspection = MutableStateFlow<Inspection>(Inspection.Closed)
    val state = inspection.asStateFlow()
    private var read: Job? = null

    fun open() {
        load(clear = false)
    }

    fun clear() {
        ReportProvider.clear()
        load(clear = true)
    }

    private fun load(clear: Boolean) {
        read?.cancel()
        inspection.value = Inspection.Loading
        read = viewModelScope.launch {
            inspection.value = withContext(Dispatchers.IO) {
                try {
                    val history = DiagnosticHistory(app.noBackupFilesDir)
                    if (clear) history.purge()
                    Inspection.Ready(DiagnosticReport(app, history.recent()))
                } catch (_: IOException) {
                    Inspection.Unavailable
                }
            }
        }
    }

    fun launchExport(launch: () -> Unit) {
        val current = inspection.value as? Inspection.Ready ?: return
        inspection.value = current.copy(notice = null)
        try {
            launch()
        } catch (_: ActivityNotFoundException) {
            inspection.value = current.copy(notice = R.string.diagnostics_unavailable)
        } catch (_: SecurityException) {
            inspection.value = current.copy(notice = R.string.diagnostics_unavailable)
        }
    }

    fun save(uri: Uri?) {
        val current = inspection.value as? Inspection.Ready ?: return
        if (uri == null) {
            inspection.value = current.copy(notice = R.string.diagnostics_cancelled)
            return
        }
        inspection.value = current.copy(saving = true, notice = R.string.diagnostics_saving)
        viewModelScope.launch {
            val notice = withContext(Dispatchers.IO) {
                try {
                    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
                    val output = app.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()
                    current.report.writeTo(output)
                    R.string.diagnostics_saved
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Document providers may throw provider-specific errors containing private data.
                    R.string.diagnostics_save_error
                }
            }
            inspection.value = current.copy(notice = notice)
        }
    }

    fun close() {
        if ((inspection.value as? Inspection.Ready)?.saving == true) return
        read?.cancel()
        inspection.value = Inspection.Closed
    }
}

private object ReportDocument : CreateDocument("text/plain") {
    override fun createIntent(context: Context, input: String): Intent =
        super.createIntent(context, input).addCategory(Intent.CATEGORY_OPENABLE)
}

@Composable
internal fun DiagnosticsButton() {
    val model = viewModel<DiagnosticsViewModel>()
    val state by model.state.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ReportDocument, model::save)
    val share = rememberLauncherForActivityResult(StartActivityForResult()) { }
    val title = stringResource(R.string.diagnostics)
    Button(onClick = model::open) { Text(title) }
    if (state == Inspection.Closed) return
    AlertDialog(
        onDismissRequest = model::close,
        title = { Text(stringResource(R.string.diagnostics_preview)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                when (val current = state) {
                    Inspection.Closed -> Unit
                    Inspection.Loading -> item { Text(stringResource(R.string.diagnostics_loading)) }
                    Inspection.Unavailable -> item {
                        Text(stringResource(R.string.diagnostics_error))
                        Button(onClick = model::open) { Text(stringResource(R.string.diagnostics_retry)) }
                        ClearButton(model)
                    }
                    is Inspection.Ready -> {
                        item {
                            current.notice?.let { Text(stringResource(it)) }
                            if (!current.saving) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = {
                                        model.launchExport { picker.launch("FreeFSM-diagnostics.txt") }
                                    }) { Text(stringResource(R.string.diagnostics_save)) }
                                    Button(onClick = {
                                        model.launchExport { share.launch(current.report.chooser()) }
                                    }) { Text(stringResource(R.string.diagnostics_share)) }
                                    ClearButton(model)
                                }
                            }
                        }
                        items(current.report.rows) { Text(it.value) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = model::close, enabled = (state as? Inspection.Ready)?.saving != true) {
                Text(stringResource(R.string.diagnostics_close))
            }
        }
    )
}

@Composable
private fun ClearButton(model: DiagnosticsViewModel) {
    TextButton(onClick = model::clear) { Text(stringResource(R.string.diagnostics_clear)) }
}
