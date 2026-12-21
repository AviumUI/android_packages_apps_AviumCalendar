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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ScheduleView(
    selectedDate: LocalDate,
    today: LocalDate,
    instances: List<EventInstance>,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onEventClick: (EventInstance) -> Unit,
    onAddEvent: () -> Unit,
) {
    val metrics = rememberCalendarAdaptiveMetrics()
    val locale = Locale.getDefault()
    val monthFmt = remember(locale) {
        val pattern = DateFormat.getBestDateTimePattern(locale, "yMMMM")
        DateTimeFormatter.ofPattern(pattern, locale)
    }

    val rows = remember(instances, selectedDate, today) {
        val anchorStart = if (selectedDate.isBefore(today)) selectedDate else today
        val anchorEnd = if (selectedDate.isAfter(today)) selectedDate else today
        val windowStart = anchorStart.minusDays(30)
        val windowEnd = anchorEnd.plusDays(365)
        val grouped = sortedMapOf<LocalDate, MutableList<EventInstance>>()
        for (inst in instances) {
            val start = inst.startDate()
            val end = inst.endDateInclusive()
            if (end.isBefore(windowStart) || start.isAfter(windowEnd)) continue
            var d = if (start.isBefore(windowStart)) windowStart else start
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

    val pullState = rememberPullToRefreshState()

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = pullState,
        indicator = {
            PullToRefreshDefaults.LoadingIndicator(
                state = pullState,
                isRefreshing = isRefreshing,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        if (rows.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(MaterialShapes.Clover4Leaf.toShape())
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ViewAgenda,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.no_upcoming_events),
                        style = MaterialTheme.typography.titleMediumEmphasized,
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
                    FilledTonalButton(
                        onClick = onAddEvent,
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.add_event),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
            return@PullToRefreshBox
        }

        val listState = rememberLazyListState()
        // Auto-scroll smoothly to selectedDate (today on open) so users can scroll up into the past 30 days
        LaunchedEffect(selectedDate, rows.isNotEmpty()) {
            val targetIdx = rows.indexOfFirst { row ->
                row is ScheduleRow.DayGroup && !row.date.isBefore(selectedDate)
            }
            if (targetIdx >= 0) {
                val scrollIdx = if (targetIdx > 0 && rows[targetIdx - 1] is ScheduleRow.MonthDivider) {
                    targetIdx - 1
                } else {
                    targetIdx
                }
                listState.scrollToItem(scrollIdx)
            }
        }

        val dateGutterWidth = if (metrics.isCompactWidth) 44.dp else 52.dp
        val dateBadgeSize = if (metrics.isCompactWidth) 32.dp else 36.dp

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .widthIn(max = metrics.contentMaxWidth)
                    .fillMaxSize(),
                contentPadding = PaddingValues(
                    start = metrics.horizontalPadding,
                    end = metrics.horizontalPadding,
                    top = 8.dp,
                    bottom = 96.dp,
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
                                style = MaterialTheme.typography.titleSmallEmphasized,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 8.dp, bottom = 2.dp, start = 4.dp),
                            )
                        }
                        is ScheduleRow.DayGroup -> {
                            val isToday = row.date == today
                            val isPast = row.date.isBefore(today)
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
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                                        ),
                                        color = when {
                                            isToday -> MaterialTheme.colorScheme.primary
                                            isPast -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Clip,
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .size(dateBadgeSize)
                                            .clip(
                                                if (isToday) MaterialShapes.Cookie9Sided.toShape() else CircleShape,
                                            )
                                            .background(
                                                when {
                                                    isToday -> MaterialTheme.colorScheme.primary
                                                    isPast -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f)
                                                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                                                },
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = row.date.dayOfMonth.toString(),
                                            style = MaterialTheme.typography.titleSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                                            ),
                                            maxLines = 1,
                                            softWrap = false,
                                            color = when {
                                                isToday -> MaterialTheme.colorScheme.onPrimary
                                                isPast -> MaterialTheme.colorScheme.onSurfaceVariant
                                                else -> MaterialTheme.colorScheme.onSurface
                                            },
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(if (metrics.isCompactWidth) 8.dp else 10.dp))
                                // Official MD3E segmented event group
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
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
}
