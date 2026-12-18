package org.freefsm.android.updates

import org.junit.Assert.*
import org.junit.Test

class ReleaseTest {
    @Test fun onlyNewerStableVersionsOfferAnOfficialPage() {
        fun check(tag: String, draft: Boolean = false, prerelease: Boolean = false) =
            stableRelease("0.9.8", tag, draft, prerelease, "Field fixes")

        val update = check("v0.10.0") as Available
        assertEquals("0.10.0", update.version)
        assertEquals("Field fixes", update.notes)
        assertEquals("https://github.com/freefsm-project/freefsm-android/releases/tag/v0.10.0", update.page)
        assertEquals(Current, check("0.9.8"))
        assertEquals(Current, check("v0.8.99"))
        assertEquals(Unavailable, check("1.0.0", draft = true))
        assertEquals(Unavailable, check("1.0.0", prerelease = true))
        for (tag in listOf("v1.0.0-rc1", "v1.0.0/../../other", "v01.0.0", "2.0")) {
            assertEquals(Unavailable, check(tag))
        }
    }
}
