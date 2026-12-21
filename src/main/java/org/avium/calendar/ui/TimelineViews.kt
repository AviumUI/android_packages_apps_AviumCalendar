/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.ui

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.avium.calendar.R
import org.avium.calendar.data.ChinaHolidayHelper
import org.avium.calendar.data.DateTimeFormatting
import org.avium.calendar.data.EventInstance
import org.avium.calendar.data.LunarCalendarHelper
import org.avium.calendar.ui.theme.eventContainerAndContentColors
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

private val HOUR_HEIGHT = 64.dp

@Composable
fun WeekView(
    selectedDate: LocalDate,
    today: LocalDate,
    instances: List<EventInstance>,
    firstDayOfWeek: DayOfWeek,
    onSelectDate: (LocalDate) -> Unit,
    onStepPeriod: (Long) -> Unit,
    onMoreAllDayClick: (LocalDate) -> Unit,
    onEventClick: (EventInstance) -> Unit,
    onEmptySlotClick: (LocalDate, Int) -> Unit,
) {
    val metrics = rememberCalendarAdaptiveMetrics()
    val gutterWidth = if (metrics.isCompactWidth) 48.dp else 56.dp
    val haptic = LocalHapticFeedback.current
    val currentOnStepPeriod by rememberUpdatedState(onStepPeriod)
    val weekStart = remember(selectedDate, firstDayOfWeek) {
        val offset = ((selectedDate.dayOfWeek.value - firstDayOfWeek.value) + 7) % 7
        selectedDate.minusDays(offset.toLong())
    }

    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 56.dp.toPx() }
    val scrollState = rememberScrollState()
    LaunchedEffect(Unit) {
        val initialHour = (LocalTime.now().hour - 1).coerceIn(6, 18)
        val px = with(density) { (HOUR_HEIGHT * initialHour).roundToPx() }
        scrollState.scrollTo(px)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(swipeThresholdPx) {
                var totalDragX = 0f
                detectHorizontalDragGestures(
                    onDragStart = { totalDragX = 0f },
                    onDragCancel = { totalDragX = 0f },
                    onHorizontalDrag = { _, dragAmount -> totalDragX += dragAmount },
                    onDragEnd = {
                        if (abs(totalDragX) > swipeThresholdPx) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnStepPeriod(if (totalDragX < 0f) 1L else -1L)
                        }
                        totalDragX = 0f
                    },
                )
            },
    ) {
    AnimatedContent(
        targetState = weekStart,
        transitionSpec = {
            val dir = if (targetState >= initialState) 1 else -1
            (slideInHorizontally(
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 430f),
            ) { w -> dir * (w / 4) } + fadeIn(tween(190)) + scaleIn(
                initialScale = 0.97f,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 430f),
            )) togetherWith (slideOutHorizontally(
                animationSpec = spring(dampingRatio = 0.9f, stiffness = 480f),
            ) { w -> -dir * (w / 5) } + fadeOut(tween(140)) + scaleOut(
                targetScale = 0.98f,
                animationSpec = tween(140),
            )) using SizeTransform(clip = false)
        },
        label = "week_transition",
    ) { animatedWeekStart ->
        val weekDates = remember(animatedWeekStart) {
            (0..6).map { animatedWeekStart.plusDays(it.toLong()) }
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
                    .padding(
                        start = gutterWidth,
                        end = if (metrics.isCompactWidth) 4.dp else 8.dp,
                        top = 6.dp,
                        bottom = 6.dp,
                    ),
            ) {
                weekDates.forEach { date ->
                    WeekStripDateCell(
                        date = date,
                        isToday = date == today,
                        isSelected = date == selectedDate,
                        isCompact = metrics.isCompactWidth,
                        modifier = Modifier.weight(1f),
                        onClick = { onSelectDate(date) },
                    )
                }
            }

            if (hasAnyAllDay) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = gutterWidth,
                            end = if (metrics.isCompactWidth) 4.dp else 8.dp,
                            bottom = 6.dp,
                        ),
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
                                ExpressivePressSurface(
                                    onClick = { onEventClick(ev) },
                                    shape = RoundedCornerShape(6.dp),
                                    color = bg,
                                    contentColor = fg,
                                    pressedScale = 0.94f,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = ev.title.ifBlank { stringResource(R.string.untitled_event) },
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                                        ),
                                        color = fg,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp, vertical = 3.dp),
                                    )
                                }
                            }
                            if (dayAllDay.size > 2) {
                                val haptic = LocalHapticFeedback.current
                                val moreInteraction = remember { MutableInteractionSource() }
                                Text(
                                    text = stringResource(R.string.more_events, dayAllDay.size - 2),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable(
                                            interactionSource = moreInteraction,
                                            indication = ripple(bounded = true),
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onMoreAllDayClick(date)
                                            },
                                        )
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
                gutterWidth = gutterWidth,
                scrollState = scrollState,
                onEventClick = onEventClick,
                onEmptySlotClick = onEmptySlotClick,
            )
        }
    }
    }
}

@Composable
private fun WeekStripDateCell(
    date: LocalDate,
    isToday: Boolean,
    isSelected: Boolean,
    isCompact: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val scale by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.88f
            isSelected -> 1.04f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 560f),
        label = "week_date_scale",
    )
    val badgeBg by animateColorAsState(
        targetValue = when {
            isToday -> MaterialTheme.colorScheme.primary
            isSelected -> MaterialTheme.colorScheme.primaryContainer
            else -> Color.Transparent
        },
        label = "week_date_bg",
    )
    val badgeFg by animateColorAsState(
        targetValue = when {
            isToday -> MaterialTheme.colorScheme.onPrimary
            isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
            else -> MaterialTheme.colorScheme.onSurface
        },
        label = "week_date_fg",
    )

    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
            style = MaterialTheme.typography.labelSmall.copy(
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
            color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .size(if (isCompact) 28.dp else 32.dp)
                .clip(CircleShape)
                .background(badgeBg),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                style = (if (isCompact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge).copy(
                    fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Medium,
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                color = badgeFg,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DayView(
    selectedDate: LocalDate,
    today: LocalDate,
    instances: List<EventInstance>,
    showLunar: Boolean,
    showChinaHolidays: Boolean,
    chinaHolidaysRevision: Int,
    onStepPeriod: (Long) -> Unit,
    onEventClick: (EventInstance) -> Unit,
    onEmptySlotClick: (LocalDate, Int) -> Unit,
) {
    val metrics = rememberCalendarAdaptiveMetrics()
    val gutterWidth = if (metrics.isCompactWidth) 50.dp else 58.dp
    val haptic = LocalHapticFeedback.current
    val currentOnStepPeriod by rememberUpdatedState(onStepPeriod)
    val locale = Locale.getDefault()
    val dayFmt = remember(locale) {
        val pattern = DateFormat.getBestDateTimePattern(locale, "EEEEMMMMd")
        DateTimeFormatter.ofPattern(pattern, locale)
    }

    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 56.dp.toPx() }
    val scrollState = rememberScrollState()
    LaunchedEffect(Unit) {
        val initialHour = (LocalTime.now().hour - 1).coerceIn(6, 18)
        val px = with(density) { (HOUR_HEIGHT * initialHour).roundToPx() }
        scrollState.scrollTo(px)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(swipeThresholdPx) {
                var totalDragX = 0f
                detectHorizontalDragGestures(
                    onDragStart = { totalDragX = 0f },
                    onDragCancel = { totalDragX = 0f },
                    onHorizontalDrag = { _, dragAmount -> totalDragX += dragAmount },
                    onDragEnd = {
                        if (abs(totalDragX) > swipeThresholdPx) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnStepPeriod(if (totalDragX < 0f) 1L else -1L)
                        }
                        totalDragX = 0f
                    },
                )
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        AnimatedContent(
            targetState = selectedDate,
            transitionSpec = {
                val dir = if (targetState >= initialState) 1 else -1
                (slideInHorizontally(
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 430f),
                ) { w -> dir * (w / 4) } + fadeIn(tween(190)) + scaleIn(
                    initialScale = 0.97f,
                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 430f),
                )) togetherWith (slideOutHorizontally(
                    animationSpec = spring(dampingRatio = 0.9f, stiffness = 480f),
                ) { w -> -dir * (w / 5) } + fadeOut(tween(140)) + scaleOut(
                    targetScale = 0.98f,
                    animationSpec = tween(140),
                )) using SizeTransform(clip = false)
            },
            modifier = Modifier
                .widthIn(max = 840.dp)
                .fillMaxSize(),
            label = "day_transition",
        ) { animatedDate ->
            val allDayEvents = remember(instances, animatedDate) {
                instances.filter { it.allDay && it.occursOn(animatedDate) }
            }

            Column(modifier = Modifier.fillMaxSize()) {
                // Expressive Day header pill
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = metrics.horizontalPadding, vertical = 6.dp),
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = animatedDate.format(dayFmt)
                                    .replaceFirstChar { it.titlecase(Locale.getDefault()) },
                                style = MaterialTheme.typography.titleMediumEmphasized,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val lunarSub = if (showLunar) {
                                val lunar = remember(animatedDate) { LunarCalendarHelper.getLunarInfo(animatedDate) }
                                stringResource(R.string.lunar_prefix, lunar.fullDateText)
                            } else {
                                null
                            }
                            val subText = when {
                                animatedDate == today && lunarSub != null -> "${stringResource(R.string.today)} \u00B7 $lunarSub"
                                animatedDate == today -> stringResource(R.string.today)
                                else -> lunarSub
                            }
                            val dayHoliday = remember(animatedDate, showChinaHolidays, chinaHolidaysRevision) {
                                if (showChinaHolidays) ChinaHolidayHelper.getHolidayBadge(animatedDate) else null
                            }
                            if (subText != null || dayHoliday != null) {
                                Spacer(modifier = Modifier.height(4.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    itemVerticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (dayHoliday != null) {
                                        HolidayStatusPill(badge = dayHoliday)
                                    }
                                    if (subText != null) {
                                        Text(
                                            text = subText,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (animatedDate == today) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(
                                    if (animatedDate == today) {
                                        MaterialShapes.Cookie9Sided.toShape()
                                    } else {
                                        CircleShape
                                    },
                                )
                                .background(
                                    if (animatedDate == today) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = animatedDate.dayOfMonth.toString(),
                                style = MaterialTheme.typography.titleMediumEmphasized.copy(
                                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                                ),
                                maxLines = 1,
                                softWrap = false,
                                color = if (animatedDate == today) {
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
                            .padding(horizontal = metrics.horizontalPadding, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        allDayEvents.forEach { ev ->
                            val accent = Color(ev.displayColor or 0xFF000000.toInt())
                            val (bg, fg) = eventContainerAndContentColors(ev.displayColor)
                            ExpressivePressSurface(
                                onClick = { onEventClick(ev) },
                                shape = RoundedCornerShape(14.dp),
                                color = bg,
                                contentColor = fg,
                                pressedScale = 0.94f,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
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
                                        softWrap = false,
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                MultiDayTimelineGrid(
                    dates = listOf(animatedDate),
                    today = today,
                    instances = instances,
                    compact = false,
                    gutterWidth = gutterWidth,
                    scrollState = scrollState,
                    onEventClick = onEventClick,
                    onEmptySlotClick = onEmptySlotClick,
                )
            }
        }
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
    gutterWidth: Dp,
    scrollState: ScrollState,
    onEventClick: (EventInstance) -> Unit,
    onEmptySlotClick: (LocalDate, Int) -> Unit,
) {
    val context = LocalContext.current
    val is24Hour = DateFormat.is24HourFormat(context)
    val haptic = LocalHapticFeedback.current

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
        Column(modifier = Modifier.width(gutterWidth)) {
            for (hour in 0 until 24) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(HOUR_HEIGHT)
                        .padding(end = 6.dp),
                    contentAlignment = Alignment.TopEnd,
                ) {
                    if (hour > 0) {
                        Text(
                            text = DateTimeFormatting.formatHourLabel(hour, is24Hour),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.End,
                            maxLines = 1,
                            softWrap = false,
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
                            val slotInteraction = remember { MutableInteractionSource() }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(HOUR_HEIGHT)
                                    .clickable(
                                        interactionSource = slotInteraction,
                                        indication = ripple(bounded = true),
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onEmptySlotClick(date, hour)
                                        },
                                    ),
                            ) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                                )
                            }
                        }
                    }

                    // Positioned tactile events
                    dayEvents.forEach { pos ->
                        val heightDp = (HOUR_HEIGHT * ((pos.endMinutes - pos.startMinutes) / 60f))
                            .coerceAtLeast(24.dp)
                        val topDp = (HOUR_HEIGHT * (pos.startMinutes / 60f))
                            .coerceAtMost((totalHeight - heightDp).coerceAtLeast(0.dp))
                        val slotWidth = colWidth / pos.totalColumns
                        val leftDp = slotWidth * pos.column

                        TimelineEventBlock(
                            pos = pos,
                            leftDp = leftDp,
                            topDp = topDp,
                            slotWidth = slotWidth,
                            heightDp = heightDp,
                            compact = compact,
                            is24Hour = is24Hour,
                            onClick = { onEventClick(pos.event) },
                        )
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

@Composable
private fun TimelineEventBlock(
    pos: PositionedEvent,
    leftDp: Dp,
    topDp: Dp,
    slotWidth: Dp,
    heightDp: Dp,
    compact: Boolean,
    is24Hour: Boolean,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 560f),
        label = "timeline_ev_scale",
    )

    val accent = Color(pos.event.displayColor or 0xFF000000.toInt())
    val (bg, fg) = eventContainerAndContentColors(pos.event.displayColor)
    val shape = RoundedCornerShape(if (compact) 8.dp else 14.dp)

    Surface(
        modifier = Modifier
            .offset(x = leftDp + 1.dp, y = topDp + 1.dp)
            .width((slotWidth - 2.dp).coerceAtLeast(16.dp))
            .height((heightDp - 2.dp).coerceAtLeast(20.dp))
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
        shape = shape,
        color = bg,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(bounded = true),
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onClick()
                    },
                ),
        ) {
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
                    style = (if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.titleSmall).copy(
                        fontWeight = FontWeight.SemiBold,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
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
                            "$timeText \u00B7 ${pos.event.location}"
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
