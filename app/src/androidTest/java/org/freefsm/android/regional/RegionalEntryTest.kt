package org.freefsm.android.regional

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

class RegionalEntryTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun decimalPointAndDateOnlyFollowRegionWhileCompanyClockDisambiguatesBothOccurrences() {
        val arguments = InstrumentationRegistry.getArguments()
        arguments.getString("zone")?.let { assertEquals(it, ZoneId.systemDefault().id) }
        val use24 = arguments.getString("clock")?.let { it == "24" }
            ?: android.text.format.DateFormat.is24HourFormat(InstrumentationRegistry.getInstrumentation().targetContext)
        val company = ZoneId.of("America/New_York")
        val due = LocalDate.of(2026, 11, 1)
        val values = RegionalValues(Locale.US)
        compose.setContent {
            var raw by remember { mutableStateOf("") }
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                RegionalDecimalField(raw, { raw = it }, "Amount", showError = false, values = values)
                values.parseDecimal(raw)?.let { Text(usdTotal(it, values)) }
                Text(values.date(due))
                Text(RegionalValues(Locale.GERMANY).date(due))
                Text(companyTime(Instant.parse("2026-11-01T05:30:00Z"), company, values))
                Text(companyTime(Instant.parse("2026-11-01T06:30:00Z"), company, values))
            }
        }
        compose.onNodeWithText("Nov 1, 2026").assertIsDisplayed()
        compose.onNodeWithText("01.11.2026").assertIsDisplayed()
        val time = if (use24) "01:30" else "1:30 AM"
        for (offset in listOf("-04:00", "-05:00")) {
            compose.onNodeWithText("Nov 1, 2026 $time · Company time: America/New_York (UTC$offset)").assertIsDisplayed()
        }
        compose.onNodeWithText("Amount").performTextReplacement("1234.50")
        compose.onNodeWithText("1,234.50 USD").assertIsDisplayed()
    }

    @Test
    fun commaEntryPreservesServerLabelAndExplainsAmbiguityUntilCorrected() {
        val label = "Prüfung 🛠 東京 50%"
        val values = RegionalValues(Locale.GERMANY)
        compose.setContent {
            var raw by remember { mutableStateOf("") }
            // Keep a window-sized host when validation changes the content height with the IME open.
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                RegionalDecimalField(raw, { raw = it }, label, showError = true, values = values)
                values.parseDecimal(raw)?.let { Text(usdTotal(it, values)) }
            }
        }
        compose.onNodeWithText(label).performTextReplacement("1,234.50")
        compose.onNodeWithText("1,234.50").assertIsDisplayed()
        compose.onNodeWithText("Enter a number like 12,5 without grouping separators.").assertIsDisplayed()
        compose.onNodeWithText(label).performTextReplacement("9007199254740993,1")
        compose.onNodeWithText("9.007.199.254.740.993,10 USD").assertIsDisplayed()
        compose.onNodeWithText("Enter a number", substring = true).assertDoesNotExist()
    }
}
