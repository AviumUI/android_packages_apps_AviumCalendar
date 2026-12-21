/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.ui

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.distinctUntilChanged
import org.avium.calendar.R
import org.avium.calendar.data.EventInstance
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.math.abs

private const val MONTH_PAGER_COUNT = 1200
private const val MONTH_PAGER_ANCHOR = 600

@Composable
fun MonthView(
    visibleMonth: YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    instances: List<EventInstance>,
    onSelectDate: (LocalDate) -> Unit,
    onVisibleMonthChanged: (YearMonth) -> Unit,
    onEventClick: (EventInstance) -> Unit,
    onAddEventForDate: (LocalDate) -> Unit,
) {
    val anchorMonth = remember { YearMonth.now() }
    val locale = Locale.getDefault()
    val firstDayOfWeek = remember(locale) { WeekFields.of(locale).firstDayOfWeek }

    val initialPage = remember {
        (MONTH_PAGER_ANCHOR + ChronoUnit.MONTHS.between(anchorMonth, visibleMonth).toInt())
            .coerceIn(0, MONTH_PAGER_COUNT - 1)
    }
    val pagerState = rememberPagerState(initialPage = initialPage) { MONTH_PAGER_COUNT }
    val currentVisibleMonth by rememberUpdatedState(visibleMonth)
    val currentOnVisibleMonthChanged by rememberUpdatedState(onVisibleMonthChanged)

    LaunchedEffect(visibleMonth) {
        val targetPage = (MONTH_PAGER_ANCHOR + ChronoUnit.MONTHS.between(anchorMonth, visibleMonth).toInt())
            .coerceIn(0, MONTH_PAGER_COUNT - 1)
        if (pagerState.currentPage != targetPage) {
            if (abs(pagerState.currentPage - targetPage) > 2) {
                pagerState.scrollToPage(targetPage)
            } else {
                pagerState.animateScrollToPage(targetPage)
            }
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                val pageMonth = anchorMonth.plusMonths((page - MONTH_PAGER_ANCHOR).toLong())
                if (pageMonth != currentVisibleMonth) {
                    currentOnVisibleMonthChanged(pageMonth)
                }
            }
    }

    // Group events by LocalDate clamped to the visible/adjacent pager window so long multi-day events never clip
    val eventsByDate = remember(instances, visibleMonth) {
        val windowStart = visibleMonth.minusMonths(1).atDay(1)
        val windowEnd = visibleMonth.plusMonths(1).atEndOfMonth()
        val map = HashMap<LocalDate, MutableList<EventInstance>>()
        for (inst in instances) {
            val instStart = inst.startDate()
            val instEnd = inst.endDateInclusive()
            if (instEnd.isBefore(windowStart) || instStart.isAfter(windowEnd)) continue
            var d = if (instStart.isBefore(windowStart)) windowStart else instStart
            val clampedEnd = if (instEnd.isAfter(windowEnd)) windowEnd else instEnd
            while (!d.isAfter(clampedEnd)) {
                map.getOrPut(d) { mutableListOf() }.add(inst)
                d = d.plusDays(1)
            }
        }
        map
    }

    val selectedDayEvents = remember(eventsByDate, selectedDate) {
        eventsByDate[selectedDate].orEmpty()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Weekday header
        WeekdayHeaderRow(
            firstDayOfWeek = firstDayOfWeek,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )

        // Swipable month grid
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
        ) { page ->
            val month = anchorMonth.plusMonths((page - MONTH_PAGER_ANCHOR).toLong())
            MonthGrid(
                month = month,
                today = today,
                selectedDate = selectedDate,
                firstDayOfWeek = firstDayOfWeek,
                eventsByDate = eventsByDate,
                onSelectDate = onSelectDate,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Selected day agenda drawer surface
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            SelectedDayAgenda(
                selectedDate = selectedDate,
                today = today,
                events = selectedDayEvents,
                onEventClick = onEventClick,
                onAddEvent = { onAddEventForDate(selectedDate) },
            )
        }
    }
}

@Composable
private fun WeekdayHeaderRow(
    firstDayOfWeek: DayOfWeek,
    modifier: Modifier = Modifier,
) {
    val days = remember(firstDayOfWeek) {
        (0..6).map { firstDayOfWeek.plus(it.toLong()) }
    }
    Row(modifier = modifier) {
        days.forEach { dow ->
            val isWeekend = dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY
            Text(
                text = dow.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                style = MaterialTheme.typography.labelMedium,
                color = if (isWeekend) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    today: LocalDate,
    selectedDate: LocalDate,
    firstDayOfWeek: DayOfWeek,
    eventsByDate: Map<LocalDate, List<EventInstance>>,
    onSelectDate: (LocalDate) -> Unit,
) {
    val cells = remember(month, firstDayOfWeek) {
        val firstOfMonth = month.atDay(1)
        val leadingOffset = ((firstOfMonth.dayOfWeek.value - firstDayOfWeek.value) + 7) % 7
        val gridStart = firstOfMonth.minusDays(leadingOffset.toLong())
        (0 until 42).map { gridStart.plusDays(it.toLong()) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (row in 0 until 6) {
            Row(modifier = Modifier.fillMaxWidth()) {
                for (col in 0 until 7) {
                    val date = cells[row * 7 + col]
                    val inMonth = YearMonth.from(date) == month
                    val isToday = date == today
                    val isSelected = date == selectedDate
                    val dayEvents = eventsByDate[date].orEmpty()

                    MonthDayCell(
                        date = date,
                        inMonth = inMonth,
                        isToday = isToday,
                        isSelected = isSelected,
                        eventColors = dayEvents.map { it.displayColor }.distinct().take(3),
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectDate(date) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthDayCell(
    date: LocalDate,
    inMonth: Boolean,
    isToday: Boolean,
    isSelected: Boolean,
    eventColors: List<Int>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bgColor = when {
        isToday -> MaterialTheme.colorScheme.primary
        isSelected -> MaterialTheme.colorScheme.primaryContainer
        else -> Color.Transparent
    }
    val textColor = when {
        isToday -> MaterialTheme.colorScheme.onPrimary
        isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
        inMonth -> MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)
    }

    Column(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .then(
                    if (isToday && isSelected) {
                        Modifier
                            .border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                            .padding(3.dp)
                    } else if (isSelected) {
                        Modifier.border(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                            CircleShape,
                        )
                    } else {
                        Modifier
                    },
                )
                .clip(CircleShape)
                .background(bgColor),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Medium,
                color = textColor,
            )
        }
        Spacer(modifier = Modifier.height(3.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.height(6.dp),
        ) {
            eventColors.forEach { colorInt ->
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(
                            Color(colorInt or 0xFF000000.toInt())
                                .copy(alpha = if (inMonth) 1f else 0.45f),
                        ),
                )
            }
        }
    }
}

@Composable
private fun SelectedDayAgenda(
    selectedDate: LocalDate,
    today: LocalDate,
    events: List<EventInstance>,
    onEventClick: (EventInstance) -> Unit,
    onAddEvent: () -> Unit,
) {
    val locale = Locale.getDefault()
    val dayHeaderFmt = remember(locale) {
        val pattern = DateFormat.getBestDateTimePattern(locale, "EEEEMMMd")
        DateTimeFormatter.ofPattern(pattern, locale)
    }
    val relativeTag = when (selectedDate) {
        today -> stringResource(R.string.today)
        today.plusDays(1) -> stringResource(R.string.tomorrow)
        today.minusDays(1) -> stringResource(R.string.yesterday)
        else -> null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = selectedDate.format(dayHeaderFmt)
                        .replaceFirstChar { it.titlecase(Locale.getDefault()) },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (relativeTag != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = relativeTag,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
            if (events.isNotEmpty()) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                    Text(
                        text = events.size.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (events.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Rounded.Event,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.size(34.dp),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.no_events_day),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    FilledTonalButton(
                        onClick = onAddEvent,
                        shape = RoundedCornerShape(16.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(text = stringResource(R.string.add_event))
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(events, key = { "${it.instanceId}_${it.startMillis}" }) { event ->
                    EventAgendaCard(
                        event = event,
                        onClick = { onEventClick(event) },
                    )
                }
            }
        }
    }
}
