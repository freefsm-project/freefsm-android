package org.freefsm.android

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FormTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun failedSaveLinksToTheFieldAndPreservesOtherEntries() {
        ui.setContent {
            MaterialTheme {
                EditForm(
                    model = model,
                    labels = labels,
                    onExit = {},
                )
            }
        }
        ui.onNodeWithText("Field 20").performScrollTo().performTextInput("café")
        ui.onNodeWithText("Save").assertIsDisplayed().performClick()
        ui.onNodeWithText("Check your entries").assertIsFocused().assertIsDisplayed()
        ui.onNodeWithText("Field 12: Required").performScrollTo().performClick()
        ui.onNodeWithText("Field 12").assertIsFocused().assertIsDisplayed()
        ui.onNodeWithText("Required", useUnmergedTree = true).assertIsDisplayed()
        ui.onNodeWithText("Field 12").performTextInput("ok")
        ui.onNodeWithText("Field 12").assertIsFocused()
        ui.onNodeWithText("café").performScrollTo().assertIsDisplayed()
    }

    private fun openForm(form: FormViewModel<Int>) {
        ui.setContent {
            var left by remember { mutableStateOf(false) }
            MaterialTheme {
                if (left) Text("Left") else EditForm(form, labels, onExit = { left = true })
            }
        }
    }

    @Test fun dirtyExitCanBeCancelledOrDiscarded() {
        openForm(model)
        ui.onNodeWithText("Field 1").performTextInput("draft")
        ui.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        ui.onNodeWithText("Keep editing").performClick()
        ui.onNodeWithText("draft").assertIsDisplayed()
        ui.onNodeWithText("Close").performClick()
        ui.onNodeWithText("Discard changes").performClick()
        ui.onNodeWithText("Left").assertIsDisplayed()
    }

    @Test fun revertingAnEditAllowsCleanExit() {
        openForm(model)
        ui.onNodeWithText("Field 1").performTextInput("draft")
        ui.onNodeWithText("Unsaved changes").assertIsDisplayed()
        ui.onNodeWithText("Field 1").performTextClearance()
        ui.onNodeWithText("Close").performClick()
        ui.onNodeWithText("Left").assertIsDisplayed()
    }

    @Test fun localSaveAllowsExitBeforeConfirmation() {
        openForm(model)
        ui.onNodeWithText("Field 12").performScrollTo().performTextInput("ok")
        ui.onNodeWithText("Save").performClick()
        ui.onNodeWithText("Saved on device · Pending sync").assertIsDisplayed()
        ui.onNodeWithText("Close").performClick()
        ui.onNodeWithText("Left").assertIsDisplayed()
    }

    @Test fun draftIsNotSubmissionAndOnlyDurableSaveAllowsCleanExit() {
        val commit = CompletableDeferred<SaveResult<Int>>()
        val pending = FormViewModel(labels.mapValues { "" }, draft = mapOf(12 to "expensive")) {
            commit.await()
        }
        openForm(pending)
        ui.onNodeWithText("Draft · Not submitted").assertIsDisplayed()
        ui.onNodeWithText("expensive").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Close").performClick()
        ui.onNodeWithText("Keep editing").performClick()
        ui.onNodeWithText("Save").performClick()
        ui.onNodeWithText("Saving…").assertIsDisplayed()
        ui.onNodeWithText("Save").assertIsNotEnabled()
        ui.onNodeWithText("Saved on device · Pending sync").assertDoesNotExist()
        commit.complete(SaveResult.Committed)
        ui.onNodeWithText("Saved on device · Pending sync").assertIsDisplayed()
        ui.onNodeWithText("Confirmed by server").assertDoesNotExist()
        ui.runOnIdle { pending.confirmed() }
        ui.onNodeWithText("Confirmed by server").assertIsDisplayed()
        ui.onNodeWithText("Close").performClick()
        ui.onNodeWithText("Left").assertIsDisplayed()
    }

    @Test fun longFormSurvivesRotationResizeAndThemeWithSaveAboveKeyboard() {
        val compact = mutableStateOf(false)
        val dark = mutableStateOf(false)
        val scenario = ui.activityRule.scenario
        fun render() = scenario.onActivity { activity ->
            activity.enableEdgeToEdge()
            val factory = viewModelFactory {
                initializer { FormViewModel(labels.mapValues { "" }) { SaveResult.Committed } }
            }
            val retained = ViewModelProvider(activity, factory)[FormViewModel::class.java]
            activity.setContent {
                MaterialTheme(colorScheme = if (dark.value) darkColorScheme() else lightColorScheme()) {
                    @Suppress("UNCHECKED_CAST")
                    EditForm(retained as FormViewModel<Int>, labels, {}, Modifier.width(if (compact.value) 320.dp else 400.dp))
                }
            }
        }
        render()
        val decor = ui.activity.window.decorView
        ui.onNodeWithText("Field 20").performScrollTo().performClick().performTextInput("現場")
        ui.waitUntil(10_000) {
            ui.runOnUiThread { decor.rootWindowInsets.isVisible(WindowInsets.Type.ime()) }
        }
        val keyboardTop = ui.runOnUiThread {
            decor.height - decor.rootWindowInsets.getInsets(WindowInsets.Type.ime()).bottom
        }
        for (label in listOf("現場", "Save")) {
            val bounds = ui.onNodeWithText(label).assertIsDisplayed().fetchSemanticsNode().boundsInWindow
            assertTrue("$label obscured by IME", bounds.bottom <= keyboardTop)
        }
        ui.runOnIdle { compact.value = true }
        ui.onNodeWithText("現場").assertIsDisplayed()
        ui.runOnIdle { dark.value = true }
        ui.onNodeWithText("現場").assertIsDisplayed()
        scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        ui.waitUntil(10_000) {
            ui.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        }
        render()
        ui.onNodeWithText("現場").performScrollTo().assertIsDisplayed()
        ui.onNodeWithText("Save").assertIsDisplayed()
    }

    private val labels = (1..20).associateWith { "Field $it" }
    private val model = FormViewModel(labels.mapValues { "" }) { values ->
        if (values.getValue(12).isBlank()) SaveResult.Invalid(mapOf(12 to "Required"))
        else SaveResult.Committed
    }
}
