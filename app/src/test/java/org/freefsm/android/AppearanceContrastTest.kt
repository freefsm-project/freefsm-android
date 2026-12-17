package org.freefsm.android

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceContrastTest {
    @Test
    fun textAndControlsAreReadableInBothThemes() {
        for (dark in listOf(false, true)) {
            with(freeFsmColors(dark)) {
                for (background in listOf(surface, surfaceContainer, surfaceVariant)) {
                    for (text in listOf(onSurface, onSurfaceVariant, primary, error)) {
                        assertContrast(text, background, 4.5)
                    }
                    assertContrast(outline, background, 3.0)
                }
                assertContrast(onPrimary, primary, 4.5)
                assertContrast(onSecondaryContainer, secondaryContainer, 4.5)
            }
        }
    }

    private fun assertContrast(foreground: Color, background: Color, minimum: Double) {
        val a = foreground.luminance()
        val b = background.luminance()
        val ratio = (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
        assertTrue("$foreground on $background: $ratio < $minimum", ratio >= minimum)
    }
}
