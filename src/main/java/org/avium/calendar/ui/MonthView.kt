/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.ui

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.distinctUntilChanged
import org.avium.calendar.R
import org.avium.calendar.data.ChinaHolidayHelper
import org.avium.calendar.data.EventInstance
import org.avium.calendar.data.HolidayBadge
import org.avium.calendar.data.LunarCalendarHelper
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
internal fun chinaHolidayBadgeColors(isRest: Boolean): Pair<Color, Color> {
    val dark = isSystemInDarkTheme()
    return if (isRest) {
        if (dark) {
            Color(0xFF144233) to Color(0xFF7DE0BA)
        } else {
            Color(0xFFD5F2E4) to Color(0xFF0A6B4A)
        }
    } else {
        if (dark) {
            Color(0xFF5C2419) to Color(0xFFFFB5A0)
        } else {
            Color(0xFFFCE0D8) to Color(0xFFA8331B)
        }
    }
}

@Composable
internal fun HolidayStatusPill(
    badge: HolidayBadge,
    modifier: Modifier = Modifier,
) {
    val (bg, fg) = chinaHolidayBadgeColors(badge.isRest)
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = bg,
        modifier = modifier,
    ) {
        Text(
            text = stringResource(
                if (badge.isRest) R.string.china_holiday_rest_label else R.string.china_holiday_work_label,
                badge.label,
            ),
            style = MaterialTheme.typography.labelSmall.copy(
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
            fontWeight = FontWeight.SemiBold,
            color = fg,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun MonthView(
    visibleMonth: YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    instances: List<EventInstance>,
    firstDayOfWeek: DayOfWeek,
    showLunar: Boolean,
    showChinaHolidays: Boolean,
    showWeekNumbers: Boolean,
    chinaHolidaysRevision: Int,
    onSelectDate: (LocalDate) -> Unit,
    onVisibleMonthChanged: (YearMonth) -> Unit,
    onEventClick: (EventInstance) -> Unit,
    onAddEventForDate: (LocalDate) -> Unit,
) {
    val anchorMonth = remember { YearMonth.now() }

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
                pagerState.animateScrollToPage(
                    page = targetPage,
                    animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
                )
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

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useTwoPane = maxWidth >= 700.dp
        val isCompactWidth = maxWidth < 360.dp
        val isShortWindow = maxHeight < 500.dp

        val cellHeight = when {
            useTwoPane && maxHeight < 420.dp -> 44.dp
            useTwoPane -> if (showLunar) 60.dp else 50.dp
            maxHeight < 430.dp -> 38.dp
            isShortWindow -> if (showLunar) 44.dp else 38.dp
            else -> if (showLunar) 60.dp else 48.dp
        }
        val showCellLunar = showLunar && cellHeight >= 44.dp
        val badgeSize = when {
            cellHeight <= 38.dp -> 26.dp
            showCellLunar && cellHeight <= 46.dp -> 26.dp
            showCellLunar -> if (isCompactWidth) 28.dp else 30.dp
            else -> 34.dp
        }
        val weekColWidth = if (isCompactWidth) 22.dp else 26.dp

        if (useTwoPane) {
            // Wide / foldable / landscape tablet: clean two-pane calendar grid + selected-day agenda
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.TopCenter,
            ) {
                Row(
                    modifier = Modifier
                        .widthIn(max = 1040.dp)
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1.05f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        WeekdayHeaderRow(
                            firstDayOfWeek = firstDayOfWeek,
                            showWeekNumbers = showWeekNumbers,
                            weekColWidth = weekColWidth,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp),
                        )
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier.fillMaxWidth(),
                        ) { page ->
                            val month = anchorMonth.plusMonths((page - MONTH_PAGER_ANCHOR).toLong())
                            MonthGrid(
                                month = month,
                                today = today,
                                selectedDate = selectedDate,
                                firstDayOfWeek = firstDayOfWeek,
                                showLunar = showCellLunar,
                                showChinaHolidays = showChinaHolidays,
                                showWeekNumbers = showWeekNumbers,
                                chinaHolidaysRevision = chinaHolidaysRevision,
                                weekColWidth = weekColWidth,
                                isCompactWidth = false,
                                eventsByDate = eventsByDate,
                                cellHeight = cellHeight,
                                badgeSize = badgeSize,
                                onSelectDate = onSelectDate,
                            )
                        }
                    }

                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .padding(bottom = 8.dp),
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        AnimatedSelectedDayAgenda(
                            selectedDate = selectedDate,
                            today = today,
                            eventsByDate = eventsByDate,
                            showLunar = showLunar,
                            showChinaHolidays = showChinaHolidays,
                            chinaHolidaysRevision = chinaHolidaysRevision,
                            isCompactWidth = false,
                            onEventClick = onEventClick,
                            onAddEventForDate = onAddEventForDate,
                        )
                    }
                }
            }
        } else {
            val gridHorizontalPad = if (isCompactWidth) 4.dp else 8.dp
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth(),
                ) {
                    // Weekday header with identical gridHorizontalPad & weekColWidth as MonthGrid
                    WeekdayHeaderRow(
                        firstDayOfWeek = firstDayOfWeek,
                        showWeekNumbers = showWeekNumbers,
                        weekColWidth = weekColWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                horizontal = gridHorizontalPad,
                                vertical = if (isShortWindow) 4.dp else 6.dp,
                            ),
                    )

                    // Swipable month grid
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = gridHorizontalPad),
                    ) { page ->
                        val month = anchorMonth.plusMonths((page - MONTH_PAGER_ANCHOR).toLong())
                        MonthGrid(
                            month = month,
                            today = today,
                            selectedDate = selectedDate,
                            firstDayOfWeek = firstDayOfWeek,
                            showLunar = showCellLunar,
                            showChinaHolidays = showChinaHolidays,
                            showWeekNumbers = showWeekNumbers,
                            chinaHolidaysRevision = chinaHolidaysRevision,
                            weekColWidth = weekColWidth,
                            isCompactWidth = isCompactWidth,
                            eventsByDate = eventsByDate,
                            cellHeight = cellHeight,
                            badgeSize = badgeSize,
                            onSelectDate = onSelectDate,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(if (isShortWindow) 6.dp else 10.dp))

                // Selected day agenda drawer surface with directional day switch transition
                Surface(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxWidth()
                        .weight(1f),
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                ) {
                    AnimatedSelectedDayAgenda(
                        selectedDate = selectedDate,
                        today = today,
                        eventsByDate = eventsByDate,
                        showLunar = showLunar,
                        showChinaHolidays = showChinaHolidays,
                        chinaHolidaysRevision = chinaHolidaysRevision,
                        isCompactWidth = isCompactWidth,
                        onEventClick = onEventClick,
                        onAddEventForDate = onAddEventForDate,
                    )
                }
            }
        }
    }
}

@Composable
private fun AnimatedSelectedDayAgenda(
    selectedDate: LocalDate,
    today: LocalDate,
    eventsByDate: Map<LocalDate, List<EventInstance>>,
    showLunar: Boolean,
    showChinaHolidays: Boolean,
    chinaHolidaysRevision: Int,
    isCompactWidth: Boolean,
    onEventClick: (EventInstance) -> Unit,
    onAddEventForDate: (LocalDate) -> Unit,
) {
    AnimatedContent(
        targetState = selectedDate,
        transitionSpec = {
            val dir = if (targetState >= initialState) 1 else -1
            (slideInHorizontally(
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 460f),
            ) { w -> dir * (w / 6) } + fadeIn(tween(180)) + scaleIn(
                initialScale = 0.98f,
                animationSpec = spring(dampingRatio = 0.86f, stiffness = 460f),
            )) togetherWith (slideOutHorizontally(
                animationSpec = spring(dampingRatio = 0.9f, stiffness = 500f),
            ) { w -> -dir * (w / 7) } + fadeOut(tween(130)) + scaleOut(
                targetScale = 0.98f,
                animationSpec = tween(130),
            )) using SizeTransform(clip = false)
        },
        label = "selected_day_agenda",
    ) { date ->
        val dayEvents = remember(eventsByDate, date) {
            eventsByDate[date].orEmpty()
        }
        SelectedDayAgenda(
            selectedDate = date,
            today = today,
            events = dayEvents,
            showLunar = showLunar,
            showChinaHolidays = showChinaHolidays,
            chinaHolidaysRevision = chinaHolidaysRevision,
            isCompactWidth = isCompactWidth,
            onEventClick = onEventClick,
            onAddEvent = { onAddEventForDate(date) },
        )
    }
}

@Composable
private fun WeekdayHeaderRow(
    firstDayOfWeek: DayOfWeek,
    showWeekNumbers: Boolean,
    weekColWidth: Dp,
    modifier: Modifier = Modifier,
) {
    val days = remember(firstDayOfWeek) {
        (0..6).map { firstDayOfWeek.plus(it.toLong()) }
    }
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (showWeekNumbers) {
            Spacer(modifier = Modifier.width(weekColWidth))
        }
        days.forEach { dow ->
            val isWeekend = dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY
            Text(
                text = dow.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
                style = MaterialTheme.typography.labelMedium.copy(
                    platformStyle = PlatformTextStyle(includeFontPadding = false),
                ),
                color = if (isWeekend) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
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
    showLunar: Boolean,
    showChinaHolidays: Boolean,
    showWeekNumbers: Boolean,
    chinaHolidaysRevision: Int,
    weekColWidth: Dp,
    isCompactWidth: Boolean,
    eventsByDate: Map<LocalDate, List<EventInstance>>,
    cellHeight: Dp,
    badgeSize: Dp,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (showWeekNumbers) {
                    val isoWeek = remember(cells, row) {
                        cells[row * 7 + 3].get(WeekFields.ISO.weekOfWeekBasedYear())
                    }
                    Box(
                        modifier = Modifier
                            .width(weekColWidth)
                            .height(cellHeight),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = isoWeek.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            fontSize = if (isCompactWidth) 10.sp else 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                for (col in 0 until 7) {
                    val date = cells[row * 7 + col]
                    val inMonth = YearMonth.from(date) == month
                    val isToday = date == today
                    val isSelected = date == selectedDate
                    val dayEvents = eventsByDate[date].orEmpty()
                    val holidayBadge = remember(date, showChinaHolidays, chinaHolidaysRevision) {
                        if (showChinaHolidays) ChinaHolidayHelper.getHolidayBadge(date) else null
                    }

                    MonthDayCell(
                        date = date,
                        inMonth = inMonth,
                        isToday = isToday,
                        isSelected = isSelected,
                        showLunar = showLunar,
                        holidayBadge = holidayBadge,
                        eventColors = dayEvents.map { it.displayColor }.distinct().take(3),
                        cellHeight = cellHeight,
                        badgeSize = badgeSize,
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
    showLunar: Boolean,
    holidayBadge: HolidayBadge?,
    eventColors: List<Int>,
    cellHeight: Dp,
    badgeSize: Dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val pressScale by animateFloatAsState(
        targetValue = when {
            isPressed -> 0.88f
            isSelected -> 1.02f
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 560f),
        label = "month_cell_scale",
    )
    val badgeCorner by animateDpAsState(
        targetValue = if (isPressed) (badgeSize * 0.30f) else (badgeSize / 2),
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 540f,
        ),
        label = "month_cell_corner",
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            isToday -> MaterialTheme.colorScheme.primary
            isSelected -> MaterialTheme.colorScheme.primaryContainer
            else -> Color.Transparent
        },
        label = "month_cell_bg",
    )
    val textColor by animateColorAsState(
        targetValue = when {
            isToday -> MaterialTheme.colorScheme.onPrimary
            isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
            inMonth -> MaterialTheme.colorScheme.onSurface
            else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f)
        },
        label = "month_cell_fg",
    )
    val ringColor = MaterialTheme.colorScheme.primary
    val badgeShape = RoundedCornerShape(badgeCorner.coerceAtLeast(0.dp))
    val compactCell = cellHeight <= 44.dp
    val dayTextStyle = (if (compactCell) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall)
        .copy(
            fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Medium,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        )

    Box(
        modifier = modifier
            .height(cellHeight)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(vertical = if (compactCell) 1.dp else 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // Draw selection ring OUTSIDE the filled badge via drawBehind so 2-digit numbers NEVER clip
            Box(
                modifier = Modifier
                    .size(badgeSize)
                    .drawBehind {
                        if (isToday && isSelected) {
                            val strokePx = 1.75.dp.toPx()
                            val expandPx = 2.25.dp.toPx()
                            val cornerPx = (badgeCorner.toPx() + expandPx).coerceAtLeast(0f)
                            drawRoundRect(
                                color = ringColor,
                                topLeft = Offset(-expandPx, -expandPx),
                                size = Size(size.width + expandPx * 2f, size.height + expandPx * 2f),
                                cornerRadius = CornerRadius(cornerPx, cornerPx),
                                style = Stroke(width = strokePx),
                            )
                        } else if (isSelected) {
                            val strokePx = 1.25.dp.toPx()
                            val cornerPx = badgeCorner.toPx().coerceAtLeast(0f)
                            drawRoundRect(
                                color = ringColor.copy(alpha = 0.55f),
                                topLeft = Offset(strokePx / 2f, strokePx / 2f),
                                size = Size(size.width - strokePx, size.height - strokePx),
                                cornerRadius = CornerRadius(cornerPx, cornerPx),
                                style = Stroke(width = strokePx),
                            )
                        }
                    }
                    .clip(badgeShape)
                    .background(bgColor),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = date.dayOfMonth.toString(),
                    style = dayTextStyle,
                    color = textColor,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            if (showLunar) {
                Spacer(modifier = Modifier.height(if (compactCell) 1.dp else 2.dp))
                val lunar = remember(date) { LunarCalendarHelper.getLunarInfo(date) }
                val lunarColor = when {
                    !inMonth -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.30f)
                    lunar.isFestivalOrTerm -> MaterialTheme.colorScheme.primary
                    lunar.isFirstOfLunarMonth -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.80f)
                    else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                }
                Text(
                    text = lunar.shortLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        lineHeight = 11.sp,
                        fontWeight = if (lunar.isFestivalOrTerm || lunar.isFirstOfLunarMonth) {
                            FontWeight.Medium
                        } else {
                            FontWeight.Normal
                        },
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    color = lunarColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                )
                Spacer(modifier = Modifier.height(if (compactCell) 1.dp else 2.dp))
            } else {
                Spacer(modifier = Modifier.height(if (compactCell) 2.dp else 3.dp))
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.height(if (compactCell) 4.dp else 5.dp),
            ) {
                eventColors.forEach { colorInt ->
                    Box(
                        modifier = Modifier
                            .size(if (compactCell) 4.dp else 5.dp)
                            .clip(CircleShape)
                            .background(
                                Color(colorInt or 0xFF000000.toInt())
                                    .copy(alpha = if (inMonth) 1f else 0.45f),
                            ),
                    )
                }
            }
        }

        if (holidayBadge != null) {
            val (pillBg, pillFg) = chinaHolidayBadgeColors(holidayBadge.isRest)
            val badgeAlpha = if (inMonth) 1f else 0.42f
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 1.dp, end = 1.dp)
                    .size(13.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(pillBg.copy(alpha = badgeAlpha)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(
                        if (holidayBadge.isRest) R.string.china_holiday_rest_badge else R.string.china_holiday_work_badge,
                    ),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 8.sp,
                        lineHeight = 9.sp,
                        fontWeight = FontWeight.Bold,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    color = pillFg.copy(alpha = badgeAlpha),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SelectedDayAgenda(
    selectedDate: LocalDate,
    today: LocalDate,
    events: List<EventInstance>,
    showLunar: Boolean,
    showChinaHolidays: Boolean,
    chinaHolidaysRevision: Int,
    isCompactWidth: Boolean,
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
    val horizontalPad = if (isCompactWidth) 12.dp else 16.dp
    val headerPad = if (isCompactWidth) 16.dp else 20.dp
    val selectedHoliday = remember(selectedDate, showChinaHolidays, chinaHolidaysRevision) {
        if (showChinaHolidays) ChinaHolidayHelper.getHolidayBadge(selectedDate) else null
    }
    val lunarFullText = if (showLunar) {
        val lunar = remember(selectedDate) { LunarCalendarHelper.getLunarInfo(selectedDate) }
        stringResource(R.string.lunar_prefix, lunar.fullDateText)
    } else {
        null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 14.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = headerPad),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = selectedDate.format(dayHeaderFmt)
                    .replaceFirstChar { it.titlecase(Locale.getDefault()) },
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (events.isNotEmpty()) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                ) {
                    Text(
                        text = events.size.toString(),
                        style = MaterialTheme.typography.labelMedium.copy(
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }
            }
        }

        // FlowRow prevents long holiday pills + relative tag + lunar date from overflowing narrow screens
        if (relativeTag != null || selectedHoliday != null || lunarFullText != null) {
            FlowRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = headerPad, end = headerPad, top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (relativeTag != null) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = relativeTag,
                            style = MaterialTheme.typography.labelSmall.copy(
                                platformStyle = PlatformTextStyle(includeFontPadding = false),
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                if (selectedHoliday != null) {
                    HolidayStatusPill(badge = selectedHoliday)
                }
                if (lunarFullText != null) {
                    Text(
                        text = lunarFullText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (events.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(MaterialShapes.Cookie9Sided.toShape())
                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Event,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(28.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.no_events_day),
                        style = MaterialTheme.typography.titleSmallEmphasized,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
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
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = horizontalPad, end = horizontalPad, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            ) {
                itemsIndexed(
                    items = events,
                    key = { _, it -> "${it.instanceId}_${it.startMillis}" },
                ) { index, event ->
                    EventAgendaCard(
                        event = event,
                        index = index,
                        count = events.size,
                        onClick = { onEventClick(event) },
                    )
                }
            }
        }
    }
}
