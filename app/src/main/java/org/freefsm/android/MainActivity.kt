package org.freefsm.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.freefsm.android.diagnostics.AccessGate
import org.freefsm.android.diagnostics.DiagnosticsButton

class MainActivity : ComponentActivity() {
    private val settings by viewModels<AppearanceViewModel>()

    override fun onStart() {
        super.onStart()
        (application as FreeFsmApplication).sync.opened()
    }

    override fun onStop() {
        (application as FreeFsmApplication).sync.closed()
        super.onStop()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val appearance by settings.appearance.collectAsStateWithLifecycle()
            val dark = appearance.isDark(isSystemInDarkTheme())
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            FreeFsmTheme(dark) {
                AccessGate(blocked = null) {
                    NavigationShell { destination ->
                        Text(
                            text = stringResource(R.string.app_name),
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.headlineLarge
                        )
                        Text(
                            text = stringResource(destination.label),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(vertical = 12.dp)
                        )
                        if (destination == Destination.Account) {
                            AppearanceSettings(appearance, settings::select)
                            DiagnosticsButton()
                        } else if (destination == Destination.Sync) {
                            SyncNow()
                        } else {
                            Text(stringResource(R.string.not_connected))
                        }
                    }
                }
            }
        }
    }
}
