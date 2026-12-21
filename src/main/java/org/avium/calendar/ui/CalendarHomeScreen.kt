/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.ui

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import java.time.Month
import java.time.format.TextStyle

internal data class CalendarAdaptiveMetrics(
    val isCompactWidth: Boolean,
    val isShortHeight: Boolean,
    val isWideWidth: Boolean,
    val isLargeFont: Boolean,
    val horizontalPadding: Dp,
    val contentMaxWidth: Dp,
)

@Composable
internal fun rememberCalendarAdaptiveMetrics(): CalendarAdaptiveMetrics {
    val config = LocalConfiguration.current
    val widthDp = config.screenWidthDp
    val heightDp = config.screenHeightDp
    val fontScale = config.fontScale
    return remember(widthDp, heightDp, fontScale) {
        val compact = widthDp < 360
        val wide = widthDp >= 600
        CalendarAdaptiveMetrics(
            isCompactWidth = compact,
            isShortHeight = heightDp < 540,
            isWideWidth = wide,
            isLargeFont = fontScale >= 1.2f,
            horizontalPadding = when {
                compact -> 12.dp
                wide -> 24.dp
                else -> 16.dp
            },
            contentMaxWidth = 760.dp,
        )
    }
}

/**
 * Material 3 Expressive segmented list item corner geometry.
 * Outer ends of a group use generous 24dp corners; adjacent items inside a group
 * share tight 6dp inner corners separated by a 2dp gap.
 */
fun md3eSegmentedShape(
    index: Int,
    count: Int,
    outerRadius: Dp = 24.dp,
    innerRadius: Dp = 6.dp,
): RoundedCornerShape {
    val safeOuter = outerRadius.coerceAtLeast(0.dp)
    val safeInner = innerRadius.coerceAtLeast(0.dp)
    if (count <= 1) return RoundedCornerShape(safeOuter)
    return when (index) {
        0 -> RoundedCornerShape(
            topStart = safeOuter,
            topEnd = safeOuter,
            bottomStart = safeInner,
            bottomEnd = safeInner,
        )
        count - 1 -> RoundedCornerShape(
            topStart = safeInner,
            topEnd = safeInner,
            bottomStart = safeOuter,
            bottomEnd = safeOuter,
        )
        else -> RoundedCornerShape(safeInner)
    }
}

/**
 * Material 3 Expressive segmented list card with dynamic corner morphing on press,
 * subtle spring scale feedback, bounded ripple, and crisp haptic response.
 * When [onClick] is null, renders a non-interactive segmented card matching the group geometry.
 */
@Composable
fun ExpressiveSegmentedItemSurface(
    index: Int,
    count: Int,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    outerRadius: Dp = 24.dp,
    innerRadius: Dp = 6.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    hapticEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val interactive = onClick != null && enabled
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val activePressed = isPressed && interactive
    val haptic = LocalHapticFeedback.current

    val isTop = count <= 1 || index == 0
    val isBottom = count <= 1 || index == count - 1

    val topRadius by animateDpAsState(
        targetValue = when {
            isTop -> if (activePressed) (outerRadius - 4.dp).coerceAtLeast(12.dp) else outerRadius
            activePressed -> 14.dp
            else -> innerRadius
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 520f,
        ),
        label = "cal_md3e_seg_top_r",
    )
    val bottomRadius by animateDpAsState(
        targetValue = when {
            isBottom -> if (activePressed) (outerRadius - 4.dp).coerceAtLeast(12.dp) else outerRadius
            activePressed -> 14.dp
            else -> innerRadius
        },
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 520f,
        ),
        label = "cal_md3e_seg_bot_r",
    )
    val pressScale by animateFloatAsState(
        targetValue = if (activePressed) 0.985f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 560f),
        label = "cal_md3e_seg_scale",
    )

    val shape = RoundedCornerShape(
        topStart = topRadius.coerceAtLeast(0.dp),
        topEnd = topRadius.coerceAtLeast(0.dp),
        bottomStart = bottomRadius.coerceAtLeast(0.dp),
        bottomEnd = bottomRadius.coerceAtLeast(0.dp),
    )

    Surface(
        shape = shape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
    ) {
        Box(
            modifier = if (onClick != null) {
                Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = interactionSource,
                        indication = ripple(bounded = true),
                        enabled = enabled,
                        onClick = {
                            if (hapticEnabled) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            onClick()
                        },
                    )
            } else {
                Modifier.fillMaxWidth()
            },
        ) {
            content()
        }
    }
}

/**
 * Reusable MD3E tactile surface with spring press scale, bounded ripple, and crisp haptic feedback.
 */
@Composable
fun ExpressivePressSurface(
    onClick: () -> Unit,
    shape: Shape,
    color: Color,
    modifier: Modifier = Modifier,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    enabled: Boolean = true,
    pressedScale: Float = 0.94f,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    border: BorderStroke? = null,
    hapticType: HapticFeedbackType? = HapticFeedbackType.TextHandleMove,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.56f, stiffness = 560f),
        label = "cal_expressive_press_scale",
    )

    Surface(
        shape = shape,
        color = color,
        contentColor = contentColor,
        tonalElevation = tonalElevation,
        shadowElevation = shadowElevation,
        border = border,
        modifier = modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
    ) {
        Box(
            modifier = Modifier.clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                enabled = enabled,
                onClick = {
                    if (hapticType != null) {
                        haptic.performHapticFeedback(hapticType)
                    }
                    onClick()
                },
            ),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

/**
 * Compact tactile icon button with spring press bounce, bounded circular ripple, and haptic response.
 */
@Composable
fun ExpressiveIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 40.dp,
    hapticType: HapticFeedbackType? = HapticFeedbackType.TextHandleMove,
    content: @Composable () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.86f else 1f,
        animationSpec = spring(dampingRatio = 0.54f, stiffness = 580f),
        label = "cal_icon_btn_scale",
    )

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true),
                enabled = enabled,
                onClick = {
                    if (hapticType != null) {
                        haptic.performHapticFeedback(hapticType)
                    }
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalendarHomeScreen(
    uiState: CalendarUiState,
    onSelectViewMode: (CalendarViewMode) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onVisibleMonthChanged: (YearMonth) -> Unit,
    onJumpToYearMonth: (YearMonth) -> Unit,
    onJumpToToday: () -> Unit,
    onStepPeriod: (Long) -> Unit,
    onSetSearchOpen: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onEventClick: (EventInstance) -> Unit,
    onCreateEvent: (LocalDate, Int?) -> Unit,
    onOpenCalendarManager: () -> Unit,
    onOpenSettings: () -> Unit,
    onSnackbarConsumed: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    var showJumpDialog by remember { mutableStateOf(false) }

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
            AnimatedContent(
                targetState = uiState.isSearchOpen,
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(
                        initialScale = 0.98f,
                        animationSpec = spring(dampingRatio = 0.85f, stiffness = 460f),
                    )) togetherWith fadeOut(tween(130)) using SizeTransform(clip = false)
                },
                label = "calendar_top_bar",
            ) { searchOpen ->
                if (searchOpen) {
                    SearchTopBar(
                        query = uiState.searchQuery,
                        onQueryChange = onSearchQueryChange,
                        onClose = { onSetSearchOpen(false) },
                    )
                } else {
                    CalendarHeaderBar(
                        uiState = uiState,
                        onTitleClick = { showJumpDialog = true },
                        onStepPeriod = onStepPeriod,
                        onJumpToToday = onJumpToToday,
                        onOpenSearch = { onSetSearchOpen(true) },
                        onOpenCalendarManager = onOpenCalendarManager,
                        onOpenSettings = onOpenSettings,
                        onSelectViewMode = onSelectViewMode,
                    )
                }
            }
        },
        floatingActionButton = {
            // Unclipped expressive squircle FAB animation (extra headroom + horizontal cutout padding avoids shadow clipping)
            Box(
                modifier = Modifier
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                    .padding(4.dp),
            ) {
                AnimatedVisibility(
                    visible = !uiState.isSearchOpen,
                    enter = scaleIn(
                        initialScale = 0.78f,
                        animationSpec = spring(dampingRatio = 0.62f, stiffness = 460f),
                    ) + fadeIn(tween(180)),
                    exit = scaleOut(
                        targetScale = 0.78f,
                        animationSpec = tween(140),
                    ) + fadeOut(tween(140)),
                ) {
                    ExpressiveCalendarFab(
                        onClick = { onCreateEvent(uiState.selectedDate, null) },
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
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
                    transitionSpec = {
                        val direction = if (targetState.ordinal >= initialState.ordinal) 1 else -1
                        (slideInHorizontally(
                            animationSpec = spring(dampingRatio = 0.84f, stiffness = 420f),
                        ) { width -> direction * (width / 5) } + fadeIn(tween(200)) + scaleIn(
                            initialScale = 0.96f,
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
                        )) togetherWith (slideOutHorizontally(
                            animationSpec = spring(dampingRatio = 0.9f, stiffness = 460f),
                        ) { width -> -direction * (width / 6) } + fadeOut(tween(150)) + scaleOut(
                            targetScale = 0.97f,
                            animationSpec = tween(150),
                        )) using SizeTransform(clip = false)
                    },
                    label = "calendar_view_mode",
                ) { mode ->
                    when (mode) {
                        CalendarViewMode.MONTH -> MonthView(
                            visibleMonth = uiState.visibleMonth,
                            selectedDate = uiState.selectedDate,
                            today = uiState.today,
                            instances = uiState.instances,
                            firstDayOfWeek = uiState.firstDayOfWeek,
                            showLunar = uiState.showLunar,
                            showChinaHolidays = uiState.showChinaHolidays,
                            showWeekNumbers = uiState.showWeekNumbers,
                            chinaHolidaysRevision = uiState.chinaHolidaysRevision,
                            onSelectDate = onSelectDate,
                            onVisibleMonthChanged = onVisibleMonthChanged,
                            onEventClick = onEventClick,
                            onAddEventForDate = { onCreateEvent(it, null) },
                        )
                        CalendarViewMode.WEEK -> WeekView(
                            selectedDate = uiState.selectedDate,
                            today = uiState.today,
                            instances = uiState.instances,
                            firstDayOfWeek = uiState.firstDayOfWeek,
                            onSelectDate = onSelectDate,
                            onStepPeriod = onStepPeriod,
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
                            showLunar = uiState.showLunar,
                            showChinaHolidays = uiState.showChinaHolidays,
                            chinaHolidaysRevision = uiState.chinaHolidaysRevision,
                            onStepPeriod = onStepPeriod,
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

    if (showJumpDialog) {
        val currentMonth = when (uiState.viewMode) {
            CalendarViewMode.MONTH -> uiState.visibleMonth
            else -> YearMonth.from(uiState.selectedDate)
        }
        YearMonthJumpDialog(
            initialMonth = currentMonth,
            todayMonth = YearMonth.from(uiState.today),
            onDismiss = { showJumpDialog = false },
            onSelectMonth = { target ->
                showJumpDialog = false
                onJumpToYearMonth(target)
            },
            onJumpToday = {
                showJumpDialog = false
                onJumpToToday()
            },
        )
    }
}

@Composable
private fun ExpressiveCalendarFab(
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.91f else 1f,
        animationSpec = spring(dampingRatio = 0.54f, stiffness = 560f),
        label = "cal_fab_scale",
    )
    val cornerRadius by animateDpAsState(
        targetValue = if (isPressed) 14.dp else 20.dp,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 540f,
        ),
        label = "cal_fab_corner",
    )

    val shape = RoundedCornerShape(cornerRadius.coerceAtLeast(0.dp))

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        shadowElevation = 6.dp,
        tonalElevation = 4.dp,
        modifier = Modifier
            .size(58.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
    ) {
        Box(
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
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.new_event),
                modifier = Modifier.size(26.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalendarHeaderBar(
    uiState: CalendarUiState,
    onTitleClick: () -> Unit,
    onStepPeriod: (Long) -> Unit,
    onJumpToToday: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenCalendarManager: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectViewMode: (CalendarViewMode) -> Unit,
) {
    val metrics = rememberCalendarAdaptiveMetrics()
    val today = uiState.today
    val locale = Locale.getDefault()
    val titleFormatter = remember(locale) {
        val pattern = DateFormat.getBestDateTimePattern(locale, "yMMMM")
        DateTimeFormatter.ofPattern(pattern, locale)
    }
    val displayedMonth = when (uiState.viewMode) {
        CalendarViewMode.MONTH -> uiState.visibleMonth
        else -> YearMonth.from(uiState.selectedDate)
    }

    val chevronSize = if (metrics.isCompactWidth) 28.dp else 32.dp
    val actionBtnSize = if (metrics.isCompactWidth) 34.dp else 38.dp
    val todaySize = if (metrics.isCompactWidth) 32.dp else 36.dp
    val titleStyle = if (metrics.isCompactWidth || metrics.isLargeFont) {
        MaterialTheme.typography.titleLarge
    } else {
        MaterialTheme.typography.headlineSmall
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(
                WindowInsets.statusBars
                    .union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 960.dp)
                .fillMaxWidth()
                .padding(
                    horizontal = metrics.horizontalPadding,
                    vertical = if (metrics.isShortHeight) 4.dp else 8.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f),
                ) {
                    val titleInteraction = remember { MutableInteractionSource() }
                    val haptic = LocalHapticFeedback.current
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(
                                interactionSource = titleInteraction,
                                indication = ripple(bounded = true),
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onTitleClick()
                                },
                            )
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                    ) {
                        AnimatedContent(
                            targetState = displayedMonth,
                            transitionSpec = {
                                val dir = if (targetState >= initialState) 1 else -1
                                (slideInHorizontally(
                                    animationSpec = spring(dampingRatio = 0.85f, stiffness = 460f),
                                ) { w -> dir * (w / 4) } + fadeIn(tween(180))) togetherWith
                                    (slideOutHorizontally(
                                        animationSpec = spring(dampingRatio = 0.9f, stiffness = 500f),
                                    ) { w -> -dir * (w / 4) } + fadeOut(tween(130))) using
                                    SizeTransform(clip = false)
                            },
                            modifier = Modifier.weight(1f, fill = false),
                            label = "header_month_title",
                        ) { ym ->
                            Text(
                                text = ym.format(titleFormatter).replaceFirstChar { it.titlecase(locale) },
                                style = titleStyle,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = stringResource(R.string.jump_to_month_title),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    if (uiState.viewMode != CalendarViewMode.SCHEDULE && !metrics.isCompactWidth) {
                        Spacer(modifier = Modifier.width(if (metrics.isCompactWidth) 2.dp else 4.dp))
                        ExpressiveIconButton(
                            onClick = { onStepPeriod(-1L) },
                            size = chevronSize,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ChevronLeft,
                                contentDescription = stringResource(R.string.previous_period),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(if (metrics.isCompactWidth) 18.dp else 20.dp),
                            )
                        }
                        ExpressiveIconButton(
                            onClick = { onStepPeriod(1L) },
                            size = chevronSize,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = stringResource(R.string.next_period),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(if (metrics.isCompactWidth) 18.dp else 20.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(if (metrics.isCompactWidth) 4.dp else 6.dp))

                // Expressive tactile Today date badge pill
                val isOnToday = uiState.selectedDate == today &&
                    (uiState.viewMode != CalendarViewMode.MONTH || uiState.visibleMonth == YearMonth.from(today))
                val todayBg by animateColorAsState(
                    targetValue = if (isOnToday) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    },
                    label = "today_pill_bg",
                )
                val todayFg by animateColorAsState(
                    targetValue = if (isOnToday) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    },
                    label = "today_pill_fg",
                )
                ExpressivePressSurface(
                    onClick = onJumpToToday,
                    shape = RoundedCornerShape(11.dp),
                    color = todayBg,
                    contentColor = todayFg,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isOnToday) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    ),
                    pressedScale = 0.88f,
                    modifier = Modifier.size(todaySize),
                ) {
                    Text(
                        text = today.dayOfMonth.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = todayFg,
                        maxLines = 1,
                        softWrap = false,
                    )
                }

                Spacer(modifier = Modifier.width(if (metrics.isCompactWidth) 2.dp else 4.dp))

                ExpressiveIconButton(
                    onClick = onOpenSearch,
                    size = actionBtnSize,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = stringResource(R.string.search),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                ExpressiveIconButton(
                    onClick = onOpenCalendarManager,
                    size = actionBtnSize,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Layers,
                        contentDescription = stringResource(R.string.calendars),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                ExpressiveIconButton(
                    onClick = onOpenSettings,
                    size = actionBtnSize,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = stringResource(R.string.settings),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(if (metrics.isShortHeight) 6.dp else 10.dp))

            ExpressiveViewModePillBar(
                selectedMode = uiState.viewMode,
                isCompact = metrics.isCompactWidth || metrics.isLargeFont,
                onSelectViewMode = onSelectViewMode,
            )
        }
    }
}

@Composable
private fun ExpressiveViewModePillBar(
    selectedMode: CalendarViewMode,
    isCompact: Boolean,
    onSelectViewMode: (CalendarViewMode) -> Unit,
) {
    val modes = remember {
        listOf(
            CalendarViewMode.MONTH to R.string.view_month,
            CalendarViewMode.WEEK to R.string.view_week,
            CalendarViewMode.DAY to R.string.view_day,
            CalendarViewMode.SCHEDULE to R.string.view_schedule,
        )
    }

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(if (isCompact) 3.dp else 4.dp),
            horizontalArrangement = Arrangement.spacedBy(if (isCompact) 2.dp else 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            modes.forEach { (mode, labelRes) ->
                val selected = mode == selectedMode
                val bgColor by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        Color.Transparent
                    },
                    label = "view_pill_bg",
                )
                val fgColor by animateColorAsState(
                    targetValue = if (selected) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    label = "view_pill_fg",
                )

                ExpressivePressSurface(
                    onClick = { onSelectViewMode(mode) },
                    shape = CircleShape,
                    color = bgColor,
                    contentColor = fgColor,
                    pressedScale = 0.94f,
                    modifier = Modifier
                        .weight(1f)
                        .height(if (isCompact) 34.dp else 36.dp),
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = fgColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = if (isCompact) 4.dp else 8.dp),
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
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    var wasImeVisible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        runCatching { focusRequester.requestFocus() }
    }
    LaunchedEffect(imeVisible) {
        if (wasImeVisible && !imeVisible) {
            focusManager.clearFocus(force = true)
        }
        wasImeVisible = imeVisible
    }
    val metrics = rememberCalendarAdaptiveMetrics()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(
                WindowInsets.statusBars
                    .union(WindowInsets.displayCutout)
                    .only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal),
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .widthIn(max = metrics.contentMaxWidth)
                .fillMaxWidth()
                .padding(
                    horizontal = if (metrics.isCompactWidth) 8.dp else 12.dp,
                    vertical = 10.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ExpressiveIconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(focusRequester),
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
                        ExpressiveIconButton(
                            onClick = { onQueryChange("") },
                            size = 36.dp,
                        ) {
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
}

@Composable
private fun SearchResultsList(
    query: String,
    results: List<EventInstance>,
    onEventClick: (EventInstance) -> Unit,
) {
    val metrics = rememberCalendarAdaptiveMetrics()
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

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = metrics.contentMaxWidth)
                .fillMaxSize(),
            contentPadding = PaddingValues(
                horizontal = metrics.horizontalPadding,
                vertical = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(
                items = results,
                key = { _, it -> "${it.eventId}_${it.startMillis}" },
            ) { index, event ->
                EventAgendaCard(
                    event = event,
                    datePrefix = event.startDate().format(dateFmt),
                    index = index,
                    count = results.size,
                    onClick = { onEventClick(event) },
                )
            }
        }
    }
}

@Composable
fun EventAgendaCard(
    event: EventInstance,
    datePrefix: String? = null,
    index: Int = 0,
    count: Int = 1,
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
    val subtitle = if (datePrefix != null) "$datePrefix \u00B7 $timeLabel" else timeLabel

    ExpressiveSegmentedItemSurface(
        index = index,
        count = count,
        onClick = onClick,
        outerRadius = 24.dp,
        innerRadius = 6.dp,
        containerColor = containerColor,
        contentColor = contentColor,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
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
                        modifier = Modifier.weight(1f, fill = false),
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

@Composable
private fun YearMonthJumpDialog(
    initialMonth: YearMonth,
    todayMonth: YearMonth,
    onDismiss: () -> Unit,
    onSelectMonth: (YearMonth) -> Unit,
    onJumpToday: () -> Unit,
) {
    var selectedYear by remember { mutableIntStateOf(initialMonth.year) }
    val locale = Locale.getDefault()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ExpressiveIconButton(
                    onClick = { selectedYear = (selectedYear - 1).coerceAtLeast(1970) },
                    size = 38.dp,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronLeft,
                        contentDescription = stringResource(R.string.previous_year),
                    )
                }
                Text(
                    text = selectedYear.toString(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                ExpressiveIconButton(
                    onClick = { selectedYear = (selectedYear + 1).coerceAtMost(2099) },
                    size = 38.dp,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = stringResource(R.string.next_year),
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                (1..12).chunked(3).forEach { rowMonths ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        rowMonths.forEach { monthNum ->
                            val ym = YearMonth.of(selectedYear, monthNum)
                            val isSelected = ym == initialMonth
                            val isTodayMonth = ym == todayMonth
                            val label = Month.of(monthNum).getDisplayName(TextStyle.SHORT, locale)
                            ExpressivePressSurface(
                                onClick = { onSelectMonth(ym) },
                                shape = RoundedCornerShape(16.dp),
                                color = when {
                                    isSelected -> MaterialTheme.colorScheme.primaryContainer
                                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                contentColor = when {
                                    isSelected -> MaterialTheme.colorScheme.onPrimaryContainer
                                    else -> MaterialTheme.colorScheme.onSurface
                                },
                                border = if (isTodayMonth && !isSelected) {
                                    BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                } else {
                                    null
                                },
                                pressedScale = 0.93f,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (isSelected || isTodayMonth) FontWeight.SemiBold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onJumpToday) {
                Text(stringResource(R.string.today))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}
