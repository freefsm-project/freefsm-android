package org.freefsm.android.updates

import android.content.ActivityNotFoundException
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ReleasePageTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun onlyTheOwnersTapOpensTheOfficialPageEvenWithUntrustedLinks() {
        fun parse(json: String) = readRelease(json.byteInputStream(), "0.1.0")
        val json = """{"draft":false,"prerelease":false,"tag_name":"v1.2.0",
            "html_url":"https://example.org/other","body":"Fixes [link](https://example.org)"}"""
        assertEquals(Unavailable, parse(json.replace("false", "true")))
        assertEquals(Unavailable, parse(json.replace("false", "\"false\"")))
        assertEquals(Unavailable, parse(json.dropLast(1)))
        assertEquals(Unavailable, parse(json.replace("Fixes", "x".repeat(600_000))))
        val update = parse(json) as Available
        val opened = mutableListOf<String>()
        val browser = object : UriHandler {
            override fun openUri(uri: String) {
                opened.add(uri)
                throw ActivityNotFoundException()
            }
        }
        var declined = false
        ui.setContent {
            CompositionLocalProvider(LocalUriHandler provides browser) {
                Column { ReleaseOffer(update) { declined = true } }
            }
        }
        ui.onNodeWithText("FreeFSM 1.2.0 available").assertIsDisplayed()
        ui.onNodeWithText("Fixes [link](https://example.org)").assertIsDisplayed()
        assertTrue(opened.isEmpty())
        ui.onNodeWithText("Open release on GitHub").performClick()
        val page = "https://github.com/freefsm-project/freefsm-android/releases/tag/v1.2.0"
        ui.onNodeWithText(page, substring = true).assertIsDisplayed()
        ui.onNodeWithText("Not now").performClick()
        ui.runOnIdle {
            assertTrue(declined)
            assertEquals(listOf(page), opened)
        }
    }
}
