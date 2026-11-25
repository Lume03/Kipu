package com.kipu.app.ui.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isEditable
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kipu.app.R
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Keeps the form's raw ISO input authoritative; the calendar owns only an unconfirmed draft. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KipuOptionalDateField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    calendarContentDescription: String,
    tag: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isError: Boolean = false,
    shape: Shape = RoundedCornerShape(14.dp),
    calendarOnly: Boolean = false,
    compactEmptyValue: String? = null,
) {
    var showPicker by rememberSaveable(tag) { mutableStateOf(false) }
    var restoreCalendarFocus by remember(tag) { mutableStateOf(false) }
    val calendarFocus = remember(tag) { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val displayedDate = if (calendarOnly || compactEmptyValue != null) runCatching {
        LocalDate.parse(value).format(DateTimeFormatter.ofPattern("dd/MM/yyyy"))
    }.getOrDefault(value) else value

    fun openPicker() {
        keyboard?.hide()
        focusManager.clearFocus()
        showPicker = true
    }

    fun closePicker() {
        showPicker = false
        restoreCalendarFocus = true
    }

    LaunchedEffect(enabled) {
        if (!enabled) showPicker = false
    }
    LaunchedEffect(showPicker, restoreCalendarFocus, enabled, windowFocused) {
        if (!showPicker && restoreCalendarFocus) {
            // The dialog can still own Android's window focus after leaving composition.
            // Wait for the form window, rather than losing the request during its dismissal.
            if (!enabled) restoreCalendarFocus = false
            else if (windowFocused) {
                calendarFocus.requestFocus()
                restoreCalendarFocus = false
            }
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        if (compactEmptyValue != null) {
            val colors = rememberCalmEmeraldColors()
            val dateLabel = displayedDate.ifBlank { compactEmptyValue }
            Box(Modifier.testTag(tag).semantics { isEditable = false }) {
                KipuFieldRow(
                    icon = Icons.Rounded.CalendarMonth,
                    iconBg = colors.incomeBg,
                    iconTint = colors.primaryDeep,
                    label = label,
                    value = dateLabel,
                    valueMuted = value.isBlank(),
                    onClick = ::openPicker,
                    tag = "$tag-calendar",
                    modifier = Modifier.focusRequester(calendarFocus),
                    enabled = enabled,
                    error = if (isError) stringResource(R.string.optional_date_invalid) else null,
                    description = "$calendarContentDescription. $dateLabel",
                )
            }
        } else Box {
            OutlinedTextField(
                value = displayedDate,
                onValueChange = onValueChange,
                readOnly = calendarOnly,
                enabled = enabled,
                label = { Text(label) },
                placeholder = { Text(if (calendarOnly) "DD/MM/AAAA" else stringResource(R.string.optional_date_iso_placeholder)) },
                singleLine = true,
                isError = isError,
                supportingText = if (isError) {
                    { Text(stringResource(R.string.optional_date_invalid)) }
                } else null,
                shape = shape,
                trailingIcon = {
                    IconButton(
                        onClick = ::openPicker,
                        enabled = enabled,
                        modifier = Modifier.size(48.dp)
                            // Dialog dismissal also restores focus after touch input.
                            .focusProperties { canFocus = enabled }
                            .focusRequester(calendarFocus).testTag("$tag-calendar"),
                    ) {
                        Icon(Icons.Rounded.CalendarMonth, contentDescription = calendarContentDescription)
                    }
                },
                modifier = Modifier.fillMaxWidth().testTag(tag),
            )
            if (calendarOnly) Box(
                Modifier.matchParentSize()
                    .clickable(enabled = enabled, role = Role.Button, onClickLabel = calendarContentDescription, onClick = ::openPicker)
                    .semantics { contentDescription = calendarContentDescription },
            )
        }
        if (value.isNotEmpty()) {
            TextButton(
                onClick = {
                    keyboard?.hide()
                    onValueChange("")
                    restoreCalendarFocus = true
                },
                enabled = enabled,
                modifier = Modifier.testTag("$tag-clear"),
            ) {
                Text(stringResource(R.string.optional_date_clear))
            }
        }
    }

    if (showPicker && enabled) {
        // Composing this state only while open also discards a cancelled selection on reopening.
        WithKipuPickerLocale {
            val pickerState = rememberDatePickerState(
                initialSelectedDateMillis = optionalDatePickerInitialMillis(value),
                yearRange = OptionalDatePickerYears,
            )
            DatePickerDialog(
                onDismissRequest = ::closePicker,
                modifier = Modifier.testTag("$tag-dialog"),
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (enabled) {
                                pickerState.selectedDateMillis?.let { onValueChange(optionalDatePickerIso(it)) }
                                closePicker()
                            }
                        },
                        enabled = enabled && pickerState.selectedDateMillis != null,
                        modifier = Modifier.testTag("$tag-confirm"),
                    ) { Text(stringResource(R.string.optional_date_confirm)) }
                },
                dismissButton = {
                    TextButton(onClick = ::closePicker, modifier = Modifier.testTag("$tag-cancel")) {
                        Text(stringResource(R.string.optional_date_cancel))
                    }
                },
            ) {
                Column {
                    if (optionalDateIsOutsidePickerRange(value)) {
                        Text(stringResource(R.string.optional_date_outside_calendar_range))
                    }
                    WithKipuPickerLocale {
                        DatePicker(
                            state = pickerState,
                            showModeToggle = false,
                            modifier = Modifier.testTag("$tag-picker"),
                        )
                    }
                }
            }
        }
    }
}

internal val OptionalDatePickerYears = 1..9999

internal fun optionalDatePickerInitialMillis(value: String): Long? =
    runCatching { LocalDate.parse(value) }.getOrNull()
        ?.takeIf { it.year in OptionalDatePickerYears }
        ?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()

internal fun optionalDatePickerIso(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString()

private fun optionalDateIsOutsidePickerRange(value: String): Boolean =
    runCatching { LocalDate.parse(value) }.getOrNull()?.let { it.year !in OptionalDatePickerYears } == true
