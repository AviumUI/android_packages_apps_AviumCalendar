/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.avium.calendar.ui.CalendarHomeScreen
import org.avium.calendar.ui.CalendarManagerSheet
import org.avium.calendar.ui.EventDetailSheet
import org.avium.calendar.ui.EventEditorScreen
import org.avium.calendar.ui.PermissionScreen
import org.avium.calendar.ui.theme.AviumCalendarTheme

class CalendarActivity : ComponentActivity() {

    private lateinit var controller: CalendarController
    private var permanentlyDenied by mutableStateOf(false)

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        val granted = hasCalendarPermissions()
        permanentlyDenied = !granted &&
            !shouldShowRequestPermissionRationale(Manifest.permission.READ_CALENDAR) &&
            !shouldShowRequestPermissionRationale(Manifest.permission.WRITE_CALENDAR)
        controller.onPermissionChanged(granted)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        controller = CalendarController(applicationContext)
        val granted = hasCalendarPermissions()
        controller.onPermissionChanged(granted)
        controller.handleIntent(intent)

        if (!granted) {
            requestCalendarAndNotificationPermissions()
        } else {
            requestNotificationPermissionIfNeeded()
        }

        setContent {
            AviumCalendarTheme {
                val uiState by controller.uiState.collectAsStateWithLifecycle()

                if (!uiState.hasCalendarPermission) {
                    PermissionScreen(
                        showOpenSettings = permanentlyDenied,
                        onRequestPermission = { requestCalendarAndNotificationPermissions() },
                        onOpenSettings = { openAppSettings() },
                    )
                } else {
                    val activeDraft = uiState.editorDraft
                    if (activeDraft != null) {
                        BackHandler { controller.dismissEventEditor() }
                        EventEditorScreen(
                            initialDraft = activeDraft,
                            writableCalendars = uiState.calendars.filter { it.canWrite },
                            onSave = { controller.saveEvent(it) },
                            onDismiss = { controller.dismissEventEditor() },
                        )
                    } else {
                        if (uiState.isSearchOpen) {
                            BackHandler { controller.setSearchOpen(false) }
                        }
                        CalendarHomeScreen(
                            uiState = uiState,
                            onSelectViewMode = controller::selectViewMode,
                            onSelectDate = controller::selectDate,
                            onVisibleMonthChanged = controller::onVisibleMonthChanged,
                            onJumpToToday = controller::jumpToToday,
                            onStepPeriod = controller::stepPeriod,
                            onSetSearchOpen = controller::setSearchOpen,
                            onSearchQueryChange = controller::updateSearchQuery,
                            onEventClick = controller::openEventDetail,
                            onCreateEvent = { date, hour -> controller.openNewEventEditor(date, hour) },
                            onOpenCalendarManager = { controller.setCalendarManagerVisible(true) },
                            onSnackbarConsumed = controller::consumeSnackbar,
                        )

                        val detail = uiState.selectedEventDetail
                        if (detail != null) {
                            EventDetailSheet(
                                detail = detail,
                                onDismiss = controller::dismissEventDetail,
                                onEdit = { controller.openEditEventEditor(detail) },
                                onDelete = { controller.deleteEvent(detail.eventId) },
                            )
                        }

                        if (uiState.showCalendarManager) {
                            CalendarManagerSheet(
                                calendars = uiState.calendars,
                                onDismiss = { controller.setCalendarManagerVisible(false) },
                                onToggleCalendar = controller::toggleCalendarVisibility,
                                onCreateLocalCalendar = controller::createLocalCalendar,
                            )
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
        controller.onPermissionChanged(granted)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        controller.handleIntent(intent)
    }

    override fun onDestroy() {
        controller.destroy()
        super.onDestroy()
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

    private fun requestCalendarAndNotificationPermissions() {
        val permissions = buildList {
            add(Manifest.permission.READ_CALENDAR)
            add(Manifest.permission.WRITE_CALENDAR)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
        permissionLauncher.launch(permissions)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                permissionLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            }
        }
    }

    private fun openAppSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        )
        startActivity(intent)
    }
}
