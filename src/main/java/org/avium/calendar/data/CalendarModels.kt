/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.data

import android.content.Context
import android.icu.util.ChineseCalendar
import android.icu.util.TimeZone as IcuTimeZone
import android.provider.CalendarContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.avium.calendar.R
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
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

        fun formatSummary(context: Context, rrule: String?): String? =
            formatRruleSummary(context, rrule)
    }
}

enum class CustomRecurrenceFreq(
    val rruleValue: String,
    val labelRes: Int,
    val unitRes: Int,
) {
    DAILY("DAILY", R.string.recurrence_freq_daily, R.string.recurrence_unit_day),
    WEEKLY("WEEKLY", R.string.recurrence_freq_weekly, R.string.recurrence_unit_week),
    MONTHLY("MONTHLY", R.string.recurrence_freq_monthly, R.string.recurrence_unit_month),
    YEARLY("YEARLY", R.string.recurrence_freq_yearly, R.string.recurrence_unit_year),
}

enum class CustomRecurrenceEndMode {
    NEVER,
    COUNT,
    UNTIL,
}

data class CustomRecurrenceSpec(
    val freq: CustomRecurrenceFreq = CustomRecurrenceFreq.WEEKLY,
    val interval: Int = 1,
    val byDays: Set<DayOfWeek> = emptySet(),
    val endMode: CustomRecurrenceEndMode = CustomRecurrenceEndMode.NEVER,
    val count: Int = 10,
    val untilDate: LocalDate = LocalDate.now().plusMonths(3),
) {
    fun toRrule(): String {
        val parts = mutableListOf("FREQ=${freq.rruleValue}")
        val safeInterval = interval.coerceIn(1, 30)
        if (safeInterval > 1) {
            parts.add("INTERVAL=$safeInterval")
        }
        if (freq == CustomRecurrenceFreq.WEEKLY && byDays.isNotEmpty()) {
            val ordered = ORDERED_DAYS.filter { it in byDays }.mapNotNull { DAY_TO_CODE[it] }
            if (ordered.isNotEmpty()) {
                parts.add("BYDAY=${ordered.joinToString(",")}")
            }
        }
        when (endMode) {
            CustomRecurrenceEndMode.NEVER -> Unit
            CustomRecurrenceEndMode.COUNT -> parts.add("COUNT=${count.coerceIn(1, 99)}")
            CustomRecurrenceEndMode.UNTIL -> {
                val formatted = untilDate.format(DateTimeFormatter.BASIC_ISO_DATE)
                parts.add("UNTIL=${formatted}T235959Z")
            }
        }
        return parts.joinToString(";")
    }

    companion object {
        internal val ORDERED_DAYS: List<DayOfWeek> = listOf(
            DayOfWeek.MONDAY,
            DayOfWeek.TUESDAY,
            DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY,
            DayOfWeek.FRIDAY,
            DayOfWeek.SATURDAY,
            DayOfWeek.SUNDAY,
        )

        internal val DAY_TO_CODE: Map<DayOfWeek, String> = mapOf(
            DayOfWeek.MONDAY to "MO",
            DayOfWeek.TUESDAY to "TU",
            DayOfWeek.WEDNESDAY to "WE",
            DayOfWeek.THURSDAY to "TH",
            DayOfWeek.FRIDAY to "FR",
            DayOfWeek.SATURDAY to "SA",
            DayOfWeek.SUNDAY to "SU",
        )

        internal val CODE_TO_DAY: Map<String, DayOfWeek> =
            DAY_TO_CODE.entries.associate { (k, v) -> v to k }

        fun parseUntilDate(raw: String?): LocalDate? {
            if (raw.isNullOrBlank()) return null
            val digits = raw.trim().take(8)
            if (digits.length != 8 || !digits.all { it.isDigit() }) return null
            return runCatching { LocalDate.parse(digits, DateTimeFormatter.BASIC_ISO_DATE) }.getOrNull()
        }

        fun fromRrule(rrule: String?, anchorDate: LocalDate): CustomRecurrenceSpec {
            val defaultUntil = anchorDate.plusMonths(3)
            if (rrule.isNullOrBlank()) {
                return CustomRecurrenceSpec(
                    freq = CustomRecurrenceFreq.WEEKLY,
                    interval = 1,
                    byDays = setOf(anchorDate.dayOfWeek),
                    endMode = CustomRecurrenceEndMode.NEVER,
                    count = 10,
                    untilDate = defaultUntil,
                )
            }
            val map = parseRruleMap(rrule)
            val freq = CustomRecurrenceFreq.entries.firstOrNull { it.rruleValue == map["FREQ"] }
                ?: CustomRecurrenceFreq.WEEKLY
            val interval = map["INTERVAL"]?.toIntOrNull()?.coerceIn(1, 30) ?: 1
            val parsedDays = map["BYDAY"]
                ?.split(',')
                ?.mapNotNull { token ->
                    val cleaned = token.trim().takeLast(2)
                    CODE_TO_DAY[cleaned]
                }
                ?.toSet()
                .orEmpty()
            val byDays = if (freq == CustomRecurrenceFreq.WEEKLY) {
                parsedDays.ifEmpty { setOf(anchorDate.dayOfWeek) }
            } else {
                setOf(anchorDate.dayOfWeek)
            }
            val parsedCount = map["COUNT"]?.toIntOrNull()?.coerceIn(1, 99)
            val parsedUntil = parseUntilDate(map["UNTIL"])
            val endMode = when {
                parsedCount != null -> CustomRecurrenceEndMode.COUNT
                parsedUntil != null -> CustomRecurrenceEndMode.UNTIL
                else -> CustomRecurrenceEndMode.NEVER
            }
            return CustomRecurrenceSpec(
                freq = freq,
                interval = interval,
                byDays = byDays,
                endMode = endMode,
                count = parsedCount ?: 10,
                untilDate = parsedUntil?.let { if (it.isBefore(anchorDate)) anchorDate else it } ?: defaultUntil,
            )
        }
    }
}

internal fun parseRruleMap(rrule: String): Map<String, String> {
    val map = LinkedHashMap<String, String>()
    for (part in rrule.uppercase(Locale.ROOT).split(';')) {
        val trimmed = part.trim()
        val eq = trimmed.indexOf('=')
        if (eq > 0 && eq < trimmed.length - 1) {
            map[trimmed.substring(0, eq)] = trimmed.substring(eq + 1)
        }
    }
    return map
}

fun formatRruleSummary(context: Context, rrule: String?): String? {
    if (rrule.isNullOrBlank()) return null
    val simple = RecurrenceOption.fromRrule(rrule)
    if (simple != RecurrenceOption.NONE) {
        return context.getString(simple.labelRes)
    }
    val map = parseRruleMap(rrule)
    val freq = map["FREQ"] ?: return context.getString(R.string.recurrence_custom)
    val interval = map["INTERVAL"]?.toIntOrNull()?.coerceAtLeast(1) ?: 1
    val base = when (freq) {
        "DAILY" -> if (interval == 1) {
            context.getString(R.string.recurrence_daily)
        } else {
            context.getString(R.string.recurrence_every_n_days, interval)
        }
        "WEEKLY" -> if (interval == 1) {
            context.getString(R.string.recurrence_weekly)
        } else {
            context.getString(R.string.recurrence_every_n_weeks, interval)
        }
        "MONTHLY" -> if (interval == 1) {
            context.getString(R.string.recurrence_monthly)
        } else {
            context.getString(R.string.recurrence_every_n_months, interval)
        }
        "YEARLY" -> if (interval == 1) {
            context.getString(R.string.recurrence_yearly)
        } else {
            context.getString(R.string.recurrence_every_n_years, interval)
        }
        else -> return context.getString(R.string.recurrence_custom)
    }

    val locale = Locale.getDefault()
    val byDayRaw = map["BYDAY"]
    val withDays = if (freq == "WEEKLY" && !byDayRaw.isNullOrBlank()) {
        val days = byDayRaw
            .split(',')
            .mapNotNull { CustomRecurrenceSpec.CODE_TO_DAY[it.trim().takeLast(2)] }
            .toSet()
        val orderedDays = CustomRecurrenceSpec.ORDERED_DAYS.filter { it in days }
        if (orderedDays.isNotEmpty()) {
            val sep = ReminderOption.listSeparator(locale)
            val dayNames = orderedDays.joinToString(sep) {
                it.getDisplayName(TextStyle.SHORT, locale)
            }
            context.getString(R.string.recurrence_with_days, base, dayNames)
        } else {
            base
        }
    } else {
        base
    }

    val endSep = if (locale.language.equals("zh", ignoreCase = true)) "，" else ", "
    val countVal = map["COUNT"]?.toIntOrNull()?.takeIf { it > 0 }
    if (countVal != null) {
        return "$withDays$endSep${context.getString(R.string.recurrence_end_count_summary, countVal)}"
    }
    val untilDate = CustomRecurrenceSpec.parseUntilDate(map["UNTIL"])
    if (untilDate != null) {
        val dateFmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        return "$withDays$endSep${context.getString(R.string.recurrence_end_until_summary, untilDate.format(dateFmt))}"
    }
    return withDays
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

data class HolidayBadge(
    val isRest: Boolean,
    val label: String,
)

data class ChinaHolidaySyncResult(
    val success: Boolean,
    val syncedYears: List<Int>,
    val totalEntries: Int,
)

object ChinaHolidayHelper {
    private const val PREFS_NAME = "avium_calendar_prefs"
    private const val KEY_CACHE_JSON = "china_holidays_cache_json"
    private const val KEY_LAST_SYNC_MS = "china_holidays_last_sync_ms"
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 8_000
    private val OFFLINE_YEARS = setOf(2025, 2026, 2027)

    private val OFFLINE_HOLIDAYS: Map<LocalDate, HolidayBadge> = buildMap {
        fun addRange(start: LocalDate, endInclusive: LocalDate, isRest: Boolean, label: String) {
            var d = start
            while (!d.isAfter(endInclusive)) {
                put(d, HolidayBadge(isRest = isRest, label = label))
                d = d.plusDays(1)
            }
        }

        fun addDay(year: Int, month: Int, day: Int, isRest: Boolean, label: String) {
            put(LocalDate.of(year, month, day), HolidayBadge(isRest = isRest, label = label))
        }

        // 2025 Official State Council statutory holiday schedule
        addDay(2025, 1, 1, true, "元旦")
        addDay(2025, 1, 26, false, "春节")
        addRange(LocalDate.of(2025, 1, 28), LocalDate.of(2025, 2, 4), true, "春节")
        addDay(2025, 2, 8, false, "春节")
        addRange(LocalDate.of(2025, 4, 4), LocalDate.of(2025, 4, 6), true, "清明节")
        addDay(2025, 4, 27, false, "劳动节")
        addRange(LocalDate.of(2025, 5, 1), LocalDate.of(2025, 5, 5), true, "劳动节")
        addRange(LocalDate.of(2025, 5, 31), LocalDate.of(2025, 6, 2), true, "端午节")
        addDay(2025, 9, 28, false, "国庆节")
        addRange(LocalDate.of(2025, 10, 1), LocalDate.of(2025, 10, 8), true, "国庆节")
        addDay(2025, 10, 6, true, "中秋节")
        addDay(2025, 10, 11, false, "国庆节")

        // 2026 Official State Council statutory holiday schedule
        addRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 3), true, "元旦")
        addDay(2026, 1, 4, false, "元旦")
        addDay(2026, 2, 14, false, "春节")
        addRange(LocalDate.of(2026, 2, 15), LocalDate.of(2026, 2, 23), true, "春节")
        addDay(2026, 2, 28, false, "春节")
        addRange(LocalDate.of(2026, 4, 4), LocalDate.of(2026, 4, 6), true, "清明节")
        addRange(LocalDate.of(2026, 5, 1), LocalDate.of(2026, 5, 5), true, "劳动节")
        addDay(2026, 5, 9, false, "劳动节")
        addRange(LocalDate.of(2026, 6, 19), LocalDate.of(2026, 6, 21), true, "端午节")
        addDay(2026, 9, 20, false, "国庆节")
        addRange(LocalDate.of(2026, 9, 25), LocalDate.of(2026, 9, 27), true, "中秋节")
        addRange(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 10, 7), true, "国庆节")
        addDay(2026, 10, 10, false, "国庆节")

        // 2027 Projected statutory holiday schedule (automatically overlaid once online sync fetches official data)
        addRange(LocalDate.of(2027, 1, 1), LocalDate.of(2027, 1, 3), true, "元旦")
        addDay(2027, 1, 31, false, "春节")
        addRange(LocalDate.of(2027, 2, 5), LocalDate.of(2027, 2, 12), true, "春节")
        addDay(2027, 2, 14, false, "春节")
        addRange(LocalDate.of(2027, 4, 3), LocalDate.of(2027, 4, 5), true, "清明节")
        addRange(LocalDate.of(2027, 5, 1), LocalDate.of(2027, 5, 5), true, "劳动节")
        addDay(2027, 5, 8, false, "劳动节")
        addDay(2027, 6, 9, true, "端午节")
        addDay(2027, 9, 15, true, "中秋节")
        addDay(2027, 9, 26, false, "国庆节")
        addRange(LocalDate.of(2027, 10, 1), LocalDate.of(2027, 10, 7), true, "国庆节")
        addDay(2027, 10, 9, false, "国庆节")
    }

    @Volatile
    private var onlineHolidays: Map<LocalDate, HolidayBadge> = emptyMap()

    @Volatile
    private var syncedYears: Set<Int> = emptySet()

    @Volatile
    private var cacheLoaded: Boolean = false

    fun ensureCacheLoaded(context: Context) {
        if (cacheLoaded) return
        synchronized(this) {
            if (cacheLoaded) return
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_CACHE_JSON, null)
            if (!raw.isNullOrBlank()) {
                val (years, entries) = deserializeCacheJson(raw)
                syncedYears = years
                onlineHolidays = entries
            }
            cacheLoaded = true
        }
    }

    fun getHolidayBadge(date: LocalDate): HolidayBadge? {
        if (date.year in syncedYears) {
            return onlineHolidays[date]
        }
        return onlineHolidays[date] ?: OFFLINE_HOLIDAYS[date]
    }

    fun getCoveredYears(): List<Int> = (OFFLINE_YEARS + syncedYears).sorted()

    fun getLastSyncMillis(context: Context): Long {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getLong(KEY_LAST_SYNC_MS, 0L)
    }

    suspend fun syncChinaHolidaysOnline(
        context: Context,
        years: List<Int> = listOf(LocalDate.now().year, LocalDate.now().year + 1),
    ): ChinaHolidaySyncResult = withContext(Dispatchers.IO) {
        ensureCacheLoaded(context)
        val targetYears = years.distinct().sorted()
        val fetchedByYear = LinkedHashMap<Int, Map<LocalDate, HolidayBadge>>()

        for (year in targetYears) {
            val mirrors = listOf(
                "https://fastly.jsdelivr.net/gh/NateScarlet/holiday-cn@master/$year.json",
                "https://gcore.jsdelivr.net/gh/NateScarlet/holiday-cn@master/$year.json",
                "https://timor.tech/api/holiday/year/$year",
                "https://raw.githubusercontent.com/NateScarlet/holiday-cn/master/$year.json",
            )
            for (mirrorUrl in mirrors) {
                val body = fetchUrlText(mirrorUrl) ?: continue
                val parsed = parseOnlineHolidayJson(body, year)
                if (!parsed.isNullOrEmpty()) {
                    fetchedByYear[year] = parsed
                    break
                }
            }
        }

        if (fetchedByYear.isEmpty()) {
            return@withContext ChinaHolidaySyncResult(
                success = false,
                syncedYears = emptyList(),
                totalEntries = onlineHolidays.size,
            )
        }

        val succeededYears = fetchedByYear.keys.sorted()
        val mergedEntries = HashMap<LocalDate, HolidayBadge>()
        val mergedYears: Set<Int>
        synchronized(this@ChinaHolidayHelper) {
            for ((date, badge) in onlineHolidays) {
                if (date.year !in fetchedByYear) {
                    mergedEntries[date] = badge
                }
            }
            for ((_, yearEntries) in fetchedByYear) {
                mergedEntries.putAll(yearEntries)
            }
            mergedYears = (syncedYears + succeededYears).toSet()
            onlineHolidays = mergedEntries
            syncedYears = mergedYears
            cacheLoaded = true
        }

        val serialized = serializeCacheJson(mergedYears, mergedEntries)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit()
            .putString(KEY_CACHE_JSON, serialized)
            .putLong(KEY_LAST_SYNC_MS, System.currentTimeMillis())
            .apply()

        ChinaHolidaySyncResult(
            success = true,
            syncedYears = succeededYears,
            totalEntries = mergedEntries.size,
        )
    }

    private fun fetchUrlText(urlString: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "AviumCalendar/1.0")
            }
            if (conn.responseCode !in 200..299) {
                null
            } else {
                conn.inputStream.use { stream ->
                    readStreamBounded(stream, 512 * 1024)
                }
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseOnlineHolidayJson(body: String, year: Int): Map<LocalDate, HolidayBadge>? {
        return runCatching {
            val root = JSONObject(body)
            val result = LinkedHashMap<LocalDate, HolidayBadge>()
            val daysArray = root.optJSONArray("days")
            if (daysArray != null) {
                for (i in 0 until daysArray.length()) {
                    val item = daysArray.optJSONObject(i) ?: continue
                    val dateStr = item.optString("date").trim()
                    val name = item.optString("name").trim()
                    if (dateStr.isEmpty() || name.isEmpty()) continue
                    val parsedDate = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: continue
                    if (parsedDate.year != year) continue
                    val isOffDay = item.optBoolean("isOffDay", true)
                    result[parsedDate] = HolidayBadge(isRest = isOffDay, label = name)
                }
                return@runCatching result.takeIf { it.isNotEmpty() }
            }

            if (root.optInt("code", -1) == 0) {
                val holidayObj = root.optJSONObject("holiday") ?: return@runCatching null
                val keys = holidayObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val item = holidayObj.optJSONObject(key) ?: continue
                    val dateStr = item.optString("date").trim().ifEmpty { "$year-$key" }
                    val parsedDate = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: continue
                    if (parsedDate.year != year) continue
                    val isRest = item.optBoolean("holiday", true)
                    val targetName = item.optString("target").trim()
                    val rawName = item.optString("name").trim()
                    val label = if (!isRest && targetName.isNotEmpty()) targetName else rawName
                    if (label.isEmpty()) continue
                    result[parsedDate] = HolidayBadge(isRest = isRest, label = label)
                }
                return@runCatching result.takeIf { it.isNotEmpty() }
            }
            null
        }.getOrNull()
    }

    private fun serializeCacheJson(
        years: Set<Int>,
        entries: Map<LocalDate, HolidayBadge>,
    ): String {
        val root = JSONObject()
        val yearsArr = JSONArray()
        years.sorted().forEach { yearsArr.put(it) }
        root.put("syncedYears", yearsArr)
        val entriesObj = JSONObject()
        for ((date, badge) in entries) {
            val item = JSONObject()
            item.put("r", badge.isRest)
            item.put("l", badge.label)
            entriesObj.put(date.toString(), item)
        }
        root.put("entries", entriesObj)
        return root.toString()
    }

    private fun deserializeCacheJson(raw: String): Pair<Set<Int>, Map<LocalDate, HolidayBadge>> {
        return runCatching {
            val root = JSONObject(raw)
            val years = LinkedHashSet<Int>()
            val yearsArr = root.optJSONArray("syncedYears")
            if (yearsArr != null) {
                for (i in 0 until yearsArr.length()) {
                    val y = yearsArr.optInt(i, -1)
                    if (y > 2000) years.add(y)
                }
            }
            val entries = HashMap<LocalDate, HolidayBadge>()
            val entriesObj = root.optJSONObject("entries")
            if (entriesObj != null) {
                val keys = entriesObj.keys()
                while (keys.hasNext()) {
                    val dateStr = keys.next()
                    val item = entriesObj.optJSONObject(dateStr) ?: continue
                    val date = runCatching { LocalDate.parse(dateStr) }.getOrNull() ?: continue
                    val label = item.optString("l").trim()
                    if (label.isEmpty()) continue
                    entries[date] = HolidayBadge(
                        isRest = item.optBoolean("r", true),
                        label = label,
                    )
                    years.add(date.year)
                }
            }
            years.toSet() to entries
        }.getOrDefault(emptySet<Int>() to emptyMap())
    }
}

data class ParsedIcsEvent(
    val title: String,
    val description: String,
    val location: String,
    val startDate: LocalDate,
    val startTime: LocalTime,
    val endDate: LocalDate,
    val endTime: LocalTime,
    val allDay: Boolean,
    val rrule: String?,
)

data class IcsParseResult(
    val event: ParsedIcsEvent?,
    val totalEvents: Int,
)

object IcsParser {
    private const val MAX_ICS_BYTES = 2 * 1024 * 1024
    private val WINDOWS_TZ_MAP: Map<String, String> = mapOf(
        "china standard time" to "Asia/Shanghai",
        "taipei standard time" to "Asia/Taipei",
        "tokyo standard time" to "Asia/Tokyo",
        "korea standard time" to "Asia/Seoul",
        "singapore standard time" to "Asia/Singapore",
        "utc" to "UTC",
        "gmt standard time" to "Europe/London",
        "w. europe standard time" to "Europe/Berlin",
        "eastern standard time" to "America/New_York",
        "central standard time" to "America/Chicago",
        "mountain standard time" to "America/Denver",
        "pacific standard time" to "America/Los_Angeles",
    )

    fun parse(input: InputStream): IcsParseResult {
        val rawText = readStreamBounded(input, MAX_ICS_BYTES) ?: return IcsParseResult(null, 0)
        val unfolded = rawText
            .replace("\r\n ", "")
            .replace("\r\n\t", "")
            .replace("\n ", "")
            .replace("\n\t", "")
        val lines = unfolded.split('\n').map { it.trimEnd('\r') }

        var totalEvents = 0
        var inEvent = false
        var inAlarm = false
        var capturedFirst = false

        var summary = ""
        var location = ""
        var description = ""
        var rrule: String? = null
        var dtStartRaw: Pair<Map<String, String>, String>? = null
        var dtEndRaw: Pair<Map<String, String>, String>? = null
        var durationRaw: String? = null

        for (line in lines) {
            val upper = line.trim().uppercase(Locale.ROOT)
            when (upper) {
                "BEGIN:VEVENT" -> {
                    totalEvents++
                    if (!capturedFirst) {
                        inEvent = true
                        inAlarm = false
                    }
                    continue
                }
                "END:VEVENT" -> {
                    if (inEvent) {
                        inEvent = false
                        inAlarm = false
                        capturedFirst = true
                    }
                    continue
                }
                "BEGIN:VALARM" -> {
                    if (inEvent) inAlarm = true
                    continue
                }
                "END:VALARM" -> {
                    if (inEvent) inAlarm = false
                    continue
                }
            }
            if (!inEvent || inAlarm) continue

            val colonIdx = line.indexOf(':')
            if (colonIdx <= 0) continue
            val header = line.substring(0, colonIdx)
            val value = line.substring(colonIdx + 1)
            val headerParts = header.split(';')
            val propName = headerParts[0].trim().uppercase(Locale.ROOT)
            val params = LinkedHashMap<String, String>()
            for (i in 1 until headerParts.size) {
                val eq = headerParts[i].indexOf('=')
                if (eq > 0) {
                    val k = headerParts[i].substring(0, eq).trim().uppercase(Locale.ROOT)
                    val v = headerParts[i].substring(eq + 1).trim().trim('"')
                    params[k] = v
                }
            }

            when (propName) {
                "SUMMARY" -> summary = unescapeIcsText(value)
                "LOCATION" -> location = unescapeIcsText(value)
                "DESCRIPTION" -> description = unescapeIcsText(value)
                "RRULE" -> rrule = value.trim().removePrefix("RRULE:").takeIf { it.isNotBlank() }
                "DTSTART" -> dtStartRaw = params to value.trim()
                "DTEND" -> dtEndRaw = params to value.trim()
                "DURATION" -> durationRaw = value.trim()
            }
        }

        val startRaw = dtStartRaw
        if (totalEvents == 0 || startRaw == null) {
            return IcsParseResult(null, totalEvents)
        }

        val zone = ZoneId.systemDefault()
        val parsedStart = parseDateTime(startRaw.first, startRaw.second, zone)
            ?: return IcsParseResult(null, totalEvents)
        val endRaw = dtEndRaw
        val durRaw = durationRaw

        val allDay = parsedStart.allDay
        val startDate: LocalDate
        val startTime: LocalTime
        val endDate: LocalDate
        val endTime: LocalTime

        if (allDay) {
            startDate = parsedStart.dateTime.toLocalDate()
            startTime = LocalTime.of(9, 0)
            endTime = LocalTime.of(10, 0)
            val parsedEnd = endRaw?.let { parseDateTime(it.first, it.second, zone) }
            endDate = when {
                parsedEnd != null -> {
                    val rawEndDate = parsedEnd.dateTime.toLocalDate()
                    val inclusive = rawEndDate.minusDays(1)
                    if (inclusive.isBefore(startDate)) startDate else inclusive
                }
                !durRaw.isNullOrBlank() -> {
                    val days = parseIcsDurationDays(durRaw)
                    if (days > 1L) startDate.plusDays(days - 1L) else startDate
                }
                else -> startDate
            }
        } else {
            val startDt = parsedStart.dateTime
            val parsedEnd = endRaw?.let { parseDateTime(it.first, it.second, zone) }
            val endDt = when {
                parsedEnd != null && parsedEnd.dateTime.isAfter(startDt) -> parsedEnd.dateTime
                !durRaw.isNullOrBlank() -> {
                    val dur = parseIcsDuration(durRaw)
                    if (dur != null && !dur.isNegative && !dur.isZero) startDt.plus(dur) else startDt.plusHours(1)
                }
                else -> startDt.plusHours(1)
            }
            startDate = startDt.toLocalDate()
            startTime = startDt.toLocalTime().withSecond(0).withNano(0)
            endDate = endDt.toLocalDate()
            endTime = endDt.toLocalTime().withSecond(0).withNano(0)
        }

        return IcsParseResult(
            event = ParsedIcsEvent(
                title = summary,
                description = description,
                location = location,
                startDate = startDate,
                startTime = startTime,
                endDate = endDate,
                endTime = endTime,
                allDay = allDay,
                rrule = rrule,
            ),
            totalEvents = totalEvents,
        )
    }

    private data class ParsedDateTime(val dateTime: LocalDateTime, val allDay: Boolean)

    private fun parseDateTime(
        params: Map<String, String>,
        rawValue: String,
        targetZone: ZoneId,
    ): ParsedDateTime? {
        val value = rawValue.trim()
        if (value.isEmpty()) return null
        val isValueDate = params["VALUE"].equals("DATE", ignoreCase = true) ||
            (value.length == 8 && value.all { it.isDigit() })
        if (isValueDate) {
            val dateDigits = value.take(8)
            val date = runCatching {
                LocalDate.parse(dateDigits, DateTimeFormatter.BASIC_ISO_DATE)
            }.getOrNull() ?: return null
            return ParsedDateTime(date.atStartOfDay(), allDay = true)
        }

        val isUtc = value.endsWith("Z", ignoreCase = true)
        val clean = value.removeSuffix("Z").removeSuffix("z")
        val dt = runCatching {
            when (clean.length) {
                15 -> LocalDateTime.parse(clean, DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss", Locale.ROOT))
                13 -> LocalDateTime.parse(clean, DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmm", Locale.ROOT))
                else -> null
            }
        }.getOrNull() ?: return null

        val tzid = params["TZID"]
        val localDt = when {
            isUtc -> dt.atZone(ZoneOffset.UTC).withZoneSameInstant(targetZone).toLocalDateTime()
            !tzid.isNullOrBlank() -> {
                val srcZone = resolveZoneId(tzid) ?: targetZone
                dt.atZone(srcZone).withZoneSameInstant(targetZone).toLocalDateTime()
            }
            else -> dt
        }
        return ParsedDateTime(localDt, allDay = false)
    }

    private fun resolveZoneId(rawTzid: String): ZoneId? {
        val cleaned = rawTzid.trim().trim('"')
        val direct = runCatching { ZoneId.of(cleaned) }.getOrNull()
        if (direct != null) return direct
        val mapped = WINDOWS_TZ_MAP[cleaned.lowercase(Locale.ROOT)] ?: return null
        return runCatching { ZoneId.of(mapped) }.getOrNull()
    }

    private fun parseIcsDuration(raw: String): Duration? {
        val normalized = raw.trim().uppercase(Locale.ROOT).removePrefix("+")
        return runCatching { Duration.parse(normalized) }.getOrNull()
    }

    private fun parseIcsDurationDays(raw: String): Long {
        val normalized = raw.trim().uppercase(Locale.ROOT).removePrefix("+")
        val weekMatch = Regex("^P(\\d+)W$").matchEntire(normalized)
        if (weekMatch != null) return weekMatch.groupValues[1].toLong() * 7L
        val dayMatch = Regex("^P(\\d+)D").find(normalized)
        if (dayMatch != null) return dayMatch.groupValues[1].toLong()
        return 1L
    }

    private fun unescapeIcsText(raw: String): String {
        val sb = StringBuilder(raw.length)
        var i = 0
        while (i < raw.length) {
            val ch = raw[i]
            if (ch == '\\' && i + 1 < raw.length) {
                when (val next = raw[i + 1]) {
                    'n', 'N' -> sb.append('\n')
                    ',', ';', '\\' -> sb.append(next)
                    else -> {
                        sb.append(ch)
                        sb.append(next)
                    }
                }
                i += 2
            } else {
                sb.append(ch)
                i++
            }
        }
        return sb.toString()
    }
}

private fun readStreamBounded(stream: InputStream, maxBytes: Int): String? {
    val buffer = ByteArray(8192)
    val out = ByteArrayOutputStream()
    var total = 0
    while (true) {
        val read = stream.read(buffer)
        if (read <= 0) break
        total += read
        if (total > maxBytes) return null
        out.write(buffer, 0, read)
    }
    return String(out.toByteArray(), StandardCharsets.UTF_8)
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
