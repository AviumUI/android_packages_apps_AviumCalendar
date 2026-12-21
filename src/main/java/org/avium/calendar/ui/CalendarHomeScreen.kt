/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.ui

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.avium.calendar.CalendarUiState
import org.avium.calendar.R
import org.avium.calendar.data.CalendarViewMode
import org.avium.calendar.data.DateTimeFormatting
import org.avium.calendar.data.EventInstance
import org.avium.calendar.ui.theme.eventContainerAndContentColors
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarHomeScreen(
    uiState: CalendarUiState,
    onSelectViewMode: (CalendarViewMode) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onVisibleMonthChanged: (YearMonth) -> Unit,
    onJumpToToday: () -> Unit,
    onStepPeriod: (Long) -> Unit,
    onSetSearchOpen: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onEventClick: (EventInstance) -> Unit,
    onCreateEvent: (LocalDate, Int?) -> Unit,
    onOpenCalendarManager: () -> Unit,
    onSnackbarConsumed: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onSnackbarConsumed()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            if (uiState.isSearchOpen) {
                SearchTopBar(
                    query = uiState.searchQuery,
                    onQueryChange = onSearchQueryChange,
                    onClose = { onSetSearchOpen(false) },
                )
            } else {
                CalendarHeaderBar(
                    uiState = uiState,
                    onStepPeriod = onStepPeriod,
                    onJumpToToday = onJumpToToday,
                    onOpenSearch = { onSetSearchOpen(true) },
                    onOpenCalendarManager = onOpenCalendarManager,
                    onSelectViewMode = onSelectViewMode,
                )
            }
        },
        floatingActionButton = {
            if (!uiState.isSearchOpen) {
                FloatingActionButton(
                    onClick = { onCreateEvent(uiState.selectedDate, null) },
                    shape = RoundedCornerShape(20.dp),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = stringResource(R.string.new_event),
                        modifier = Modifier.size(26.dp),
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (uiState.isSearchOpen) {
                SearchResultsList(
                    query = uiState.searchQuery,
                    results = uiState.searchResults,
                    onEventClick = onEventClick,
                )
            } else {
                AnimatedContent(
                    targetState = uiState.viewMode,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "calendar_view_mode",
                ) { mode ->
                    when (mode) {
                        CalendarViewMode.MONTH -> MonthView(
                            visibleMonth = uiState.visibleMonth,
                            selectedDate = uiState.selectedDate,
                            today = uiState.today,
                            instances = uiState.instances,
                            onSelectDate = onSelectDate,
                            onVisibleMonthChanged = onVisibleMonthChanged,
                            onEventClick = onEventClick,
                            onAddEventForDate = { onCreateEvent(it, null) },
                        )
                        CalendarViewMode.WEEK -> WeekView(
                            selectedDate = uiState.selectedDate,
                            today = uiState.today,
                            instances = uiState.instances,
                            onSelectDate = onSelectDate,
                            onMoreAllDayClick = { date ->
                                onSelectDate(date)
                                onSelectViewMode(CalendarViewMode.DAY)
                            },
                            onEventClick = onEventClick,
                            onEmptySlotClick = { date, hour -> onCreateEvent(date, hour) },
                        )
                        CalendarViewMode.DAY -> DayView(
                            selectedDate = uiState.selectedDate,
                            today = uiState.today,
                            instances = uiState.instances,
                            onEventClick = onEventClick,
                            onEmptySlotClick = { date, hour -> onCreateEvent(date, hour) },
                        )
                        CalendarViewMode.SCHEDULE -> ScheduleView(
                            selectedDate = uiState.selectedDate,
                            today = uiState.today,
                            instances = uiState.instances,
                            onEventClick = onEventClick,
                            onAddEvent = { onCreateEvent(uiState.selectedDate, null) },
                        )
                    }
                }
            }

            if (uiState.isLoading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .height(2.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalendarHeaderBar(
    uiState: CalendarUiState,
    onStepPeriod: (Long) -> Unit,
    onJumpToToday: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenCalendarManager: () -> Unit,
    onSelectViewMode: (CalendarViewMode) -> Unit,
) {
    val today = uiState.today
    val locale = Locale.getDefault()
    val titleFormatter = remember(locale) {
        val pattern = DateFormat.getBestDateTimePattern(locale, "yMMMM")
        DateTimeFormatter.ofPattern(pattern, locale)
    }
    val headerTitle = remember(uiState.visibleMonth, uiState.selectedDate, uiState.viewMode, titleFormatter) {
        val ym = when (uiState.viewMode) {
            CalendarViewMode.MONTH -> uiState.visibleMonth
            else -> YearMonth.from(uiState.selectedDate)
        }
        ym.format(titleFormatter).replaceFirstChar { it.titlecase(locale) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = headerTitle,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (uiState.viewMode != CalendarViewMode.SCHEDULE) {
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(
                        onClick = { onStepPeriod(-1L) },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronLeft,
                            contentDescription = stringResource(R.string.previous_period),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    IconButton(
                        onClick = { onStepPeriod(1L) },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = stringResource(R.string.next_period),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // Expressive Today date badge button
            Surface(
                onClick = onJumpToToday,
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = today.dayOfMonth.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            IconButton(onClick = onOpenSearch) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = stringResource(R.string.search),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            IconButton(onClick = onOpenCalendarManager) {
                Icon(
                    imageVector = Icons.Rounded.Layers,
                    contentDescription = stringResource(R.string.calendars),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        val modes = listOf(
            CalendarViewMode.MONTH to R.string.view_month,
            CalendarViewMode.WEEK to R.string.view_week,
            CalendarViewMode.DAY to R.string.view_day,
            CalendarViewMode.SCHEDULE to R.string.view_schedule,
        )
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier.fillMaxWidth(),
        ) {
            modes.forEachIndexed { index, (mode, labelRes) ->
                SegmentedButton(
                    selected = uiState.viewMode == mode,
                    onClick = { onSelectViewMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                    icon = {},
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchTopBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.back),
            )
        }
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier.weight(1f),
            placeholder = {
                Text(
                    text = stringResource(R.string.search_events_hint),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(24.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
            ),
            trailingIcon = {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.clear_search),
                        )
                    }
                }
            },
        )
    }
}

@Composable
private fun SearchResultsList(
    query: String,
    results: List<EventInstance>,
    onEventClick: (EventInstance) -> Unit,
) {
    val locale = Locale.getDefault()
    val dateFmt = remember(locale) {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    }
    if (query.isBlank()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.search_prompt),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    if (results.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.no_search_results),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(results, key = { "${it.eventId}_${it.startMillis}" }) { event ->
            EventAgendaCard(
                event = event,
                datePrefix = event.startDate().format(dateFmt),
                onClick = { onEventClick(event) },
            )
        }
    }
}

@Composable
fun EventAgendaCard(
    event: EventInstance,
    datePrefix: String? = null,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val is24Hour = DateFormat.is24HourFormat(context)
    val accent = Color(event.displayColor or 0xFF000000.toInt())
    val (containerColor, contentColor) = eventContainerAndContentColors(event.displayColor)
    val timeLabel = DateTimeFormatting.formatEventTimeRange(
        context = context,
        startMillis = event.startMillis,
        endMillis = event.endMillis,
        allDay = event.allDay,
        is24Hour = is24Hour,
    )
    val subtitle = if (datePrefix != null) "$datePrefix · $timeLabel" else timeLabel

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        color = containerColor,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(38.dp)
                    .clip(CircleShape)
                    .background(accent),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = event.title.ifBlank { stringResource(R.string.untitled_event) },
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = contentColor.copy(alpha = 0.80f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!event.rrule.isNullOrBlank()) {
                        Icon(
                            imageVector = Icons.Rounded.Repeat,
                            contentDescription = null,
                            tint = contentColor.copy(alpha = 0.72f),
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    if (event.hasAlarm) {
                        Icon(
                            imageVector = Icons.Rounded.Notifications,
                            contentDescription = null,
                            tint = contentColor.copy(alpha = 0.72f),
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
                if (event.location.isNotBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = contentColor.copy(alpha = 0.70f),
                            modifier = Modifier.size(13.dp),
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = event.location,
                            style = MaterialTheme.typography.bodySmall,
                            color = contentColor.copy(alpha = 0.74f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
