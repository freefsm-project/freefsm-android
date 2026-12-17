package org.freefsm.android

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import org.junit.Rule
import org.junit.Test

class NavigationShellTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    private fun showForm() {
        ui.activityRule.scenario.onActivity { activity ->
            activity.setContent {
                NavigationShell { destination ->
                    var draft by rememberSaveable { mutableStateOf("") }
                    TextField(draft, onValueChange = { draft = it })
                    repeat(100) { Text("$destination row $it") }
                }
            }
        }
    }

    @Test
    fun eachTabRetainsItsOwnScrollAndDraftAcrossRecreation() {
        showForm()
        ui.onNode(hasSetTextAction()).performTextInput("first draft")
        ui.onNodeWithText("Jobs row 99").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Time").performClick()
        ui.onNode(hasSetTextAction()).assertIsDisplayed().performTextInput("second draft")
        ui.onNodeWithText("Jobs").performClick()

        ui.activityRule.scenario.recreate()
        showForm()
        ui.onNodeWithText("Jobs row 99").assertIsDisplayed()
        ui.onNode(hasSetTextAction()).assertIsNotDisplayed().performScrollTo()
        ui.onNodeWithText("first draft").assertIsDisplayed()
        ui.onNodeWithText("Time").performClick().assertIsSelected()
        ui.onNodeWithText("second draft").assertIsDisplayed()
    }
}
