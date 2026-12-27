/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DateRange
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.ViewWeek
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.avium.calendar.R
import org.avium.calendar.data.CalendarAccount
import org.avium.calendar.data.ChinaHolidayHelper
import org.avium.calendar.data.FirstDayOfWeekPref
import org.avium.calendar.data.LOCAL_CALENDAR_COLORS
import org.avium.calendar.data.ReminderOption
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CalendarManagerSheet(
    calendars: List<CalendarAccount>,
    onDismiss: () -> Unit,
    onToggleCalendar: (CalendarAccount, Boolean) -> Unit,
    onCreateLocalCalendar: (String, Int) -> Unit,
    onUpdateLocalCalendar: (CalendarAccount, String, Int) -> Unit,
    onDeleteLocalCalendar: (CalendarAccount) -> Unit,
) {
    val metrics = rememberCalendarAdaptiveMetrics()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingCalendar by remember { mutableStateOf<CalendarAccount?>(null) }

    val localCalendars = remember(calendars) { calendars.filter { it.isLocal } }
    val syncedCalendars = remember(calendars) { calendars.filterNot { it.isLocal } }
    val writableCount = remember(calendars) { calendars.count { it.canWrite } }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(
                        horizontal = if (metrics.isCompactWidth) 16.dp else 20.dp,
                        vertical = 8.dp,
                    ),
            ) {
                Text(
                    text = stringResource(R.string.manage_calendars),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )

                if (localCalendars.isNotEmpty()) {
                    ExpressiveSectionHeader(
                        title = stringResource(R.string.local_calendars_section),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        localCalendars.forEachIndexed { index, cal ->
                            CalendarToggleRow(
                                index = index,
                                count = localCalendars.size,
                                calendar = cal,
                                subtitle = stringResource(R.string.local_account_subtitle),
                                onToggle = { onToggleCalendar(cal, it) },
                                onEditClick = { editingCalendar = cal },
                            )
                        }
                    }
                }

                if (syncedCalendars.isNotEmpty()) {
                    ExpressiveSectionHeader(
                        title = stringResource(R.string.synced_calendars_section),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                        syncedCalendars.forEachIndexed { index, cal ->
                            CalendarToggleRow(
                                index = index,
                                count = syncedCalendars.size,
                                calendar = cal,
                                subtitle = cal.accountName,
                                onToggle = { onToggleCalendar(cal, it) },
                                onEditClick = null,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                FilledTonalButton(
                    onClick = { showCreateDialog = true },
                    shapes = ButtonDefaults.shapes(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.new_local_calendar),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showCreateDialog) {
        LocalCalendarEditorDialog(
            titleRes = R.string.new_local_calendar,
            confirmRes = R.string.create,
            initialName = "",
            initialColor = LOCAL_CALENDAR_COLORS.first(),
            canDelete = false,
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, color ->
                showCreateDialog = false
                onCreateLocalCalendar(name, color)
            },
            onDelete = null,
        )
    }

    val targetEdit = editingCalendar
    if (targetEdit != null) {
        LocalCalendarEditorDialog(
            titleRes = R.string.edit_local_calendar,
            confirmRes = R.string.save,
            initialName = targetEdit.displayName,
            initialColor = targetEdit.color,
            canDelete = writableCount > 1,
            onDismiss = { editingCalendar = null },
            onConfirm = { name, color ->
                editingCalendar = null
                onUpdateLocalCalendar(targetEdit, name, color)
            },
            onDelete = {
                editingCalendar = null
                onDeleteLocalCalendar(targetEdit)
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CalendarSettingsSheet(
    firstDayPref: FirstDayOfWeekPref,
    showLunar: Boolean,
    showChinaHolidays: Boolean,
    autoSyncChinaHolidays: Boolean,
    showWeekNumbers: Boolean,
    isSyncingChinaHolidays: Boolean,
    chinaHolidaysLastSyncMs: Long,
    chinaHolidaysRevision: Int,
    defaultReminderMinutes: Int?,
    onDismiss: () -> Unit,
    onFirstDayPrefChange: (FirstDayOfWeekPref) -> Unit,
    onShowLunarChange: (Boolean) -> Unit,
    onShowChinaHolidaysChange: (Boolean) -> Unit,
    onAutoSyncChinaHolidaysChange: (Boolean) -> Unit,
    onSyncChinaHolidaysNow: () -> Unit,
    onShowWeekNumbersChange: (Boolean) -> Unit,
    onDefaultReminderChange: (Int?) -> Unit,
) {
    val metrics = rememberCalendarAdaptiveMetrics()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showDefaultReminderDialog by remember { mutableStateOf(false) }
    val coveredYears = remember(chinaHolidaysRevision) { ChinaHolidayHelper.getCoveredYears() }
    val yearsSpan = remember(coveredYears) {
        if (coveredYears.size >= 2) {
            "${coveredYears.first()}\u2013${coveredYears.last()}"
        } else {
            coveredYears.firstOrNull()?.toString() ?: "2025\u20132027"
        }
    }
    val lastSyncFormatted = remember(chinaHolidaysLastSyncMs) {
        if (chinaHolidaysLastSyncMs > 0L) {
            val fmt = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
                .withLocale(Locale.getDefault())
            Instant.ofEpochMilli(chinaHolidaysLastSyncMs)
                .atZone(ZoneId.systemDefault())
                .format(fmt)
        } else {
            null
        }
    }
    val holidayGroupCount = if (showChinaHolidays) 3 else 1

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(
                        horizontal = if (metrics.isCompactWidth) 16.dp else 20.dp,
                        vertical = 8.dp,
                    ),
            ) {
                Text(
                    text = stringResource(R.string.calendar_settings),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )

                // Group 1: Display
                ExpressiveSectionHeader(
                    title = stringResource(R.string.settings_section_display),
                )
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    // 1. First day of week (official MD3E Connected ToggleButton group)
                    ExpressiveSegmentedItemSurface(
                        index = 0,
                        count = 3,
                        outerRadius = 20.dp,
                        innerRadius = 4.dp,
                        onClick = null,
                        containerColor = MaterialTheme.colorScheme.surfaceBright,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 72.dp)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.DateRange,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Text(
                                    text = stringResource(R.string.first_day_of_week),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                            val weekStartOptions = FirstDayOfWeekPref.entries
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                weekStartOptions.forEachIndexed { idx, option ->
                                    val checked = option == firstDayPref
                                    val shapes = when (idx) {
                                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                                        weekStartOptions.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                                    }
                                    FilledTonalToggleButton(
                                        checked = checked,
                                        onCheckedChange = {
                                            if (!checked) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onFirstDayPrefChange(option)
                                            }
                                        },
                                        shapes = shapes,
                                        colors = ToggleButtonDefaults.filledTonalToggleButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        ),
                                        contentPadding = PaddingValues(
                                            horizontal = if (metrics.isCompactWidth) 4.dp else 8.dp,
                                            vertical = 0.dp,
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(38.dp),
                                    ) {
                                        Text(
                                            text = stringResource(option.labelRes),
                                            style = if (checked) {
                                                MaterialTheme.typography.labelLargeEmphasized
                                            } else {
                                                MaterialTheme.typography.labelMedium
                                            },
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 2. Show ISO week numbers
                    ExpressiveSegmentedItemSurface(
                        index = 1,
                        count = 3,
                        outerRadius = 20.dp,
                        innerRadius = 4.dp,
                        onClick = { onShowWeekNumbersChange(!showWeekNumbers) },
                        containerColor = MaterialTheme.colorScheme.surfaceBright,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 72.dp)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ViewWeek,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.show_week_numbers),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.show_week_numbers_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            ExpressiveSwitch(
                                checked = showWeekNumbers,
                                onCheckedChange = null,
                            )
                        }
                    }

                    // 3. Show Chinese lunar calendar
                    ExpressiveSegmentedItemSurface(
                        index = 2,
                        count = 3,
                        outerRadius = 20.dp,
                        innerRadius = 4.dp,
                        onClick = { onShowLunarChange(!showLunar) },
                        containerColor = MaterialTheme.colorScheme.surfaceBright,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 72.dp)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarMonth,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.show_lunar_calendar),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.show_lunar_calendar_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            ExpressiveSwitch(
                                checked = showLunar,
                                onCheckedChange = null,
                            )
                        }
                    }
                }

                // Group 2: Holidays
                ExpressiveSectionHeader(
                    title = stringResource(R.string.settings_section_holidays),
                )
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    // Show Chinese statutory holidays
                    ExpressiveSegmentedItemSurface(
                        index = 0,
                        count = holidayGroupCount,
                        outerRadius = 20.dp,
                        innerRadius = 4.dp,
                        onClick = { onShowChinaHolidaysChange(!showChinaHolidays) },
                        containerColor = MaterialTheme.colorScheme.surfaceBright,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 72.dp)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.EventAvailable,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.show_china_holidays),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = stringResource(R.string.show_china_holidays_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            ExpressiveSwitch(
                                checked = showChinaHolidays,
                                onCheckedChange = null,
                            )
                        }
                    }

                    if (showChinaHolidays) {
                        // Auto-update holidays online
                        ExpressiveSegmentedItemSurface(
                            index = 1,
                            count = holidayGroupCount,
                            outerRadius = 20.dp,
                            innerRadius = 4.dp,
                            onClick = { onAutoSyncChinaHolidaysChange(!autoSyncChinaHolidays) },
                            containerColor = MaterialTheme.colorScheme.surfaceBright,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 72.dp)
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.auto_sync_china_holidays),
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = stringResource(R.string.auto_sync_china_holidays_subtitle),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                ExpressiveSwitch(
                                    checked = autoSyncChinaHolidays,
                                    onCheckedChange = null,
                                )
                            }
                        }

                        // Update holiday data now
                        val syncStatusText = when {
                            isSyncingChinaHolidays -> stringResource(R.string.sync_china_holidays_syncing)
                            lastSyncFormatted != null -> stringResource(
                                R.string.sync_china_holidays_status_synced,
                                yearsSpan,
                                lastSyncFormatted,
                            )
                            else -> stringResource(R.string.sync_china_holidays_status_offline, yearsSpan)
                        }
                        ExpressiveSegmentedItemSurface(
                            index = 2,
                            count = holidayGroupCount,
                            outerRadius = 20.dp,
                            innerRadius = 4.dp,
                            enabled = !isSyncingChinaHolidays,
                            onClick = onSyncChinaHolidaysNow,
                            containerColor = MaterialTheme.colorScheme.surfaceBright,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 72.dp)
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Refresh,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.width(14.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.sync_china_holidays_now),
                                            style = MaterialTheme.typography.bodyLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            text = syncStatusText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    if (isSyncingChinaHolidays) {
                                        Spacer(modifier = Modifier.width(8.dp))
                                        LoadingIndicator(
                                            modifier = Modifier.size(28.dp),
                                        )
                                    }
                                }
                                if (isSyncingChinaHolidays) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    LinearWavyProgressIndicator(
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }

                // Group 3: Reminders
                ExpressiveSectionHeader(
                    title = stringResource(R.string.settings_section_reminders),
                )
                Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                    // Default reminder time
                    ExpressiveSegmentedItemSurface(
                        index = 0,
                        count = 1,
                        outerRadius = 20.dp,
                        innerRadius = 4.dp,
                        onClick = { showDefaultReminderDialog = true },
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
                                imageVector = Icons.Rounded.Notifications,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.default_reminder),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = ReminderOption.formatMinutes(context, defaultReminderMinutes, false),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }

    if (showDefaultReminderDialog) {
        val options = ReminderOption.entries
        AlertDialog(
            onDismissRequest = { showDefaultReminderDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = stringResource(R.string.default_reminder),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
            },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
                ) {
                    options.forEachIndexed { index, option ->
                        ExpressiveSegmentedItemSurface(
                            index = index,
                            count = options.size,
                            outerRadius = 20.dp,
                            innerRadius = 4.dp,
                            containerColor = MaterialTheme.colorScheme.surfaceBright,
                            onClick = {
                                onDefaultReminderChange(option.minutes)
                                showDefaultReminderDialog = false
                            },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = option.minutes == defaultReminderMinutes,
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
                OutlinedButton(
                    onClick = { showDefaultReminderDialog = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.close))
                }
            },
        )
    }
}

@Composable
private fun CalendarToggleRow(
    index: Int,
    count: Int,
    calendar: CalendarAccount,
    subtitle: String,
    onToggle: (Boolean) -> Unit,
    onEditClick: (() -> Unit)?,
) {
    val accent = Color(calendar.color or 0xFF000000.toInt())
    ExpressiveSegmentedItemSurface(
        index = index,
        count = count,
        outerRadius = 20.dp,
        innerRadius = 4.dp,
        onClick = { onToggle(!calendar.visible) },
        containerColor = MaterialTheme.colorScheme.surfaceBright,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 72.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(
                checked = calendar.visible,
                onCheckedChange = null,
                colors = CheckboxDefaults.colors(
                    checkedColor = accent,
                    uncheckedColor = accent,
                    checkmarkColor = Color.White,
                ),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = calendar.displayName,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (onEditClick != null) {
                ExpressiveIconButton(
                    onClick = onEditClick,
                    size = 36.dp,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.edit_local_calendar),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LocalCalendarEditorDialog(
    titleRes: Int,
    confirmRes: Int,
    initialName: String,
    initialColor: Int,
    canDelete: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (String, Int) -> Unit,
    onDelete: (() -> Unit)?,
) {
    val metrics = rememberCalendarAdaptiveMetrics()
    val swatchSize = if (metrics.isCompactWidth) 34.dp else 40.dp
    var name by remember { mutableStateOf(initialName) }
    var selectedColor by remember { mutableIntStateOf(initialColor) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.headlineSmallEmphasized,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.calendar_name_hint)) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.calendar_color_label),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // 2 rows of 4 tactile color swatches
                    LOCAL_CALENDAR_COLORS.chunked(4).forEach { rowColors ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            rowColors.forEach { colorInt ->
                                val isSelected = (colorInt and 0x00FFFFFF) == (selectedColor and 0x00FFFFFF)
                                val swatchInteraction = remember { MutableInteractionSource() }
                                val isPressed by swatchInteraction.collectIsPressedAsState()
                                val scale by animateFloatAsState(
                                    targetValue = when {
                                        isPressed -> 0.86f
                                        isSelected -> 1.10f
                                        else -> 1f
                                    },
                                    animationSpec = spring(dampingRatio = 0.54f, stiffness = 560f),
                                    label = "swatch_scale",
                                )
                                Box(
                                    modifier = Modifier
                                        .size(swatchSize)
                                        .graphicsLayer {
                                            scaleX = scale
                                            scaleY = scale
                                        }
                                        .clip(CircleShape)
                                        .background(Color(colorInt or 0xFF000000.toInt()))
                                        .then(
                                            if (isSelected) {
                                                Modifier.border(
                                                    width = 3.dp,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    shape = CircleShape,
                                                )
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .clickable(
                                            interactionSource = swatchInteraction,
                                            indication = ripple(bounded = true),
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                selectedColor = colorInt
                                            },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (onDelete != null && canDelete) {
                    OutlinedButton(
                        onClick = { showDeleteConfirm = true },
                        shapes = ButtonDefaults.shapes(),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.error,
                        ),
                        modifier = Modifier.align(Alignment.Start),
                    ) {
                        Text(text = stringResource(R.string.delete_calendar))
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, selectedColor) },
                enabled = name.isNotBlank(),
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(confirmRes))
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

    if (showDeleteConfirm && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = {
                Text(
                    text = stringResource(R.string.delete_calendar_title),
                    style = MaterialTheme.typography.headlineSmallEmphasized,
                )
            },
            text = { Text(stringResource(R.string.delete_calendar_message, initialName)) },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    },
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                ) {
                    Text(text = stringResource(R.string.delete))
                }
            },
            dismissButton = {
                OutlinedButton(
                    onClick = { showDeleteConfirm = false },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}
