package org.freefsm.android.regional

import android.text.format.DateFormat
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import org.freefsm.android.R
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun rememberRegionalValues(): RegionalValues {
    return remember(LocalConfiguration.current.locales) {
        RegionalValues(Locale.getDefault(Locale.Category.FORMAT))
    }
}

@Composable
fun usdTotal(total: BigDecimal, values: RegionalValues = rememberRegionalValues()): String =
    stringResource(R.string.regional_usd_total, values.usdAmount(total))

@Composable
fun companyTime(
    instant: Instant,
    companyZone: ZoneId,
    values: RegionalValues = rememberRegionalValues()
): String {
    val local = instant.atZone(companyZone)
    val date = values.date(local.toLocalDate())
    val time = values.time(local.toLocalTime(), DateFormat.is24HourFormat(LocalContext.current))
    return if (companyZone.rules.getValidOffsets(local.toLocalDateTime()).size > 1) {
        val offset = DateTimeFormatter.ofPattern("xxx").format(local)
        stringResource(R.string.regional_company_overlap, date, time, companyZone.id, offset)
    } else {
        stringResource(R.string.regional_company_time, date, time, companyZone.id)
    }
}

/** Keep even incomplete input in the caller's draft. Show errors on validation, not focus. */
@Composable
fun RegionalDecimalField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    showError: Boolean,
    modifier: Modifier = Modifier,
    values: RegionalValues = rememberRegionalValues()
) {
    val invalid = showError && values.parseDecimal(value) == null
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        isError = invalid,
        supportingText = if (invalid) {
            { Text(stringResource(R.string.regional_decimal_error, values.decimal(BigDecimal("12.5")))) }
        } else null
    )
}
