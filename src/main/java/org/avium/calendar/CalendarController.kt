/*
 * Copyright (C) 2026 The AviumUI Project
 * SPDX-License-Identifier: Apache-2.0
 */

package org.avium.calendar

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import android.widget.Toast
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.avium.calendar.data.CalendarAccount
import org.avium.calendar.data.CalendarRepository
import org.avium.calendar.data.CalendarViewMode
import org.avium.calendar.data.ChinaHolidayHelper
import org.avium.calendar.data.EventDetail
import org.avium.calendar.data.EventDraft
import org.avium.calendar.data.EventInstance
import org.avium.calendar.data.FirstDayOfWeekPref
import org.avium.calendar.data.IcsParser
import org.avium.calendar.data.RecurrenceEditScope
import org.avium.calendar.data.RecurrenceOption
import org.avium.calendar.data.ReminderOption
import org.avium.calendar.reminder.NotificationHelper
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

data class CalendarUiState(
    val hasCalendarPermission: Boolean = false,
    val viewMode: CalendarViewMode = CalendarViewMode.MONTH,
    val today: LocalDate = LocalDate.now(),
    val selectedDate: LocalDate = LocalDate.now(),
    val visibleMonth: YearMonth = YearMonth.now(),
    val calendars: List<CalendarAccount> = emptyList(),
    val instances: List<EventInstance> = emptyList(),
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val isSearchOpen: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<EventInstance> = emptyList(),
    val selectedEventDetail: EventDetail? = null,
    val editorDraft: EventDraft? = null,
    val initialEditorDraft: EventDraft? = null,
    val showCalendarManager: Boolean = false,
    val showSettings: Boolean = false,
    val firstDayOfWeekPref: FirstDayOfWeekPref = FirstDayOfWeekPref.defaultFor(),
    val firstDayOfWeek: DayOfWeek = FirstDayOfWeekPref.defaultFor().resolve(),
    val showLunar: Boolean = Locale.getDefault().language.equals("zh", ignoreCase = true),
    val showChinaHolidays: Boolean = Locale.getDefault().language.equals("zh", ignoreCase = true),
    val autoSyncChinaHolidays: Boolean = true,
    val showWeekNumbers: Boolean = false,
    val isSyncingChinaHolidays: Boolean = false,
    val chinaHolidaysLastSyncMs: Long = 0L,
    val chinaHolidaysRevision: Int = 0,
    val defaultReminderMinutes: Int? = 10,
    val snackbarMessage: String? = null,
) {
    val hasUnsavedEditorChanges: Boolean
        get() = editorDraft != null && initialEditorDraft != null && editorDraft != initialEditorDraft
}

class CalendarController(private val appContext: Context) : ViewModel() {

    private companion object {
        const val PREFS_NAME = "avium_calendar_prefs"
        const val KEY_FIRST_DAY = "first_day_of_week"
        const val KEY_SHOW_LUNAR = "show_lunar_calendar"
        const val KEY_SHOW_CHINA_HOLIDAYS = "show_china_holidays"
        const val KEY_AUTO_SYNC_CHINA_HOLIDAYS = "auto_sync_china_holidays"
        const val KEY_SHOW_WEEK_NUMBERS = "show_week_numbers"
        const val KEY_DEFAULT_REMINDER = "default_reminder_minutes"
        const val REMINDER_NONE_SENTINEL = -999
        const val AUTO_SYNC_INTERVAL_MS = 7L * 24L * 60L * 60L * 1000L
    }

    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val repository = CalendarRepository(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(loadInitialUiState())
    val uiState: StateFlow<CalendarUiState> = _uiState.asStateFlow()

    init {
        maybeAutoSyncChinaHolidays()
    }

    private fun loadInitialUiState(): CalendarUiState {
        ChinaHolidayHelper.ensureCacheLoaded(appContext)
        val locale = Locale.getDefault()
        val firstDayPref = FirstDayOfWeekPref.fromKey(prefs.getString(KEY_FIRST_DAY, null), locale)
        val defaultZh = locale.language.equals("zh", ignoreCase = true)
        val showLunar = prefs.getBoolean(KEY_SHOW_LUNAR, defaultZh)
        val showChinaHolidays = prefs.getBoolean(KEY_SHOW_CHINA_HOLIDAYS, defaultZh)
        val autoSyncChinaHolidays = prefs.getBoolean(KEY_AUTO_SYNC_CHINA_HOLIDAYS, true)
        val showWeekNumbers = prefs.getBoolean(KEY_SHOW_WEEK_NUMBERS, false)
        val lastSyncMs = ChinaHolidayHelper.getLastSyncMillis(appContext)
        val storedRem = prefs.getInt(KEY_DEFAULT_REMINDER, 10)
        val defaultRem = if (storedRem == REMINDER_NONE_SENTINEL) null else storedRem
        return CalendarUiState(
            firstDayOfWeekPref = firstDayPref,
            firstDayOfWeek = firstDayPref.resolve(locale),
            showLunar = showLunar,
            showChinaHolidays = showChinaHolidays,
            autoSyncChinaHolidays = autoSyncChinaHolidays,
            showWeekNumbers = showWeekNumbers,
            chinaHolidaysLastSyncMs = lastSyncMs,
            defaultReminderMinutes = defaultRem,
        )
    }

    private var loadedRange: Pair<LocalDate, LocalDate>? = null
    private var reloadJob: Job? = null
    private var searchJob: Job? = null
    private var observerRegistered = false
    private var initialLoadTriggered = false
    private var refreshGeneration = 0L
    private var pendingIntent: Intent? = null

    private val contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            scheduleRefresh(force = true, debounceMs = 250L)
        }
    }

    fun onPermissionChanged(granted: Boolean) {
        val wasGranted = _uiState.value.hasCalendarPermission
        val nowToday = LocalDate.now()
        _uiState.update { it.copy(hasCalendarPermission = granted, today = nowToday) }
        if (granted) {
            registerObserverIfNeeded()
            if (!wasGranted || !initialLoadTriggered) {
                initialLoadTriggered = true
                scope.launch {
                    _uiState.update { it.copy(isLoading = true) }
                    val calendars = repository.ensureLocalCalendarIfNeeded()
                    _uiState.update { it.copy(calendars = calendars) }
                    pendingIntent?.let { intent ->
                        pendingIntent = null
                        processIntent(intent)
                    }
                    refreshInstancesLocked(force = true)
                    launch { repository.rescheduleUpcomingReminders() }
                }
            }
        } else {
            initialLoadTriggered = false
        }
    }

    fun onResume(granted: Boolean) {
        val prevToday = _uiState.value.today
        val nowToday = LocalDate.now()
        if (nowToday != prevToday) {
            _uiState.update { it.copy(today = nowToday) }
        }
        onPermissionChanged(granted)
    }

    fun handleIntent(intent: Intent?) {
        if (intent == null) return
        if (!_uiState.value.hasCalendarPermission) {
            pendingIntent = intent
            return
        }
        processIntent(intent)
    }

    private fun processIntent(intent: Intent) {
        val action = intent.action ?: return
        val data = intent.data
        val zone = ZoneId.systemDefault()

        when (action) {
            Intent.ACTION_INSERT -> {
                val beginMs = intent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0L)
                val endMs = intent.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, 0L)
                val allDay = intent.getBooleanExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false)
                val title = intent.getStringExtra(CalendarContract.Events.TITLE).orEmpty()
                val description = intent.getStringExtra(CalendarContract.Events.DESCRIPTION).orEmpty()
                val location = intent.getStringExtra(CalendarContract.Events.EVENT_LOCATION).orEmpty()
                val rawRrule = intent.getStringExtra(CalendarContract.Events.RRULE)?.takeIf { it.isNotBlank() }
                val parsedRecurrence = RecurrenceOption.fromRrule(rawRrule)
                val customRrule = if (parsedRecurrence == RecurrenceOption.NONE && rawRrule != null) rawRrule else null

                val startDate: LocalDate
                val startTime: LocalTime
                val endDate: LocalDate
                val endTime: LocalTime

                if (allDay) {
                    val endMod = if (endMs > 0L) endMs % 86_400_000L else 0L
                    // Detect UTC all-day timestamps including 23:59:00..23:59:59.999 end-of-day variants
                    val endLooksUtcAllDay = endMs <= 0L || endMod == 0L || endMod >= 86_340_000L
                    val effectiveZone = if (
                        beginMs > 0L &&
                        beginMs % 86_400_000L == 0L &&
                        endLooksUtcAllDay
                    ) {
                        ZoneOffset.UTC
                    } else {
                        zone
                    }
                    startDate = if (beginMs > 0L) {
                        Instant.ofEpochMilli(beginMs).atZone(effectiveZone).toLocalDate()
                    } else {
                        LocalDate.now()
                    }
                    endDate = if (endMs > beginMs && beginMs > 0L) {
                        Instant.ofEpochMilli(endMs - 1L).atZone(effectiveZone).toLocalDate()
                            .let { if (it.isBefore(startDate)) startDate else it }
                    } else {
                        startDate
                    }
                    startTime = LocalTime.of(9, 0)
                    endTime = LocalTime.of(10, 0)
                } else {
                    val startDt = if (beginMs > 0L) {
                        Instant.ofEpochMilli(beginMs).atZone(zone).toLocalDateTime()
                    } else {
                        nextWholeHourDateTime(LocalDate.now())
                    }
                    val endDt = if (endMs > beginMs && beginMs > 0L) {
                        Instant.ofEpochMilli(endMs).atZone(zone).toLocalDateTime()
                    } else {
                        startDt.plusHours(1)
                    }
                    startDate = startDt.toLocalDate()
                    startTime = startDt.toLocalTime().withSecond(0).withNano(0)
                    endDate = endDt.toLocalDate()
                    endTime = endDt.toLocalTime().withSecond(0).withNano(0)
                }

                val defaultReminders = if (allDay) {
                    listOf(ReminderOption.ALL_DAY_9AM_MINUTES)
                } else {
                    listOfNotNull(_uiState.value.defaultReminderMinutes)
                }

                scope.launch {
                    val calendarId = resolveDefaultWritableCalendarId() ?: return@launch
                    val draft = EventDraft(
                        calendarId = calendarId,
                        title = title,
                        description = description,
                        location = location,
                        startDate = startDate,
                        startTime = startTime,
                        endDate = endDate,
                        endTime = endTime,
                        allDay = allDay,
                        recurrence = parsedRecurrence,
                        preserveCustomRrule = customRrule,
                        reminderMinutes = defaultReminders,
                    )
                    _uiState.update {
                        it.copy(
                            selectedDate = startDate,
                            visibleMonth = YearMonth.from(startDate),
                            editorDraft = draft,
                            initialEditorDraft = draft,
                        )
                    }
                }
            }

            Intent.ACTION_EDIT -> {
                val eventId = extractEventId(data)
                if (eventId != null) {
                    scope.launch {
                        val calendars = ensureCalendarsLoaded()
                        val detail = repository.loadEventDetail(eventId, calendars.associateBy { it.id })
                        if (detail != null) {
                            if (detail.canEdit) {
                                openEditEventEditor(detail)
                            } else {
                                _uiState.update { it.copy(selectedEventDetail = detail) }
                            }
                        }
                    }
                }
            }

            Intent.ACTION_VIEW -> {
                if (data != null && isIcsViewIntent(intent, data)) {
                    importIcsUri(data)
                    return
                }
                val eventId = extractEventId(data)
                if (eventId != null) {
                    val beginOverride = intent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0L)
                        .takeIf { it > 0L }
                    val endOverride = intent.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, 0L)
                        .takeIf { it > 0L }
                    val timesNormalized = intent.getBooleanExtra(
                        NotificationHelper.EXTRA_TIMES_NORMALIZED,
                        false,
                    )
                    openEventDetailById(
                        eventId = eventId,
                        overrideStartMillis = beginOverride,
                        overrideEndMillis = endOverride,
                        overrideIsNormalized = timesNormalized,
                    )
                    return
                }
                val timeMillis = extractTimeMillis(data, intent)
                if (timeMillis != null && timeMillis > 0L) {
                    val targetDate = Instant.ofEpochMilli(timeMillis).atZone(zone).toLocalDate()
                    selectDate(targetDate)
                }
            }
        }
    }

    private fun isIcsViewIntent(intent: Intent, data: Uri?): Boolean {
        if (data == null) return false
        if (data.host == "com.android.calendar") return false
        val explicitType = intent.type?.lowercase(Locale.ROOT)
        if (explicitType == "text/calendar" || explicitType == "application/ics") return true
        val lastSegment = data.lastPathSegment?.lowercase(Locale.ROOT)
        if (lastSegment != null && lastSegment.endsWith(".ics")) return true
        if (data.scheme == "content") {
            val resolved = runCatching { appContext.contentResolver.getType(data) }
                .getOrNull()
                ?.lowercase(Locale.ROOT)
            if (resolved == "text/calendar" || resolved == "application/ics") return true
        }
        return false
    }

    private fun importIcsUri(uri: Uri) {
        scope.launch {
            val parseResult = withContext(Dispatchers.IO) {
                runCatching {
                    appContext.contentResolver.openInputStream(uri)?.use { stream ->
                        IcsParser.parse(stream)
                    }
                }.getOrNull()
            }
            val parsed = parseResult?.event
            if (parsed == null) {
                Toast.makeText(appContext, R.string.ics_import_failed, Toast.LENGTH_SHORT).show()
                return@launch
            }
            val calendarId = resolveDefaultWritableCalendarId()
            if (calendarId == null) {
                showSnackbar(appContext.getString(R.string.no_writable_calendar))
                return@launch
            }
            val parsedRecurrence = RecurrenceOption.fromRrule(parsed.rrule)
            val customRrule = if (parsedRecurrence == RecurrenceOption.NONE && !parsed.rrule.isNullOrBlank()) {
                parsed.rrule
            } else {
                null
            }
            val defaultReminders = if (parsed.allDay) {
                listOf(ReminderOption.ALL_DAY_9AM_MINUTES)
            } else {
                listOfNotNull(_uiState.value.defaultReminderMinutes)
            }
            val draft = EventDraft(
                calendarId = calendarId,
                title = parsed.title,
                description = parsed.description,
                location = parsed.location,
                startDate = parsed.startDate,
                startTime = parsed.startTime,
                endDate = parsed.endDate,
                endTime = parsed.endTime,
                allDay = parsed.allDay,
                recurrence = parsedRecurrence,
                preserveCustomRrule = customRrule,
                reminderMinutes = defaultReminders,
            )
            _uiState.update {
                it.copy(
                    selectedDate = parsed.startDate,
                    visibleMonth = YearMonth.from(parsed.startDate),
                    selectedEventDetail = null,
                    editorDraft = draft,
                    initialEditorDraft = draft,
                )
            }
            if (parseResult.totalEvents > 1) {
                Toast.makeText(
                    appContext,
                    appContext.getString(R.string.ics_import_multiple_notice, parseResult.totalEvents),
                    Toast.LENGTH_LONG,
                ).show()
            } else {
                Toast.makeText(appContext, R.string.ics_import_ready, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun extractEventId(uri: Uri?): Long? {
        if (uri == null) return null
        val segments = uri.pathSegments
        val idx = segments.indexOf("events")
        if (idx >= 0 && idx + 1 < segments.size) {
            return segments[idx + 1].toLongOrNull()
        }
        return runCatching { ContentUris.parseId(uri) }.getOrNull()?.takeIf {
            uri.toString().contains("/events/")
        }
    }

    private fun extractTimeMillis(uri: Uri?, intent: Intent): Long? {
        if (uri != null) {
            val segments = uri.pathSegments
            val idx = segments.indexOf("time")
            if (idx >= 0 && idx + 1 < segments.size) {
                segments[idx + 1].toLongOrNull()?.let { return it }
            }
        }
        return intent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0L).takeIf { it > 0L }
    }

    fun selectViewMode(mode: CalendarViewMode) {
        _uiState.update { it.copy(viewMode = mode) }
        scheduleRefresh(force = false, debounceMs = 0L)
    }

    fun selectDate(date: LocalDate) {
        _uiState.update {
            it.copy(
                selectedDate = date,
                visibleMonth = YearMonth.from(date),
            )
        }
        scheduleRefresh(force = false, debounceMs = 0L)
    }

    fun onVisibleMonthChanged(month: YearMonth) {
        val current = _uiState.value
        if (current.visibleMonth == month) return
        val adjustedSelected = if (YearMonth.from(current.selectedDate) == month) {
            current.selectedDate
        } else {
            val today = LocalDate.now()
            if (YearMonth.from(today) == month) today
            else month.atDay(current.selectedDate.dayOfMonth.coerceAtMost(month.lengthOfMonth()))
        }
        _uiState.update {
            it.copy(
                visibleMonth = month,
                selectedDate = adjustedSelected,
            )
        }
        scheduleRefresh(force = false, debounceMs = 0L)
    }

    fun jumpToToday() {
        val today = LocalDate.now()
        _uiState.update {
            it.copy(
                today = today,
                selectedDate = today,
                visibleMonth = YearMonth.from(today),
            )
        }
        scheduleRefresh(force = false, debounceMs = 0L)
    }

    fun stepPeriod(delta: Long) {
        val state = _uiState.value
        when (state.viewMode) {
            CalendarViewMode.MONTH -> {
                onVisibleMonthChanged(state.visibleMonth.plusMonths(delta))
            }
            CalendarViewMode.WEEK -> {
                selectDate(state.selectedDate.plusWeeks(delta))
            }
            CalendarViewMode.DAY -> {
                selectDate(state.selectedDate.plusDays(delta))
            }
            CalendarViewMode.SCHEDULE -> {
                selectDate(state.selectedDate.plusMonths(delta))
            }
        }
    }

    fun setSearchOpen(open: Boolean) {
        if (!open) {
            searchJob?.cancel()
            _uiState.update {
                it.copy(
                    isSearchOpen = false,
                    searchQuery = "",
                    searchResults = emptyList(),
                )
            }
        } else {
            _uiState.update { it.copy(isSearchOpen = true) }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        if (query.isBlank()) {
            _uiState.update { it.copy(searchResults = emptyList()) }
            return
        }
        searchJob = scope.launch {
            delay(180L)
            val calendars = _uiState.value.calendars.associateBy { it.id }
            val results = repository.searchEvents(query, calendars)
            _uiState.update { it.copy(searchResults = results) }
        }
    }

    fun openEventDetail(instance: EventInstance) {
        scope.launch {
            val calendars = _uiState.value.calendars.associateBy { it.id }
            val detail = repository.loadEventDetail(
                eventId = instance.eventId,
                calendarsById = calendars,
                overrideStartMillis = instance.startMillis,
                overrideEndMillis = instance.endMillis,
            )
            if (detail != null) {
                _uiState.update { it.copy(selectedEventDetail = detail) }
            }
        }
    }

    fun openEventDetailById(
        eventId: Long,
        overrideStartMillis: Long? = null,
        overrideEndMillis: Long? = null,
        overrideIsNormalized: Boolean = true,
    ) {
        scope.launch {
            val calendars = ensureCalendarsLoaded()
            val detail = repository.loadEventDetail(
                eventId = eventId,
                calendarsById = calendars.associateBy { it.id },
                overrideStartMillis = overrideStartMillis,
                overrideEndMillis = overrideEndMillis,
                overrideIsNormalized = overrideIsNormalized,
            )
            if (detail != null) {
                val date = Instant.ofEpochMilli(detail.startMillis)
                    .atZone(ZoneId.systemDefault())
                    .toLocalDate()
                _uiState.update {
                    it.copy(
                        selectedDate = date,
                        visibleMonth = YearMonth.from(date),
                        selectedEventDetail = detail,
                    )
                }
                scheduleRefresh(force = false, debounceMs = 0L)
            }
        }
    }

    fun dismissEventDetail() {
        _uiState.update { it.copy(selectedEventDetail = null) }
    }

    fun openNewEventEditor(date: LocalDate = _uiState.value.selectedDate, startHour: Int? = null) {
        scope.launch {
            val calendarId = resolveDefaultWritableCalendarId()
            if (calendarId == null) {
                showSnackbar(appContext.getString(R.string.no_writable_calendar))
                return@launch
            }
            val startDateTime = if (startHour != null) {
                date.atTime(LocalTime.of(startHour.coerceIn(0, 23), 0))
            } else {
                nextWholeHourDateTime(date)
            }
            val endDateTime = startDateTime.plusHours(1)
            val draft = EventDraft(
                calendarId = calendarId,
                startDate = startDateTime.toLocalDate(),
                startTime = startDateTime.toLocalTime(),
                endDate = endDateTime.toLocalDate(),
                endTime = endDateTime.toLocalTime(),
                allDay = false,
                recurrence = RecurrenceOption.NONE,
                reminderMinutes = listOfNotNull(_uiState.value.defaultReminderMinutes),
            )
            _uiState.update {
                it.copy(
                    selectedEventDetail = null,
                    editorDraft = draft,
                    initialEditorDraft = draft,
                )
            }
        }
    }

    fun openEditEventEditor(
        detail: EventDetail,
        scopeChoice: RecurrenceEditScope = if (!detail.rrule.isNullOrBlank()) {
            RecurrenceEditScope.ALL_IN_SERIES
        } else {
            RecurrenceEditScope.SINGLE_EVENT
        },
    ) {
        val zone = ZoneId.systemDefault()
        val tappedInstanceDate = Instant.ofEpochMilli(detail.startMillis).atZone(zone).toLocalDate()
        val isRecurring = !detail.rrule.isNullOrBlank()
        val effectiveScope = if (isRecurring) scopeChoice else RecurrenceEditScope.SINGLE_EVENT

        val useSeriesTimes = effectiveScope == RecurrenceEditScope.ALL_IN_SERIES && isRecurring
        val editStartMillis = if (useSeriesTimes) detail.seriesStartMillis else detail.startMillis
        val editEndMillis = if (useSeriesTimes) detail.seriesEndMillis else detail.endMillis
        val startZdt = Instant.ofEpochMilli(editStartMillis).atZone(zone)
        val endDate: LocalDate
        val endTime: LocalTime
        if (detail.allDay) {
            val adj = if (editEndMillis > editStartMillis) editEndMillis - 1L else editStartMillis
            endDate = Instant.ofEpochMilli(adj).atZone(zone).toLocalDate()
            endTime = LocalTime.of(10, 0)
        } else {
            val endZdt = Instant.ofEpochMilli(editEndMillis).atZone(zone)
            endDate = endZdt.toLocalDate()
            endTime = endZdt.toLocalTime().withSecond(0).withNano(0)
        }
        val parsedRecurrence = if (effectiveScope == RecurrenceEditScope.SINGLE_INSTANCE) {
            RecurrenceOption.NONE
        } else {
            RecurrenceOption.fromRrule(detail.rrule)
        }
        val customRrule = if (
            effectiveScope != RecurrenceEditScope.SINGLE_INSTANCE &&
            parsedRecurrence == RecurrenceOption.NONE &&
            !detail.rrule.isNullOrBlank()
        ) {
            detail.rrule
        } else {
            null
        }

        val draft = EventDraft(
            eventId = detail.eventId,
            calendarId = detail.calendarId,
            title = detail.title,
            description = detail.description,
            location = detail.location,
            startDate = startZdt.toLocalDate(),
            startTime = if (detail.allDay) LocalTime.of(9, 0) else startZdt.toLocalTime().withSecond(0).withNano(0),
            endDate = endDate,
            endTime = endTime,
            allDay = detail.allDay,
            recurrence = parsedRecurrence,
            preserveCustomRrule = customRrule,
            reminderMinutes = detail.reminderMinutes,
            editScope = effectiveScope,
            originalInstanceStartMillis = if (effectiveScope == RecurrenceEditScope.SINGLE_INSTANCE) detail.startMillis else null,
            originalAllDay = detail.allDay,
            returnDate = if (effectiveScope == RecurrenceEditScope.ALL_IN_SERIES) tappedInstanceDate else null,
        )

        _uiState.update {
            it.copy(
                selectedEventDetail = null,
                editorDraft = draft,
                initialEditorDraft = draft,
            )
        }
    }

    fun updateEditorDraft(updated: EventDraft) {
        _uiState.update { state ->
            if (state.editorDraft != null) state.copy(editorDraft = updated) else state
        }
    }

    fun dismissEventEditor() {
        _uiState.update { it.copy(editorDraft = null, initialEditorDraft = null, isSaving = false) }
    }

    fun saveEvent(draft: EventDraft) {
        if (_uiState.value.isSaving) return
        _uiState.update { it.copy(isSaving = true) }
        scope.launch {
            val savedId = repository.saveEvent(draft)
            if (savedId != null) {
                // Keep view anchored to the tapped instance date when editing an entire recurring series
                val targetDate = draft.returnDate ?: draft.startDate
                _uiState.update {
                    it.copy(
                        isSaving = false,
                        editorDraft = null,
                        initialEditorDraft = null,
                        selectedDate = targetDate,
                        visibleMonth = YearMonth.from(targetDate),
                    )
                }
                refreshInstancesLocked(force = true)
                if (_uiState.value.isSearchOpen && _uiState.value.searchQuery.isNotBlank()) {
                    updateSearchQuery(_uiState.value.searchQuery)
                }
                showSnackbar(appContext.getString(R.string.event_saved))
            } else {
                _uiState.update { it.copy(isSaving = false) }
                showSnackbar(appContext.getString(R.string.event_save_failed))
            }
        }
    }

    fun deleteEvent(eventId: Long) {
        scope.launch {
            val deleted = repository.deleteEvent(eventId)
            _uiState.update { it.copy(selectedEventDetail = null) }
            if (deleted) {
                refreshInstancesLocked(force = true)
                if (_uiState.value.isSearchOpen && _uiState.value.searchQuery.isNotBlank()) {
                    updateSearchQuery(_uiState.value.searchQuery)
                }
                showSnackbar(appContext.getString(R.string.event_deleted))
            }
        }
    }

    fun deleteSingleOccurrence(detail: EventDetail) {
        scope.launch {
            val deleted = repository.deleteSingleOccurrence(
                eventId = detail.eventId,
                instanceStartMillis = detail.startMillis,
                allDay = detail.allDay,
            )
            _uiState.update { it.copy(selectedEventDetail = null) }
            if (deleted) {
                refreshInstancesLocked(force = true)
                if (_uiState.value.isSearchOpen && _uiState.value.searchQuery.isNotBlank()) {
                    updateSearchQuery(_uiState.value.searchQuery)
                }
                showSnackbar(appContext.getString(R.string.event_deleted))
            }
        }
    }

    fun setCalendarManagerVisible(visible: Boolean) {
        _uiState.update { it.copy(showCalendarManager = visible) }
    }

    fun setSettingsVisible(visible: Boolean) {
        _uiState.update { it.copy(showSettings = visible) }
    }

    fun setFirstDayOfWeekPref(pref: FirstDayOfWeekPref) {
        prefs.edit().putString(KEY_FIRST_DAY, pref.key).apply()
        _uiState.update {
            it.copy(
                firstDayOfWeekPref = pref,
                firstDayOfWeek = pref.resolve(),
            )
        }
    }

    fun setShowLunar(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_LUNAR, enabled).apply()
        _uiState.update { it.copy(showLunar = enabled) }
    }

    fun setShowChinaHolidays(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_CHINA_HOLIDAYS, enabled).apply()
        _uiState.update { it.copy(showChinaHolidays = enabled) }
        if (enabled) {
            maybeAutoSyncChinaHolidays()
        }
    }

    fun setAutoSyncChinaHolidays(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_SYNC_CHINA_HOLIDAYS, enabled).apply()
        _uiState.update { it.copy(autoSyncChinaHolidays = enabled) }
        if (enabled) {
            maybeAutoSyncChinaHolidays()
        }
    }

    fun setShowWeekNumbers(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_SHOW_WEEK_NUMBERS, enabled).apply()
        _uiState.update { it.copy(showWeekNumbers = enabled) }
    }

    private fun maybeAutoSyncChinaHolidays() {
        val state = _uiState.value
        if (!state.showChinaHolidays || !state.autoSyncChinaHolidays) return
        val now = System.currentTimeMillis()
        if (state.chinaHolidaysLastSyncMs > 0L && now - state.chinaHolidaysLastSyncMs < AUTO_SYNC_INTERVAL_MS) {
            return
        }
        syncChinaHolidaysNow(userInitiated = false)
    }

    fun syncChinaHolidaysNow(userInitiated: Boolean) {
        if (_uiState.value.isSyncingChinaHolidays) return
        _uiState.update { it.copy(isSyncingChinaHolidays = true) }
        scope.launch {
            val currentYear = LocalDate.now().year
            val result = ChinaHolidayHelper.syncChinaHolidaysOnline(
                context = appContext,
                years = listOf(currentYear, currentYear + 1),
            )
            val updatedSyncMs = ChinaHolidayHelper.getLastSyncMillis(appContext)
            _uiState.update {
                it.copy(
                    isSyncingChinaHolidays = false,
                    chinaHolidaysLastSyncMs = updatedSyncMs,
                    chinaHolidaysRevision = if (result.success) it.chinaHolidaysRevision + 1 else it.chinaHolidaysRevision,
                )
            }
            if (userInitiated) {
                val msg = if (result.success && result.syncedYears.isNotEmpty()) {
                    val span = if (result.syncedYears.size >= 2) {
                        "${result.syncedYears.first()}\u2013${result.syncedYears.last()}"
                    } else {
                        result.syncedYears.first().toString()
                    }
                    appContext.getString(R.string.china_holidays_sync_success, span)
                } else {
                    appContext.getString(R.string.china_holidays_sync_failed)
                }
                Toast.makeText(appContext, msg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun setDefaultReminderMinutes(minutes: Int?) {
        prefs.edit().putInt(KEY_DEFAULT_REMINDER, minutes ?: REMINDER_NONE_SENTINEL).apply()
        _uiState.update { it.copy(defaultReminderMinutes = minutes) }
    }

    fun jumpToYearMonth(target: YearMonth) {
        val state = _uiState.value
        val clampedDay = state.selectedDate.dayOfMonth.coerceAtMost(target.lengthOfMonth())
        val today = LocalDate.now()
        val newDate = if (YearMonth.from(today) == target) today else target.atDay(clampedDay)
        _uiState.update {
            it.copy(
                visibleMonth = target,
                selectedDate = newDate,
            )
        }
        scheduleRefresh(force = false, debounceMs = 0L)
    }

    fun toggleCalendarVisibility(calendar: CalendarAccount, visible: Boolean) {
        scope.launch {
            _uiState.update { state ->
                state.copy(
                    calendars = state.calendars.map {
                        if (it.id == calendar.id) it.copy(visible = visible) else it
                    },
                )
            }
            repository.setCalendarVisible(calendar, visible)
            refreshInstancesLocked(force = true)
        }
    }

    fun createLocalCalendar(name: String, color: Int) {
        scope.launch {
            val createdId = repository.createLocalCalendar(name = name, color = color)
            if (createdId != null) {
                val calendars = repository.loadCalendars()
                _uiState.update { it.copy(calendars = calendars) }
                refreshInstancesLocked(force = true)
                showSnackbar(appContext.getString(R.string.calendar_created))
            } else {
                showSnackbar(appContext.getString(R.string.calendar_create_failed))
            }
        }
    }

    fun updateLocalCalendar(calendar: CalendarAccount, name: String, color: Int) {
        scope.launch {
            val ok = repository.updateLocalCalendar(calendar = calendar, name = name, color = color)
            if (ok) {
                val calendars = repository.loadCalendars()
                _uiState.update { it.copy(calendars = calendars) }
                refreshInstancesLocked(force = true)
                showSnackbar(appContext.getString(R.string.calendar_updated))
            } else {
                showSnackbar(appContext.getString(R.string.calendar_update_failed))
            }
        }
    }

    fun deleteLocalCalendar(calendar: CalendarAccount) {
        scope.launch {
            val writableCount = _uiState.value.calendars.count { it.canWrite }
            if (writableCount <= 1) {
                showSnackbar(appContext.getString(R.string.cannot_delete_last_calendar))
                return@launch
            }
            val ok = repository.deleteLocalCalendar(calendar)
            if (ok) {
                val calendars = repository.loadCalendars()
                _uiState.update { it.copy(calendars = calendars) }
                refreshInstancesLocked(force = true)
                launch { repository.rescheduleUpcomingReminders() }
                showSnackbar(appContext.getString(R.string.calendar_deleted))
            } else {
                showSnackbar(appContext.getString(R.string.calendar_delete_failed))
            }
        }
    }

    fun refreshNow() {
        scheduleRefresh(force = true, debounceMs = 0L)
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun showSnackbar(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    private suspend fun ensureCalendarsLoaded(): List<CalendarAccount> {
        val current = _uiState.value.calendars
        if (current.isNotEmpty()) return current
        val loaded = repository.ensureLocalCalendarIfNeeded()
        _uiState.update { it.copy(calendars = loaded) }
        return loaded
    }

    private suspend fun resolveDefaultWritableCalendarId(): Long? {
        val calendars = ensureCalendarsLoaded()
        return calendars.firstOrNull { it.canWrite && it.visible && it.isPrimary }?.id
            ?: calendars.firstOrNull { it.canWrite && it.visible }?.id
            ?: calendars.firstOrNull { it.canWrite }?.id
    }

    private fun desiredRangeFor(state: CalendarUiState): Pair<LocalDate, LocalDate> {
        return when (state.viewMode) {
            CalendarViewMode.MONTH -> {
                val start = state.visibleMonth.minusMonths(1).atDay(1)
                val end = state.visibleMonth.plusMonths(1).atEndOfMonth()
                start to end
            }
            CalendarViewMode.WEEK, CalendarViewMode.DAY -> {
                val start = state.selectedDate.minusDays(21)
                val end = state.selectedDate.plusDays(21)
                start to end
            }
            CalendarViewMode.SCHEDULE -> {
                val anchorStart = if (state.selectedDate.isBefore(state.today)) state.selectedDate else state.today
                val anchorEnd = if (state.selectedDate.isAfter(state.today)) state.selectedDate else state.today
                val start = anchorStart.minusDays(30)
                val end = anchorEnd.plusDays(365)
                start to end
            }
        }
    }

    private fun scheduleRefresh(force: Boolean, debounceMs: Long) {
        if (!_uiState.value.hasCalendarPermission) return
        reloadJob?.cancel()
        reloadJob = scope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            refreshInstancesLocked(force)
        }
    }

    private suspend fun refreshInstancesLocked(force: Boolean) {
        val state = _uiState.value
        val (desiredStart, desiredEnd) = desiredRangeFor(state)
        val currentRange = loadedRange
        val coversDesired = currentRange != null &&
            !desiredStart.isBefore(currentRange.first) &&
            !desiredEnd.isAfter(currentRange.second)

        if (!force && coversDesired) return

        val gen = ++refreshGeneration
        _uiState.update { it.copy(isLoading = true) }
        val calendars = if (force || state.calendars.isEmpty()) {
            repository.loadCalendars().also { loaded ->
                if (gen == refreshGeneration) {
                    _uiState.update { it.copy(calendars = loaded) }
                }
            }
        } else {
            state.calendars
        }
        val instances = repository.loadInstances(
            startDate = desiredStart,
            endDateInclusive = desiredEnd,
            calendarsById = calendars.associateBy { it.id },
        )
        if (gen != refreshGeneration) return
        loadedRange = desiredStart to desiredEnd
        _uiState.update {
            it.copy(
                instances = instances,
                isLoading = false,
            )
        }
    }

    private fun registerObserverIfNeeded() {
        if (observerRegistered) return
        try {
            appContext.contentResolver.registerContentObserver(
                CalendarContract.CONTENT_URI,
                true,
                contentObserver,
            )
            observerRegistered = true
        } catch (_: SecurityException) {
        }
    }

    private fun nextWholeHourDateTime(date: LocalDate): LocalDateTime {
        val now = LocalTime.now()
        return if (now.hour == 23) {
            if (date == LocalDate.now()) {
                date.plusDays(1).atTime(LocalTime.MIDNIGHT)
            } else {
                date.atTime(LocalTime.of(9, 0))
            }
        } else {
            date.atTime(LocalTime.of(now.hour + 1, 0))
        }
    }

    override fun onCleared() {
        if (observerRegistered) {
            runCatching { appContext.contentResolver.unregisterContentObserver(contentObserver) }
            observerRegistered = false
        }
        scope.cancel()
        super.onCleared()
    }
}
