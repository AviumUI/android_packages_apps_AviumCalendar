/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.ui

import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.avium.calendar.R
import org.avium.calendar.data.CalendarAccount
import org.avium.calendar.data.DateTimeFormatting
import kotlinx.coroutines.launch
import org.avium.calendar.data.EventDraft
import org.avium.calendar.data.RecurrenceEditScope
import org.avium.calendar.data.RecurrenceOption
import org.avium.calendar.data.ReminderOption
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

private enum class ActiveDatePicker { START, END }
private enum class ActiveTimePicker { START, END }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventEditorScreen(
    draft: EventDraft,
    isActive: Boolean,
    hasUnsavedChanges: Boolean,
    defaultTimedReminderMinutes: Int?,
    writableCalendars: List<CalendarAccount>,
    isSaving: Boolean,
    onDraftChange: (EventDraft) -> Unit,
    onSave: (EventDraft) -> Unit,
    onDismiss: () -> Unit,
) {
    val metrics = rememberCalendarAdaptiveMetrics()
    val context = LocalContext.current
    val is24Hour = DateFormat.is24HourFormat(context)
    val locale = Locale.getDefault()
    val dateFmt = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    }
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()

    var titleError by remember { mutableStateOf(false) }
    var showDiscardDialog by remember { mutableStateOf(false) }

    var activeDatePicker by remember { mutableStateOf<ActiveDatePicker?>(null) }
    var activeTimePicker by remember { mutableStateOf<ActiveTimePicker?>(null) }
    var showCalendarDialog by remember { mutableStateOf(false) }
    var showRecurrenceDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }

    val selectedCalendar = writableCalendars.firstOrNull { it.id == draft.calendarId }
        ?: writableCalendars.firstOrNull()
    val canChangeCalendar = draft.eventId == null && writableCalendars.size > 1
    val canEditRecurrence = draft.editScope != RecurrenceEditScope.SINGLE_INSTANCE

    val requestClose = {
        if (hasUnsavedChanges && !isSaving) {
            showDiscardDialog = true
        } else {
            onDismiss()
        }
    }

    BackHandler(enabled = isActive) {
        requestClose()
    }

    val toggleAllDay = {
        val checked = !draft.allDay
        val updated = if (checked) {
            // Switch timed reminders (< 1 day) cleanly to Day-of 09:00 so all-day events never alarm at 23:50
            val nextReminders = if (
                draft.reminderMinutes.isNotEmpty() &&
                draft.reminderMinutes.all { it in 0 until 1440 }
            ) {
                listOf(ReminderOption.ALL_DAY_9AM_MINUTES)
            } else {
                draft.reminderMinutes
            }
            draft.copy(allDay = true, reminderMinutes = nextReminders)
        } else {
            val nextReminders = if (draft.reminderMinutes == listOf(ReminderOption.ALL_DAY_9AM_MINUTES)) {
                listOfNotNull(defaultTimedReminderMinutes)
            } else {
                draft.reminderMinutes.filter { it >= 0 }
            }
            val startDt = draft.startDate.atTime(draft.startTime)
            val endDt = draft.endDate.atTime(draft.endTime)
            if (!endDt.isAfter(startDt)) {
                val adj = startDt.plusHours(1)
                draft.copy(
                    allDay = false,
                    endDate = adj.toLocalDate(),
                    endTime = adj.toLocalTime(),
                    reminderMinutes = nextReminders,
                )
            } else {
                draft.copy(allDay = false, reminderMinutes = nextReminders)
            }
        }
        onDraftChange(updated)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                windowInsets = TopAppBarDefaults.windowInsets.union(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                ),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                navigationIcon = {
                    ExpressiveIconButton(
                        onClick = requestClose,
                        modifier = Modifier.padding(start = 4.dp),
                    ) {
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                actions = {
                    ExpressivePressSurface(
                        onClick = {
                            if (draft.title.isBlank()) {
                                titleError = true
                                coroutineScope.launch { scrollState.animateScrollTo(0) }
                            } else {
                                val effectiveCalId = selectedCalendar?.id ?: draft.calendarId
                                onSave(draft.copy(calendarId = effectiveCalId))
                            }
                        },
                        enabled = !isSaving,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        pressedScale = 0.93f,
                        hapticType = HapticFeedbackType.LongPress,
                        modifier = Modifier.padding(end = if (metrics.isCompactWidth) 8.dp else 12.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = if (metrics.isCompactWidth) 14.dp else 18.dp,
                                vertical = 10.dp,
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.save),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = metrics.contentMaxWidth)
                    .fillMaxSize()
                    .imePadding()
                    .verticalScroll(scrollState)
                    .padding(horizontal = metrics.horizontalPadding, vertical = 8.dp),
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
                    shape = RoundedCornerShape(20.dp),
                    textStyle = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.fillMaxWidth(),
                )

                // MD3E Segmented Date & Time group (24dp outer / 6dp inner / 2dp gap)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ExpressiveSegmentedItemSurface(
                        index = 0,
                        count = 3,
                        onClick = toggleAllDay,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f),
                            ) {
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
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Switch(
                                checked = draft.allDay,
                                onCheckedChange = null,
                            )
                        }
                    }

                    ExpressiveSegmentedItemSurface(
                        index = 1,
                        count = 3,
                        onClick = null,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        DateTimeEditorRow(
                            label = stringResource(R.string.starts),
                            dateText = draft.startDate.format(dateFmt),
                            timeText = if (draft.allDay) null else DateTimeFormatting.formatLocalTime(draft.startTime, is24Hour),
                            stackLabel = metrics.isCompactWidth || metrics.isLargeFont,
                            onDateClick = { activeDatePicker = ActiveDatePicker.START },
                            onTimeClick = { activeTimePicker = ActiveTimePicker.START },
                        )
                    }

                    ExpressiveSegmentedItemSurface(
                        index = 2,
                        count = 3,
                        onClick = null,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        DateTimeEditorRow(
                            label = stringResource(R.string.ends),
                            dateText = draft.endDate.format(dateFmt),
                            timeText = if (draft.allDay) null else DateTimeFormatting.formatLocalTime(draft.endTime, is24Hour),
                            stackLabel = metrics.isCompactWidth || metrics.isLargeFont,
                            onDateClick = { activeDatePicker = ActiveDatePicker.END },
                            onTimeClick = { activeTimePicker = ActiveTimePicker.END },
                        )
                    }
                }

                // MD3E Segmented Options group (Calendar, [Repeat], Reminder)
                val optionsCount = if (canEditRecurrence) 3 else 2
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    ExpressiveSegmentedItemSurface(
                        index = 0,
                        count = optionsCount,
                        onClick = if (canChangeCalendar) {
                            { showCalendarDialog = true }
                        } else {
                            null
                        },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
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
                    }

                    if (canEditRecurrence) {
                        val recurrenceLabel = if (draft.recurrence == RecurrenceOption.NONE && !draft.preserveCustomRrule.isNullOrBlank()) {
                            stringResource(R.string.recurrence_custom)
                        } else {
                            stringResource(draft.recurrence.labelRes)
                        }
                        ExpressiveSegmentedItemSurface(
                            index = 1,
                            count = optionsCount,
                            onClick = { showRecurrenceDialog = true },
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ) {
                            EditorOptionRowContent(
                                icon = Icons.Rounded.Repeat,
                                label = stringResource(R.string.repeat_label),
                                value = recurrenceLabel,
                            )
                        }
                    }

                    val reminderSummary = ReminderOption.formatMinutesList(
                        context = context,
                        minutesList = draft.reminderMinutes,
                        allDay = draft.allDay,
                    )
                    ExpressiveSegmentedItemSurface(
                        index = optionsCount - 1,
                        count = optionsCount,
                        onClick = { showReminderDialog = true },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        EditorOptionRowContent(
                            icon = Icons.Rounded.Notifications,
                            label = stringResource(R.string.reminder_label),
                            value = reminderSummary,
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
                    shape = RoundedCornerShape(20.dp),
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
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(24.dp))
            }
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
                                    // Preserve original day span whether startDate moves earlier or later
                                    val deltaDays = ChronoUnit.DAYS.between(draft.startDate, draft.endDate).coerceAtLeast(0L)
                                    val newEnd = pickedDate.plusDays(deltaDays)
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
                                    val wasBefore = pickedDate.isBefore(draft.startDate)
                                    val safeEnd = if (wasBefore) draft.startDate else pickedDate
                                    if (!draft.allDay && !safeEnd.atTime(draft.endTime).isAfter(draft.startDate.atTime(draft.startTime))) {
                                        Toast.makeText(context, R.string.end_time_adjusted, Toast.LENGTH_SHORT).show()
                                        val adjEnd = draft.startDate.atTime(draft.startTime).plusHours(1)
                                        draft.copy(
                                            endDate = adjEnd.toLocalDate(),
                                            endTime = adjEnd.toLocalTime(),
                                        )
                                    } else {
                                        if (wasBefore) {
                                            Toast.makeText(context, R.string.end_time_adjusted, Toast.LENGTH_SHORT).show()
                                        }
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
                                    Toast.makeText(context, R.string.end_time_adjusted, Toast.LENGTH_SHORT).show()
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

    // Calendar selector dialog with MD3E segmented options
    if (showCalendarDialog) {
        AlertDialog(
            onDismissRequest = { showCalendarDialog = false },
            title = { Text(stringResource(R.string.select_calendar)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    writableCalendars.forEachIndexed { index, cal ->
                        ExpressiveSegmentedItemSurface(
                            index = index,
                            count = writableCalendars.size,
                            outerRadius = 18.dp,
                            innerRadius = 6.dp,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            onClick = {
                                onDraftChange(draft.copy(calendarId = cal.id))
                                showCalendarDialog = false
                            },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = draft.calendarId == cal.id,
                                    onClick = null,
                                )
                                Spacer(modifier = Modifier.width(10.dp))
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
                }
            },
            confirmButton = {
                TextButton(onClick = { showCalendarDialog = false }) {
                    Text(stringResource(R.string.close))
                }
            },
        )
    }

    // Recurrence selector dialog with MD3E segmented options
    if (showRecurrenceDialog) {
        val entries = RecurrenceOption.entries
        AlertDialog(
            onDismissRequest = { showRecurrenceDialog = false },
            title = { Text(stringResource(R.string.repeat_label)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    entries.forEachIndexed { index, option ->
                        val selected = draft.recurrence == option &&
                            (option != RecurrenceOption.NONE || draft.preserveCustomRrule == null)
                        ExpressiveSegmentedItemSurface(
                            index = index,
                            count = entries.size,
                            outerRadius = 18.dp,
                            innerRadius = 6.dp,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            onClick = {
                                onDraftChange(draft.copy(recurrence = option, preserveCustomRrule = null))
                                showRecurrenceDialog = false
                            },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = null,
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(option.labelRes),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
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

    // Reminder selector dialog (multi-select, MD3E segmented options, all-day aware)
    if (showReminderDialog) {
        val presetMinutes = if (draft.allDay) {
            ReminderOption.ALL_DAY_PRESETS
        } else {
            ReminderOption.entries.mapNotNull { it.minutes }
        }
        val customMinutes = draft.reminderMinutes.filter { it !in presetMinutes }.sorted()
        val allMinutes = (presetMinutes + customMinutes).distinct().sorted()
        val totalCount = 1 + allMinutes.size

        AlertDialog(
            onDismissRequest = { showReminderDialog = false },
            title = { Text(stringResource(R.string.reminder_label)) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    val isNone = draft.reminderMinutes.isEmpty()
                    ExpressiveSegmentedItemSurface(
                        index = 0,
                        count = totalCount,
                        outerRadius = 18.dp,
                        innerRadius = 6.dp,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        onClick = {
                            onDraftChange(draft.copy(reminderMinutes = emptyList()))
                        },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = isNone,
                                onClick = null,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.reminder_none),
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                    allMinutes.forEachIndexed { idx, minutes ->
                        val checked = minutes in draft.reminderMinutes
                        val toggle = {
                            val next = if (checked) {
                                draft.reminderMinutes.filterNot { it == minutes }
                            } else {
                                (draft.reminderMinutes + minutes).distinct().sorted()
                            }
                            onDraftChange(draft.copy(reminderMinutes = next))
                        }
                        ExpressiveSegmentedItemSurface(
                            index = idx + 1,
                            count = totalCount,
                            outerRadius = 18.dp,
                            innerRadius = 6.dp,
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            onClick = toggle,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = null,
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = ReminderOption.formatMinutes(context, minutes, draft.allDay),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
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

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            title = { Text(stringResource(R.string.discard_changes_title)) },
            text = { Text(stringResource(R.string.discard_changes_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDiscardDialog = false
                        onDismiss()
                    },
                ) {
                    Text(
                        text = stringResource(R.string.discard),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardDialog = false }) {
                    Text(stringResource(R.string.keep_editing))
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
    stackLabel: Boolean,
    onDateClick: () -> Unit,
    onTimeClick: () -> Unit,
) {
    if (stackLabel) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ExpressivePressSurface(
                    onClick = onDateClick,
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    pressedScale = 0.95f,
                    modifier = Modifier.weight(1.25f),
                ) {
                    Text(
                        text = dateText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    )
                }
                if (timeText != null) {
                    ExpressivePressSurface(
                        onClick = onTimeClick,
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        pressedScale = 0.94f,
                        modifier = Modifier.weight(0.85f),
                    ) {
                        Text(
                            text = timeText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(56.dp),
            )
            ExpressivePressSurface(
                onClick = onDateClick,
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
                pressedScale = 0.95f,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = dateText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
            if (timeText != null) {
                ExpressivePressSurface(
                    onClick = onTimeClick,
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    pressedScale = 0.94f,
                ) {
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun EditorOptionRowContent(
    icon: ImageVector,
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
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
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
