package org.freefsm.android.updates

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import java.io.IOException
import java.net.*
import org.freefsm.android.MainActivity
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class UpdateConsentTest {
    @get:Rule val ui = createEmptyComposeRule()

    private fun account() = ui.onNode(hasText("Account") and hasClickAction()).performClick()
    private fun toggle() = ui.onNodeWithText("Automatic update checks").performScrollTo()
    private fun manual() = ui.onNodeWithText("Check for updates").performScrollTo().performClick()

    private fun ServerSocket.expectQuiet() {
        soTimeout = 1000
        assertThrows(SocketTimeoutException::class.java) { accept().close() }
    }

    private fun ServerSocket.observeCheck(onConnect: (Socket) -> Unit) {
        ui.onNodeWithText("Checking for updates…").assertExists()
        soTimeout = 5000
        accept().use { client ->
            client.soTimeout = 5000
            assertEquals("CONNECT api.github.com:443 HTTP/1.1", client.getInputStream().bufferedReader().readLine())
            onConnect(client)
        }
    }

    private fun ServerSocket.rejectCheck() {
        observeCheck { client ->
            client.getOutputStream().write("HTTP/1.1 503 Unavailable\r\nContent-Length: 0\r\n\r\n".toByteArray())
        }
        ui.waitUntil(10_000) {
            ui.onAllNodes(hasText("Could not check for updates.", substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test fun onlyExplicitChecksAndConsentedLaunchesReachGitHub() {
        val original = ProxySelector.getDefault()
        // Android remembers failed proxy routes. Give each attempt a fresh route.
        val servers = List(4) { ServerSocket(0, 8, InetAddress.getLoopbackAddress()) }
        val selector = object : ProxySelector() {
            @Volatile var server = servers[0]
            override fun select(uri: URI) = listOf(Proxy(Proxy.Type.HTTP, server.localSocketAddress))
            override fun connectFailed(uri: URI, sa: SocketAddress, ioe: IOException) = Unit
        }
        ProxySelector.setDefault(selector)
        try {
            ActivityScenario.launch(MainActivity::class.java).use {
                account()
                toggle().assertIsOff()
                selector.server.expectQuiet()
                manual()
                selector.server.rejectCheck()
                selector.server = servers[1]
                toggle().assertIsOff().performClick().assertIsOn()
                selector.server.rejectCheck()
                toggle().assertIsOn()
            }
            selector.server = servers[2]
            ActivityScenario.launch(MainActivity::class.java).use {
                account()
                selector.server.observeCheck {
                    ui.onNodeWithText("Jobs").performClick()
                    ui.onNodeWithText("No server connected").assertIsDisplayed()
                    account()
                    selector.server = servers[3]
                    toggle().assertIsOn().performClick().assertIsOff()
                }
                selector.server.expectQuiet()
                ui.onNodeWithText("Check for updates").assertIsEnabled()
                ui.onNodeWithText("Could not check for updates.", substring = true).assertDoesNotExist()
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                account()
                toggle().assertIsOff()
                selector.server.expectQuiet()
                manual()
                selector.server.rejectCheck()
                ui.onNodeWithText("Jobs").performClick()
                ui.onNodeWithText("No server connected").assertIsDisplayed()
            }
        } finally {
            ProxySelector.setDefault(original)
            servers.forEach { it.close() }
        }
    }
}
