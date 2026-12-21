/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.CalendarContract
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.avium.calendar.R
import org.avium.calendar.reminder.ReminderScheduler
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class CalendarRepository(private val context: Context) {

    private val resolver: ContentResolver = context.contentResolver

    companion object {
        private const val TAG = "AviumCalendarRepo"
        const val LOCAL_ACCOUNT_NAME = "AviumLocalCalendar"
        private const val ONE_DAY_MILLIS = 86_400_000L
        private val ensureCalendarMutex = Mutex()

        private val CALENDAR_PROJECTION = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.OWNER_ACCOUNT,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.VISIBLE,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.IS_PRIMARY,
        )

        private val INSTANCE_PROJECTION = arrayOf(
            CalendarContract.Instances._ID,
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.DESCRIPTION,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.RRULE,
            CalendarContract.Instances.DISPLAY_COLOR,
            CalendarContract.Instances.HAS_ALARM,
        )

        private val EVENT_PROJECTION = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.CALENDAR_ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DESCRIPTION,
            CalendarContract.Events.EVENT_LOCATION,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND,
            CalendarContract.Events.DURATION,
            CalendarContract.Events.ALL_DAY,
            CalendarContract.Events.RRULE,
            CalendarContract.Events.DISPLAY_COLOR,
            CalendarContract.Events.HAS_ALARM,
            CalendarContract.Events.DELETED,
        )

        private val REMINDER_PROJECTION = arrayOf(
            CalendarContract.Reminders._ID,
            CalendarContract.Reminders.MINUTES,
            CalendarContract.Reminders.METHOD,
        )

        private fun syncAdapterUri(uri: Uri, accountName: String, accountType: String): Uri =
            uri.buildUpon()
                .appendQueryParameter(CalendarContract.CALLER_IS_SYNCADAPTER, "true")
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_NAME, accountName)
                .appendQueryParameter(CalendarContract.Calendars.ACCOUNT_TYPE, accountType)
                .build()

        fun normalizeEventMillis(
            rawBegin: Long,
            rawEnd: Long,
            allDay: Boolean,
            zone: ZoneId = ZoneId.systemDefault(),
        ): Pair<Long, Long> {
            if (!allDay) {
                val safeEnd = if (rawEnd > rawBegin) rawEnd else rawBegin + 3_600_000L
                return rawBegin to safeEnd
            }
            val utcStartDate = Instant.ofEpochMilli(rawBegin).atZone(ZoneOffset.UTC).toLocalDate()
            val utcEndExclusive = Instant.ofEpochMilli(
                if (rawEnd > rawBegin) rawEnd else rawBegin + ONE_DAY_MILLIS,
            ).atZone(ZoneOffset.UTC).toLocalDate()
            val safeEndDate = if (utcEndExclusive.isAfter(utcStartDate)) utcEndExclusive else utcStartDate.plusDays(1)
            val localStart = utcStartDate.atStartOfDay(zone).toInstant().toEpochMilli()
            val localEnd = safeEndDate.atStartOfDay(zone).toInstant().toEpochMilli()
            return localStart to localEnd
        }

        /**
         * Unified local trigger-time calculation for reminders.
         * All-day events fire at local 09:00 on the event day (or exact offset from local 09:00),
         * never at 23:50 the night before.
         */
        fun computeReminderTriggerMillis(
            localStartMillis: Long,
            minutes: Int,
            allDay: Boolean,
            zone: ZoneId = ZoneId.systemDefault(),
        ): Long {
            if (!allDay) {
                return localStartMillis - minutes * 60_000L
            }
            val startDate = Instant.ofEpochMilli(localStartMillis).atZone(zone).toLocalDate()
            val dayAtNineAm = startDate.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
            return when {
                minutes == ReminderOption.ALL_DAY_9AM_MINUTES || minutes == 0 -> dayAtNineAm
                minutes == 900 -> startDate.minusDays(1).atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
                minutes > 0 -> dayAtNineAm - minutes * 60_000L
                else -> localStartMillis - minutes * 60_000L
            }
        }
    }

    suspend fun loadCalendars(): List<CalendarAccount> = withContext(Dispatchers.IO) {
        val result = mutableListOf<CalendarAccount>()
        try {
            val selection =
                "(${CalendarContract.Calendars.DELETED} IS NULL OR ${CalendarContract.Calendars.DELETED} = 0)"
            resolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                CALENDAR_PROJECTION,
                selection,
                null,
                "${CalendarContract.Calendars.IS_PRIMARY} DESC, ${CalendarContract.Calendars.CALENDAR_DISPLAY_NAME} ASC",
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val displayName = cursor.getString(1)?.takeIf { it.isNotBlank() }
                        ?: cursor.getString(2)
                        ?: context.getString(R.string.default_local_calendar_name)
                    val accountName = cursor.getString(2).orEmpty()
                    val accountType = cursor.getString(3).orEmpty()
                    val ownerAccount = cursor.getString(4).orEmpty()
                    val color = cursor.getInt(5).takeIf { it != 0 } ?: LOCAL_CALENDAR_COLORS.first()
                    val visible = cursor.getInt(6) != 0
                    val accessLevel = cursor.getInt(7)
                    val isPrimary = cursor.getInt(8) != 0
                    result.add(
                        CalendarAccount(
                            id = id,
                            displayName = displayName,
                            accountName = accountName,
                            accountType = accountType,
                            ownerAccount = ownerAccount,
                            color = color,
                            visible = visible,
                            accessLevel = accessLevel,
                            isPrimary = isPrimary,
                        ),
                    )
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Missing calendar permission when loading calendars", e)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load calendars", e)
        }
        result
    }

    suspend fun ensureLocalCalendarIfNeeded(): List<CalendarAccount> = withContext(Dispatchers.IO) {
        ensureCalendarMutex.withLock {
            val existing = loadCalendars()
            if (existing.any { it.canWrite }) {
                return@withLock existing
            }
            createLocalCalendar(
                name = context.getString(R.string.default_local_calendar_name),
                color = LOCAL_CALENDAR_COLORS.first(),
                isPrimary = existing.isEmpty(),
            )
            loadCalendars()
        }
    }

    suspend fun createLocalCalendar(
        name: String,
        color: Int,
        isPrimary: Boolean = false,
    ): Long? = withContext(Dispatchers.IO) {
        try {
            val trimmedName = name.trim().ifEmpty { context.getString(R.string.default_local_calendar_name) }
            val values = ContentValues().apply {
                put(CalendarContract.Calendars.ACCOUNT_NAME, LOCAL_ACCOUNT_NAME)
                put(CalendarContract.Calendars.ACCOUNT_TYPE, CalendarContract.ACCOUNT_TYPE_LOCAL)
                put(CalendarContract.Calendars.NAME, trimmedName)
                put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, trimmedName)
                put(CalendarContract.Calendars.CALENDAR_COLOR, color)
                put(
                    CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
                    CalendarContract.Calendars.CAL_ACCESS_OWNER,
                )
                put(CalendarContract.Calendars.OWNER_ACCOUNT, LOCAL_ACCOUNT_NAME)
                put(CalendarContract.Calendars.VISIBLE, 1)
                put(CalendarContract.Calendars.SYNC_EVENTS, 1)
                put(CalendarContract.Calendars.CALENDAR_TIME_ZONE, ZoneId.systemDefault().id)
                put(CalendarContract.Calendars.IS_PRIMARY, if (isPrimary) 1 else 0)
                put(
                    CalendarContract.Calendars.ALLOWED_REMINDERS,
                    "${CalendarContract.Reminders.METHOD_DEFAULT},${CalendarContract.Reminders.METHOD_ALERT}",
                )
            }
            val uri = syncAdapterUri(
                CalendarContract.Calendars.CONTENT_URI,
                LOCAL_ACCOUNT_NAME,
                CalendarContract.ACCOUNT_TYPE_LOCAL,
            )
            val inserted = resolver.insert(uri, values)
            inserted?.let { ContentUris.parseId(it) }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create local calendar", e)
            null
        }
    }

    suspend fun setCalendarVisible(calendar: CalendarAccount, visible: Boolean): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val values = ContentValues().apply {
                    put(CalendarContract.Calendars.VISIBLE, if (visible) 1 else 0)
                }
                val uri = ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, calendar.id)
                val updated = runCatching { resolver.update(uri, values, null, null) }.getOrDefault(0)
                if (updated > 0) return@withContext true

                val syncUri = syncAdapterUri(uri, calendar.accountName, calendar.accountType)
                resolver.update(syncUri, values, null, null) > 0
            } catch (e: Exception) {
                Log.e(TAG, "Failed to update calendar visibility for ${calendar.id}", e)
                false
            }
        }

    suspend fun updateLocalCalendar(
        calendar: CalendarAccount,
        name: String,
        color: Int,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!calendar.isLocal) return@withContext false
        try {
            val trimmedName = name.trim().ifEmpty { calendar.displayName }
            val values = ContentValues().apply {
                put(CalendarContract.Calendars.NAME, trimmedName)
                put(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, trimmedName)
                put(CalendarContract.Calendars.CALENDAR_COLOR, color)
            }
            val uri = ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, calendar.id)
            val syncUri = syncAdapterUri(uri, calendar.accountName, calendar.accountType)
            val updated = runCatching { resolver.update(syncUri, values, null, null) }.getOrDefault(0)
            if (updated > 0) return@withContext true
            resolver.update(uri, values, null, null) > 0
        } catch (e: Exception) {
            Log.e(TAG, "Failed to update local calendar ${calendar.id}", e)
            false
        }
    }

    suspend fun deleteLocalCalendar(calendar: CalendarAccount): Boolean = withContext(Dispatchers.IO) {
        if (!calendar.isLocal) return@withContext false
        try {
            val uri = ContentUris.withAppendedId(CalendarContract.Calendars.CONTENT_URI, calendar.id)
            val syncUri = syncAdapterUri(uri, calendar.accountName, calendar.accountType)
            val deleted = runCatching { resolver.delete(syncUri, null, null) }.getOrDefault(0)
            if (deleted > 0) return@withContext true
            resolver.delete(uri, null, null) > 0
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete local calendar ${calendar.id}", e)
            false
        }
    }

    suspend fun loadInstances(
        startDate: LocalDate,
        endDateInclusive: LocalDate,
        calendarsById: Map<Long, CalendarAccount>,
    ): List<EventInstance> = withContext(Dispatchers.IO) {
        val zone = ZoneId.systemDefault()
        val windowStartMillis = startDate.atStartOfDay(zone).toInstant().toEpochMilli()
        val windowEndMillis = endDateInclusive.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        // Pad query by 1 day on each side so UTC-stored all-day events are never clipped across timezones
        val queryStart = windowStartMillis - ONE_DAY_MILLIS
        val queryEnd = windowEndMillis + ONE_DAY_MILLIS

        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().apply {
            ContentUris.appendId(this, queryStart)
            ContentUris.appendId(this, queryEnd)
        }.build()

        val result = mutableListOf<EventInstance>()
        try {
            resolver.query(
                uri,
                INSTANCE_PROJECTION,
                "${CalendarContract.Instances.VISIBLE} = 1",
                null,
                "${CalendarContract.Instances.BEGIN} ASC, ${CalendarContract.Instances.ALL_DAY} DESC",
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val instanceId = cursor.getLong(0)
                    val eventId = cursor.getLong(1)
                    val calendarId = cursor.getLong(2)
                    val calendar = calendarsById[calendarId]
                    if (calendar != null && !calendar.visible) continue

                    val title = cursor.getString(3).orEmpty()
                    val description = cursor.getString(4).orEmpty()
                    val location = cursor.getString(5).orEmpty()
                    val rawBegin = cursor.getLong(6)
                    val rawEnd = cursor.getLong(7)
                    val allDay = cursor.getInt(8) != 0
                    val rrule = cursor.getString(9)
                    val displayColor = cursor.getInt(10).takeIf { it != 0 }
                        ?: calendar?.color
                        ?: LOCAL_CALENDAR_COLORS.first()
                    val hasAlarm = cursor.getInt(11) != 0

                    val (normalizedStart, normalizedEnd) = normalizeEventMillis(
                        rawBegin = rawBegin,
                        rawEnd = rawEnd,
                        allDay = allDay,
                        zone = zone,
                    )

                    if (normalizedEnd <= windowStartMillis || normalizedStart >= windowEndMillis) {
                        continue
                    }

                    result.add(
                        EventInstance(
                            instanceId = instanceId,
                            eventId = eventId,
                            calendarId = calendarId,
                            calendarName = calendar?.displayName ?: "",
                            displayColor = displayColor,
                            title = title,
                            description = description,
                            location = location,
                            startMillis = normalizedStart,
                            endMillis = normalizedEnd,
                            allDay = allDay,
                            rrule = rrule,
                            hasAlarm = hasAlarm,
                            canEdit = calendar?.canWrite ?: false,
                        ),
                    )
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Missing calendar permission when loading instances", e)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load instances", e)
        }

        result.sortedWith(
            compareBy<EventInstance> { it.startMillis }
                .thenByDescending { it.allDay }
                .thenBy { it.title.lowercase() },
        )
    }

    suspend fun loadEventDetail(
        eventId: Long,
        calendarsById: Map<Long, CalendarAccount>,
        overrideStartMillis: Long? = null,
        overrideEndMillis: Long? = null,
        overrideIsNormalized: Boolean = true,
    ): EventDetail? = withContext(Dispatchers.IO) {
        val zone = ZoneId.systemDefault()
        try {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            resolver.query(uri, EVENT_PROJECTION, null, null, null)?.use { cursor ->
                if (!cursor.moveToFirst()) return@withContext null
                val deleted = cursor.getInt(12) != 0
                if (deleted) return@withContext null

                val calendarId = cursor.getLong(1)
                val calendar = calendarsById[calendarId]
                val title = cursor.getString(2).orEmpty()
                val description = cursor.getString(3).orEmpty()
                val location = cursor.getString(4).orEmpty()
                val rawStart = cursor.getLong(5)
                val rawEnd = if (cursor.isNull(6)) null else cursor.getLong(6)
                val durationStr = cursor.getString(7)
                val allDay = cursor.getInt(8) != 0
                val rrule = cursor.getString(9)
                val displayColor = cursor.getInt(10).takeIf { it != 0 }
                    ?: calendar?.color
                    ?: LOCAL_CALENDAR_COLORS.first()

                val computedRawEnd = when {
                    rawEnd != null && rawEnd > rawStart -> rawEnd
                    !durationStr.isNullOrBlank() -> rawStart + parseRfcDurationMillis(durationStr, allDay)
                    allDay -> rawStart + ONE_DAY_MILLIS
                    else -> rawStart + 3_600_000L
                }

                val (seriesStart, seriesEnd) = normalizeEventMillis(rawStart, computedRawEnd, allDay, zone)
                val (normStart, normEnd) = if (overrideStartMillis != null && overrideEndMillis != null) {
                    if (!overrideIsNormalized &&
                        allDay &&
                        overrideStartMillis % ONE_DAY_MILLIS == 0L &&
                        overrideEndMillis % ONE_DAY_MILLIS == 0L
                    ) {
                        normalizeEventMillis(overrideStartMillis, overrideEndMillis, true, zone)
                    } else {
                        overrideStartMillis to overrideEndMillis
                    }
                } else {
                    seriesStart to seriesEnd
                }

                val reminders = loadRemindersForEvent(eventId)
                EventDetail(
                    eventId = eventId,
                    calendarId = calendarId,
                    calendarName = calendar?.displayName ?: context.getString(R.string.default_local_calendar_name),
                    displayColor = displayColor,
                    title = title,
                    description = description,
                    location = location,
                    startMillis = normStart,
                    endMillis = normEnd,
                    seriesStartMillis = seriesStart,
                    seriesEndMillis = seriesEnd,
                    allDay = allDay,
                    rrule = rrule,
                    reminderMinutes = reminders,
                    canEdit = calendar?.canWrite ?: false,
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load event detail $eventId", e)
            null
        }
    }

    suspend fun searchEvents(
        query: String,
        calendarsById: Map<Long, CalendarAccount>,
    ): List<EventInstance> = withContext(Dispatchers.IO) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext emptyList()
        val escaped = trimmed
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        val likeArg = "%$escaped%"
        val zone = ZoneId.systemDefault()
        val results = mutableListOf<EventInstance>()
        try {
            val selection =
                "(${CalendarContract.Events.DELETED} IS NULL OR ${CalendarContract.Events.DELETED} = 0) AND " +
                    "(${CalendarContract.Events.TITLE} LIKE ? ESCAPE '\\' OR " +
                    "${CalendarContract.Events.DESCRIPTION} LIKE ? ESCAPE '\\' OR " +
                    "${CalendarContract.Events.EVENT_LOCATION} LIKE ? ESCAPE '\\')"
            val args = arrayOf(likeArg, likeArg, likeArg)
            resolver.query(
                CalendarContract.Events.CONTENT_URI,
                EVENT_PROJECTION,
                selection,
                args,
                "${CalendarContract.Events.DTSTART} DESC",
            )?.use { cursor ->
                while (cursor.moveToNext() && results.size < 100) {
                    val eventId = cursor.getLong(0)
                    val calendarId = cursor.getLong(1)
                    val calendar = calendarsById[calendarId]
                    if (calendar != null && !calendar.visible) continue

                    val title = cursor.getString(2).orEmpty()
                    val description = cursor.getString(3).orEmpty()
                    val location = cursor.getString(4).orEmpty()
                    val rawStart = cursor.getLong(5)
                    val rawEnd = if (cursor.isNull(6)) null else cursor.getLong(6)
                    val durationStr = cursor.getString(7)
                    val allDay = cursor.getInt(8) != 0
                    val rrule = cursor.getString(9)
                    val displayColor = cursor.getInt(10).takeIf { it != 0 }
                        ?: calendar?.color
                        ?: LOCAL_CALENDAR_COLORS.first()
                    val hasAlarm = cursor.getInt(11) != 0

                    val computedEnd = when {
                        rawEnd != null && rawEnd > rawStart -> rawEnd
                        !durationStr.isNullOrBlank() -> rawStart + parseRfcDurationMillis(durationStr, allDay)
                        allDay -> rawStart + ONE_DAY_MILLIS
                        else -> rawStart + 3_600_000L
                    }
                    var (normStart, normEnd) = normalizeEventMillis(rawStart, computedEnd, allDay, zone)
                    if (!rrule.isNullOrBlank()) {
                        findRelevantOccurrenceMillis(eventId, allDay, zone)?.let { (occStart, occEnd) ->
                            normStart = occStart
                            normEnd = occEnd
                        }
                    }

                    results.add(
                        EventInstance(
                            instanceId = eventId,
                            eventId = eventId,
                            calendarId = calendarId,
                            calendarName = calendar?.displayName ?: "",
                            displayColor = displayColor,
                            title = title,
                            description = description,
                            location = location,
                            startMillis = normStart,
                            endMillis = normEnd,
                            allDay = allDay,
                            rrule = rrule,
                            hasAlarm = hasAlarm,
                            canEdit = calendar?.canWrite ?: false,
                        ),
                    )
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Search failed", e)
        }
        results
    }

    private fun findRelevantOccurrenceMillis(
        eventId: Long,
        allDay: Boolean,
        zone: ZoneId,
    ): Pair<Long, Long>? {
        return try {
            val today = LocalDate.now()
            val nowMs = System.currentTimeMillis()
            val startMs = today.minusDays(30).atStartOfDay(zone).toInstant().toEpochMilli()
            val endMs = today.plusDays(366).atStartOfDay(zone).toInstant().toEpochMilli()
            val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().apply {
                ContentUris.appendId(this, startMs)
                ContentUris.appendId(this, endMs)
            }.build()
            var lastPast: Pair<Long, Long>? = null
            resolver.query(
                uri,
                arrayOf(CalendarContract.Instances.BEGIN, CalendarContract.Instances.END),
                "${CalendarContract.Instances.EVENT_ID} = ?",
                arrayOf(eventId.toString()),
                "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val norm = normalizeEventMillis(cursor.getLong(0), cursor.getLong(1), allDay, zone)
                    if (norm.second >= nowMs) {
                        return norm
                    }
                    lastPast = norm
                }
            }
            lastPast
        } catch (_: Exception) {
            null
        }
    }

    suspend fun saveEvent(draft: EventDraft): Long? = withContext(Dispatchers.IO) {
        try {
            val zone = ZoneId.systemDefault()
            val isSingleException = draft.editScope == RecurrenceEditScope.SINGLE_INSTANCE &&
                draft.eventId != null &&
                draft.originalInstanceStartMillis != null
            val effectiveRrule = if (isSingleException) {
                null
            } else {
                draft.recurrence.rrule ?: draft.preserveCustomRrule
            }
            val cleanReminders = draft.reminderMinutes
                .filter { it >= 0 || it == ReminderOption.ALL_DAY_9AM_MINUTES }
                .distinct()
                .sorted()

            val dtStartMillis: Long
            val dtEndMillis: Long
            val eventTimezone: String
            val durationString: String

            if (draft.allDay) {
                eventTimezone = "UTC"
                val safeEndDate = if (draft.endDate.isBefore(draft.startDate)) draft.startDate else draft.endDate
                dtStartMillis = draft.startDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                dtEndMillis = safeEndDate.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
                val days = Duration.between(
                    draft.startDate.atStartOfDay(ZoneOffset.UTC),
                    safeEndDate.plusDays(1).atStartOfDay(ZoneOffset.UTC),
                ).toDays().coerceAtLeast(1)
                durationString = "P${days}D"
            } else {
                eventTimezone = zone.id
                val startZdt = draft.startDate.atTime(draft.startTime).atZone(zone)
                var endZdt = draft.endDate.atTime(draft.endTime).atZone(zone)
                if (!endZdt.isAfter(startZdt)) {
                    endZdt = startZdt.plusHours(1)
                }
                dtStartMillis = startZdt.toInstant().toEpochMilli()
                dtEndMillis = endZdt.toInstant().toEpochMilli()
                val seconds = ((dtEndMillis - dtStartMillis) / 1000L).coerceAtLeast(60L)
                durationString = "PT${seconds}S"
            }

            val savedId: Long = if (isSingleException) {
                val parentEventId = draft.eventId!!
                val rawOrigInstanceTime = if (draft.originalAllDay) {
                    Instant.ofEpochMilli(draft.originalInstanceStartMillis!!)
                        .atZone(zone)
                        .toLocalDate()
                        .atStartOfDay(ZoneOffset.UTC)
                        .toInstant()
                        .toEpochMilli()
                } else {
                    draft.originalInstanceStartMillis!!
                }
                // Only ALLOWED_IN_EXCEPTION columns (no CALENDAR_ID, no DTEND - provider computes DTEND from DURATION)
                val exValues = ContentValues().apply {
                    put(CalendarContract.Events.ORIGINAL_INSTANCE_TIME, rawOrigInstanceTime)
                    put(CalendarContract.Events.TITLE, draft.title.trim())
                    put(CalendarContract.Events.DESCRIPTION, draft.description.trim())
                    put(CalendarContract.Events.EVENT_LOCATION, draft.location.trim())
                    put(CalendarContract.Events.DTSTART, dtStartMillis)
                    put(CalendarContract.Events.DURATION, durationString)
                    put(CalendarContract.Events.EVENT_TIMEZONE, eventTimezone)
                    put(CalendarContract.Events.ALL_DAY, if (draft.allDay) 1 else 0)
                    put(CalendarContract.Events.HAS_ALARM, if (cleanReminders.isNotEmpty()) 1 else 0)
                    put(CalendarContract.Events.STATUS, CalendarContract.Events.STATUS_CONFIRMED)
                }
                val exUri = ContentUris.withAppendedId(
                    CalendarContract.Events.CONTENT_EXCEPTION_URI,
                    parentEventId,
                )
                val inserted = resolver.insert(exUri, exValues) ?: return@withContext null
                val exId = ContentUris.parseId(inserted)
                rescheduleReminderForEvent(parentEventId)
                exId
            } else {
                val values = ContentValues().apply {
                    put(CalendarContract.Events.CALENDAR_ID, draft.calendarId)
                    put(CalendarContract.Events.TITLE, draft.title.trim())
                    put(CalendarContract.Events.DESCRIPTION, draft.description.trim())
                    put(CalendarContract.Events.EVENT_LOCATION, draft.location.trim())
                    put(CalendarContract.Events.DTSTART, dtStartMillis)
                    put(CalendarContract.Events.EVENT_TIMEZONE, eventTimezone)
                    put(CalendarContract.Events.ALL_DAY, if (draft.allDay) 1 else 0)
                    put(CalendarContract.Events.HAS_ALARM, if (cleanReminders.isNotEmpty()) 1 else 0)

                    if (!effectiveRrule.isNullOrBlank()) {
                        put(CalendarContract.Events.RRULE, effectiveRrule)
                        put(CalendarContract.Events.DURATION, durationString)
                        putNull(CalendarContract.Events.DTEND)
                    } else {
                        putNull(CalendarContract.Events.RRULE)
                        putNull(CalendarContract.Events.RDATE)
                        putNull(CalendarContract.Events.EXRULE)
                        putNull(CalendarContract.Events.EXDATE)
                        putNull(CalendarContract.Events.DURATION)
                        put(CalendarContract.Events.DTEND, dtEndMillis)
                    }
                }

                if (draft.eventId != null) {
                    val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, draft.eventId)
                    val updated = resolver.update(uri, values, null, null)
                    if (updated <= 0) return@withContext null
                    draft.eventId
                } else {
                    val insertedUri = resolver.insert(CalendarContract.Events.CONTENT_URI, values)
                        ?: return@withContext null
                    ContentUris.parseId(insertedUri)
                }
            }

            resolver.delete(
                CalendarContract.Reminders.CONTENT_URI,
                "${CalendarContract.Reminders.EVENT_ID} = ?",
                arrayOf(savedId.toString()),
            )

            ReminderScheduler.cancelReminder(context, savedId)

            if (cleanReminders.isNotEmpty()) {
                for (reminderMin in cleanReminders) {
                    val remValues = ContentValues().apply {
                        put(CalendarContract.Reminders.EVENT_ID, savedId)
                        put(CalendarContract.Reminders.MINUTES, reminderMin)
                        put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                    }
                    resolver.insert(CalendarContract.Reminders.CONTENT_URI, remValues)
                }

                if (!effectiveRrule.isNullOrBlank()) {
                    rescheduleReminderForEvent(
                        eventId = savedId,
                        minTriggerAtMillis = System.currentTimeMillis() - 60_000L,
                    )
                } else {
                    val localStartMillis = if (draft.allDay) {
                        draft.startDate.atStartOfDay(zone).toInstant().toEpochMilli()
                    } else {
                        dtStartMillis
                    }
                    val now = System.currentTimeMillis()
                    val earliestTrigger = cleanReminders
                        .map { computeReminderTriggerMillis(localStartMillis, it, draft.allDay, zone) }
                        .filter { it > now - 60_000L }
                        .minOrNull()
                    if (earliestTrigger != null) {
                        ReminderScheduler.scheduleReminder(
                            context = context,
                            eventId = savedId,
                            triggerAtMillis = earliestTrigger,
                            eventStartMillis = localStartMillis,
                        )
                    }
                }
            }

            savedId
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save event", e)
            null
        }
    }

    suspend fun deleteEvent(eventId: Long): Boolean = withContext(Dispatchers.IO) {
        try {
            ReminderScheduler.cancelReminder(context, eventId)
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            resolver.delete(uri, null, null) > 0
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete event $eventId", e)
            false
        }
    }

    suspend fun deleteSingleOccurrence(
        eventId: Long,
        instanceStartMillis: Long,
        allDay: Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        try {
            val zone = ZoneId.systemDefault()
            val rawOriginalInstanceTime = if (allDay) {
                Instant.ofEpochMilli(instanceStartMillis)
                    .atZone(zone)
                    .toLocalDate()
                    .atStartOfDay(ZoneOffset.UTC)
                    .toInstant()
                    .toEpochMilli()
            } else {
                instanceStartMillis
            }
            val values = ContentValues().apply {
                put(CalendarContract.Events.ORIGINAL_INSTANCE_TIME, rawOriginalInstanceTime)
                put(CalendarContract.Events.STATUS, CalendarContract.Events.STATUS_CANCELED)
            }
            val exUri = ContentUris.withAppendedId(
                CalendarContract.Events.CONTENT_EXCEPTION_URI,
                eventId,
            )
            val inserted = resolver.insert(exUri, values) != null
            if (inserted) {
                ReminderScheduler.cancelReminder(context, eventId)
                rescheduleReminderForEvent(
                    eventId = eventId,
                    minTriggerAtMillis = System.currentTimeMillis() + 1_000L,
                )
            }
            inserted
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete single occurrence for event $eventId", e)
            false
        }
    }

    fun loadRemindersForEvent(eventId: Long): List<Int> {
        val list = mutableListOf<Int>()
        try {
            resolver.query(
                CalendarContract.Reminders.CONTENT_URI,
                REMINDER_PROJECTION,
                "${CalendarContract.Reminders.EVENT_ID} = ?",
                arrayOf(eventId.toString()),
                "${CalendarContract.Reminders.MINUTES} ASC",
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val minutes = cursor.getInt(1)
                    if ((minutes >= 0 || minutes == ReminderOption.ALL_DAY_9AM_MINUTES) && !list.contains(minutes)) {
                        list.add(minutes)
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load reminders for event $eventId", e)
        }
        return list
    }

    suspend fun rescheduleUpcomingReminders(daysAhead: Long = 366) = withContext(Dispatchers.IO) {
        try {
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now()
            val calendars = loadCalendars().associateBy { it.id }
            val instances = loadInstances(today, today.plusDays(daysAhead), calendars)
            val now = System.currentTimeMillis()
            val remindersCache = HashMap<Long, List<Int>>()
            val earliestByEventId = HashMap<Long, Pair<Long, Long>>()

            for (inst in instances) {
                if (!inst.hasAlarm) continue
                val reminders = remindersCache.getOrPut(inst.eventId) {
                    loadRemindersForEvent(inst.eventId)
                }
                val earliestTrigger = reminders
                    .map { computeReminderTriggerMillis(inst.startMillis, it, inst.allDay, zone) }
                    .filter { it > now + 1_000L }
                    .minOrNull()
                    ?: continue
                val existing = earliestByEventId[inst.eventId]
                if (existing == null || earliestTrigger < existing.first) {
                    earliestByEventId[inst.eventId] = earliestTrigger to inst.startMillis
                }
            }

            val sortedEntries = earliestByEventId.entries.sortedBy { it.value.first }
            val maxAlarms = ReminderScheduler.MAX_SCHEDULED_EVENT_ALARMS

            // Cancel previously armed alarms beyond the cap first to free UID alarm slots.
            if (sortedEntries.size > maxAlarms) {
                for (i in maxAlarms until sortedEntries.size) {
                    ReminderScheduler.cancelReminder(context, sortedEntries[i].key)
                }
            }

            var scheduledCount = 0
            for (i in 0 until minOf(sortedEntries.size, maxAlarms)) {
                val (eventId, triggerAndStart) = sortedEntries[i]
                if (triggerAndStart.first <= System.currentTimeMillis() - 60_000L) {
                    continue
                }
                val scheduled = ReminderScheduler.scheduleReminder(
                    context = context,
                    eventId = eventId,
                    triggerAtMillis = triggerAndStart.first,
                    eventStartMillis = triggerAndStart.second,
                )
                if (!scheduled) {
                    Log.w(TAG, "Stopped scheduling reminders after $scheduledCount/${sortedEntries.size} alarms")
                    break
                }
                scheduledCount++
            }

            // Periodic horizon wakeup (30 days ahead, or earlier if reminders were capped) so later events stay armed.
            val defaultHorizonMillis = today.plusDays(30).atTime(3, 0).atZone(zone).toInstant().toEpochMilli()
            val nextHorizonMillis = if (scheduledCount < sortedEntries.size) {
                val nextUnscheduledTrigger = sortedEntries[scheduledCount].value.first
                minOf(
                    defaultHorizonMillis,
                    (nextUnscheduledTrigger - 60 * 60_000L).coerceAtLeast(now + 5 * 60_000L),
                )
            } else {
                defaultHorizonMillis
            }
            ReminderScheduler.scheduleHorizonRefresh(context, nextHorizonMillis)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to reschedule upcoming reminders", e)
        }
    }

    suspend fun rescheduleReminderForEvent(
        eventId: Long,
        minTriggerAtMillis: Long = System.currentTimeMillis() + 60_000L,
        daysAhead: Long = 400,
    ) = withContext(Dispatchers.IO) {
        try {
            val reminders = loadRemindersForEvent(eventId)
            if (reminders.isEmpty()) {
                ReminderScheduler.cancelReminder(context, eventId)
                return@withContext
            }
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now()
            val queryStart = today.minusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            val queryEnd = today.plusDays(daysAhead + 1).atStartOfDay(zone).toInstant().toEpochMilli()
            val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().apply {
                ContentUris.appendId(this, queryStart)
                ContentUris.appendId(this, queryEnd)
            }.build()

            var bestTrigger: Long? = null
            var bestStart: Long? = null

            resolver.query(
                uri,
                arrayOf(
                    CalendarContract.Instances.BEGIN,
                    CalendarContract.Instances.END,
                    CalendarContract.Instances.ALL_DAY,
                ),
                "${CalendarContract.Instances.EVENT_ID} = ? AND ${CalendarContract.Instances.VISIBLE} = 1",
                arrayOf(eventId.toString()),
                "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val rawBegin = cursor.getLong(0)
                    val rawEnd = cursor.getLong(1)
                    val allDay = cursor.getInt(2) != 0
                    val (normStart, _) = normalizeEventMillis(rawBegin, rawEnd, allDay, zone)
                    val candidate = reminders
                        .map { computeReminderTriggerMillis(normStart, it, allDay, zone) }
                        .filter { it > minTriggerAtMillis }
                        .minOrNull()
                    if (candidate != null && (bestTrigger == null || candidate < bestTrigger!!)) {
                        bestTrigger = candidate
                        bestStart = normStart
                    }
                }
            }

            if (bestTrigger != null && bestStart != null) {
                ReminderScheduler.scheduleReminder(
                    context = context,
                    eventId = eventId,
                    triggerAtMillis = bestTrigger!!,
                    eventStartMillis = bestStart!!,
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to reschedule reminder for event $eventId", e)
        }
    }

    private fun parseRfcDurationMillis(duration: String, allDay: Boolean): Long {
        return try {
            Duration.parse(duration).toMillis().coerceAtLeast(if (allDay) ONE_DAY_MILLIS else 60_000L)
        } catch (_: Exception) {
            val match = Regex("""^P(?:(\d+)W)?(?:(\d+)D)?(?:T?(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?)?$""")
                .matchEntire(duration.trim().uppercase())
            if (match != null) {
                val weeks = match.groupValues[1].toLongOrNull() ?: 0L
                val days = match.groupValues[2].toLongOrNull() ?: 0L
                val hours = match.groupValues[3].toLongOrNull() ?: 0L
                val mins = match.groupValues[4].toLongOrNull() ?: 0L
                val secs = match.groupValues[5].toLongOrNull() ?: 0L
                val totalMs = (((weeks * 7 + days) * 24 + hours) * 3600 + mins * 60 + secs) * 1000L
                if (totalMs > 0) totalMs else if (allDay) ONE_DAY_MILLIS else 3_600_000L
            } else {
                if (allDay) ONE_DAY_MILLIS else 3_600_000L
            }
        }
    }
}
