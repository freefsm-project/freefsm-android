package org.freefsm.android.diagnostics

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import android.text.format.DateFormat
import java.io.OutputStream
import java.time.ZoneOffset
import java.util.Locale
import org.freefsm.android.R
import org.freefsm.android.regional.RegionalValues

/** Freeze the events and formatting inputs, not the Activity or its mutable resources. */
internal class DiagnosticReport(context: Context, events: List<Diagnostic>) {
    private val packageName = context.packageName
    val rows = buildList<Lazy<String>> {
        val build = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        add(lazyOf(context.getString(R.string.diagnostics_device, build, Build.VERSION.SDK_INT)))
        if (events.isEmpty()) add(lazyOf(context.getString(R.string.diagnostics_empty)))
        val values = RegionalValues(Locale.getDefault(Locale.Category.FORMAT))
        val use24Hour = DateFormat.is24HourFormat(context)
        val locale = context.resources.configuration.locales[0]
        val template = context.getString(R.string.diagnostics_event)
        val labels = Failure.entries.associateWith { failure ->
            context.getString(when (failure) {
                Failure.Connection -> R.string.failure_connection
                Failure.Authorization -> R.string.failure_authorization
                Failure.Sync -> R.string.failure_sync
                Failure.Transfer -> R.string.failure_transfer
                Failure.Migration -> R.string.failure_migration
            })
        }
        var previous: Diagnostic? = null
        for (event in events) {
            // Compose and the export worker share each rendered row, even across recomposition.
            if (event == previous) {
                add(last())
            } else {
                add(lazy {
                    val utc = event.time.atOffset(ZoneOffset.UTC)
                    String.format(locale, template, labels.getValue(event.failure), values.date(utc.toLocalDate()),
                        values.time(utc.toLocalTime(), use24Hour), event.retries)
                })
            }
            previous = event
        }
    }

    // Bound work on the loading dispatcher. Never scan the report on the Share button's thread.
    private val inlineText = smallReport()

    private fun smallReport(): String? {
        if (rows.size > 32_000) return null
        val text = StringBuilder()
        for (row in rows) {
            if (text.length + row.value.length + 1 > 32_000) return null
            text.appendLine(row.value)
        }
        return text.dropLast(1).toString()
    }

    fun writeTo(output: OutputStream) {
        output.bufferedWriter().use { writer -> rows.joinTo(writer, separator = "\n") { it.value } }
    }

    fun chooser(): Intent {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            // Leave ample headroom for the chooser and any copies made by Android.
            if (inlineText != null) {
                putExtra(Intent.EXTRA_TEXT, inlineText)
            } else {
                val stream = ReportProvider.share(packageName, this@DiagnosticReport)
                putExtra(Intent.EXTRA_STREAM, stream)
                clipData = ClipData.newRawUri(null, stream)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        return Intent.createChooser(send, null)
    }
}
