/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.ui

import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.avium.calendar.R
import kotlinx.coroutines.launch
import org.avium.calendar.data.CalendarAccount
import org.avium.calendar.data.CustomRecurrenceEndMode
import org.avium.calendar.data.CustomRecurrenceFreq
import org.avium.calendar.data.CustomRecurrenceSpec
import org.avium.calendar.data.DateTimeFormatting
import org.avium.calendar.data.EventDraft
import org.avium.calendar.data.RecurrenceEditScope
import org.avium.calendar.data.RecurrenceOption
import org.avium.calendar.data.ReminderOption
import org.avium.calendar.data.formatRruleSummary
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

private enum class ActiveDatePicker { START, END }
private enum class ActiveTimePicker { START, END }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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
    val haptic = LocalHapticFeedback.current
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
    var showCustomRecurrenceDialog by remember { mutableStateOf(false) }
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

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        topBar = {
            MediumFlexibleTopAppBar(
                scrollBehavior = scrollBehavior,
                windowInsets = TopAppBarDefaults.windowInsets.union(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
                ),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
                navigationIcon = {
                    ExpressiveIconButton(
                        onClick = requestClose,
                        size = 40.dp,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(start = 12.dp),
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
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                actions = {
                    Button(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            if (draft.title.isBlank()) {
                                titleError = true
                                coroutineScope.launch { scrollState.animateScrollTo(0) }
                            } else {
                                val effectiveCalId = selectedCalendar?.id ?: draft.calendarId
                                onSave(draft.copy(calendarId = effectiveCalId))
                            }
                        },
                        enabled = !isSaving,
                        shapes = ButtonDefaults.shapes(),
                        contentPadding = PaddingValues(
                            horizontal = if (metrics.isCompactWidth) 14.dp else 18.dp,
                            vertical = 8.dp,
                        ),
                        modifier = Modifier
                            .padding(end = if (metrics.isCompactWidth) 8.dp else 12.dp)
                            .height(40.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.save),
                            maxLines = 1,
                            softWrap = false,
                        )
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
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
                    ),
                    textStyle = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.fillMaxWidth(),
                )

                // MD3E Segmented Date & Time group (20dp outer / 4dp inner / 2dp gap)
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    ExpressiveSegmentedItemSurface(
                        index = 0,
                        count = 3,
                        outerRadius = 20.dp,
                        innerRadius = 4.dp,
                        onClick = toggleAllDay,
                        containerColor = MaterialTheme.colorScheme.surfaceBright,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 72.dp)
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
                            ExpressiveSwitch(
                                checked = draft.allDay,
                                onCheckedChange = null,
                            )
                        }
                    }

                    ExpressiveSegmentedItemSurface(
                        index = 1,
                        count = 3,
                        outerRadius = 20.dp,
                        innerRadius = 4.dp,
                        onClick = null,
                        containerColor = MaterialTheme.colorScheme.surfaceBright,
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
                        outerRadius = 20.dp,
                        innerRadius = 4.dp,
                        onClick = null,
                        containerColor = MaterialTheme.colorScheme.surfaceBright,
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
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    ExpressiveSegmentedItemSurface(
                        index = 0,
                        count = optionsCount,
                        outerRadius = 20.dp,
                        innerRadius = 4.dp,
                        onClick = if (canChangeCalendar) {
                            { showCalendarDialog = true }
                        } else {
                            null
                        },
                        containerColor = MaterialTheme.colorScheme.surfaceBright,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 72.dp)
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
                        val effectiveRrule = draft.recurrence.rrule ?: draft.preserveCustomRrule
                        val recurrenceLabel = formatRruleSummary(context, effectiveRrule)
                            ?: stringResource(R.string.recurrence_none)
                        ExpressiveSegmentedItemSurface(
                            index = 1,
                            count = optionsCount,
                            outerRadius = 20.dp,
                            innerRadius = 4.dp,
                            onClick = { showRecurrenceDialog = true },
                            containerColor = MaterialTheme.colorScheme.surfaceBright,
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
                        outerRadius = 20.dp,
                        innerRadius = 4.dp,
                        onClick = { showReminderDialog = true },
                        containerColor = MaterialTheme.colorScheme.surfaceBright,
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
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
                    ),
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
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
                    ),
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
                    Button(
                        shapes = ButtonDefaults.shapes(),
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
                    OutlinedButton(
                        onClick = { activeDatePicker = null },
                        shapes = ButtonDefaults.shapes(),
                    ) {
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
                shape = RoundedCornerShape(28.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                title = {
                    Text(
                        text = if (currentTimePicker == ActiveTimePicker.START) {
                            stringResource(R.string.select_start_time)
                        } else {
                            stringResource(R.string.select_end_time)
                        },
                        style = MaterialTheme.typography.headlineSmallEmphasized,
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
                    Button(
                        shapes = ButtonDefaults.shapes(),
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
                    OutlinedButton(
                        onClick = { activeTimePicker = null },
                        shapes = ButtonDefaults.shapes(),
                    ) {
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
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = stringResource(R.string.select_calendar),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    writableCalendars.forEachIndexed { index, cal ->
                        ExpressiveSegmentedItemSurface(
                            index = index,
                            count = writableCalendars.size,
                            outerRadius = 20.dp,
                            innerRadius = 4.dp,
                            containerColor = MaterialTheme.colorScheme.surfaceBright,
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
                OutlinedButton(
                    onClick = { showCalendarDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.close))
                }
            },
        )
    }

    // Recurrence selector dialog with MD3E segmented options + Custom builder
    if (showRecurrenceDialog) {
        val entries = RecurrenceOption.entries
        val totalCount = entries.size + 1
        val isCustomSelected = draft.recurrence == RecurrenceOption.NONE && !draft.preserveCustomRrule.isNullOrBlank()
        val customSubtitle = if (isCustomSelected) {
            formatRruleSummary(context, draft.preserveCustomRrule)
        } else {
            null
        }
        AlertDialog(
            onDismissRequest = { showRecurrenceDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = stringResource(R.string.repeat_label),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    entries.forEachIndexed { index, option ->
                        val selected = draft.recurrence == option &&
                            (option != RecurrenceOption.NONE || draft.preserveCustomRrule == null)
                        ExpressiveSegmentedItemSurface(
                            index = index,
                            count = totalCount,
                            outerRadius = 20.dp,
                            innerRadius = 4.dp,
                            containerColor = MaterialTheme.colorScheme.surfaceBright,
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
                    ExpressiveSegmentedItemSurface(
                        index = entries.size,
                        count = totalCount,
                        outerRadius = 20.dp,
                        innerRadius = 4.dp,
                        containerColor = MaterialTheme.colorScheme.surfaceBright,
                        onClick = {
                            showRecurrenceDialog = false
                            showCustomRecurrenceDialog = true
                        },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = isCustomSelected,
                                onClick = null,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.recurrence_custom_option),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                                if (customSubtitle != null) {
                                    Text(
                                        text = customSubtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                OutlinedButton(
                    onClick = { showRecurrenceDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.close))
                }
            },
        )
    }

    if (showCustomRecurrenceDialog) {
        val seedRrule = draft.preserveCustomRrule ?: draft.recurrence.rrule
        CustomRecurrenceDialog(
            initialRrule = seedRrule,
            anchorDate = draft.startDate,
            onDismiss = { showCustomRecurrenceDialog = false },
            onConfirm = { rrule ->
                val matched = RecurrenceOption.fromRrule(rrule)
                val updated = if (matched != RecurrenceOption.NONE) {
                    draft.copy(recurrence = matched, preserveCustomRrule = null)
                } else {
                    draft.copy(recurrence = RecurrenceOption.NONE, preserveCustomRrule = rrule)
                }
                onDraftChange(updated)
                showCustomRecurrenceDialog = false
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
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = stringResource(R.string.reminder_label),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    val isNone = draft.reminderMinutes.isEmpty()
                    ExpressiveSegmentedItemSurface(
                        index = 0,
                        count = totalCount,
                        outerRadius = 20.dp,
                        innerRadius = 4.dp,
                        containerColor = MaterialTheme.colorScheme.surfaceBright,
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
                            outerRadius = 20.dp,
                            innerRadius = 4.dp,
                            containerColor = MaterialTheme.colorScheme.surfaceBright,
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
                Button(
                    onClick = { showReminderDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.ok))
                }
            },
        )
    }

    if (showDiscardDialog) {
        AlertDialog(
            onDismissRequest = { showDiscardDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = stringResource(R.string.discard_changes_title),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
            },
            text = { Text(stringResource(R.string.discard_changes_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDiscardDialog = false
                        onDismiss()
                    },
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(text = stringResource(R.string.discard))
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showDiscardDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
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
            .defaultMinSize(minHeight = 72.dp)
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CustomRecurrenceDialog(
    initialRrule: String?,
    anchorDate: LocalDate,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val context = LocalContext.current
    val locale = Locale.getDefault()
    val dateFmt = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    }
    val initialSpec = remember(initialRrule, anchorDate) {
        CustomRecurrenceSpec.fromRrule(initialRrule, anchorDate)
    }

    var freq by remember { mutableStateOf(initialSpec.freq) }
    var interval by remember { mutableIntStateOf(initialSpec.interval) }
    var selectedDays by remember { mutableStateOf(initialSpec.byDays.ifEmpty { setOf(anchorDate.dayOfWeek) }) }
    var endMode by remember { mutableStateOf(initialSpec.endMode) }
    var count by remember { mutableIntStateOf(initialSpec.count) }
    var untilDate by remember { mutableStateOf(initialSpec.untilDate) }
    var showUntilDatePicker by remember { mutableStateOf(false) }

    val currentSpec = CustomRecurrenceSpec(
        freq = freq,
        interval = interval,
        byDays = if (freq == CustomRecurrenceFreq.WEEKLY) selectedDays else emptySet(),
        endMode = endMode,
        count = count,
        untilDate = untilDate,
    )
    val previewRrule = currentSpec.toRrule()
    val previewSummary = formatRruleSummary(context, previewRrule)
        ?: stringResource(R.string.recurrence_custom)

    val dayPills = remember {
        listOf(
            DayOfWeek.MONDAY to R.string.weekday_pill_mon,
            DayOfWeek.TUESDAY to R.string.weekday_pill_tue,
            DayOfWeek.WEDNESDAY to R.string.weekday_pill_wed,
            DayOfWeek.THURSDAY to R.string.weekday_pill_thu,
            DayOfWeek.FRIDAY to R.string.weekday_pill_fri,
            DayOfWeek.SATURDAY to R.string.weekday_pill_sat,
            DayOfWeek.SUNDAY to R.string.weekday_pill_sun,
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = stringResource(R.string.recurrence_custom_title),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Live summary preview pill
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = previewSummary,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    )
                }

                // Frequency selector (2x2 MD3E pills)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CustomRecurrenceFreq.entries.chunked(2).forEach { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            pair.forEach { option ->
                                val isSelected = freq == option
                                ExpressivePressSurface(
                                    onClick = { freq = option },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceBright
                                    },
                                    contentColor = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    border = if (isSelected) {
                                        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                                    } else {
                                        null
                                    },
                                    pressedScale = 0.95f,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp),
                                ) {
                                    Text(
                                        text = stringResource(option.labelRes),
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 8.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Interval stepper (1..30)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceBright,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(R.string.recurrence_interval_label),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            ExpressiveIconButton(
                                onClick = { if (interval > 1) interval-- },
                                enabled = interval > 1,
                                size = 34.dp,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Remove,
                                    contentDescription = stringResource(R.string.recurrence_decrease),
                                    tint = if (interval > 1) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Text(
                                text = "$interval ${stringResource(freq.unitRes)}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.widthIn(min = 52.dp),
                            )
                            ExpressiveIconButton(
                                onClick = { if (interval < 30) interval++ },
                                enabled = interval < 30,
                                size = 34.dp,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Add,
                                    contentDescription = stringResource(R.string.recurrence_increase),
                                    tint = if (interval < 30) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                    },
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }

                // Multi-weekday selector when WEEKLY
                androidx.compose.animation.AnimatedVisibility(
                    visible = freq == CustomRecurrenceFreq.WEEKLY,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = stringResource(R.string.recurrence_repeat_on),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            dayPills.forEach { (dow, labelRes) ->
                                val picked = dow in selectedDays
                                ExpressivePressSurface(
                                    onClick = {
                                        selectedDays = if (picked) {
                                            if (selectedDays.size > 1) selectedDays - dow else selectedDays
                                        } else {
                                            selectedDays + dow
                                        }
                                    },
                                    shape = CircleShape,
                                    color = if (picked) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.surfaceBright
                                    },
                                    contentColor = if (picked) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    pressedScale = 0.90f,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(36.dp),
                                ) {
                                    Text(
                                        text = stringResource(labelRes),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = if (picked) FontWeight.Bold else FontWeight.Medium,
                                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                                        ),
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }

                // End condition segmented group
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    Text(
                        text = stringResource(R.string.recurrence_ends_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 4.dp),
                    )

                    // 1. Never
                    ExpressiveSegmentedItemSurface(
                        index = 0,
                        count = 3,
                        outerRadius = 20.dp,
                        innerRadius = 4.dp,
                        containerColor = MaterialTheme.colorScheme.surfaceBright,
                        onClick = { endMode = CustomRecurrenceEndMode.NEVER },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = endMode == CustomRecurrenceEndMode.NEVER,
                                onClick = null,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.recurrence_end_never),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    // 2. Count (1..99)
                    ExpressiveSegmentedItemSurface(
                        index = 1,
                        count = 3,
                        outerRadius = 20.dp,
                        innerRadius = 4.dp,
                        containerColor = MaterialTheme.colorScheme.surfaceBright,
                        onClick = { endMode = CustomRecurrenceEndMode.COUNT },
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = endMode == CustomRecurrenceEndMode.COUNT,
                                    onClick = null,
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.recurrence_end_count),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            androidx.compose.animation.AnimatedVisibility(
                                visible = endMode == CustomRecurrenceEndMode.COUNT,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp, start = 32.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    ExpressiveIconButton(
                                        onClick = { if (count > 1) count-- },
                                        enabled = count > 1,
                                        size = 32.dp,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Remove,
                                            contentDescription = stringResource(R.string.recurrence_decrease),
                                            tint = if (count > 1) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                            },
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Text(
                                        text = "$count ${stringResource(R.string.recurrence_count_unit)}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                    ExpressiveIconButton(
                                        onClick = { if (count < 99) count++ },
                                        enabled = count < 99,
                                        size = 32.dp,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = stringResource(R.string.recurrence_increase),
                                            tint = if (count < 99) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                            },
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 3. Until date
                    ExpressiveSegmentedItemSurface(
                        index = 2,
                        count = 3,
                        outerRadius = 20.dp,
                        innerRadius = 4.dp,
                        containerColor = MaterialTheme.colorScheme.surfaceBright,
                        onClick = {
                            endMode = CustomRecurrenceEndMode.UNTIL
                            showUntilDatePicker = true
                        },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = endMode == CustomRecurrenceEndMode.UNTIL,
                                onClick = null,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.recurrence_end_until),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (endMode == CustomRecurrenceEndMode.UNTIL) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                            ) {
                                Text(
                                    text = untilDate.format(dateFmt),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (endMode == CustomRecurrenceEndMode.UNTIL) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(previewRrule) },
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.ok))
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDismiss,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.cancel))
            }
        },
    )

    if (showUntilDatePicker) {
        val initialUtc = untilDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val pickerState = rememberDatePickerState(initialSelectedDateMillis = initialUtc)
        DatePickerDialog(
            onDismissRequest = { showUntilDatePicker = false },
            confirmButton = {
                Button(
                    shapes = ButtonDefaults.shapes(),
                    onClick = {
                        pickerState.selectedDateMillis?.let { ms ->
                            val picked = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                            untilDate = if (picked.isBefore(anchorDate)) anchorDate else picked
                        }
                        showUntilDatePicker = false
                    },
                ) {
                    Text(stringResource(R.string.ok))
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showUntilDatePicker = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        ) {
            DatePicker(state = pickerState)
        }
    }
}

