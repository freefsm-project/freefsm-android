package org.freefsm.android.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.freefsm.android.R

enum class AccessBlock { Setup, ExpiredLease, Migration }

/** The caller owns access decisions. Support never composes the protected shell. */
@Composable
fun AccessGate(blocked: AccessBlock?, content: @Composable () -> Unit) {
    if (blocked == null) {
        content()
        return
    }
    val reason = when (blocked) {
        AccessBlock.Setup -> R.string.blocked_setup
        AccessBlock.ExpiredLease -> R.string.blocked_lease
        AccessBlock.Migration -> R.string.blocked_migration
    }
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(stringResource(reason))
            DiagnosticsButton()
        }
    }
}
