package org.freefsm.android.storage

import kotlin.random.Random

internal class RetryPolicy(private val jitter: () -> Double = { Random.nextDouble() }) {
    fun delayMillis(failures: Int, serverDelayMillis: Long = 0): Long {
        val base = 15_000L shl (failures - 1).coerceIn(0, 8)
        val client = base + (base * jitter()).toLong()
        return maxOf(serverDelayMillis, minOf(client, 3_600_000L))
    }
}
