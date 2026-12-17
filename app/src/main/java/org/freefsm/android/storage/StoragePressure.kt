package org.freefsm.android.storage

import java.io.File
import org.freefsm.android.WriteResult

internal data class DownloadCopy(
    val file: File,
    val lastUsedMillis: Long,
    val pinned: Boolean,
    val pendingUpload: Boolean,
)

/** Supply all references by private path and keep them stable until the local save returns. */
internal fun saveUnderPressure(copies: List<DownloadCopy>, save: () -> WriteResult): WriteResult {
    val result = save()
    if (result != WriteResult.Full) return result
    val eligible = copies.groupBy { it.file }.values
        .filter { refs -> refs.none { it.pinned || it.pendingUpload } }
        .map { refs -> refs.maxBy { it.lastUsedMillis } }
    for (copy in eligible.sortedBy { it.lastUsedMillis }) {
        if (!copy.file.delete()) continue
        val retry = save()
        if (retry != WriteResult.Full) return retry
    }
    return WriteResult.Full
}
