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
import org.avium.calendar.receiver.InternalReminderReceiver

object ReminderScheduler {

    private const val TAG = "AviumReminderSched"
    const val ACTION_LOCAL_REMINDER = "org.avium.calendar.ACTION_LOCAL_REMINDER"
    const val ACTION_SNOOZE_REMINDER = "org.avium.calendar.ACTION_SNOOZE_REMINDER"
    const val ACTION_DISMISS_REMINDER = "org.avium.calendar.ACTION_DISMISS_REMINDER"
    const val ACTION_HORIZON_REFRESH = "org.avium.calendar.ACTION_HORIZON_REFRESH"
    const val EXTRA_EVENT_ID = "extra_event_id"
    const val EXTRA_EVENT_START_MILLIS = "extra_event_start_millis"
    const val EXTRA_IS_SNOOZE = "extra_is_snooze"
    const val SNOOZE_DURATION_MILLIS = 10 * 60_000L
    // Keep well below Android's 500 concurrent alarms per UID limit, reserving headroom for snoozes and horizon refresh.
    const val MAX_SCHEDULED_EVENT_ALARMS = 400
    private const val HORIZON_REQUEST_CODE = 0x3FFFFFFE

    fun scheduleReminder(
        context: Context,
        eventId: Long,
        triggerAtMillis: Long,
        eventStartMillis: Long,
    ): Boolean {
        val now = System.currentTimeMillis()
        if (triggerAtMillis <= now - 60_000L) return false
        val fireAt = triggerAtMillis.coerceAtLeast(now + 2_000L)

        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return false
        val pendingIntent = buildPendingIntent(
            context = context,
            eventId = eventId,
            eventStartMillis = eventStartMillis,
            isSnooze = false,
        )
        return scheduleExactOrFallback(alarmManager, fireAt, pendingIntent)
    }

    fun scheduleSnoozeReminder(
        context: Context,
        eventId: Long,
        eventStartMillis: Long,
        delayMillis: Long = SNOOZE_DURATION_MILLIS,
    ): Boolean {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return false
        val fireAt = System.currentTimeMillis() + delayMillis.coerceAtLeast(60_000L)
        val pendingIntent = buildPendingIntent(
            context = context,
            eventId = eventId,
            eventStartMillis = eventStartMillis,
            isSnooze = true,
        )
        return scheduleExactOrFallback(alarmManager, fireAt, pendingIntent)
    }

    fun scheduleHorizonRefresh(context: Context, triggerAtMillis: Long) {
        val now = System.currentTimeMillis()
        if (triggerAtMillis <= now + 60_000L) return
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val intent = Intent(context, InternalReminderReceiver::class.java).apply {
            action = ACTION_HORIZON_REFRESH
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            HORIZON_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        try {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
        } catch (e: SecurityException) {
            Log.w(TAG, "Failed to schedule horizon refresh alarm", e)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Alarm limit reached while scheduling horizon refresh alarm", e)
        }
    }

    fun cancelReminder(context: Context, eventId: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        cancelForRequestCode(context, alarmManager, mainRequestCode(eventId))
        cancelForRequestCode(context, alarmManager, snoozeRequestCode(eventId))
    }

    private fun cancelForRequestCode(
        context: Context,
        alarmManager: AlarmManager,
        requestCode: Int,
    ) {
        val intent = Intent(context, InternalReminderReceiver::class.java).apply {
            action = ACTION_LOCAL_REMINDER
        }
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return
        alarmManager.cancel(pendingIntent)
        pendingIntent.cancel()
    }

    private fun scheduleExactOrFallback(
        alarmManager: AlarmManager,
        fireAt: Long,
        pendingIntent: PendingIntent,
    ): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fireAt, pendingIntent)
            } else {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fireAt, pendingIntent)
            }
            true
        } catch (e: SecurityException) {
            Log.w(TAG, "Exact alarm denied, falling back to setAndAllowWhileIdle", e)
            try {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, fireAt, pendingIntent)
                true
            } catch (fallbackError: SecurityException) {
                Log.w(TAG, "Fallback alarm denied", fallbackError)
                false
            } catch (fallbackError: IllegalStateException) {
                Log.w(TAG, "Alarm limit reached while scheduling fallback alarm", fallbackError)
                false
            }
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Alarm limit reached while scheduling reminder alarm", e)
            false
        }
    }

    private fun mainRequestCode(eventId: Long): Int =
        ((eventId and 0x3FFFFFFFL).toInt()).coerceAtLeast(1)

    private fun snoozeRequestCode(eventId: Long): Int =
        (((eventId and 0x3FFFFFFFL).toInt()).coerceAtLeast(1)) or 0x40000000

    private fun buildPendingIntent(
        context: Context,
        eventId: Long,
        eventStartMillis: Long,
        isSnooze: Boolean,
    ): PendingIntent {
        val intent = Intent(context, InternalReminderReceiver::class.java).apply {
            action = ACTION_LOCAL_REMINDER
            putExtra(EXTRA_EVENT_ID, eventId)
            putExtra(EXTRA_EVENT_START_MILLIS, eventStartMillis)
            putExtra(EXTRA_IS_SNOOZE, isSnooze)
        }
        val requestCode = if (isSnooze) snoozeRequestCode(eventId) else mainRequestCode(eventId)
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
