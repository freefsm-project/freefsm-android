package org.freefsm.android

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class NavigationTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun tab(name: String) = ui.onNode(hasText(name) and hasClickAction())

    @Test
    fun navigateWithoutAJobAndReturnThroughActiveHistory() {
        ui.onNodeWithText("FreeFSM").assertIsDisplayed()
        tab("Jobs").assertIsSelected()
        for (name in listOf("Sync", "Account", "Time", "Time")) {
            tab(name).performClick()
            tab(name).assertIsSelected()
        }
        for (name in listOf("Account", "Sync", "Jobs")) {
            ui.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            tab(name).assertIsSelected()
        }
    }
}
