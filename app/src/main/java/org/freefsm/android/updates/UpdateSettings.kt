package org.freefsm.android.updates

import android.content.ActivityNotFoundException
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.freefsm.android.R

@Composable
internal fun UpdateSettings(
    state: UpdateState, automatic: (Boolean) -> Unit, check: () -> Unit, dismiss: () -> Unit
) {
    Text(
        stringResource(R.string.update_heading, state.installed),
        Modifier.padding(vertical = 12.dp),
        style = MaterialTheme.typography.titleMedium
    )
    Text(stringResource(R.string.update_privacy))
    Row(
        Modifier.sizeIn(minHeight = 48.dp).toggleable(state.automatic, role = Role.Switch, onValueChange = automatic),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(stringResource(R.string.update_automatic), Modifier.weight(1f))
        Switch(state.automatic, onCheckedChange = null)
    }
    Button(check, enabled = !state.checking) {
        Text(stringResource(if (state.checking) R.string.update_checking else R.string.update_check))
    }
    when (val result = state.result) {
        Unavailable -> Text(stringResource(R.string.update_failure))
        Current -> Text(stringResource(R.string.update_current))
        is Available -> ReleaseOffer(result, dismiss)
        null -> Unit
    }
}

@Composable
internal fun ReleaseOffer(release: Available, dismiss: () -> Unit) {
    val browser = LocalUriHandler.current
    var noBrowser by rememberSaveable(release.tag) { mutableStateOf(false) }
    Text(stringResource(R.string.update_available, release.version), style = MaterialTheme.typography.titleMedium)
    TextButton(dismiss) { Text(stringResource(R.string.update_decline)) }
    Text(release.notes.ifBlank { stringResource(R.string.update_no_notes) })
    Button({
        noBrowser = try {
            browser.openUri(release.page)
            false
        } catch (_: ActivityNotFoundException) {
            true
        } catch (_: IllegalArgumentException) {
            true
        } catch (_: SecurityException) {
            true
        }
    }) { Text(stringResource(R.string.update_open)) }
    if (noBrowser) {
        SelectionContainer { Text(stringResource(R.string.update_no_browser, release.page)) }
    }
}
