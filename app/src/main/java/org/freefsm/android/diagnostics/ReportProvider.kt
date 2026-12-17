package org.freefsm.android.diagnostics

import android.content.ContentProvider
import android.content.ContentValues
import android.database.MatrixCursor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.FileNotFoundException
import java.io.IOException
import java.util.UUID

/** Large shares never cross Binder as extras or leave a second copy on disk. */
class ReportProvider : ContentProvider() {
    override fun onCreate() = true

    override fun getType(uri: Uri) = "text/plain"

    override fun query(
        uri: Uri, projection: Array<out String>?, selection: String?,
        selectionArgs: Array<out String>?, sortOrder: String?
    ): MatrixCursor {
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns).apply {
            if (active?.first == uri) {
                addRow(columns.map { if (it == OpenableColumns.DISPLAY_NAME) uri.lastPathSegment else null })
            }
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val report = active?.takeIf { it.first == uri && mode == "r" }?.second
            ?: throw FileNotFoundException()
        return openPipeHelper(uri, getType(uri), null, report) { pipe, _, _, _, _ ->
            try {
                report.writeTo(ParcelFileDescriptor.AutoCloseOutputStream(pipe))
            } catch (_: IOException) {
                // A chooser or reader may close its end early.
            }
        }
    }

    override fun insert(uri: Uri, values: ContentValues?) = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) =
        throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) =
        throw UnsupportedOperationException()

    internal companion object {
        @Volatile private var active: Pair<Uri, DiagnosticReport>? = null

        fun share(packageName: String, report: DiagnosticReport): Uri {
            val uri = Uri.parse("content://$packageName.diagnostics/${UUID.randomUUID()}/FreeFSM-diagnostics.txt")
            active = uri to report
            Handler(Looper.getMainLooper()).postDelayed({
                if (active?.first == uri) clear()
            }, 10 * 60_000L)
            return uri
        }

        fun clear() {
            active = null
        }
    }
}
