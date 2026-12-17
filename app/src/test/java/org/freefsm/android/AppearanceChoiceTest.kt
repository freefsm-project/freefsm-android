package org.freefsm.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceChoiceTest {
    @Test
    fun onlySystemTracksChangesToDeviceNightMode() {
        assertFalse(Appearance.System.isDark(systemDark = false))
        assertTrue(Appearance.System.isDark(systemDark = true))
        assertTrue(Appearance.Dark.isDark(systemDark = false))
        assertFalse(Appearance.Light.isDark(systemDark = true))
    }
}
