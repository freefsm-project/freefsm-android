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

/** Freeze both content and regional formatting before offering an export. */
internal class DiagnosticReport(context: Context, events: List<Diagnostic>) {
    private val packageName = context.packageName
    val rows = buildList {
        val build = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
        add(context.getString(R.string.diagnostics_device, build, Build.VERSION.SDK_INT))
        if (events.isEmpty()) add(context.getString(R.string.diagnostics_empty))
        val values = RegionalValues(Locale.getDefault(Locale.Category.FORMAT))
        val use24Hour = DateFormat.is24HourFormat(context)
        for (event in events) {
            val label = when (event.failure) {
                Failure.Connection -> R.string.failure_connection
                Failure.Authorization -> R.string.failure_authorization
                Failure.Sync -> R.string.failure_sync
                Failure.Transfer -> R.string.failure_transfer
                Failure.Migration -> R.string.failure_migration
            }
            val utc = event.time.atOffset(ZoneOffset.UTC)
            add(context.getString(
                R.string.diagnostics_event, context.getString(label), values.date(utc.toLocalDate()),
                values.time(utc.toLocalTime(), use24Hour), event.retries
            ))
        }
    }

    fun writeTo(output: OutputStream) {
        output.bufferedWriter().use { rows.joinTo(it, separator = "\n") }
    }

    fun chooser(): Intent {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            // Leave ample headroom for the chooser and any copies made by Android.
            if (rows.sumOf { it.length + 1 } <= 32_000) {
                putExtra(Intent.EXTRA_TEXT, rows.joinToString("\n"))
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
