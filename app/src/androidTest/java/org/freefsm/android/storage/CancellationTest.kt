package org.freefsm.android.storage

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import java.util.UUID
import org.freefsm.android.CancellationReview
import org.freefsm.android.WriteResult
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class CancellationTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()

    @Test fun changedImpactRequiresFreshReviewBeforeCancellingOnlyTheSelectedEdit() {
        PairingStore.create(ui.activity, UUID.randomUUID(), byteArrayOf(1)).use { store ->
            store.replaceConfirmed(listOf(Confirmed("tile", "Blue", "guard")), "cursor")
            fun edit(color: String): UUID {
                val id = UUID.randomUUID()
                assertEquals(WriteResult.Committed, store.save(id, store.text("tile").copy(content = color)))
                return id
            }
            val first = edit("Green")
            val second = edit("Red")
            ui.setContent { CancellationReview(store.submissions, first) { "Color: ${it.content}" } }
            fun await(text: String) {
                ui.waitUntil(5_000) { ui.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
                ui.onNodeWithText(text).assertIsDisplayed()
            }
            ui.onNodeWithText("Review cancellation").performClick()
            await("Color: Green")
            await("These later changes will stay on the device but cannot sync until reviewed:")
            await("Color: Red")
            val last = edit("Yellow")
            ui.onNodeWithText("Cancel change").performClick()
            await("Changes have moved on. Review again before cancelling.")
            assertEquals(3, store.read().pending.size)
            ui.onNodeWithText("Review cancellation").performClick()
            await("Color: Yellow")
            ui.onNodeWithText("Cancel change").performClick()
            await("Unsent change cancelled")
            assertEquals(mapOf(second to SubmissionState.BLOCKED_UNSENT, last to SubmissionState.BLOCKED_UNSENT),
                store.read().pending.associate { it.id to it.state })
            assertNull(store.submissions.cancellation(first))
        }
    }
}
