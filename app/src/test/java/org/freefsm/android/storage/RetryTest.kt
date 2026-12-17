package org.freefsm.android.storage

import org.junit.Assert.*
import org.junit.Test

class RetryTest {
    @Test fun clientDelayGrowsWithJitterButNeverClipsServerDelay() {
        val early = RetryPolicy { 0.0 }
        val late = RetryPolicy { 0.99999 }
        assertEquals(15_000L, early.delayMillis(1))
        assertTrue(late.delayMillis(1) in 15_001L..29_999L)
        assertEquals(30_000L, early.delayMillis(2))
        assertEquals(60_000L, early.delayMillis(3))
        assertEquals(3_600_000L, late.delayMillis(10))
        assertEquals(7_200_000L, late.delayMillis(10, 7_200_000L))
    }
}
