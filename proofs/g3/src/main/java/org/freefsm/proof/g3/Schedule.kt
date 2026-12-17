package org.freefsm.proof.g3

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

class Schedule : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val request = PeriodicWorkRequestBuilder<Wake>(30, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        Thread {
            // A new offline trial replaces the previous periodic run.
            filesDir.resolve("authorized").writeText("yes")
            val trace = filesDir.resolve("trace")
            trace.writeText("")
            val operation = WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                "reconcile", ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE, request,
            )
            operation.result.get()
            // Never overwrite evidence of an unexpected early wake.
            trace.appendText("queued ${request.id}\n")
            runOnUiThread { finish() }
        }.start()
    }
}

class Wake(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    override fun doWork(): Result {
        val files = applicationContext.filesDir
        val connectivity = applicationContext.getSystemService(ConnectivityManager::class.java)
        // JobScheduler may supply a network distinct from the app's default.
        val capabilities = connectivity.getNetworkCapabilities(network ?: connectivity.activeNetwork)
        val outcome = when {
            inputData.keyValueMap.isNotEmpty() -> "unexpected-input"
            capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true -> {
                // A scheduler callback can race default network availability.
                files.resolve("trace").appendText("offline-retry $id\n")
                return Result.retry()
            }
            files.resolve("authorized").readText() != "yes" -> "denied"
            else -> "authorized $id empty-input connected"
        }
        files.resolve("trace").appendText("$outcome\n")
        return Result.success()
    }
}
