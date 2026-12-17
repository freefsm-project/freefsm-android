package org.freefsm.android.regional

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.math.BigDecimal
import java.util.Locale

class RegionalValuesTest {
    @Test
    fun presentsExactCentsWithoutRoundingOrLosingPrecision() {
        val values = RegionalValues(Locale.GERMANY)
        assertEquals("9.007.199.254.740.993,10", values.usdAmount(BigDecimal("9007199254740993.1")))
        assertEquals("0.00", RegionalValues(Locale.US).usdAmount(BigDecimal.ZERO))
        assertThrows(ArithmeticException::class.java) { values.usdAmount(BigDecimal("0.001")) }
    }

    @Test
    fun acceptsExactSignedDecimalsWithoutGuessingGroupingOrOtherSeparators() {
        for ((locale, separator) in listOf(Locale.GERMANY to ',', Locale.US to '.')) {
            val values = RegionalValues(locale)
            val raw = "-9007199254740993${separator}1250"
            assertEquals(BigDecimal("-9007199254740993.1250"), values.parseDecimal(raw))
            assertEquals(raw, values.decimal(BigDecimal("-9007199254740993.1250")))
            assertNull(values.parseDecimal("1${separator}2${separator}3"))
            for (bad in listOf("1,234.56", "1.234,56", "1 234", "1e3", "NaN", "5$separator", "")) {
                assertNull(bad, values.parseDecimal(bad))
            }
        }
        assertNull(RegionalValues(Locale.GERMANY).parseDecimal("1.234"))
        assertNull(RegionalValues(Locale.US).parseDecimal("1,234"))
    }
}
