package org.freefsm.android

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class AppearanceViewModel(app: Application) : AndroidViewModel(app) {
    private val preferences = app.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    private val selection = MutableStateFlow(preferences.getString("theme", null).let { saved ->
        Appearance.entries.find { it.name == saved } ?: Appearance.System
    })
    val appearance = selection.asStateFlow()

    fun select(choice: Appearance) {
        preferences.edit { putString("theme", choice.name) }
        selection.value = choice
    }
}

@Composable
fun AppearanceSettings(appearance: Appearance, onSelect: (Appearance) -> Unit) {
    Column(Modifier.fillMaxWidth().wrapContentWidth().widthIn(max = 600.dp)) {
        Text(
            stringResource(R.string.appearance_heading),
            style = MaterialTheme.typography.titleMedium
        )
        BoxWithConstraints {
            val wide = maxWidth >= 480.dp
            FlowRow(Modifier.fillMaxWidth().selectableGroup(), maxItemsInEachRow = if (wide) 3 else 1) {
                Appearance.entries.forEach { choice ->
                    val selected = choice == appearance
                    Row(
                        Modifier.weight(1f)
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .selectable(selected, role = Role.RadioButton, onClick = { onSelect(choice) }),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected, onClick = null)
                        val label = when (choice) {
                            Appearance.System -> R.string.appearance_system
                            Appearance.Light -> R.string.appearance_light
                            Appearance.Dark -> R.string.appearance_dark
                        }
                        Text(stringResource(label), Modifier.padding(start = 12.dp))
                    }
                }
            }
        }
    }
}
