/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.data

import android.content.Context
import android.provider.CalendarContract
import org.avium.calendar.R
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

enum class CalendarViewMode {
    MONTH,
    WEEK,
    DAY,
    SCHEDULE,
}

enum class RecurrenceOption(val rrule: String?, val labelRes: Int) {
    NONE(null, R.string.recurrence_none),
    DAILY("FREQ=DAILY", R.string.recurrence_daily),
    WEEKLY("FREQ=WEEKLY", R.string.recurrence_weekly),
    MONTHLY("FREQ=MONTHLY", R.string.recurrence_monthly),
    YEARLY("FREQ=YEARLY", R.string.recurrence_yearly);

    companion object {
        fun fromRrule(rrule: String?): RecurrenceOption {
            if (rrule.isNullOrBlank()) return NONE
            val normalized = rrule.uppercase(Locale.ROOT)
            return when {
                normalized.contains("FREQ=DAILY") -> DAILY
                normalized.contains("FREQ=WEEKLY") -> WEEKLY
                normalized.contains("FREQ=MONTHLY") -> MONTHLY
                normalized.contains("FREQ=YEARLY") -> YEARLY
                else -> NONE
            }
        }

        fun formatSummary(context: Context, rrule: String?): String? {
            if (rrule.isNullOrBlank()) return null
            val normalized = rrule.uppercase(Locale.ROOT)
            return when {
                normalized.contains("FREQ=DAILY") -> context.getString(R.string.recurrence_daily)
                normalized.contains("FREQ=WEEKLY") -> context.getString(R.string.recurrence_weekly)
                normalized.contains("FREQ=MONTHLY") -> context.getString(R.string.recurrence_monthly)
                normalized.contains("FREQ=YEARLY") -> context.getString(R.string.recurrence_yearly)
                else -> context.getString(R.string.recurrence_custom)
            }
        }
    }
}

enum class ReminderOption(val minutes: Int?, val labelRes: Int) {
    NONE(null, R.string.reminder_none),
    AT_TIME(0, R.string.reminder_at_time),
    TEN_MIN(10, R.string.reminder_10_min),
    THIRTY_MIN(30, R.string.reminder_30_min),
    ONE_HOUR(60, R.string.reminder_1_hour),
    ONE_DAY(1440, R.string.reminder_1_day);

    companion object {
        fun fromMinutes(minutes: Int?): ReminderOption {
            if (minutes == null) return NONE
            return entries.firstOrNull { it.minutes == minutes } ?: TEN_MIN
        }

        fun formatMinutes(context: Context, minutes: Int?): String {
            if (minutes == null) return context.getString(R.string.reminder_none)
            return when (minutes) {
                0 -> context.getString(R.string.reminder_at_time)
                10 -> context.getString(R.string.reminder_10_min)
                30 -> context.getString(R.string.reminder_30_min)
                60 -> context.getString(R.string.reminder_1_hour)
                1440 -> context.getString(R.string.reminder_1_day)
                else -> context.getString(R.string.reminder_custom_minutes, minutes)
            }
        }
    }
}

data class CalendarAccount(
    val id: Long,
    val displayName: String,
    val accountName: String,
    val accountType: String,
    val ownerAccount: String,
    val color: Int,
    val visible: Boolean,
    val accessLevel: Int,
    val isPrimary: Boolean,
) {
    val isLocal: Boolean
        get() = accountType == CalendarContract.ACCOUNT_TYPE_LOCAL

    val canWrite: Boolean
        get() = accessLevel >= CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR
}

data class EventInstance(
    val instanceId: Long,
    val eventId: Long,
    val calendarId: Long,
    val calendarName: String,
    val displayColor: Int,
    val title: String,
    val description: String,
    val location: String,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
    val rrule: String?,
    val hasAlarm: Boolean,
    val canEdit: Boolean,
) {
    fun startDate(zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(startMillis).atZone(zone).toLocalDate()

    fun endDateInclusive(zone: ZoneId = ZoneId.systemDefault()): LocalDate {
        val adjustedEnd = if (endMillis > startMillis) endMillis - 1L else startMillis
        return Instant.ofEpochMilli(adjustedEnd).atZone(zone).toLocalDate()
    }

    fun occursOn(date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val start = startDate(zone)
        val end = endDateInclusive(zone)
        return !date.isBefore(start) && !date.isAfter(end)
    }
}

data class EventDetail(
    val eventId: Long,
    val calendarId: Long,
    val calendarName: String,
    val displayColor: Int,
    val title: String,
    val description: String,
    val location: String,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
    val rrule: String?,
    val reminderMinutes: List<Int>,
    val canEdit: Boolean,
)

data class EventDraft(
    val eventId: Long? = null,
    val calendarId: Long,
    val title: String = "",
    val description: String = "",
    val location: String = "",
    val startDate: LocalDate,
    val startTime: LocalTime,
    val endDate: LocalDate,
    val endTime: LocalTime,
    val allDay: Boolean = false,
    val recurrence: RecurrenceOption = RecurrenceOption.NONE,
    val preserveCustomRrule: String? = null,
    val reminderMinutes: Int? = 10,
)

val LOCAL_CALENDAR_COLORS: List<Int> = listOf(
    0xFF3367D6.toInt(),
    0xFF00897B.toInt(),
    0xFF2E7D32.toInt(),
    0xFFEF6C00.toInt(),
    0xFFD81B60.toInt(),
    0xFF7B1FA2.toInt(),
    0xFF3949AB.toInt(),
    0xFF5D4037.toInt(),
)

object DateTimeFormatting {
    fun formatEventTimeRange(
        context: Context,
        startMillis: Long,
        endMillis: Long,
        allDay: Boolean,
        is24Hour: Boolean,
    ): String {
        if (allDay) return context.getString(R.string.all_day)
        val zone = ZoneId.systemDefault()
        val start = Instant.ofEpochMilli(startMillis).atZone(zone)
        val end = Instant.ofEpochMilli(endMillis).atZone(zone)
        val pattern = if (is24Hour) "HH:mm" else "h:mm a"
        val timeFmt = DateTimeFormatter.ofPattern(pattern, Locale.getDefault())
        return "${start.format(timeFmt)} – ${end.format(timeFmt)}"
    }

    fun formatDetailDateTime(
        context: Context,
        startMillis: Long,
        endMillis: Long,
        allDay: Boolean,
        is24Hour: Boolean,
    ): String {
        val zone = ZoneId.systemDefault()
        val startZdt = Instant.ofEpochMilli(startMillis).atZone(zone)
        val adjustedEnd = if (endMillis > startMillis) endMillis - 1L else startMillis
        val endZdt = Instant.ofEpochMilli(endMillis).atZone(zone)
        val endDateInclusive = Instant.ofEpochMilli(adjustedEnd).atZone(zone).toLocalDate()
        val dateFmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault())
        val timeFmt = DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a", Locale.getDefault())

        return if (allDay) {
            if (startZdt.toLocalDate() == endDateInclusive) {
                "${startZdt.toLocalDate().format(dateFmt)} · ${context.getString(R.string.all_day)}"
            } else {
                "${startZdt.toLocalDate().format(dateFmt)} – ${endDateInclusive.format(dateFmt)} · ${context.getString(R.string.all_day)}"
            }
        } else {
            if (startZdt.toLocalDate() == endZdt.toLocalDate()) {
                "${startZdt.toLocalDate().format(dateFmt)} · ${startZdt.format(timeFmt)} – ${endZdt.format(timeFmt)}"
            } else {
                "${startZdt.toLocalDate().format(dateFmt)} ${startZdt.format(timeFmt)} – ${endZdt.toLocalDate().format(dateFmt)} ${endZdt.format(timeFmt)}"
            }
        }
    }

    fun formatLocalTime(time: LocalTime, is24Hour: Boolean): String {
        val pattern = if (is24Hour) "HH:mm" else "h:mm a"
        return time.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
    }

    fun formatHourLabel(hour: Int, is24Hour: Boolean): String {
        val time = LocalTime.of(hour.coerceIn(0, 23), 0)
        val pattern = if (is24Hour) "HH:00" else "h a"
        return time.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
    }
}
