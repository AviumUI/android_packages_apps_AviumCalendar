/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.receiver

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.avium.calendar.data.CalendarRepository
import org.avium.calendar.reminder.NotificationHelper
import org.avium.calendar.reminder.ReminderScheduler
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

class InternalReminderReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "AviumInternalRemRx"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        when (action) {
            ReminderScheduler.ACTION_DISMISS_REMINDER -> {
                val eventId = intent.getLongExtra(ReminderScheduler.EXTRA_EVENT_ID, -1L)
                if (eventId > 0L) {
                    NotificationHelper.cancelNotification(context, eventId)
                }
                return
            }
            ReminderScheduler.ACTION_SNOOZE_REMINDER -> {
                val eventId = intent.getLongExtra(ReminderScheduler.EXTRA_EVENT_ID, -1L)
                val startMillis = intent.getLongExtra(ReminderScheduler.EXTRA_EVENT_START_MILLIS, 0L)
                if (eventId > 0L) {
                    NotificationHelper.cancelNotification(context, eventId)
                    ReminderScheduler.scheduleSnoozeReminder(context, eventId, startMillis)
                }
                return
            }
            ReminderScheduler.ACTION_LOCAL_REMINDER,
            ReminderScheduler.ACTION_HORIZON_REFRESH -> Unit
            else -> return
        }

        val hasCalendarPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCalendarPerm) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (action) {
                    ReminderScheduler.ACTION_LOCAL_REMINDER -> handleLocalReminder(context, intent)
                    ReminderScheduler.ACTION_HORIZON_REFRESH -> {
                        CalendarRepository(context).rescheduleUpcomingReminders()
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error handling internal reminder broadcast $action", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun handleLocalReminder(context: Context, intent: Intent) {
        val eventId = intent.getLongExtra(ReminderScheduler.EXTRA_EVENT_ID, -1L)
        if (eventId <= 0L) return
        val overrideStart = intent.getLongExtra(ReminderScheduler.EXTRA_EVENT_START_MILLIS, 0L)
            .takeIf { it > 0L }
        val isSnooze = intent.getBooleanExtra(ReminderScheduler.EXTRA_IS_SNOOZE, false)

        val repo = CalendarRepository(context)
        val calendars = repo.loadCalendars().associateBy { it.id }
        val detail = repo.loadEventDetail(
            eventId = eventId,
            calendarsById = calendars,
        ) ?: return

        if (calendars[detail.calendarId]?.visible == false) {
            return
        }

        val zone = ZoneId.systemDefault()
        val startMillis = overrideStart ?: detail.startMillis
        val endMillis = if (detail.allDay) {
            val seriesStartDate = Instant.ofEpochMilli(detail.startMillis).atZone(zone).toLocalDate()
            val seriesEndDate = Instant.ofEpochMilli(
                if (detail.endMillis > detail.startMillis) detail.endMillis - 1L else detail.startMillis,
            ).atZone(zone).toLocalDate()
            val spanDays = (ChronoUnit.DAYS.between(seriesStartDate, seriesEndDate) + 1L).coerceAtLeast(1L)
            val occStartDate = Instant.ofEpochMilli(startMillis).atZone(zone).toLocalDate()
            occStartDate.plusDays(spanDays).atStartOfDay(zone).toInstant().toEpochMilli()
        } else {
            val rawDuration = detail.endMillis - detail.startMillis
            val duration = if (rawDuration > 0L) rawDuration.coerceAtLeast(60_000L) else 3_600_000L
            startMillis + duration
        }
        NotificationHelper.showEventReminder(
            context = context,
            eventId = detail.eventId,
            title = detail.title,
            startMillis = startMillis,
            endMillis = endMillis,
            allDay = detail.allDay,
            location = detail.location,
            bypassDedup = isSnooze,
        )
        if (!isSnooze) {
            repo.rescheduleReminderForEvent(eventId)
        }
    }
}
