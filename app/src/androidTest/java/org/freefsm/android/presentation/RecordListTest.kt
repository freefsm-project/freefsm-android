package org.freefsm.android.presentation

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class RecordListTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun cachedRecordsShowLastSyncDuringRefreshAndDisappearWhenUnavailable() {
        val lastSync = "Dec 17, 2026, 09:30 EST"
        val cache = RecordListState.Cached(listOf("Job 27"), lastSync, updating = false)
        var state by mutableStateOf<RecordListState<String>>(cache)
        compose.setContent {
            RecordList(state, onRetry = {}) { Text(it.single()) }
        }
        compose.onNodeWithText("Cached records").assertIsDisplayed()
        compose.onNodeWithText("Last sync: $lastSync").assertIsDisplayed()
        compose.onNodeWithText("Job 27").assertIsDisplayed()
        compose.runOnIdle { state = cache.copy(updating = true) }
        compose.onNodeWithText("Updating cached records…").assertIsDisplayed()
        compose.onNodeWithText("Last sync: $lastSync").assertIsDisplayed()
        compose.onNodeWithText("Job 27").assertIsDisplayed()
        compose.runOnIdle { state = RecordListState.Failed }
        compose.onNodeWithText("Retry").assertIsDisplayed()
        compose.onNodeWithText("Job 27").assertDoesNotExist()
        compose.onNodeWithText("Last sync: $lastSync").assertDoesNotExist()
    }

    @Test
    fun retryKeepsFiltersUntilClearFiltersRestoresResults() {
        var failed by mutableStateOf(true)
        var filtered by mutableStateOf(true)
        compose.setContent {
            val records = if (filtered) emptyList() else listOf("Job 27")
            RecordList(
                state = if (failed) RecordListState.Failed else RecordListState.Available(records),
                onRetry = { failed = false },
                onClearFilters = if (filtered) ({ filtered = false }) else null
            ) { Text(it.single()) }
        }
        compose.onNodeWithText("Clear filters").assertDoesNotExist()
        compose.onNodeWithText("Retry").performClick()
        compose.onNodeWithText("No matches").assertIsDisplayed()
        compose.onNodeWithText("No records").assertDoesNotExist()
        compose.onNodeWithText("Clear filters").performClick()
        compose.onNodeWithText("Job 27").assertIsDisplayed()
        compose.onNodeWithText("No matches").assertDoesNotExist()
    }

    @Test
    fun noRecordsIsNotAnEmptyBalanceOrAFilterProblem() {
        compose.setContent {
            RecordList(RecordListState.Available(emptyList<Int>()), onRetry = {}) {
                Text("USD ${it.sum()}.00")
            }
        }
        compose.onNodeWithText("No records").assertIsDisplayed()
        compose.onNodeWithText("USD 0.00").assertDoesNotExist()
        compose.onNodeWithText("Clear filters").assertDoesNotExist()
        compose.onNodeWithText("Retry").assertDoesNotExist()
    }

    @Test
    fun failedLoadOffersRetryInsteadOfAnEmptyListOrZeroBalance() {
        var state by mutableStateOf<RecordListState<Int>>(RecordListState.Loading)
        compose.setContent {
            RecordList(state, onRetry = { state = RecordListState.Available(listOf(42)) }) {
                Text("USD ${it.sum()}.00")
            }
        }
        compose.onNodeWithText("Loading records…").assertIsDisplayed()
        compose.runOnIdle { state = RecordListState.Failed }
        compose.onNodeWithText("Could not load records.").assertIsDisplayed()
        compose.onNodeWithText("Loading records…").assertDoesNotExist()
        compose.onNodeWithText("No records").assertDoesNotExist()
        compose.onNodeWithText("USD 0.00").assertDoesNotExist()
        compose.onNodeWithText("Retry").performClick()
        compose.onNodeWithText("USD 42.00").assertIsDisplayed()
        compose.onNodeWithText("Retry").assertDoesNotExist()
    }
}
