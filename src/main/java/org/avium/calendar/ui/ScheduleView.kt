/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.ui

import android.text.format.DateFormat
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.avium.calendar.R
import org.avium.calendar.data.EventInstance
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

private sealed interface ScheduleRow {
    data class MonthDivider(val month: YearMonth) : ScheduleRow
    data class DayGroup(val date: LocalDate, val events: List<EventInstance>) : ScheduleRow
}

@Composable
fun ScheduleView(
    selectedDate: LocalDate,
    today: LocalDate,
    instances: List<EventInstance>,
    onEventClick: (EventInstance) -> Unit,
    onAddEvent: () -> Unit,
) {
    val metrics = rememberCalendarAdaptiveMetrics()
    val locale = Locale.getDefault()
    val monthFmt = remember(locale) {
        val pattern = DateFormat.getBestDateTimePattern(locale, "yMMMM")
        DateTimeFormatter.ofPattern(pattern, locale)
    }

    val rows = remember(instances, selectedDate) {
        val windowEnd = selectedDate.plusDays(180)
        val grouped = sortedMapOf<LocalDate, MutableList<EventInstance>>()
        for (inst in instances) {
            val start = inst.startDate()
            val end = inst.endDateInclusive()
            if (end.isBefore(selectedDate) || start.isAfter(windowEnd)) continue
            var d = if (start.isBefore(selectedDate)) selectedDate else start
            val clampedEnd = if (end.isAfter(windowEnd)) windowEnd else end
            while (!d.isAfter(clampedEnd)) {
                grouped.getOrPut(d) { mutableListOf() }.add(inst)
                d = d.plusDays(1)
            }
        }
        val out = mutableListOf<ScheduleRow>()
        var lastMonth: YearMonth? = null
        for ((date, dayEvents) in grouped) {
            val ym = YearMonth.from(date)
            if (ym != lastMonth) {
                out.add(ScheduleRow.MonthDivider(ym))
                lastMonth = ym
            }
            out.add(ScheduleRow.DayGroup(date, dayEvents))
        }
        out
    }

    if (rows.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Rounded.ViewAgenda,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.size(48.dp),
                )
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = stringResource(R.string.no_upcoming_events),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.no_upcoming_events_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(18.dp))
                ExpressivePressSurface(
                    onClick = onAddEvent,
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    pressedScale = 0.93f,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.add_event),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
        return
    }

    val dateGutterWidth = if (metrics.isCompactWidth) 44.dp else 52.dp
    val dateBadgeSize = if (metrics.isCompactWidth) 30.dp else 34.dp

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = metrics.contentMaxWidth)
                .fillMaxSize(),
            contentPadding = PaddingValues(
                start = metrics.horizontalPadding,
                end = metrics.horizontalPadding,
                top = 8.dp,
                bottom = 92.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            items(
                items = rows,
                key = { row ->
                    when (row) {
                        is ScheduleRow.MonthDivider -> "m_${row.month}"
                        is ScheduleRow.DayGroup -> "d_${row.date}"
                    }
                },
            ) { row ->
                when (row) {
                    is ScheduleRow.MonthDivider -> {
                        Text(
                            text = row.month.format(monthFmt)
                                .replaceFirstChar { it.titlecase(Locale.getDefault()) },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp),
                        )
                    }
                    is ScheduleRow.DayGroup -> {
                        val isToday = row.date == today
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(
                                modifier = Modifier
                                    .width(dateGutterWidth)
                                    .padding(top = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = row.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isToday) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Clip,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier
                                        .size(dateBadgeSize)
                                        .clip(CircleShape)
                                        .background(
                                            if (isToday) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.surfaceContainerHigh
                                            },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = row.date.dayOfMonth.toString(),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false,
                                        color = if (isToday) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(if (metrics.isCompactWidth) 8.dp else 10.dp))
                            // MD3E segmented list per day group (24dp outer / 6dp inner / 2dp gap)
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                row.events.forEachIndexed { index, ev ->
                                    EventAgendaCard(
                                        event = ev,
                                        index = index,
                                        count = row.events.size,
                                        onClick = { onEventClick(ev) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
