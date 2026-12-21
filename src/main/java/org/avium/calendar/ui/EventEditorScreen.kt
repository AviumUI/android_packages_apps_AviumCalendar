/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.ui

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.avium.calendar.R
import org.avium.calendar.data.CalendarAccount
import org.avium.calendar.data.DateTimeFormatting
import org.avium.calendar.data.EventDraft
import org.avium.calendar.data.RecurrenceOption
import org.avium.calendar.data.ReminderOption
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

private enum class ActiveDatePicker { START, END }
private enum class ActiveTimePicker { START, END }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventEditorScreen(
    draft: EventDraft,
    writableCalendars: List<CalendarAccount>,
    isSaving: Boolean,
    onDraftChange: (EventDraft) -> Unit,
    onSave: (EventDraft) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val is24Hour = DateFormat.is24HourFormat(context)
    val locale = Locale.getDefault()
    val dateFmt = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    }

    var titleError by remember { mutableStateOf(false) }

    var activeDatePicker by remember { mutableStateOf<ActiveDatePicker?>(null) }
    var activeTimePicker by remember { mutableStateOf<ActiveTimePicker?>(null) }
    var showCalendarDialog by remember { mutableStateOf(false) }
    var showRecurrenceDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }

    val selectedCalendar = writableCalendars.firstOrNull { it.id == draft.calendarId }
        ?: writableCalendars.firstOrNull()
    val canChangeCalendar = draft.eventId == null && writableCalendars.size > 1

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                navigationIcon = {
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.close),
                        )
                    }
                },
                title = {
                    Text(
                        text = if (draft.eventId == null) {
                            stringResource(R.string.new_event)
                        } else {
                            stringResource(R.string.edit_event)
                        },
                        style = MaterialTheme.typography.titleLarge,
                    )
                },
                actions = {
                    Button(
                        enabled = !isSaving,
                        onClick = {
                            if (draft.title.isBlank()) {
                                titleError = true
                            } else {
                                val effectiveCalId = selectedCalendar?.id ?: draft.calendarId
                                onSave(draft.copy(calendarId = effectiveCalId))
                            }
                        },
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.padding(end = 12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.save))
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Event title
            OutlinedTextField(
                value = draft.title,
                onValueChange = {
                    onDraftChange(draft.copy(title = it))
                    if (titleError && it.isNotBlank()) titleError = false
                },
                label = { Text(stringResource(R.string.event_title_hint)) },
                isError = titleError,
                supportingText = if (titleError) {
                    { Text(stringResource(R.string.event_title_required)) }
                } else {
                    null
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                textStyle = MaterialTheme.typography.titleMedium,
                modifier = Modifier.fillMaxWidth(),
            )

            // Date & Time card
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.all_day),
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                        Switch(
                            checked = draft.allDay,
                            onCheckedChange = { checked ->
                                val updated = if (!checked) {
                                    val startDt = draft.startDate.atTime(draft.startTime)
                                    val endDt = draft.endDate.atTime(draft.endTime)
                                    if (!endDt.isAfter(startDt)) {
                                        val adj = startDt.plusHours(1)
                                        draft.copy(
                                            allDay = false,
                                            endDate = adj.toLocalDate(),
                                            endTime = adj.toLocalTime(),
                                        )
                                    } else {
                                        draft.copy(allDay = false)
                                    }
                                } else {
                                    draft.copy(allDay = true)
                                }
                                onDraftChange(updated)
                            },
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Spacer(modifier = Modifier.height(12.dp))

                    // Start row
                    DateTimeEditorRow(
                        label = stringResource(R.string.starts),
                        dateText = draft.startDate.format(dateFmt),
                        timeText = if (draft.allDay) null else DateTimeFormatting.formatLocalTime(draft.startTime, is24Hour),
                        onDateClick = { activeDatePicker = ActiveDatePicker.START },
                        onTimeClick = { activeTimePicker = ActiveTimePicker.START },
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    // End row
                    DateTimeEditorRow(
                        label = stringResource(R.string.ends),
                        dateText = draft.endDate.format(dateFmt),
                        timeText = if (draft.allDay) null else DateTimeFormatting.formatLocalTime(draft.endTime, is24Hour),
                        onDateClick = { activeDatePicker = ActiveDatePicker.END },
                        onTimeClick = { activeTimePicker = ActiveTimePicker.END },
                    )
                }
            }

            // Options card (Calendar, Repeat, Reminder)
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    // Calendar selector
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = canChangeCalendar) {
                                showCalendarDialog = true
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CalendarMonth,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.calendar_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Color((selectedCalendar?.color ?: 0xFF3367D6.toInt()) or 0xFF000000.toInt()),
                                        ),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = selectedCalendar?.displayName
                                        ?: stringResource(R.string.default_local_calendar_name),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )

                    // Recurrence selector
                    val recurrenceLabel = if (draft.recurrence == RecurrenceOption.NONE && !draft.preserveCustomRrule.isNullOrBlank()) {
                        stringResource(R.string.recurrence_custom)
                    } else {
                        stringResource(draft.recurrence.labelRes)
                    }
                    EditorOptionRow(
                        icon = Icons.Rounded.Repeat,
                        label = stringResource(R.string.repeat_label),
                        value = recurrenceLabel,
                        onClick = { showRecurrenceDialog = true },
                    )

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    )

                    // Reminder selector
                    val reminderSummary = if (draft.reminderMinutes.isEmpty()) {
                        stringResource(R.string.reminder_none)
                    } else {
                        draft.reminderMinutes.sorted()
                            .joinToString(", ") { ReminderOption.formatMinutes(context, it) }
                    }
                    EditorOptionRow(
                        icon = Icons.Rounded.Notifications,
                        label = stringResource(R.string.reminder_label),
                        value = reminderSummary,
                        onClick = { showReminderDialog = true },
                    )
                }
            }

            // Location
            OutlinedTextField(
                value = draft.location,
                onValueChange = { onDraftChange(draft.copy(location = it)) },
                label = { Text(stringResource(R.string.location_hint)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.LocationOn,
                        contentDescription = null,
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            // Description / Notes
            OutlinedTextField(
                value = draft.description,
                onValueChange = { onDraftChange(draft.copy(description = it)) },
                label = { Text(stringResource(R.string.description_hint)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.Notes,
                        contentDescription = null,
                    )
                },
                minLines = 3,
                maxLines = 6,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(24.dp))
        }
    }

    // Material 3 DatePickerDialog
    val currentDatePicker = activeDatePicker
    if (currentDatePicker != null) {
        key(currentDatePicker) {
            val initialDate = if (currentDatePicker == ActiveDatePicker.START) draft.startDate else draft.endDate
            val initialUtcMillis = initialDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)

            DatePickerDialog(
                onDismissRequest = { activeDatePicker = null },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val pickedMs = datePickerState.selectedDateMillis
                            if (pickedMs != null) {
                                val pickedDate = Instant.ofEpochMilli(pickedMs).atZone(ZoneOffset.UTC).toLocalDate()
                                val updated = if (currentDatePicker == ActiveDatePicker.START) {
                                    val deltaDays = Duration.between(
                                        draft.startDate.atStartOfDay(),
                                        draft.endDate.atStartOfDay(),
                                    ).toDays().coerceAtLeast(0)
                                    val newEnd = if (pickedDate.isAfter(draft.endDate)) {
                                        pickedDate.plusDays(deltaDays)
                                    } else {
                                        draft.endDate
                                    }
                                    if (!draft.allDay && !newEnd.atTime(draft.endTime).isAfter(pickedDate.atTime(draft.startTime))) {
                                        val adjEnd = pickedDate.atTime(draft.startTime).plusHours(1)
                                        draft.copy(
                                            startDate = pickedDate,
                                            endDate = adjEnd.toLocalDate(),
                                            endTime = adjEnd.toLocalTime(),
                                        )
                                    } else {
                                        draft.copy(startDate = pickedDate, endDate = newEnd)
                                    }
                                } else {
                                    val safeEnd = if (pickedDate.isBefore(draft.startDate)) draft.startDate else pickedDate
                                    if (!draft.allDay && !safeEnd.atTime(draft.endTime).isAfter(draft.startDate.atTime(draft.startTime))) {
                                        val adjEnd = draft.startDate.atTime(draft.startTime).plusHours(1)
                                        draft.copy(
                                            endDate = adjEnd.toLocalDate(),
                                            endTime = adjEnd.toLocalTime(),
                                        )
                                    } else {
                                        draft.copy(endDate = safeEnd)
                                    }
                                }
                                onDraftChange(updated)
                            }
                            activeDatePicker = null
                        },
                    ) {
                        Text(stringResource(R.string.ok))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { activeDatePicker = null }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            ) {
                DatePicker(state = datePickerState)
            }
        }
    }

    // Material 3 TimePicker Dialog
    val currentTimePicker = activeTimePicker
    if (currentTimePicker != null) {
        key(currentTimePicker) {
            val initialTime = if (currentTimePicker == ActiveTimePicker.START) draft.startTime else draft.endTime
            val timePickerState = rememberTimePickerState(
                initialHour = initialTime.hour,
                initialMinute = initialTime.minute,
                is24Hour = is24Hour,
            )

            AlertDialog(
                onDismissRequest = { activeTimePicker = null },
                title = {
                    Text(
                        text = if (currentTimePicker == ActiveTimePicker.START) {
                            stringResource(R.string.select_start_time)
                        } else {
                            stringResource(R.string.select_end_time)
                        },
                    )
                },
                text = {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        contentAlignment = Alignment.Center,
                    ) {
                        TimePicker(state = timePickerState)
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val picked = LocalTime.of(timePickerState.hour, timePickerState.minute)
                            val updated = if (currentTimePicker == ActiveTimePicker.START) {
                                val startDt = draft.startDate.atTime(picked)
                                val endDt = draft.endDate.atTime(draft.endTime)
                                if (!endDt.isAfter(startDt)) {
                                    val adjustedEnd = startDt.plusHours(1)
                                    draft.copy(
                                        startTime = picked,
                                        endDate = adjustedEnd.toLocalDate(),
                                        endTime = adjustedEnd.toLocalTime(),
                                    )
                                } else {
                                    draft.copy(startTime = picked)
                                }
                            } else {
                                val startDt = draft.startDate.atTime(draft.startTime)
                                val newEndDt = draft.endDate.atTime(picked)
                                if (!newEndDt.isAfter(startDt)) {
                                    val adjustedEnd = startDt.plusHours(1)
                                    draft.copy(
                                        endDate = adjustedEnd.toLocalDate(),
                                        endTime = adjustedEnd.toLocalTime(),
                                    )
                                } else {
                                    draft.copy(endTime = picked)
                                }
                            }
                            onDraftChange(updated)
                            activeTimePicker = null
                        },
                    ) {
                        Text(stringResource(R.string.ok))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { activeTimePicker = null }) {
                        Text(stringResource(R.string.cancel))
                    }
                },
            )
        }
    }

    // Calendar selector dialog
    if (showCalendarDialog) {
        AlertDialog(
            onDismissRequest = { showCalendarDialog = false },
            title = { Text(stringResource(R.string.select_calendar)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    writableCalendars.forEach { cal ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onDraftChange(draft.copy(calendarId = cal.id))
                                    showCalendarDialog = false
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = draft.calendarId == cal.id,
                                onClick = {
                                    onDraftChange(draft.copy(calendarId = cal.id))
                                    showCalendarDialog = false
                                },
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(Color(cal.color or 0xFF000000.toInt())),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cal.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (cal.isLocal) {
                                        stringResource(R.string.local_account_subtitle)
                                    } else {
                                        cal.accountName
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCalendarDialog = false }) {
                    Text(stringResource(R.string.close))
                }
            },
        )
    }

    // Recurrence selector dialog
    if (showRecurrenceDialog) {
        AlertDialog(
            onDismissRequest = { showRecurrenceDialog = false },
            title = { Text(stringResource(R.string.repeat_label)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    RecurrenceOption.entries.forEach { option ->
                        val selected = draft.recurrence == option &&
                            (option != RecurrenceOption.NONE || draft.preserveCustomRrule == null)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    onDraftChange(draft.copy(recurrence = option, preserveCustomRrule = null))
                                    showRecurrenceDialog = false
                                }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    onDraftChange(draft.copy(recurrence = option, preserveCustomRrule = null))
                                    showRecurrenceDialog = false
                                },
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(option.labelRes),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showRecurrenceDialog = false }) {
                    Text(stringResource(R.string.close))
                }
            },
        )
    }

    // Reminder selector dialog (multi-select, preserving any custom reminder minutes)
    if (showReminderDialog) {
        val presetMinutes = ReminderOption.entries.mapNotNull { it.minutes }
        val customMinutes = draft.reminderMinutes.filter { it !in presetMinutes }.sorted()
        val allMinutes = (presetMinutes + customMinutes).distinct().sorted()

        AlertDialog(
            onDismissRequest = { showReminderDialog = false },
            title = { Text(stringResource(R.string.reminder_label)) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    val isNone = draft.reminderMinutes.isEmpty()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                onDraftChange(draft.copy(reminderMinutes = emptyList()))
                            }
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = isNone,
                            onClick = {
                                onDraftChange(draft.copy(reminderMinutes = emptyList()))
                            },
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.reminder_none),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    allMinutes.forEach { minutes ->
                        val checked = minutes in draft.reminderMinutes
                        val toggle = {
                            val next = if (checked) {
                                draft.reminderMinutes.filterNot { it == minutes }
                            } else {
                                (draft.reminderMinutes + minutes).distinct().sorted()
                            }
                            onDraftChange(draft.copy(reminderMinutes = next))
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = toggle)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { toggle() },
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = ReminderOption.formatMinutes(context, minutes),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showReminderDialog = false }) {
                    Text(stringResource(R.string.ok))
                }
            },
        )
    }
}

@Composable
private fun DateTimeEditorRow(
    label: String,
    dateText: String,
    timeText: String?,
    onDateClick: () -> Unit,
    onTimeClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(56.dp),
        )
        Surface(
            onClick = onDateClick,
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.weight(1f),
        ) {
            Text(
                text = dateText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
        if (timeText != null) {
            Surface(
                onClick = onTimeClick,
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun EditorOptionRow(
    icon: ImageVector,
    label: String,
    value: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}
