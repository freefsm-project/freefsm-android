package org.freefsm.android.diagnostics

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.freefsm.android.MainActivity
import org.junit.Rule
import org.junit.Test

class AccountDiagnosticsTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test
    fun inspectLocalFailuresFromAccount() {
        val history = DiagnosticHistory(ui.activity.noBackupFilesDir)
        history.purge()
        history.record(Failure.Transfer, 3)
        history.record(Failure.Sync)
        ui.onNode(hasText("Account") and hasClickAction()).performClick()
        ui.onNodeWithText("Diagnostics").performScrollTo().performClick()
        ui.waitUntil(10_000) {
            ui.onAllNodes(hasText("File transfer failed", substring = true))
                .fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithText("Sync failed", substring = true).assertIsDisplayed()
        ui.onNodeWithText("Retries: 3", substring = true).assertIsDisplayed()
        ui.onNodeWithText("Close").performClick()
        ui.onNodeWithText("Appearance").assertIsDisplayed()
    }
}
