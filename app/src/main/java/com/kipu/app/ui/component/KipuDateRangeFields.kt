package com.kipu.app.ui.component

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kipu.app.ui.theme.rememberCalmEmeraldColors
import java.time.LocalDate

/**
 * Two compact date boxes side by side ("Desde" / "Hasta") for a date range. Values are ISO
 * dates ("2026-12-15") or blank; they are shown as "15 dic 2026" and picked with the calendar.
 */
@Composable
fun KipuDateRangeFields(
    start: String,
    onStartChange: (String) -> Unit,
    end: String,
    onEndChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    startLabel: String = "Desde",
    endLabel: String = "Hasta",
    startTag: String = "date_range_start",
    endTag: String = "date_range_end",
    startError: Boolean = false,
    endError: Boolean = false,
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        KipuDateBox(start, onStartChange, startLabel, startTag, startError, Modifier.weight(1f))
        KipuDateBox(end, onEndChange, endLabel, endTag, endError, Modifier.weight(1f))
    }
}

@Composable
private fun KipuDateBox(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    tag: String,
    isError: Boolean,
    modifier: Modifier,
) {
    val colors = rememberCalmEmeraldColors()
    var showPicker by rememberSaveable(tag) { mutableStateOf(false) }
    val date = runCatching { LocalDate.parse(value) }.getOrNull()
    val shown = date?.let { formatShortSpanishDate(it) } ?: "Elegir"
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .heightIn(min = 56.dp)
            .clip(shape)
            .border(1.dp, if (isError) colors.expenseCoral else colors.borderSubtle, shape)
            .clickable(role = Role.Button) { showPicker = true }
            .semantics { contentDescription = "$label: $shown" }
            .testTag(tag)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = colors.primaryDeep, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 11.sp, color = colors.secondaryMuted)
            Text(
                shown,
                fontSize = 14.sp,
                fontWeight = if (date != null) FontWeight.SemiBold else FontWeight.Normal,
                color = if (date != null) colors.primaryText else colors.secondaryMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (date != null) {
            Icon(
                Icons.Rounded.Close,
                contentDescription = "Quitar $label",
                tint = colors.secondaryMuted,
                modifier = Modifier.size(32.dp).clip(RoundedCornerShape(16.dp))
                    .clickable(role = Role.Button) { onValueChange("") }
                    .padding(7.dp)
                    .testTag("$tag-clear"),
            )
        }
    }
    if (showPicker) {
        KipuDatePickerDialog(
            initialDate = date,
            onConfirm = { onValueChange(it.toString()); showPicker = false },
            onDismiss = { showPicker = false },
            confirmTestTag = "$tag-confirm",
            dismissTestTag = "$tag-cancel",
        )
    }
}
