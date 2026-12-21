/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.data

import android.content.Context
import android.icu.util.ChineseCalendar
import android.icu.util.TimeZone as IcuTimeZone
import android.provider.CalendarContract
import org.avium.calendar.R
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.WeekFields
import java.util.Locale

enum class CalendarViewMode {
    MONTH,
    WEEK,
    DAY,
    SCHEDULE,
}

enum class FirstDayOfWeekPref(val key: String, val labelRes: Int) {
    MONDAY("monday", R.string.first_day_monday),
    SUNDAY("sunday", R.string.first_day_sunday),
    SYSTEM("system", R.string.first_day_system);

    fun resolve(locale: Locale = Locale.getDefault()): DayOfWeek = when (this) {
        MONDAY -> DayOfWeek.MONDAY
        SUNDAY -> DayOfWeek.SUNDAY
        SYSTEM -> WeekFields.of(locale).firstDayOfWeek
    }

    companion object {
        fun defaultFor(locale: Locale = Locale.getDefault()): FirstDayOfWeekPref =
            if (locale.language.equals("zh", ignoreCase = true)) MONDAY else SYSTEM

        fun fromKey(key: String?, locale: Locale = Locale.getDefault()): FirstDayOfWeekPref =
            entries.firstOrNull { it.key == key } ?: defaultFor(locale)
    }
}

enum class RecurrenceEditScope {
    SINGLE_EVENT,
    SINGLE_INSTANCE,
    ALL_IN_SERIES,
}

enum class RecurrenceOption(val rrule: String?, val labelRes: Int) {
    NONE(null, R.string.recurrence_none),
    DAILY("FREQ=DAILY", R.string.recurrence_daily),
    WEEKDAYS("FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR", R.string.recurrence_weekdays),
    WEEKLY("FREQ=WEEKLY", R.string.recurrence_weekly),
    BIWEEKLY("FREQ=WEEKLY;INTERVAL=2", R.string.recurrence_biweekly),
    MONTHLY("FREQ=MONTHLY", R.string.recurrence_monthly),
    YEARLY("FREQ=YEARLY", R.string.recurrence_yearly);

    companion object {
        private val WEEKDAY_SET = setOf("MO", "TU", "WE", "TH", "FR")

        fun fromRrule(rrule: String?): RecurrenceOption {
            if (rrule.isNullOrBlank()) return NONE
            val parts = rrule
                .uppercase(Locale.ROOT)
                .split(';')
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("WKST=") && it != "INTERVAL=1" }
            if (parts.isEmpty()) return NONE
            val map = LinkedHashMap<String, String>()
            for (part in parts) {
                val eq = part.indexOf('=')
                if (eq <= 0) return NONE
                map[part.substring(0, eq)] = part.substring(eq + 1)
            }
            val freq = map["FREQ"] ?: return NONE
            if (map.size == 1) {
                return when (freq) {
                    "DAILY" -> DAILY
                    "WEEKLY" -> WEEKLY
                    "MONTHLY" -> MONTHLY
                    "YEARLY" -> YEARLY
                    else -> NONE
                }
            }
            if (map.size == 2 && freq == "WEEKLY") {
                val byDay = map["BYDAY"]
                if (byDay != null) {
                    val days = byDay.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                    if (days == WEEKDAY_SET) return WEEKDAYS
                }
                if (map["INTERVAL"] == "2") return BIWEEKLY
            }
            return NONE
        }

        fun formatSummary(context: Context, rrule: String?): String? {
            if (rrule.isNullOrBlank()) return null
            val simple = fromRrule(rrule)
            return if (simple != NONE) {
                context.getString(simple.labelRes)
            } else {
                context.getString(R.string.recurrence_custom)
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
        // -540 minutes before 00:00 = 09:00 local on event day; never collides with MINUTES_DEFAULT (-1)
        const val ALL_DAY_9AM_MINUTES = -540
        val ALL_DAY_PRESETS: List<Int> = listOf(ALL_DAY_9AM_MINUTES, 1440, 2880, 10080)

        fun fromMinutes(minutes: Int?): ReminderOption {
            if (minutes == null) return NONE
            return entries.firstOrNull { it.minutes == minutes } ?: TEN_MIN
        }

        fun listSeparator(locale: Locale = Locale.getDefault()): String =
            if (locale.language.equals("zh", ignoreCase = true)) "、" else ", "

        fun formatMinutesList(context: Context, minutesList: List<Int>, allDay: Boolean = false): String {
            if (minutesList.isEmpty()) return context.getString(R.string.reminder_none)
            val sep = listSeparator()
            return minutesList.sorted().joinToString(sep) { formatMinutes(context, it, allDay) }
        }

        fun formatMinutes(context: Context, minutes: Int?, allDay: Boolean = false): String {
            if (minutes == null) return context.getString(R.string.reminder_none)
            if (allDay) {
                return when {
                    minutes == ALL_DAY_9AM_MINUTES || minutes == 0 ->
                        context.getString(R.string.reminder_all_day_9am)
                    minutes == 1440 || minutes == 900 ->
                        context.getString(R.string.reminder_all_day_1_day_before)
                    minutes == 10080 ->
                        context.getString(R.string.reminder_all_day_1_week_before)
                    minutes > 0 && minutes % 1440 == 0 ->
                        context.getString(R.string.reminder_all_day_days_before, minutes / 1440)
                    else -> formatTimedDuration(context, minutes)
                }
            }
            if (minutes == ALL_DAY_9AM_MINUTES) {
                return context.getString(R.string.reminder_all_day_9am)
            }
            return formatTimedDuration(context, minutes)
        }

        private fun formatTimedDuration(context: Context, minutes: Int): String {
            return when {
                minutes <= 0 -> context.getString(R.string.reminder_at_time)
                minutes == 10 -> context.getString(R.string.reminder_10_min)
                minutes == 30 -> context.getString(R.string.reminder_30_min)
                minutes == 60 -> context.getString(R.string.reminder_1_hour)
                minutes == 1440 -> context.getString(R.string.reminder_1_day)
                minutes == 10080 -> context.getString(R.string.reminder_1_week)
                minutes % 10080 == 0 -> context.getString(R.string.reminder_custom_weeks, minutes / 10080)
                minutes % 1440 == 0 -> context.getString(R.string.reminder_custom_days, minutes / 1440)
                minutes % 60 == 0 -> context.getString(R.string.reminder_custom_hours, minutes / 60)
                else -> context.getString(R.string.reminder_custom_minutes, minutes)
            }
        }
    }
}

data class LunarDayInfo(
    val shortLabel: String,
    val fullDateText: String,
    val isFestivalOrTerm: Boolean,
    val isFirstOfLunarMonth: Boolean,
)

object LunarCalendarHelper {
    private val CHINA_ZONE = ZoneId.of("Asia/Shanghai")
    private val CHINA_ICU_TZ = IcuTimeZone.getTimeZone("Asia/Shanghai")

    private val LUNAR_MONTH_NAMES = arrayOf(
        "正月", "二月", "三月", "四月",
        "五月", "六月", "七月", "八月",
        "九月", "十月", "冬月", "腊月",
    )

    private val LUNAR_DAY_NAMES = arrayOf(
        "初一", "初二", "初三", "初四", "初五",
        "初六", "初七", "初八", "初九", "初十",
        "十一", "十二", "十三", "十四", "十五",
        "十六", "十七", "十八", "十九", "二十",
        "廿一", "廿二", "廿三", "廿四", "廿五",
        "廿六", "廿七", "廿八", "廿九", "三十",
    )

    private val SOLAR_TERM_NAMES = arrayOf(
        "小寒", "大寒", "立春", "雨水",
        "惊蛰", "春分", "清明", "谷雨",
        "立夏", "小满", "芒种", "夏至",
        "小暑", "大暑", "立秋", "处暑",
        "白露", "秋分", "寒露", "霜降",
        "立冬", "小雪", "大雪", "冬至",
    )

    // Standard 1900-2100 solar term minute offsets from 1900-01-06 02:05 UTC
    private val SOLAR_TERM_INFO = longArrayOf(
        0L, 21208L, 42467L, 63836L, 85337L, 107014L,
        128867L, 150921L, 173149L, 195551L, 218072L, 240693L,
        263343L, 285989L, 308563L, 331033L, 353350L, 375494L,
        397447L, 419210L, 440795L, 462224L, 483532L, 504758L,
    )
    private const val SOLAR_TERM_BASE_UTC_MILLIS = -2208549300000L
    private const val TROPICAL_YEAR_MILLIS = 31556925974.7

    private val dayCache = object : LinkedHashMap<LocalDate, LunarDayInfo>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<LocalDate, LunarDayInfo>?): Boolean {
            return size > 512
        }
    }

    private val solarTermCache = object : LinkedHashMap<Int, Map<LocalDate, String>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, Map<LocalDate, String>>?): Boolean {
            return size > 24
        }
    }

    @Synchronized
    fun getLunarInfo(date: LocalDate): LunarDayInfo {
        dayCache[date]?.let { return it }
        val computed = computeLunarInfo(date)
        dayCache[date] = computed
        return computed
    }

    private fun getSolarTermsForYear(year: Int): Map<LocalDate, String> {
        solarTermCache[year]?.let { return it }
        val map = HashMap<LocalDate, String>(24)
        if (year in 1901..2099) {
            val yearOffset = (year - 1900) * TROPICAL_YEAR_MILLIS
            for (i in SOLAR_TERM_INFO.indices) {
                val millis = SOLAR_TERM_BASE_UTC_MILLIS + (yearOffset + SOLAR_TERM_INFO[i] * 60_000L).toLong()
                val termDate = Instant.ofEpochMilli(millis).atZone(CHINA_ZONE).toLocalDate()
                map[termDate] = SOLAR_TERM_NAMES[i]
            }
        }
        solarTermCache[year] = map
        return map
    }

    private fun computeLunarInfo(date: LocalDate): LunarDayInfo {
        val cal = ChineseCalendar(CHINA_ICU_TZ)
        cal.timeInMillis = date.atTime(12, 0).atZone(CHINA_ZONE).toInstant().toEpochMilli()
        val lunarMonth = cal.get(ChineseCalendar.MONTH) // 0..11
        val lunarDay = cal.get(ChineseCalendar.DAY_OF_MONTH) // 1..30
        val isLeap = cal.get(ChineseCalendar.IS_LEAP_MONTH) != 0

        val monthName = LUNAR_MONTH_NAMES.getOrElse(lunarMonth) { "" }
        val leapPrefix = if (isLeap) "闰" else ""
        val dayName = LUNAR_DAY_NAMES.getOrElse(lunarDay - 1) { "" }
        val fullDate = "$leapPrefix$monthName$dayName"

        // Check Chuxi (Lunar New Year's Eve) by inspecting tomorrow
        val tomorrowCal = ChineseCalendar(CHINA_ICU_TZ)
        tomorrowCal.timeInMillis = date.plusDays(1).atTime(12, 0).atZone(CHINA_ZONE).toInstant().toEpochMilli()
        val isChuxi = tomorrowCal.get(ChineseCalendar.MONTH) == 0 &&
            tomorrowCal.get(ChineseCalendar.DAY_OF_MONTH) == 1 &&
            tomorrowCal.get(ChineseCalendar.IS_LEAP_MONTH) == 0

        val lunarFestival = when {
            isChuxi -> "除夕"
            isLeap -> null
            lunarMonth == 0 && lunarDay == 1 -> "春节"
            lunarMonth == 0 && lunarDay == 15 -> "元宵"
            lunarMonth == 1 && lunarDay == 2 -> "龙抬头"
            lunarMonth == 4 && lunarDay == 5 -> "端午"
            lunarMonth == 6 && lunarDay == 7 -> "七夕"
            lunarMonth == 6 && lunarDay == 15 -> "中元"
            lunarMonth == 7 && lunarDay == 15 -> "中秋"
            lunarMonth == 8 && lunarDay == 9 -> "重阳"
            lunarMonth == 11 && lunarDay == 8 -> "腊八"
            lunarMonth == 11 && lunarDay == 23 -> "小年"
            else -> null
        }

        val solarFestival = when {
            date.monthValue == 1 && date.dayOfMonth == 1 -> "元旦"
            date.monthValue == 5 && date.dayOfMonth == 1 -> "劳动节"
            date.monthValue == 6 && date.dayOfMonth == 1 -> "儿童节"
            date.monthValue == 10 && date.dayOfMonth == 1 -> "国庆"
            else -> null
        }

        val solarTerm = getSolarTermsForYear(date.year)[date]

        val shortLabel = when {
            lunarFestival != null -> lunarFestival
            solarFestival != null -> solarFestival
            solarTerm != null -> solarTerm
            lunarDay == 1 -> "$leapPrefix$monthName"
            else -> dayName
        }

        val highlight = lunarFestival != null || solarFestival != null || solarTerm != null
        val enrichedFull = if (lunarFestival != null) {
            "$fullDate \u00B7 $lunarFestival"
        } else if (solarTerm != null) {
            "$fullDate \u00B7 $solarTerm"
        } else if (solarFestival != null) {
            "$fullDate \u00B7 $solarFestival"
        } else {
            fullDate
        }

        return LunarDayInfo(
            shortLabel = shortLabel,
            fullDateText = enrichedFull,
            isFestivalOrTerm = highlight,
            isFirstOfLunarMonth = lunarDay == 1 && !highlight,
        )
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
    val seriesStartMillis: Long = startMillis,
    val seriesEndMillis: Long = endMillis,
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
    val reminderMinutes: List<Int> = listOf(10),
    val editScope: RecurrenceEditScope = RecurrenceEditScope.SINGLE_EVENT,
    val originalInstanceStartMillis: Long? = null,
    val originalAllDay: Boolean = false,
    val returnDate: LocalDate? = null,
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
        return "${start.format(timeFmt)} \u2013 ${end.format(timeFmt)}"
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
                "${startZdt.toLocalDate().format(dateFmt)} \u00B7 ${context.getString(R.string.all_day)}"
            } else {
                "${startZdt.toLocalDate().format(dateFmt)} \u2013 ${endDateInclusive.format(dateFmt)} \u00B7 ${context.getString(R.string.all_day)}"
            }
        } else {
            if (startZdt.toLocalDate() == endZdt.toLocalDate()) {
                "${startZdt.toLocalDate().format(dateFmt)} \u00B7 ${startZdt.format(timeFmt)} \u2013 ${endZdt.format(timeFmt)}"
            } else {
                "${startZdt.toLocalDate().format(dateFmt)} ${startZdt.format(timeFmt)} \u2013 ${endZdt.toLocalDate().format(dateFmt)} ${endZdt.format(timeFmt)}"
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
