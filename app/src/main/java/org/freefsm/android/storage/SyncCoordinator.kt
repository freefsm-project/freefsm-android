package org.freefsm.android.storage

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.work.*
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.freefsm.android.FreeFsmApplication

internal data class SyncAccount(val pairing: UUID, val receiver: SubmissionReceiver)
internal enum class SyncResult { Unpaired, Offline, Waiting, Review, ReviewAndRetry, Pending, Finished, Failed }

/** One per app process. Resolve current authority inside the lock, never from worker input. */
internal class SyncCoordinator(private val app: Context) {
    @Volatile var account: () -> SyncAccount? = { null }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val connectivity = app.getSystemService(ConnectivityManager::class.java)
    private val work = WorkManager.getInstance(app)
    private val connected = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
    private var foreground = 0
    private lateinit var callback: ConnectivityManager.NetworkCallback

    fun opened() {
        if (++foreground > 1) return
        callback = object : ConnectivityManager.NetworkCallback() {
            private var current = connectivity.activeNetwork

            override fun onAvailable(network: Network) {
                if (network != current) scope.launch { reconcile() }
                current = network
            }

            override fun onLost(network: Network) {
                if (network == current) current = null
            }
        }
        connectivity.registerDefaultNetworkCallback(callback)
        scope.launch { reconcile(schedule = true) }
    }

    fun closed() {
        if (--foreground == 0) connectivity.unregisterNetworkCallback(callback)
    }

    fun saved(pairing: UUID) {
        scope.launch { reconcile(saved = pairing, schedule = true) }
    }

    private fun wakeAt(due: Long) {
        val delay = (due - System.currentTimeMillis()).coerceIn(0, TimeUnit.DAYS.toMillis(365))
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(connected).setInitialDelay(delay, TimeUnit.MILLISECONDS).build()
        work.enqueueUniqueWork("sync-$due", ExistingWorkPolicy.KEEP, request).result.get()
    }

    suspend fun reconcile(
        manual: Boolean = false,
        network: Network? = null,
        saved: UUID? = null,
        schedule: Boolean = false,
    ): SyncResult = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                val active = account() ?: return@withLock SyncResult.Unpaired
                if (saved != null && saved != active.pairing) return@withLock SyncResult.Unpaired
                if (schedule) {
                    val periodic = PeriodicWorkRequestBuilder<SyncWorker>(30, TimeUnit.MINUTES)
                        .setConstraints(connected).build()
                    work.enqueueUniquePeriodicWork("reconcile", ExistingPeriodicWorkPolicy.KEEP, periodic)
                        .result.get()
                }
                val capabilities = connectivity.getNetworkCapabilities(network ?: connectivity.activeNetwork)
                if (capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) != true) {
                    if (saved != null || manual) wakeAt(0)
                    return@withLock SyncResult.Offline
                }
                PairingStore.open(app, active.pairing).use { store ->
                    store.submissions.runOnce(active.receiver, manual)
                    val retry = store.submissions.nextRetry()
                    retry?.let { wakeAt(it) }
                    val states = store.submissions.outstandingStates()
                    val review = states.any { it.stopsDescendants }
                    when {
                        states.isEmpty() -> SyncResult.Finished
                        review && retry != null -> SyncResult.ReviewAndRetry
                        review -> SyncResult.Review
                        retry != null -> SyncResult.Waiting
                        else -> SyncResult.Pending
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                SyncResult.Failed
            }
        }
    }
}

class SyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        if (inputData.keyValueMap.isNotEmpty()) return Result.failure()
        val coordinator = (applicationContext as FreeFsmApplication).sync
        return when (coordinator.reconcile(network = network)) {
            SyncResult.Offline, SyncResult.Failed -> Result.retry()
            else -> Result.success()
        }
    }
}
