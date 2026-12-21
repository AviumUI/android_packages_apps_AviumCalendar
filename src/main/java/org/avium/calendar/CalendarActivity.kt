/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.avium.calendar.data.EventDraft
import org.avium.calendar.ui.CalendarHomeScreen
import org.avium.calendar.ui.CalendarManagerSheet
import org.avium.calendar.ui.CalendarSettingsSheet
import org.avium.calendar.ui.EventDetailSheet
import org.avium.calendar.ui.EventEditorScreen
import org.avium.calendar.ui.PermissionScreen
import org.avium.calendar.ui.theme.AviumCalendarTheme

class CalendarActivity : ComponentActivity() {

    private lateinit var controller: CalendarController
    private var permanentlyDenied by mutableStateOf(false)
    private var userInitiatedPermissionRequest = false

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        val granted = hasCalendarPermissions()
        val nowPermanentlyDenied = !granted &&
            !shouldShowRequestPermissionRationale(Manifest.permission.READ_CALENDAR) &&
            !shouldShowRequestPermissionRationale(Manifest.permission.WRITE_CALENDAR)
        permanentlyDenied = nowPermanentlyDenied
        controller.onPermissionChanged(granted)
        if (nowPermanentlyDenied && userInitiatedPermissionRequest) {
            openAppSettings(showGuidanceToast = true)
        }
        userInitiatedPermissionRequest = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return CalendarController(applicationContext) as T
            }
        }
        controller = ViewModelProvider(this, factory)[CalendarController::class.java]

        val granted = hasCalendarPermissions()
        controller.onPermissionChanged(granted)
        if (!granted) {
            val prefs = getSharedPreferences("avium_calendar_prefs", Context.MODE_PRIVATE)
            if (prefs.getBoolean("asked_calendar_permission", false) &&
                !shouldShowRequestPermissionRationale(Manifest.permission.READ_CALENDAR) &&
                !shouldShowRequestPermissionRationale(Manifest.permission.WRITE_CALENDAR)
            ) {
                permanentlyDenied = true
            }
        }
        if (savedInstanceState == null) {
            controller.handleIntent(intent)
            if (!granted) {
                if (!permanentlyDenied) {
                    requestCalendarAndNotificationPermissions(userInitiated = false)
                }
            } else {
                requestNotificationPermissionOnceIfNeeded()
            }
        }

        setContent {
            AviumCalendarTheme {
                val uiState by controller.uiState.collectAsStateWithLifecycle()

                if (!uiState.hasCalendarPermission) {
                    PermissionScreen(
                        showOpenSettings = permanentlyDenied,
                        onRequestPermission = { requestCalendarAndNotificationPermissions(userInitiated = true) },
                        onOpenSettings = { openAppSettings(showGuidanceToast = true) },
                    )
                } else {
                    var lastDraft by remember { mutableStateOf<EventDraft?>(null) }
                    if (uiState.editorDraft != null) {
                        lastDraft = uiState.editorDraft
                    }

                    Box(modifier = Modifier.fillMaxSize()) {
                        if (uiState.isSearchOpen && uiState.editorDraft == null) {
                            BackHandler { controller.setSearchOpen(false) }
                        }

                        CalendarHomeScreen(
                            uiState = uiState,
                            onSelectViewMode = controller::selectViewMode,
                            onSelectDate = controller::selectDate,
                            onVisibleMonthChanged = controller::onVisibleMonthChanged,
                            onJumpToYearMonth = controller::jumpToYearMonth,
                            onJumpToToday = controller::jumpToToday,
                            onStepPeriod = controller::stepPeriod,
                            onSetSearchOpen = controller::setSearchOpen,
                            onSearchQueryChange = controller::updateSearchQuery,
                            onEventClick = controller::openEventDetail,
                            onCreateEvent = { date, hour -> controller.openNewEventEditor(date, hour) },
                            onOpenCalendarManager = { controller.setCalendarManagerVisible(true) },
                            onOpenSettings = { controller.setSettingsVisible(true) },
                            onRefresh = controller::refreshNow,
                            onSnackbarConsumed = controller::consumeSnackbar,
                        )

                        val detail = uiState.selectedEventDetail
                        if (detail != null && uiState.editorDraft == null) {
                            EventDetailSheet(
                                detail = detail,
                                onDismiss = controller::dismissEventDetail,
                                onEdit = { scopeChoice -> controller.openEditEventEditor(detail, scopeChoice) },
                                onDeleteSingleOccurrence = { controller.deleteSingleOccurrence(detail) },
                                onDeleteSeries = { controller.deleteEvent(detail.eventId) },
                            )
                        }

                        if (uiState.showCalendarManager && uiState.editorDraft == null) {
                            CalendarManagerSheet(
                                calendars = uiState.calendars,
                                onDismiss = { controller.setCalendarManagerVisible(false) },
                                onToggleCalendar = controller::toggleCalendarVisibility,
                                onCreateLocalCalendar = controller::createLocalCalendar,
                                onUpdateLocalCalendar = controller::updateLocalCalendar,
                                onDeleteLocalCalendar = controller::deleteLocalCalendar,
                            )
                        }

                        if (uiState.showSettings && uiState.editorDraft == null) {
                            CalendarSettingsSheet(
                                firstDayPref = uiState.firstDayOfWeekPref,
                                showLunar = uiState.showLunar,
                                showChinaHolidays = uiState.showChinaHolidays,
                                autoSyncChinaHolidays = uiState.autoSyncChinaHolidays,
                                showWeekNumbers = uiState.showWeekNumbers,
                                isSyncingChinaHolidays = uiState.isSyncingChinaHolidays,
                                chinaHolidaysLastSyncMs = uiState.chinaHolidaysLastSyncMs,
                                chinaHolidaysRevision = uiState.chinaHolidaysRevision,
                                defaultReminderMinutes = uiState.defaultReminderMinutes,
                                onDismiss = { controller.setSettingsVisible(false) },
                                onFirstDayPrefChange = controller::setFirstDayOfWeekPref,
                                onShowLunarChange = controller::setShowLunar,
                                onShowChinaHolidaysChange = controller::setShowChinaHolidays,
                                onAutoSyncChinaHolidaysChange = controller::setAutoSyncChinaHolidays,
                                onSyncChinaHolidaysNow = { controller.syncChinaHolidaysNow(userInitiated = true) },
                                onShowWeekNumbersChange = controller::setShowWeekNumbers,
                                onDefaultReminderChange = controller::setDefaultReminderMinutes,
                            )
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = uiState.editorDraft != null,
                            enter = slideInVertically(
                                animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
                            ) { it / 4 } + fadeIn(tween(200)) + scaleIn(
                                initialScale = 0.96f,
                                animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
                            ),
                            exit = slideOutVertically(
                                animationSpec = spring(dampingRatio = 0.92f, stiffness = 460f),
                            ) { it / 5 } + fadeOut(tween(160)) + scaleOut(
                                targetScale = 0.97f,
                                animationSpec = tween(160),
                            ),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            val renderDraft = uiState.editorDraft ?: lastDraft
                            if (renderDraft != null) {
                                EventEditorScreen(
                                    draft = renderDraft,
                                    isActive = uiState.editorDraft != null,
                                    hasUnsavedChanges = uiState.hasUnsavedEditorChanges,
                                    defaultTimedReminderMinutes = uiState.defaultReminderMinutes,
                                    writableCalendars = uiState.calendars.filter { it.canWrite },
                                    isSaving = uiState.isSaving,
                                    onDraftChange = controller::updateEditorDraft,
                                    onSave = { controller.saveEvent(it) },
                                    onDismiss = { controller.dismissEventEditor() },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        val granted = hasCalendarPermissions()
        if (granted) {
            permanentlyDenied = false
        }
        controller.onResume(granted)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        controller.handleIntent(intent)
    }

    private fun hasCalendarPermissions(): Boolean {
        val read = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.READ_CALENDAR,
        ) == PackageManager.PERMISSION_GRANTED
        val write = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.WRITE_CALENDAR,
        ) == PackageManager.PERMISSION_GRANTED
        return read && write
    }

    private fun requestCalendarAndNotificationPermissions(userInitiated: Boolean = true) {
        if (userInitiated && permanentlyDenied) {
            openAppSettings(showGuidanceToast = true)
            return
        }
        val prefs = getSharedPreferences("avium_calendar_prefs", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("asked_calendar_permission", true).apply()
        userInitiatedPermissionRequest = userInitiated
        val permissions = buildList {
            add(Manifest.permission.READ_CALENDAR)
            add(Manifest.permission.WRITE_CALENDAR)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
        permissionLauncher.launch(permissions)
    }

    private fun requestNotificationPermissionOnceIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                val prefs = getSharedPreferences("avium_calendar_prefs", Context.MODE_PRIVATE)
                if (!prefs.getBoolean("asked_notification_permission", false)) {
                    prefs.edit().putBoolean("asked_notification_permission", true).apply()
                    permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                }
            }
        }
    }

    private fun openAppSettings(showGuidanceToast: Boolean = false) {
        if (showGuidanceToast) {
            Toast.makeText(this, R.string.permission_denied_settings_toast, Toast.LENGTH_LONG).show()
        }
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        )
        startActivity(intent)
    }
}
