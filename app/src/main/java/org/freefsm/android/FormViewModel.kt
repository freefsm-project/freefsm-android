package org.freefsm.android

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface SaveResult<out K> {
    data class Invalid<K>(val errors: Map<K, String>, val message: String? = null) : SaveResult<K>
    /** Only after a durable local commit, never just a request to save. */
    data object Committed : SaveResult<Nothing>
    data object CommittedBlocked : SaveResult<Nothing>
}

enum class FormReceipt { Pending, Checking, Confirmed, NeedsReview }

data class FormState<K>(
    val values: Map<K, String>,
    val errors: Map<K, String> = emptyMap(),
    val message: String? = null,
    val failures: Int = 0,
    val saving: Boolean = false,
    val dirty: Boolean = false,
    val confirmingExit: Boolean = false,
    val draft: Boolean = false,
    val receipt: FormReceipt? = null,
)

/** Scope to the edited record's navigation entry. Submit returns localized, display-safe failures. */
class FormViewModel<K>(
    initial: Map<K, String>,
    draft: Map<K, String> = emptyMap(),
    receipt: FormReceipt? = null,
    private val submit: suspend (Map<K, String>) -> SaveResult<K>,
) : ViewModel() {
    private var baseline = initial.toMap()
    private val current = MutableStateFlow(
        FormState(baseline + draft, dirty = baseline + draft != baseline,
            draft = draft.isNotEmpty(), receipt = receipt)
    )
    val state = current.asStateFlow()

    fun edit(field: K, value: String) {
        val form = state.value
        if (form.saving || form.receipt == FormReceipt.Checking) return
        val values = form.values + (field to value)
        current.value = form.copy(
            values = values,
            dirty = values != baseline,
            draft = false,
            errors = form.errors - field,
        )
    }

    /** Route Back and in-app navigation here before removing the form. */
    fun requestExit(onExit: () -> Unit) {
        val form = state.value
        if (form.saving) return
        if (form.dirty) current.value = form.copy(confirmingExit = true) else onExit()
    }

    fun keepEditing() {
        current.value = state.value.copy(confirmingExit = false)
    }

    fun discard() {
        current.value = FormState(baseline, receipt = state.value.receipt)
    }

    /** Called by the owner only for confirmation of this form's current local commit. */
    fun confirmed() {
        val form = state.value
        if (form.receipt == FormReceipt.Pending || form.receipt == FormReceipt.Checking) {
            current.value = form.copy(receipt = FormReceipt.Confirmed)
        }
    }

    fun save() {
        val form = state.value
        if (form.saving || !form.dirty) return
        current.value = form.copy(saving = true)
        viewModelScope.launch {
            current.value = when (val result = submit(form.values)) {
                is SaveResult.Invalid -> state.value.copy(
                    saving = false,
                    errors = result.errors.toMap(),
                    message = result.message,
                    failures = form.failures + 1,
                )
                SaveResult.Committed, SaveResult.CommittedBlocked -> {
                    baseline = form.values
                    val receipt = if (result == SaveResult.CommittedBlocked) FormReceipt.NeedsReview
                        else FormReceipt.Pending
                    FormState(baseline, receipt = receipt)
                }
            }
        }
    }
}
