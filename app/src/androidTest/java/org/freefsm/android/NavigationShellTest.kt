package org.freefsm.android

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class NavigationShellTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    private fun showForm(activity: ComponentActivity) {
        activity.enableEdgeToEdge()
        activity.setContent {
            NavigationShell { destination ->
                var draft by rememberSaveable { mutableStateOf("") }
                TextField(draft, onValueChange = { draft = it })
                repeat(100) { Text("$destination row $it") }
            }
        }
    }

    @Test
    fun eachTabRetainsItsOwnScrollAndDraftAcrossRecreation() {
        ui.activityRule.scenario.onActivity(::showForm)
        ui.onNode(hasSetTextAction()).performTextReplacement("first draft")
        val marker = ui.onNodeWithText("Jobs row 99").performScrollTo()
        val position = marker.assertIsDisplayed().getUnclippedBoundsInRoot().top
        ui.onNodeWithText("Time").performClick()
        ui.onNode(hasSetTextAction()).assertIsDisplayed().performTextReplacement("second draft")
        ui.onNodeWithText("Jobs").performClick()
        assertEquals(position, marker.assertIsDisplayed().getUnclippedBoundsInRoot().top)

        ui.activityRule.scenario.recreate()
        ui.activityRule.scenario.onActivity(::showForm)
        ui.waitForIdle()
        assertEquals(position, marker.assertIsDisplayed().getUnclippedBoundsInRoot().top)
        ui.onNode(hasSetTextAction()).assertIsNotDisplayed().performScrollTo()
        ui.onNodeWithText("first draft").assertIsDisplayed()
        ui.onNodeWithText("Time").performClick().assertIsSelected()
        ui.onNodeWithText("second draft").assertIsDisplayed()
    }
}
