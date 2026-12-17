package org.freefsm.android

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class Destination(@StringRes val label: Int) {
    Jobs(R.string.jobs), Time(R.string.time), Sync(R.string.sync), Account(R.string.account)
}

internal data class NavigationState(val active: Destination, val canGoBack: Boolean)

internal class NavigationViewModel : ViewModel() {
    private val history = ArrayDeque<Destination>()
    private val current = MutableStateFlow(NavigationState(Destination.Jobs, false))
    val state = current.asStateFlow()

    fun select(destination: Destination) {
        if (destination == current.value.active) return
        history.addLast(current.value.active)
        current.value = NavigationState(destination, true)
    }

    fun back() {
        val previous = history.removeLastOrNull() ?: return
        current.value = NavigationState(previous, history.isNotEmpty())
    }
}

@Composable
internal fun NavigationShell(content: @Composable (Destination) -> Unit) {
    val navigation = viewModel<NavigationViewModel>()
    val state by navigation.state.collectAsStateWithLifecycle()
    val tabState = rememberSaveableStateHolder()
    BackHandler(enabled = state.canGoBack, onBack = navigation::back)
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = {
            NavigationBar {
                for (destination in Destination.entries) {
                    NavigationBarItem(
                        selected = destination == state.active,
                        onClick = { navigation.select(destination) },
                        icon = {
                            Text(stringResource(destination.label), style = MaterialTheme.typography.labelLarge)
                        }
                    )
                }
            }
        }
    ) { padding ->
        tabState.SaveableStateProvider(state.active.name) {
            Column(
                Modifier.padding(padding)
                    .fillMaxSize()
                    .wrapContentWidth()
                    .widthIn(max = 648.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
            ) {
                content(state.active)
            }
        }
    }
}
