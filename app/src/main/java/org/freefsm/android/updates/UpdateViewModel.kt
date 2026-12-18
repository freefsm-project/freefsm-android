package org.freefsm.android.updates

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal data class UpdateState(
    val installed: String,
    val automatic: Boolean,
    val checking: Boolean = false,
    val result: CheckResult? = null
)

internal class UpdateViewModel(app: Application) : AndroidViewModel(app) {
    private val preferences = app.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val current = MutableStateFlow(UpdateState(
        app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty(),
        preferences.getBoolean("automatic", false)
    ))
    val state = current.asStateFlow()
    private var active: Job? = null

    init {
        if (current.value.automatic) check()
    }

    fun automatic(enabled: Boolean) {
        preferences.edit { putBoolean("automatic", enabled) }
        current.value = current.value.copy(automatic = enabled)
        if (enabled) {
            check()
        } else {
            active?.cancel()
            current.value = current.value.copy(checking = false)
        }
    }

    fun check() {
        if (current.value.checking) return
        current.value = current.value.copy(checking = true, result = null)
        active = viewModelScope.launch {
            val result = checkGitHub(current.value.installed)
            current.value = current.value.copy(checking = false, result = result)
        }
    }

    fun dismiss() {
        current.value = current.value.copy(result = null)
    }
}
