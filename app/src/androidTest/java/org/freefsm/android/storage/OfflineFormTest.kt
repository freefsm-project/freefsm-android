package org.freefsm.android.storage

import android.database.sqlite.SQLiteFullException
import android.os.Bundle
import android.os.Process
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.freefsm.android.EditForm
import org.freefsm.android.offlineForm
import org.junit.Assert.*
import org.junit.Assume.assumeNotNull
import org.junit.Rule
import org.junit.Test

class OfflineFormTest {
    @get:Rule val ui = createAndroidComposeRule<ComponentActivity>()
    private val pending = "Saved on device · Pending sync"

    @Test fun blockedFollowUpNeedsReviewInsteadOfPromisingSync() {
        val pairing = UUID.randomUUID()
        PairingStore.create(ui.activity, pairing, byteArrayOf(1)).use { store ->
            store.replaceConfirmed(listOf(Confirmed("tile", "Blue", "original")), "cursor")
            store.save(UUID.randomUUID(), store.text("tile").copy(content = "Green"))
            store.save(UUID.randomUUID(), store.text("tile").copy(content = "Red"))
            runBlocking {
                store.submissions.runOnce(object : SubmissionReceiver {
                    override suspend fun submit(edit: Edit) = Outcome.Rejected
                    override suspend fun check(id: UUID) = error("Not uncertain")
                })
            }
            val model = offlineForm(ui.activity.resources, store.text("tile"), store::save)
            ui.setContent { EditForm(model, mapOf(Unit to "Color"), {}) }
            ui.onNodeWithText("Red").assertIsDisplayed()
            ui.onNodeWithText("Saved on device · Needs review").assertIsDisplayed()
            ui.onNodeWithText(pending).assertDoesNotExist()
            ui.onNodeWithText("Red").performTextReplacement("Yellow")
            ui.onNodeWithText("Save").performClick()
            ui.waitUntil(10_000) { !model.state.value.saving }
            assertEquals("Yellow", store.text("tile").content)
            ui.onNodeWithText("Saved on device · Needs review").assertIsDisplayed()
            ui.onNodeWithText(pending).assertDoesNotExist()
        }
    }

    @Test fun processDeath() {
        val args = InstrumentationRegistry.getArguments()
        val phase = args.getString("boundary")
        assumeNotNull(phase)
        val pairing = UUID.fromString(args.getString("pairing"))
        val original = Confirmed("tile", "Blue", "original")
        if (phase == "before" || phase == "after") {
            val store = PairingStore.create(ui.activity, pairing, byteArrayOf(1))
            store.replaceConfirmed(listOf(original), "cursor")
            val reached = CountDownLatch(1)
            val release = CountDownLatch(1)
            lateinit var operation: UUID
            val model = offlineForm(ui.activity.resources, store.text("tile")) { id, change ->
                operation = id
                store.save(id, change) {
                    reached.countDown()
                    check(release.await(15, TimeUnit.SECONDS))
                }
            }
            ui.setContent { EditForm(model, mapOf(Unit to "Color"), {}) }
            ui.onNodeWithText("Blue").performTextReplacement("Green")
            ui.onNodeWithText("Save").performClick()
            assertTrue(reached.await(10, TimeUnit.SECONDS))
            ui.onNodeWithText("Saving…").assertIsDisplayed()
            ui.onNodeWithText(pending).assertDoesNotExist()
            if (phase == "after") {
                release.countDown()
                ui.waitUntil(10000) { !model.state.value.saving }
                ui.onNodeWithText(pending).assertIsDisplayed()
            }
            InstrumentationRegistry.getInstrumentation().sendStatus(1, Bundle().apply {
                putString("boundary", phase)
                putString("operation", operation.toString())
            })
            Process.killProcess(Process.myPid())
            fail("Expected process death")
        }
        PairingStore.open(ui.activity, pairing).use { store ->
            val state = store.read()
            assertEquals(listOf(original), state.confirmed)
            assertEquals("cursor", state.cursor)
            val model = offlineForm(ui.activity.resources, store.text("tile"), store::save)
            ui.setContent { EditForm(model, mapOf(Unit to "Color"), {}) }
            when (phase) {
                "empty" -> {
                    assertTrue(state.pending.isEmpty() && state.edits.isEmpty())
                    ui.onNodeWithText("Blue").assertIsDisplayed()
                    ui.onNodeWithText("Confirmed by server").assertIsDisplayed()
                    ui.onNodeWithText(pending).assertDoesNotExist()
                }
                "saved" -> {
                    val operation = UUID.fromString(args.getString("operation"))
                    assertEquals(operation, state.pending.single().id)
                    assertArrayEquals("Green".toByteArray(), state.pending.single().bytes)
                    assertEquals(Edit(operation, "tile", "original", null, "Green"), state.edits.single())
                    ui.onNodeWithText("Green").assertIsDisplayed()
                    ui.onNodeWithText(pending).assertIsDisplayed()
                }
                else -> fail("Unknown phase")
            }
        }
    }

    @Test fun storageFullKeepsInputAndAllowsOneDurableRetry() {
        val pairing = UUID.randomUUID()
        PairingStore.create(ui.activity, pairing, byteArrayOf(1)).use { store ->
            store.replaceConfirmed(listOf(Confirmed("tile", "Blue", "original")), "cursor")
            var full = true
            val model = offlineForm(ui.activity.resources, store.text("tile")) { id, change ->
                store.save(id, change) { if (full) throw SQLiteFullException() }
            }
            ui.setContent { EditForm(model, mapOf(Unit to "Color"), {}) }
            ui.onNodeWithText("Blue").performTextReplacement("Green")
            ui.onNodeWithText("Save").performClick()
            ui.waitUntil(10000) { !model.state.value.saving }
            ui.onNodeWithText("Storage full", substring = true).assertIsDisplayed()
            ui.onNodeWithText("Unsaved changes").assertIsDisplayed()
            ui.onNodeWithText("Green").assertIsDisplayed()
            ui.onNodeWithText(pending).assertDoesNotExist()
            assertTrue(store.read().pending.isEmpty())
            assertTrue(store.read().edits.isEmpty())
            full = false
            ui.onNodeWithText("Save").performClick()
            ui.waitUntil(10000) { !model.state.value.saving }
            ui.onNodeWithText(pending).assertIsDisplayed()
        }
        PairingStore.open(ui.activity, pairing).use {
            assertEquals("Green", it.text("tile").content)
            assertEquals(it.read().pending.single().id, it.text("tile").previous)
            assertEquals("Blue", it.read().confirmed.single().content)
        }
    }
}
