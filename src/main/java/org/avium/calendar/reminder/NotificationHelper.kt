/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.CalendarContract
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import org.avium.calendar.CalendarActivity
import org.avium.calendar.R
import org.avium.calendar.data.DateTimeFormatting
import org.avium.calendar.receiver.InternalReminderReceiver
import java.time.Instant
import java.time.ZoneId

object NotificationHelper {

    const val CHANNEL_ID = "avium_calendar_reminders"
    const val EXTRA_TIMES_NORMALIZED = "org.avium.calendar.EXTRA_TIMES_NORMALIZED"
    private const val PREFS_NAME = "avium_calendar_notifications"
    private const val TIMED_DEDUP_WINDOW_MILLIS = 4 * 60_000L
    private const val ALL_DAY_DEDUP_WINDOW_MILLIS = 30 * 60 * 60_000L
    private const val PRUNE_AGE_MILLIS = 36 * 60 * 60_000L

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        // Always update channel name/description so locale changes take effect immediately
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.notification_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.notification_channel_description)
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun cancelNotification(context: Context, eventId: Long) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.cancel(notificationIdFor(eventId))
    }

    fun showEventReminder(
        context: Context,
        eventId: Long,
        title: String,
        startMillis: Long,
        endMillis: Long,
        allDay: Boolean,
        location: String,
        bypassDedup: Boolean = false,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        if (!bypassDedup && wasRecentlyNotified(context, eventId, startMillis, allDay)) return

        ensureChannel(context)

        val displayTitle = title.ifBlank { context.getString(R.string.untitled_event) }
        val timeText = DateTimeFormatting.formatEventTimeRange(
            context = context,
            startMillis = startMillis,
            endMillis = endMillis,
            allDay = allDay,
            is24Hour = DateFormat.is24HourFormat(context),
        )
        val contentText = if (location.isNotBlank()) "$timeText \u00B7 $location" else timeText

        val eventUri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
        val openIntent = Intent(Intent.ACTION_VIEW, eventUri).apply {
            setClass(context, CalendarActivity::class.java)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
            putExtra(EXTRA_TIMES_NORMALIZED, true)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val notifId = notificationIdFor(eventId)
        val pendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val snoozeIntent = Intent(context, InternalReminderReceiver::class.java).apply {
            action = ReminderScheduler.ACTION_SNOOZE_REMINDER
            putExtra(ReminderScheduler.EXTRA_EVENT_ID, eventId)
            putExtra(ReminderScheduler.EXTRA_EVENT_START_MILLIS, startMillis)
        }
        val snoozePendingIntent = PendingIntent.getBroadcast(
            context,
            ((notifId and 0x1FFFFFFF) shl 1) or 1,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val dismissIntent = Intent(context, InternalReminderReceiver::class.java).apply {
            action = ReminderScheduler.ACTION_DISMISS_REMINDER
            putExtra(ReminderScheduler.EXTRA_EVENT_ID, eventId)
        }
        val dismissPendingIntent = PendingIntent.getBroadcast(
            context,
            ((notifId and 0x1FFFFFFF) shl 1) or 0x40000001,
            dismissIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_calendar)
            .setContentTitle(displayTitle)
            .setContentText(contentText)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(
                0,
                context.getString(R.string.notification_snooze_10m),
                snoozePendingIntent,
            )
            .addAction(
                0,
                context.getString(R.string.notification_dismiss),
                dismissPendingIntent,
            )
            .build()

        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.notify(notifId, notification)
        if (!bypassDedup) {
            markNotified(context, eventId, startMillis, allDay)
        }
    }

    private fun notificationIdFor(eventId: Long): Int =
        ((eventId and 0x7FFFFFFFL).toInt()).coerceAtLeast(1)

    private fun dedupKey(eventId: Long, startMillis: Long, allDay: Boolean): String {
        return if (allDay) {
            val localDate = Instant.ofEpochMilli(startMillis).atZone(ZoneId.systemDefault()).toLocalDate()
            "allday_${eventId}_${localDate}"
        } else {
            "${eventId}_${startMillis}"
        }
    }

    @Synchronized
    private fun wasRecentlyNotified(
        context: Context,
        eventId: Long,
        startMillis: Long,
        allDay: Boolean,
    ): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = dedupKey(eventId, startMillis, allDay)
        val lastFired = prefs.getLong(key, 0L)
        val now = System.currentTimeMillis()
        val window = if (allDay) ALL_DAY_DEDUP_WINDOW_MILLIS else TIMED_DEDUP_WINDOW_MILLIS
        return lastFired > 0L && (now - lastFired) in 0L until window
    }

    @Synchronized
    private fun markNotified(
        context: Context,
        eventId: Long,
        startMillis: Long,
        allDay: Boolean,
    ) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val editor = prefs.edit()
        for ((k, v) in prefs.all) {
            if (v is Long && now - v > PRUNE_AGE_MILLIS) {
                editor.remove(k)
            }
        }
        editor.putLong(dedupKey(eventId, startMillis, allDay), now)
        editor.apply()
    }
}
