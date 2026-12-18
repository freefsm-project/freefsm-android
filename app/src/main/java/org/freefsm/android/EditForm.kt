package org.freefsm.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun <K> EditForm(
    model: FormViewModel<K>,
    labels: Map<K, String>,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val form by model.state.collectAsStateWithLifecycle()
    val scroll = rememberScrollState()
    val focus = remember(labels.keys) { labels.mapValues { FocusRequester() } }
    BackHandler { model.requestExit(onExit) }
    if (form.confirmingExit) {
        AlertDialog(
            onDismissRequest = model::keepEditing,
            title = { Text(stringResource(R.string.form_discard_question)) },
            confirmButton = {
                TextButton(onClick = {
                    model.discard()
                    onExit()
                }) { Text(stringResource(R.string.form_discard)) }
            },
            dismissButton = {
                TextButton(onClick = model::keepEditing) { Text(stringResource(R.string.form_keep)) }
            },
        )
    }
    Column(modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 16.dp)) {
        Column(
            Modifier.weight(1f).verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (form.errors.isNotEmpty() || form.message != null) {
                val summary = remember { FocusRequester() }
                Text(
                    stringResource(R.string.form_error_summary),
                    Modifier.focusRequester(summary).focusable(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                LaunchedEffect(form.failures) {
                    summary.requestFocus()
                    scroll.scrollTo(0)
                }
                form.message?.let { Text(it) }
                for ((field, error) in form.errors) {
                    TextButton(onClick = { focus.getValue(field).requestFocus() }) {
                        Text(stringResource(R.string.form_error_link, labels.getValue(field), error))
                    }
                }
            }
            for ((field, label) in labels) {
                val error = form.errors[field]
                OutlinedTextField(
                    value = form.values.getValue(field),
                    onValueChange = { model.edit(field, it) },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus.getValue(field)),
                    label = { Text(label) },
                    isError = error != null,
                    supportingText = if (error == null) null else { { Text(error) } },
                    readOnly = form.saving || form.receipt == FormReceipt.Checking,
                )
            }
        }
        val status = when {
            form.saving -> R.string.form_saving
            form.receipt == FormReceipt.Checking -> R.string.form_checking
            form.draft -> R.string.form_draft
            form.dirty -> R.string.form_unsaved
            form.receipt == FormReceipt.NeedsReview -> R.string.form_review
            form.receipt == FormReceipt.Pending -> R.string.form_pending
            form.receipt == FormReceipt.Confirmed -> R.string.form_confirmed
            else -> null
        }
        status?.let { Text(stringResource(it)) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { model.requestExit(onExit) }, enabled = !form.saving) {
                Text(stringResource(R.string.form_close))
            }
            Button(onClick = model::save, enabled = form.dirty && !form.saving) {
                Text(stringResource(R.string.form_save))
            }
        }
    }
}
