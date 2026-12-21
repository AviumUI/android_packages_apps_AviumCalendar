/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.reminder

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import org.avium.calendar.receiver.EventReminderReceiver

object ReminderScheduler {

    private const val TAG = "AviumReminderSched"
    const val ACTION_LOCAL_REMINDER = "org.avium.calendar.ACTION_LOCAL_REMINDER"
    const val EXTRA_EVENT_ID = "extra_event_id"
    const val EXTRA_EVENT_START_MILLIS = "extra_event_start_millis"

    fun scheduleReminder(
        context: Context,
        eventId: Long,
        triggerAtMillis: Long,
        eventStartMillis: Long,
    ) {
        val now = System.currentTimeMillis()
        if (triggerAtMillis <= now - 60_000L) return
        val fireAt = triggerAtMillis.coerceAtLeast(now + 2_000L)

        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val pendingIntent = buildPendingIntent(context, eventId, eventStartMillis)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fireAt, pendingIntent)
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fireAt, pendingIntent)
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact alarm denied, falling back to setAndAllowWhileIdle", e)
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fireAt, pendingIntent)
        }
    }

    fun cancelReminder(context: Context, eventId: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, EventReminderReceiver::class.java).apply {
            action = ACTION_LOCAL_REMINDER
        }
        val requestCode = ((eventId and 0x7FFFFFFFL).toInt()).coerceAtLeast(1)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private fun buildPendingIntent(
        context: Context,
        eventId: Long,
        eventStartMillis: Long,
    ): PendingIntent {
        val intent = Intent(context, EventReminderReceiver::class.java).apply {
            action = ACTION_LOCAL_REMINDER
            putExtra(EXTRA_EVENT_ID, eventId)
            putExtra(EXTRA_EVENT_START_MILLIS, eventStartMillis)
        }
        val requestCode = ((eventId and 0x7FFFFFFFL).toInt()).coerceAtLeast(1)
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
