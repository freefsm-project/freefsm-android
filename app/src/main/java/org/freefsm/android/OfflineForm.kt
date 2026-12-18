package org.freefsm.android

import android.content.res.Resources
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Local text projection; keep the original guard even if a newer snapshot arrives. */
internal data class OfflineText(
    val target: String,
    val revision: String,
    val previous: UUID?,
    val content: String,
    val checking: Boolean = false,
    val confirmed: Boolean = previous == null,
    val needsReview: Boolean = false,
)

internal enum class WriteResult { Committed, CommittedBlocked, Full, Stale, Failed }

internal fun offlineForm(
    resources: Resources,
    initial: OfflineText,
    write: (UUID, OfflineText) -> WriteResult,
): FormViewModel<Unit> {
    var previous = initial.previous
    return FormViewModel(
        initial = mapOf(Unit to initial.content),
        receipt = when {
            initial.checking -> FormReceipt.Checking
            initial.needsReview -> FormReceipt.NeedsReview
            initial.confirmed -> FormReceipt.Confirmed
            else -> FormReceipt.Pending
        },
    ) { values ->
        val id = UUID.randomUUID()
        val change = initial.copy(previous = previous, content = values.getValue(Unit))
        when (val result = withContext(Dispatchers.IO) { write(id, change) }) {
            WriteResult.Committed, WriteResult.CommittedBlocked -> {
                previous = id
                if (result == WriteResult.CommittedBlocked) SaveResult.CommittedBlocked else SaveResult.Committed
            }
            WriteResult.Full -> SaveResult.Invalid(emptyMap(), resources.getString(R.string.form_full))
            WriteResult.Stale -> SaveResult.Invalid(emptyMap(), resources.getString(R.string.form_stale))
            WriteResult.Failed -> SaveResult.Invalid(emptyMap(), resources.getString(R.string.form_failed))
        }
    }
}
