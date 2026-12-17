package org.freefsm.android.regional

import java.math.BigDecimal
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.util.Locale

class RegionalValues(private val locale: Locale) {
    private val symbols = DecimalFormatSymbols.getInstance(locale)
    private val separator = symbols.decimalSeparator
    private val number = Regex("[-+]?\\p{Nd}+(?:${Regex.escape(separator.toString())}\\p{Nd}+)?")
    private val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        .withLocale(locale).withDecimalStyle(DecimalStyle.of(locale))

    fun date(value: LocalDate): String = dateFormat.format(value)

    internal fun time(value: LocalTime, use24Hour: Boolean): String =
        DateTimeFormatter.ofPattern(if (use24Hour) "HH:mm" else "h:mm a", locale)
            .withDecimalStyle(DecimalStyle.of(locale)).format(value)

    /** Totals must already be exact to cents; presentation never performs pricing. */
    fun usdAmount(total: BigDecimal): String = NumberFormat.getNumberInstance(locale).apply {
        maximumFractionDigits = 2
        minimumFractionDigits = 2
    }.format(total.setScale(2))

    /** Editable decimals are ungrouped. Never interpret a foreign separator as grouping. */
    fun parseDecimal(text: String): BigDecimal? {
        val signed = text.replace(symbols.minusSign, '-')
        if (!number.matches(signed)) return null
        return signed.replace(separator, '.').toBigDecimalOrNull()
    }

    fun decimal(value: BigDecimal): String = buildString {
        for (digit in value.toPlainString()) {
            append(
                when (digit) {
                    '.' -> separator
                    '-' -> symbols.minusSign
                    else -> symbols.zeroDigit + (digit - '0')
                }
            )
        }
    }
}
