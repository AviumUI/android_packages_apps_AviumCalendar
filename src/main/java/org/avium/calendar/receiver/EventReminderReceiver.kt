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
import android.provider.CalendarContract
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.avium.calendar.data.CalendarRepository
import org.avium.calendar.reminder.NotificationHelper
import org.avium.calendar.reminder.ReminderScheduler
import java.time.ZoneId

class EventReminderReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "AviumReminderRx"
    }

    override fun onReceive(context: Context, intent: Intent) {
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
            CalendarContract.CalendarAlerts.EVENT_ID,
            CalendarContract.CalendarAlerts.TITLE,
            CalendarContract.CalendarAlerts.BEGIN,
            CalendarContract.CalendarAlerts.END,
            CalendarContract.CalendarAlerts.ALL_DAY,
            CalendarContract.CalendarAlerts.EVENT_LOCATION,
        )
        val selection = "${CalendarContract.CalendarAlerts.ALARM_TIME} = ? AND " +
            "${CalendarContract.CalendarAlerts.STATE} != ?"
        val args = arrayOf(
            alarmTime.toString(),
            CalendarContract.CalendarAlerts.STATE_DISMISSED.toString(),
        )
        val zone = ZoneId.systemDefault()
        val notifiedEventIds = mutableListOf<Long>()

        context.contentResolver.query(
            CalendarContract.CalendarAlerts.CONTENT_URI_BY_INSTANCE,
            projection,
            selection,
            args,
            null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val eventId = cursor.getLong(0)
                val title = cursor.getString(1).orEmpty()
                val rawBegin = cursor.getLong(2)
                val rawEnd = cursor.getLong(3)
                val allDay = cursor.getInt(4) != 0
                val location = cursor.getString(5).orEmpty()
                val (normBegin, normEnd) = CalendarRepository.normalizeEventMillis(
                    rawBegin = rawBegin,
                    rawEnd = rawEnd,
                    allDay = allDay,
                    zone = zone,
                )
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
        if (notifiedEventIds.isNotEmpty()) {
            val repo = CalendarRepository(context)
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

        val repo = CalendarRepository(context)
        val calendars = repo.loadCalendars().associateBy { it.id }
        val detail = repo.loadEventDetail(
            eventId = eventId,
            calendarsById = calendars,
        ) ?: return

        val startMillis = overrideStart ?: detail.startMillis
        val rawDuration = detail.endMillis - detail.startMillis
        val duration = when {
            rawDuration > 0L -> rawDuration.coerceAtLeast(60_000L)
            detail.allDay -> 86_400_000L
            else -> 3_600_000L
        }
        NotificationHelper.showEventReminder(
            context = context,
            eventId = detail.eventId,
            title = detail.title,
            startMillis = startMillis,
            endMillis = startMillis + duration,
            allDay = detail.allDay,
            location = detail.location,
        )
        repo.rescheduleReminderForEvent(eventId)
    }
}
