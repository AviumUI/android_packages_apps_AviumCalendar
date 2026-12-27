/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.ui

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import kotlin.math.exp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButtonMenu
import androidx.compose.material3.FloatingActionButtonMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleFloatingActionButton
import androidx.compose.material3.ToggleFloatingActionButtonDefaults.animateIcon
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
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
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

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
 * Material 3 Expressive segmented list card backed by official
 * [ListItemDefaults.segmentedShapes] with press morphing, subtle spring scale,
 * bounded ripple, and crisp haptic response.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveSegmentedItemSurface(
    index: Int,
    count: Int,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    outerRadius: Dp = 20.dp,
    innerRadius: Dp = 4.dp,
    containerColor: Color = MaterialTheme.colorScheme.surfaceBright,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    hapticEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    val interactive = onClick != null && enabled
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val activePressed = isPressed && interactive
    val haptic = LocalHapticFeedback.current

    val safeCount = count.coerceAtLeast(1)
    val safeIndex = index.coerceIn(0, safeCount - 1)
    val baseShapes = ListItemDefaults.shapes(
        shape = RoundedCornerShape(innerRadius.coerceAtLeast(0.dp)),
        pressedShape = RoundedCornerShape(outerRadius.coerceAtMost(14.dp)),
    )
    val segmentedShapes = ListItemDefaults.segmentedShapes(
        index = safeIndex,
        count = safeCount,
        defaultShapes = baseShapes,
    )
    val activeShape = if (activePressed) segmentedShapes.pressedShape else segmentedShapes.shape

    val pressScale by animateFloatAsState(
        targetValue = if (activePressed) 0.985f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 560f),
        label = "cal_md3e_seg_scale",
    )

    Surface(
        shape = activeShape,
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
    containerColor: Color = Color.Transparent,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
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

    Surface(
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier
            .size(size)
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
 * Android 17 Settings Material 3 Expressive Switch with Check/Close thumb glyphs.
 */
@Composable
fun ExpressiveSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        thumbContent = {
            Icon(
                imageVector = if (checked) Icons.Rounded.Check else Icons.Rounded.Close,
                contentDescription = null,
                modifier = Modifier.size(SwitchDefaults.IconSize),
                tint = if (checked) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
            )
        },
    )
}

/**
 * Android 17 Settings Material 3 Expressive category header.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLargeEmphasized,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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
    onRefresh: () -> Unit = {},
    onSnackbarConsumed: () -> Unit,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val haptic = LocalHapticFeedback.current
    var showJumpDialog by remember { mutableStateOf(false) }
    var fabMenuExpanded by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(uiState.isSearchOpen) {
        if (uiState.isSearchOpen && fabMenuExpanded) {
            fabMenuExpanded = false
        }
    }

    BackHandler(enabled = fabMenuExpanded) {
        fabMenuExpanded = false
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onSnackbarConsumed()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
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
                                isRefreshing = uiState.isLoading,
                                onRefresh = onRefresh,
                                onEventClick = onEventClick,
                                onAddEvent = { onCreateEvent(uiState.selectedDate, null) },
                            )
                        }
                    }
                }

                if (uiState.isLoading && uiState.viewMode != CalendarViewMode.SCHEDULE) {
                    LinearWavyProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter),
                    )
                }
            }
        }

        // Subtle scrim behind expanded FloatingActionButtonMenu to dismiss on outside tap
        AnimatedVisibility(
            visible = fabMenuExpanded && !uiState.isSearchOpen,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.28f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { fabMenuExpanded = false },
                    ),
            )
        }

        // Official MD3E FloatingActionButtonMenu + ToggleFloatingActionButton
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
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
        ) {
            FloatingActionButtonMenu(
                expanded = fabMenuExpanded,
                button = {
                    ToggleFloatingActionButton(
                        checked = fabMenuExpanded,
                        onCheckedChange = { expanded ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            fabMenuExpanded = expanded
                        },
                    ) {
                        val imageVector by remember {
                            derivedStateOf {
                                if (checkedProgress > 0.5f) Icons.Rounded.Close else Icons.Rounded.Add
                            }
                        }
                        Icon(
                            painter = rememberVectorPainter(imageVector),
                            contentDescription = stringResource(
                                if (fabMenuExpanded) R.string.close else R.string.new_event,
                            ),
                            modifier = Modifier.animateIcon({ checkedProgress }),
                        )
                    }
                },
            ) {
                FloatingActionButtonMenuItem(
                    onClick = {
                        fabMenuExpanded = false
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onCreateEvent(uiState.selectedDate, null)
                    },
                    text = {
                        Text(
                            text = stringResource(R.string.new_event),
                            style = MaterialTheme.typography.labelLargeEmphasized,
                        )
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                        )
                    },
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                FloatingActionButtonMenuItem(
                    onClick = {
                        fabMenuExpanded = false
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onJumpToToday()
                    },
                    text = {
                        Text(
                            text = stringResource(R.string.today),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Today,
                            contentDescription = null,
                        )
                    },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                FloatingActionButtonMenuItem(
                    onClick = {
                        fabMenuExpanded = false
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenCalendarManager()
                    },
                    text = {
                        Text(
                            text = stringResource(R.string.manage_calendars),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Layers,
                            contentDescription = null,
                        )
                    },
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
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

    val actionBtnSize = if (metrics.isCompactWidth) 36.dp else 40.dp
    val todaySize = if (metrics.isCompactWidth) 32.dp else 36.dp
    val titleStyle = if (metrics.isCompactWidth || metrics.isLargeFont) {
        MaterialTheme.typography.titleLargeEmphasized
    } else {
        MaterialTheme.typography.headlineSmallEmphasized
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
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
                            .clip(RoundedCornerShape(14.dp))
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

                    // Show prev/next chevrons ONLY on wide screens (>= 600dp); phones swipe smoothly!
                    if (uiState.viewMode != CalendarViewMode.SCHEDULE && metrics.isWideWidth) {
                        Spacer(modifier = Modifier.width(6.dp))
                        ExpressiveIconButton(
                            onClick = { onStepPeriod(-1L) },
                            size = 36.dp,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ChevronLeft,
                                contentDescription = stringResource(R.string.previous_period),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        ExpressiveIconButton(
                            onClick = { onStepPeriod(1L) },
                            size = 36.dp,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = stringResource(R.string.next_period),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(if (metrics.isCompactWidth) 6.dp else 10.dp))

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
                        style = MaterialTheme.typography.labelLargeEmphasized.copy(
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ExpressiveViewModePillBar(
    selectedMode: CalendarViewMode,
    isCompact: Boolean,
    onSelectViewMode: (CalendarViewMode) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val modes = remember {
        listOf(
            CalendarViewMode.MONTH to R.string.view_month,
            CalendarViewMode.WEEK to R.string.view_week,
            CalendarViewMode.DAY to R.string.view_day,
            CalendarViewMode.SCHEDULE to R.string.view_schedule,
        )
    }

    Row(
        modifier = Modifier
            .widthIn(max = 560.dp)
            .fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        modes.forEachIndexed { index, (mode, labelRes) ->
            val selected = mode == selectedMode
            val shapes = when (index) {
                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                modes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            FilledTonalToggleButton(
                checked = selected,
                onCheckedChange = {
                    if (!selected) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectViewMode(mode)
                    }
                },
                shapes = shapes,
                colors = ToggleButtonDefaults.filledTonalToggleButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceBright,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    checkedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    checkedContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
                contentPadding = PaddingValues(
                    horizontal = if (isCompact) 4.dp else 10.dp,
                    vertical = 0.dp,
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(if (isCompact) 36.dp else 40.dp),
            ) {
                Text(
                    text = stringResource(labelRes),
                    style = if (selected) {
                        MaterialTheme.typography.labelLargeEmphasized
                    } else {
                        MaterialTheme.typography.labelLarge
                    },
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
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
            .background(MaterialTheme.colorScheme.surfaceContainer)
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
            ExpressiveIconButton(
                onClick = onClose,
                size = 40.dp,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.back),
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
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
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceBright,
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
                style = MaterialTheme.typography.titleMediumEmphasized,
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
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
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
        outerRadius = 20.dp,
        innerRadius = 4.dp,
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

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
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
        shape = RoundedCornerShape(28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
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
                    style = MaterialTheme.typography.headlineSmallEmphasized,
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
                                    else -> MaterialTheme.colorScheme.surfaceBright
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
            Button(
                onClick = onJumpToday,
                shapes = ButtonDefaults.shapes(),
            ) {
                Text(stringResource(R.string.today))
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
}

private enum class AviumPtrPhase {
    IDLE,
    PULLING,
    READY,
    REFRESHING,
    DONE,
}

/**
 * Custom MD3E elastic pull-to-refresh container with rubber-band resistance,
 * content displacement, threshold haptic detent, official ContainedLoadingIndicator
 * morphing, and brief completion confirmation before spring-back.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AviumPullToRefreshBox(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val motionScheme = MaterialTheme.motionScheme

    val triggerPx = with(density) { 74.dp.toPx() }
    val maxPullPx = with(density) { 124.dp.toPx() }
    val restingPx = with(density) { 64.dp.toPx() }

    val latestEnabled by rememberUpdatedState(enabled)
    val latestOnRefresh by rememberUpdatedState(onRefresh)
    val latestIsRefreshing by rememberUpdatedState(isRefreshing)

    val offsetAnim = remember { Animatable(0f) }
    var rawPullPx by remember { mutableFloatStateOf(0f) }
    var phase by remember { mutableStateOf(AviumPtrPhase.IDLE) }

    fun rubberBand(raw: Float): Float {
        if (raw <= 0f) return 0f
        return (maxPullPx * (1.0 - exp((-raw / (maxPullPx * 1.35f)).toDouble()))).toFloat()
    }

    LaunchedEffect(phase) {
        when (phase) {
            AviumPtrPhase.REFRESHING -> {
                val startedAt = SystemClock.uptimeMillis()
                val minVisualMs = 460L
                // Give ViewModel a short grace window to flip isRefreshing -> true, then wait for completion.
                delay(140L)
                if (latestIsRefreshing) {
                    withTimeoutOrNull(3500L) {
                        snapshotFlow { latestIsRefreshing }.first { !it }
                    }
                }
                val remaining = (minVisualMs - (SystemClock.uptimeMillis() - startedAt)).coerceAtLeast(0L)
                if (remaining > 0L) delay(remaining)
                phase = AviumPtrPhase.DONE
            }
            AviumPtrPhase.DONE -> {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                delay(420L)
                rawPullPx = 0f
                offsetAnim.animateTo(
                    targetValue = 0f,
                    animationSpec = motionScheme.defaultSpatialSpec(),
                )
                phase = AviumPtrPhase.IDLE
            }
            else -> Unit
        }
    }

    val nestedScrollConnection = remember(triggerPx, maxPullPx, restingPx, motionScheme) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!latestEnabled || source != NestedScrollSource.UserInput) return Offset.Zero
                if ((phase == AviumPtrPhase.PULLING || phase == AviumPtrPhase.READY) && available.y < 0f && rawPullPx > 0f) {
                    val prevVisual = offsetAnim.value
                    rawPullPx = (rawPullPx + available.y).coerceAtLeast(0f)
                    val newVisual = rubberBand(rawPullPx)
                    scope.launch { offsetAnim.snapTo(newVisual) }
                    if (newVisual <= 0.5f) {
                        phase = AviumPtrPhase.IDLE
                    } else if (newVisual < triggerPx && phase == AviumPtrPhase.READY) {
                        phase = AviumPtrPhase.PULLING
                    }
                    return Offset(0f, (newVisual - prevVisual).coerceAtLeast(available.y))
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (!latestEnabled || source != NestedScrollSource.UserInput) return Offset.Zero
                if (phase == AviumPtrPhase.REFRESHING || phase == AviumPtrPhase.DONE) return Offset.Zero
                if (available.y > 0f) {
                    rawPullPx = (rawPullPx + available.y).coerceAtMost(maxPullPx * 5f)
                    val newVisual = rubberBand(rawPullPx)
                    scope.launch { offsetAnim.snapTo(newVisual) }
                    if (newVisual >= triggerPx) {
                        if (phase != AviumPtrPhase.READY) {
                            phase = AviumPtrPhase.READY
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    } else if (newVisual > 1f) {
                        phase = AviumPtrPhase.PULLING
                    }
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!latestEnabled) return Velocity.Zero
                return when (phase) {
                    AviumPtrPhase.READY -> {
                        phase = AviumPtrPhase.REFRESHING
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        latestOnRefresh()
                        scope.launch {
                            offsetAnim.animateTo(
                                targetValue = restingPx,
                                animationSpec = motionScheme.fastSpatialSpec(),
                            )
                        }
                        Velocity(0f, available.y)
                    }
                    AviumPtrPhase.PULLING -> {
                        rawPullPx = 0f
                        phase = AviumPtrPhase.IDLE
                        scope.launch {
                            offsetAnim.animateTo(
                                targetValue = 0f,
                                animationSpec = motionScheme.defaultSpatialSpec(),
                            )
                        }
                        Velocity(0f, available.y)
                    }
                    else -> Velocity.Zero
                }
            }
        }
    }

    val currentOffset = offsetAnim.value
    val pullProgress = (currentOffset / triggerPx).coerceIn(0f, 1f)
    val pillScale by animateFloatAsState(
        targetValue = when (phase) {
            AviumPtrPhase.READY -> 1.06f
            AviumPtrPhase.DONE -> 1.03f
            else -> 1f
        },
        animationSpec = motionScheme.fastSpatialSpec(),
        label = "avium_ptr_pill_scale",
    )
    val pillBg by animateColorAsState(
        targetValue = when (phase) {
            AviumPtrPhase.READY -> MaterialTheme.colorScheme.primaryContainer
            AviumPtrPhase.REFRESHING -> MaterialTheme.colorScheme.secondaryContainer
            AviumPtrPhase.DONE -> MaterialTheme.colorScheme.primaryContainer
            else -> MaterialTheme.colorScheme.surfaceContainerHighest
        },
        animationSpec = motionScheme.fastEffectsSpec(),
        label = "avium_ptr_pill_bg",
    )
    val pillFg by animateColorAsState(
        targetValue = when (phase) {
            AviumPtrPhase.READY -> MaterialTheme.colorScheme.onPrimaryContainer
            AviumPtrPhase.REFRESHING -> MaterialTheme.colorScheme.onSecondaryContainer
            AviumPtrPhase.DONE -> MaterialTheme.colorScheme.onPrimaryContainer
            else -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = motionScheme.fastEffectsSpec(),
        label = "avium_ptr_pill_fg",
    )

    Box(
        modifier = modifier
            .clipToBounds()
            .nestedScroll(nestedScrollConnection),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = currentOffset
                },
            content = content,
        )

        if (currentOffset > 2f || phase == AviumPtrPhase.REFRESHING || phase == AviumPtrPhase.DONE) {
            val revealAlpha = (currentOffset / (triggerPx * 0.42f)).coerceIn(0f, 1f)
            val revealScale = (0.72f + 0.28f * revealAlpha) * pillScale
            Surface(
                shape = CircleShape,
                color = pillBg,
                contentColor = pillFg,
                tonalElevation = 3.dp,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        val centerY = (currentOffset - size.height) * 0.5f
                        translationY = centerY.coerceAtLeast(with(density) { 6.dp.toPx() })
                        alpha = revealAlpha
                        scaleX = revealScale
                        scaleY = revealScale
                    },
            ) {
                Row(
                    modifier = Modifier.padding(start = 6.dp, end = 14.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when (phase) {
                        AviumPtrPhase.REFRESHING -> {
                            ContainedLoadingIndicator(
                                modifier = Modifier.size(28.dp),
                                containerColor = pillFg.copy(alpha = 0.14f),
                                indicatorColor = pillFg,
                            )
                        }
                        AviumPtrPhase.DONE -> {
                            Box(
                                modifier = Modifier.size(28.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = pillFg,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                        else -> {
                            ContainedLoadingIndicator(
                                progress = { pullProgress },
                                modifier = Modifier.size(28.dp),
                                containerColor = pillFg.copy(alpha = 0.12f),
                                indicatorColor = pillFg,
                            )
                        }
                    }

                    AnimatedContent(
                        targetState = phase,
                        transitionSpec = {
                            (fadeIn() + scaleIn(initialScale = 0.94f)) togetherWith
                                (fadeOut() + scaleOut(targetScale = 0.94f))
                        },
                        label = "avium_ptr_label",
                    ) { curPhase ->
                        val labelRes = when (curPhase) {
                            AviumPtrPhase.READY -> org.avium.calendar.R.string.avium_ptr_release
                            AviumPtrPhase.REFRESHING -> org.avium.calendar.R.string.avium_ptr_refreshing
                            AviumPtrPhase.DONE -> org.avium.calendar.R.string.avium_ptr_done
                            else -> org.avium.calendar.R.string.avium_ptr_pull
                        }
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = if (curPhase == AviumPtrPhase.READY || curPhase == AviumPtrPhase.DONE) {
                                    FontWeight.SemiBold
                                } else {
                                    FontWeight.Medium
                                },
                            ),
                            color = pillFg,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}
