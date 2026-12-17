package org.freefsm.android.diagnostics

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class BlockedDiagnosticsTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun supportIsAvailableWithoutOpeningBusinessRecords() {
        var blocked by mutableStateOf<AccessBlock?>(AccessBlock.Setup)
        ui.setContent {
            AccessGate(blocked) { Text("Protected Job") }
        }
        val history = DiagnosticHistory(ui.activity.noBackupFilesDir)
        history.purge()
        for ((reason, failure, label) in listOf(
            Triple(AccessBlock.Setup, Failure.Connection, "Connection failed"),
            Triple(AccessBlock.ExpiredLease, Failure.Authorization, "Authorization failed"),
            Triple(AccessBlock.Migration, Failure.Migration, "Migration failed")
        )) {
            history.record(failure)
            ui.runOnIdle { blocked = reason }
            ui.onNodeWithText("Protected Job").assertDoesNotExist()
            ui.onNodeWithText("Diagnostics").performClick()
            ui.waitUntil(10_000) {
                ui.onAllNodes(hasText(label, substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
            ui.onNodeWithText(label, substring = true).assertIsDisplayed()
            ui.onNodeWithText("Protected Job").assertDoesNotExist()
            ui.onNodeWithText("Close").performClick()
            ui.onNodeWithText("Protected Job").assertDoesNotExist()
        }
        ui.runOnIdle { blocked = null }
        ui.onNodeWithText("Protected Job").assertIsDisplayed()
    }
}
