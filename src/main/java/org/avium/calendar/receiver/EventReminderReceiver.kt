/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.receiver

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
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

class EventReminderReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "AviumReminderRx"
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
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
        }

        val hasCalendarPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasCalendarPerm) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    CalendarContract.ACTION_EVENT_REMINDER -> handleProviderReminder(context, intent)
                    ReminderScheduler.ACTION_LOCAL_REMINDER -> handleLocalReminder(context, intent)
                    ReminderScheduler.ACTION_HORIZON_REFRESH,
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED,
                    Intent.ACTION_MY_PACKAGE_REPLACED -> {
                        CalendarRepository(context).rescheduleUpcomingReminders()
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error handling reminder broadcast ${intent.action}", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private suspend fun handleProviderReminder(context: Context, intent: Intent) {
        val alarmTime = intent.data?.lastPathSegment?.toLongOrNull() ?: return
        val projection = arrayOf(
            CalendarContract.CalendarAlerts._ID,
            CalendarContract.CalendarAlerts.EVENT_ID,
            CalendarContract.CalendarAlerts.TITLE,
            CalendarContract.CalendarAlerts.BEGIN,
            CalendarContract.CalendarAlerts.END,
            CalendarContract.CalendarAlerts.ALL_DAY,
            CalendarContract.CalendarAlerts.EVENT_LOCATION,
            CalendarContract.CalendarAlerts.STATE,
        )
        val selection = "${CalendarContract.CalendarAlerts.ALARM_TIME} = ? AND " +
            "${CalendarContract.CalendarAlerts.STATE} != ?"
        val args = arrayOf(
            alarmTime.toString(),
            CalendarContract.CalendarAlerts.STATE_DISMISSED.toString(),
        )
        val zone = ZoneId.systemDefault()
        val repo = CalendarRepository(context)
        val notifiedEventIds = mutableListOf<Long>()
        val scheduledAlertIdsToMarkFired = mutableListOf<Long>()
        val now = System.currentTimeMillis()

        context.contentResolver.query(
            CalendarContract.CalendarAlerts.CONTENT_URI_BY_INSTANCE,
            projection,
            selection,
            args,
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val alertId = cursor.getLong(0)
                val eventId = cursor.getLong(1)
                val title = cursor.getString(2).orEmpty()
                val rawBegin = cursor.getLong(3)
                val rawEnd = cursor.getLong(4)
                val allDay = cursor.getInt(5) != 0
                val location = cursor.getString(6).orEmpty()
                val state = cursor.getInt(7)
                val (normBegin, normEnd) = CalendarRepository.normalizeEventMillis(
                    rawBegin = rawBegin,
                    rawEnd = rawEnd,
                    allDay = allDay,
                    zone = zone,
                )

                if (state == CalendarContract.CalendarAlerts.STATE_SCHEDULED) {
                    scheduledAlertIdsToMarkFired.add(alertId)
                }

                // CalendarProvider calculates all-day alarms in UTC, which fires hours early or late in local timezones.
                // Defer premature UTC broadcasts to our unified local 09:00 alarm instead of waking the user at odd hours.
                if (allDay) {
                    val reminders = repo.loadRemindersForEvent(eventId)
                    val earliestLocalTrigger = reminders
                        .map { CalendarRepository.computeReminderTriggerMillis(normBegin, it, true, zone) }
                        .minOrNull()
                    if (earliestLocalTrigger != null && now < earliestLocalTrigger - 5 * 60_000L) {
                        ReminderScheduler.scheduleReminder(
                            context = context,
                            eventId = eventId,
                            triggerAtMillis = earliestLocalTrigger,
                            eventStartMillis = normBegin,
                        )
                        continue
                    }
                }

                ReminderScheduler.cancelReminder(context, eventId)
                NotificationHelper.showEventReminder(
                    context = context,
                    eventId = eventId,
                    title = title,
                    startMillis = normBegin,
                    endMillis = normEnd,
                    allDay = allDay,
                    location = location,
                )
                notifiedEventIds.add(eventId)
            }
        }
        if (scheduledAlertIdsToMarkFired.isNotEmpty() &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            val firedValues = ContentValues().apply {
                put(CalendarContract.CalendarAlerts.STATE, CalendarContract.CalendarAlerts.STATE_FIRED)
            }
            for (alertId in scheduledAlertIdsToMarkFired) {
                runCatching {
                    val alertUri = ContentUris.withAppendedId(CalendarContract.CalendarAlerts.CONTENT_URI, alertId)
                    context.contentResolver.update(alertUri, firedValues, null, null)
                }
            }
        }
        if (notifiedEventIds.isNotEmpty()) {
            for (eventId in notifiedEventIds.distinct()) {
                repo.rescheduleReminderForEvent(eventId)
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
