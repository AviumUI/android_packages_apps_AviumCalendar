/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.ui

import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.avium.calendar.R
import org.avium.calendar.data.DateTimeFormatting
import org.avium.calendar.data.EventInstance
import org.avium.calendar.ui.theme.eventContainerAndContentColors
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

private val HOUR_HEIGHT = 64.dp
private val TIME_GUTTER_WIDTH = 54.dp

@Composable
fun WeekView(
    selectedDate: LocalDate,
    today: LocalDate,
    instances: List<EventInstance>,
    onSelectDate: (LocalDate) -> Unit,
    onMoreAllDayClick: (LocalDate) -> Unit,
    onEventClick: (EventInstance) -> Unit,
    onEmptySlotClick: (LocalDate, Int) -> Unit,
) {
    val locale = Locale.getDefault()
    val firstDayOfWeek = remember(locale) { WeekFields.of(locale).firstDayOfWeek }
    val weekDates = remember(selectedDate, firstDayOfWeek) {
        val offset = ((selectedDate.dayOfWeek.value - firstDayOfWeek.value) + 7) % 7
        val start = selectedDate.minusDays(offset.toLong())
        (0..6).map { start.plusDays(it.toLong()) }
    }

    val allDayByDate = remember(instances, weekDates) {
        weekDates.associateWith { date ->
            instances.filter { it.allDay && it.occursOn(date) }
        }
    }
    val hasAnyAllDay = remember(allDayByDate) { allDayByDate.values.any { it.isNotEmpty() } }

    Column(modifier = Modifier.fillMaxSize()) {
        // 7-day strip header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = TIME_GUTTER_WIDTH, end = 8.dp, top = 6.dp, bottom = 6.dp),
        ) {
            weekDates.forEach { date ->
                val isToday = date == today
                val isSelected = date == selectedDate
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectDate(date) }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isToday -> MaterialTheme.colorScheme.primary
                                    isSelected -> MaterialTheme.colorScheme.primaryContainer
                                    else -> Color.Transparent
                                },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = date.dayOfMonth.toString(),
                            style = MaterialTheme.typography.labelLarge,
                            color = when {
                                isToday -> MaterialTheme.colorScheme.onPrimary
                                isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                                else -> MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }
            }
        }

        if (hasAnyAllDay) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = TIME_GUTTER_WIDTH, end = 8.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                weekDates.forEach { date ->
                    val dayAllDay = allDayByDate[date].orEmpty()
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        dayAllDay.take(2).forEach { ev ->
                            val (bg, fg) = eventContainerAndContentColors(ev.displayColor)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(bg)
                                    .clickable { onEventClick(ev) }
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = ev.title.ifBlank { stringResource(R.string.untitled_event) },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = fg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (dayAllDay.size > 2) {
                            Text(
                                text = stringResource(R.string.more_events, dayAllDay.size - 2),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onMoreAllDayClick(date) }
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        MultiDayTimelineGrid(
            dates = weekDates,
            today = today,
            instances = instances,
            compact = true,
            onEventClick = onEventClick,
            onEmptySlotClick = onEmptySlotClick,
        )
    }
}

@Composable
fun DayView(
    selectedDate: LocalDate,
    today: LocalDate,
    instances: List<EventInstance>,
    onEventClick: (EventInstance) -> Unit,
    onEmptySlotClick: (LocalDate, Int) -> Unit,
) {
    val locale = Locale.getDefault()
    val dayFmt = remember(locale) {
        val pattern = DateFormat.getBestDateTimePattern(locale, "EEEEMMMMd")
        DateTimeFormatter.ofPattern(pattern, locale)
    }
    val allDayEvents = remember(instances, selectedDate) {
        instances.filter { it.allDay && it.occursOn(selectedDate) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // Expressive Day header pill
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = selectedDate.format(dayFmt)
                            .replaceFirstChar { it.titlecase(Locale.getDefault()) },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (selectedDate == today) {
                        Text(
                            text = stringResource(R.string.today),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(
                            if (selectedDate == today) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = selectedDate.dayOfMonth.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (selectedDate == today) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                    )
                }
            }
        }

        if (allDayEvents.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                allDayEvents.forEach { ev ->
                    val accent = Color(ev.displayColor or 0xFF000000.toInt())
                    val (bg, fg) = eventContainerAndContentColors(ev.displayColor)
                    Surface(
                        onClick = { onEventClick(ev) },
                        shape = RoundedCornerShape(12.dp),
                        color = bg,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(accent),
                            )
                            Text(
                                text = ev.title.ifBlank { stringResource(R.string.untitled_event) },
                                style = MaterialTheme.typography.labelLarge,
                                color = fg,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

        MultiDayTimelineGrid(
            dates = listOf(selectedDate),
            today = today,
            instances = instances,
            compact = false,
            onEventClick = onEventClick,
            onEmptySlotClick = onEmptySlotClick,
        )
    }
}

private data class PositionedEvent(
    val event: EventInstance,
    val startMinutes: Int,
    val endMinutes: Int,
    val column: Int,
    val totalColumns: Int,
)

private fun layoutTimedEventsForDay(
    date: LocalDate,
    instances: List<EventInstance>,
): List<PositionedEvent> {
    val zone = ZoneId.systemDefault()
    val dayStartMillis = date.atStartOfDay(zone).toInstant().toEpochMilli()
    val dayEndMillis = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    data class RawSpan(val event: EventInstance, val startMin: Int, val endMin: Int)

    val spans = instances
        .filter { !it.allDay && it.endMillis > dayStartMillis && it.startMillis < dayEndMillis }
        .map { ev ->
            val clampedStart = ev.startMillis.coerceAtLeast(dayStartMillis)
            val clampedEnd = ev.endMillis.coerceAtMost(dayEndMillis)
            val startMin = if (clampedStart <= dayStartMillis) {
                0
            } else {
                val lt = Instant.ofEpochMilli(clampedStart).atZone(zone).toLocalTime()
                (lt.hour * 60 + lt.minute).coerceIn(0, 1435)
            }
            val rawEndMin = if (clampedEnd >= dayEndMillis) {
                1440
            } else {
                val lt = Instant.ofEpochMilli(clampedEnd).atZone(zone).toLocalTime()
                lt.hour * 60 + lt.minute
            }
            val endMin = rawEndMin
                .coerceAtLeast(startMin + 25)
                .coerceAtMost(1440)
            RawSpan(ev, startMin, endMin)
        }
        .sortedWith(compareBy<RawSpan> { it.startMin }.thenByDescending { it.endMin })

    val positioned = mutableListOf<PositionedEvent>()
    var idx = 0
    while (idx < spans.size) {
        val cluster = mutableListOf(spans[idx])
        var clusterEnd = spans[idx].endMin
        idx++
        while (idx < spans.size && spans[idx].startMin < clusterEnd) {
            cluster.add(spans[idx])
            if (spans[idx].endMin > clusterEnd) clusterEnd = spans[idx].endMin
            idx++
        }

        val columnEndTimes = mutableListOf<Int>()
        val assignments = mutableListOf<Pair<RawSpan, Int>>()
        for (span in cluster) {
            var assigned = -1
            for (c in columnEndTimes.indices) {
                if (columnEndTimes[c] <= span.startMin) {
                    assigned = c
                    columnEndTimes[c] = span.endMin
                    break
                }
            }
            if (assigned == -1) {
                assigned = columnEndTimes.size
                columnEndTimes.add(span.endMin)
            }
            assignments.add(span to assigned)
        }
        val totalCols = columnEndTimes.size.coerceAtLeast(1)
        for ((span, col) in assignments) {
            positioned.add(
                PositionedEvent(
                    event = span.event,
                    startMinutes = span.startMin,
                    endMinutes = span.endMin,
                    column = col,
                    totalColumns = totalCols,
                ),
            )
        }
    }
    return positioned
}

@Composable
private fun MultiDayTimelineGrid(
    dates: List<LocalDate>,
    today: LocalDate,
    instances: List<EventInstance>,
    compact: Boolean,
    onEventClick: (EventInstance) -> Unit,
    onEmptySlotClick: (LocalDate, Int) -> Unit,
) {
    val context = LocalContext.current
    val is24Hour = DateFormat.is24HourFormat(context)
    val density = LocalDensity.current
    val scrollState = rememberScrollState()

    // Scroll to roughly 1 hour before current time (or 07:00)
    LaunchedEffect(Unit) {
        val initialHour = (LocalTime.now().hour - 1).coerceIn(6, 18)
        val px = with(density) { (HOUR_HEIGHT * initialHour).roundToPx() }
        scrollState.scrollTo(px)
    }

    var nowTime by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            val current = LocalTime.now()
            nowTime = current
            val msToNextMinute = (60 - current.second) * 1_000L - (current.nano / 1_000_000L)
            delay(msToNextMinute.coerceIn(1_000L, 60_000L))
        }
    }

    val totalHeight = HOUR_HEIGHT * 24
    val nowOffsetDp = HOUR_HEIGHT * ((nowTime.hour * 60 + nowTime.minute) / 60f)

    val positionedByDay = remember(dates, instances) {
        dates.map { date -> layoutTimedEventsForDay(date, instances) }
    }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(bottom = 84.dp),
    ) {
        // Hour gutter
        Column(modifier = Modifier.width(TIME_GUTTER_WIDTH)) {
            for (hour in 0 until 24) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(HOUR_HEIGHT)
                        .padding(end = 8.dp),
                    contentAlignment = Alignment.TopEnd,
                ) {
                    if (hour > 0) {
                        Text(
                            text = DateTimeFormatting.formatHourLabel(hour, is24Hour),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.End,
                            modifier = Modifier.offset(y = (-7).dp),
                        )
                    }
                }
            }
        }

        // Day columns
        Row(
            modifier = Modifier
                .weight(1f)
                .height(totalHeight)
                .padding(end = 8.dp),
        ) {
            dates.forEachIndexed { dayIndex, date ->
                val dayEvents = positionedByDay[dayIndex]
                val isToday = date == today

                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    val colWidth = maxWidth

                    // Background hour slots (tappable to create event)
                    Column(modifier = Modifier.fillMaxSize()) {
                        for (hour in 0 until 24) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(HOUR_HEIGHT)
                                    .clickable { onEmptySlotClick(date, hour) },
                            ) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                )
                            }
                        }
                    }

                    // Positioned events
                    dayEvents.forEach { pos ->
                        val heightDp = (HOUR_HEIGHT * ((pos.endMinutes - pos.startMinutes) / 60f))
                            .coerceAtLeast(24.dp)
                        val topDp = (HOUR_HEIGHT * (pos.startMinutes / 60f))
                            .coerceAtMost((totalHeight - heightDp).coerceAtLeast(0.dp))
                        val slotWidth = colWidth / pos.totalColumns
                        val leftDp = slotWidth * pos.column
                        val accent = Color(pos.event.displayColor or 0xFF000000.toInt())
                        val (bg, fg) = eventContainerAndContentColors(pos.event.displayColor)

                        Surface(
                            modifier = Modifier
                                .offset(x = leftDp + 1.dp, y = topDp + 1.dp)
                                .width((slotWidth - 2.dp).coerceAtLeast(16.dp))
                                .height((heightDp - 2.dp).coerceAtLeast(20.dp))
                                .clip(RoundedCornerShape(if (compact) 8.dp else 14.dp))
                                .clickable { onEventClick(pos.event) },
                            shape = RoundedCornerShape(if (compact) 8.dp else 14.dp),
                            color = bg,
                        ) {
                            Row(modifier = Modifier.fillMaxSize()) {
                                Box(
                                    modifier = Modifier
                                        .width(if (compact) 3.dp else 4.dp)
                                        .fillMaxHeight()
                                        .background(accent),
                                )
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(
                                            horizontal = if (compact) 4.dp else 10.dp,
                                            vertical = if (compact) 2.dp else 6.dp,
                                        ),
                                ) {
                                    Text(
                                        text = pos.event.title.ifBlank { stringResource(R.string.untitled_event) },
                                        style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = fg,
                                        maxLines = if (heightDp > 48.dp) 2 else 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (!compact && heightDp >= 44.dp) {
                                        val timeText = DateTimeFormatting.formatEventTimeRange(
                                            context = context,
                                            startMillis = pos.event.startMillis,
                                            endMillis = pos.event.endMillis,
                                            allDay = false,
                                            is24Hour = is24Hour,
                                        )
                                        Text(
                                            text = if (pos.event.location.isNotBlank()) {
                                                "$timeText · ${pos.event.location}"
                                            } else {
                                                timeText
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = fg.copy(alpha = 0.78f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Live current-time indicator line
                    if (isToday) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .offset(y = nowOffsetDp - 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(2.dp)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                        }
                    }
                }
            }
        }
    }
}
