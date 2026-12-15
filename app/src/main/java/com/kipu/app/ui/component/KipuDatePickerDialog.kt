package com.kipu.app.ui.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Converts a [LocalDate] to UTC midnight epoch millis as required by Material 3 DatePicker. */
fun localDateToUtcMidnightMillis(date: LocalDate): Long =
    date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

/** Converts Material 3 DatePicker UTC midnight epoch millis back to a [LocalDate] without timezone shift. */
fun utcMidnightMillisToLocalDate(millis: Long): LocalDate =
    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()

/**
 * Shared Material 3 date picker dialog that preserves the selected calendar day across time zones
 * by converting strictly through UTC midnight and applying Kipu's Spanish picker locale.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KipuDatePickerDialog(
    initialDate: LocalDate?,
    onConfirm: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    confirmLabel: String = "Aceptar",
    dismissLabel: String = "Cancelar",
    confirmColor: Color = Color.Unspecified,
    dismissColor: Color = Color.Unspecified,
    confirmEnabled: Boolean = true,
    selectableDates: SelectableDates = DatePickerDefaults.AllDates,
    yearRange: IntRange = DatePickerDefaults.YearRange,
    showModeToggle: Boolean = true,
    confirmTestTag: String? = null,
    dismissTestTag: String? = null,
    pickerTestTag: String? = null,
    headerContent: (@Composable () -> Unit)? = null,
) {
    WithKipuPickerLocale {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialDate
                ?.takeIf { it.year in yearRange }
                ?.let(::localDateToUtcMidnightMillis),
            yearRange = yearRange,
            selectableDates = selectableDates,
        )
        DatePickerDialog(
            onDismissRequest = onDismiss,
            modifier = modifier,
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { onConfirm(utcMidnightMillisToLocalDate(it)) }
                    },
                    enabled = confirmEnabled && pickerState.selectedDateMillis != null,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .let { if (confirmTestTag != null) it.testTag(confirmTestTag) else it },
                ) {
                    Text(confirmLabel, color = confirmColor)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .let { if (dismissTestTag != null) it.testTag(dismissTestTag) else it },
                ) {
                    Text(dismissLabel, color = dismissColor)
                }
            },
        ) {
            Column {
                headerContent?.invoke()
                WithKipuPickerLocale {
                    DatePicker(
                        state = pickerState,
                        headline = {
                            // Material's headline uses the platform month ("16 dic."); keep Kipu's form.
                            Text(
                                text = pickerState.selectedDateMillis
                                    ?.let { formatShortSpanishDate(utcMidnightMillisToLocalDate(it)) }
                                    ?: "Elige una fecha",
                                style = MaterialTheme.typography.headlineLarge,
                                modifier = Modifier.padding(start = 24.dp, end = 12.dp, bottom = 12.dp),
                            )
                        },
                        showModeToggle = showModeToggle,
                        modifier = if (pickerTestTag != null) Modifier.testTag(pickerTestTag) else Modifier,
                    )
                }
            }
        }
    }
}
