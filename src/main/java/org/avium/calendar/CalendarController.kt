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
import org.avium.calendar.data.CalendarAccount
import org.avium.calendar.data.CalendarRepository
import org.avium.calendar.data.CalendarViewMode
import org.avium.calendar.data.EventDetail
import org.avium.calendar.data.EventDraft
import org.avium.calendar.data.EventInstance
import org.avium.calendar.data.RecurrenceOption
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

data class CalendarUiState(
    val hasCalendarPermission: Boolean = false,
    val viewMode: CalendarViewMode = CalendarViewMode.MONTH,
    val selectedDate: LocalDate = LocalDate.now(),
    val visibleMonth: YearMonth = YearMonth.now(),
    val calendars: List<CalendarAccount> = emptyList(),
    val instances: List<EventInstance> = emptyList(),
    val isLoading: Boolean = false,
    val isSearchOpen: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<EventInstance> = emptyList(),
    val selectedEventDetail: EventDetail? = null,
    val editorDraft: EventDraft? = null,
    val showCalendarManager: Boolean = false,
    val snackbarMessage: String? = null,
)

class CalendarController(private val appContext: Context) {

    private val repository = CalendarRepository(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(CalendarUiState())
    val uiState: StateFlow<CalendarUiState> = _uiState.asStateFlow()

    private var loadedRange: Pair<LocalDate, LocalDate>? = null
    private var reloadJob: Job? = null
    private var searchJob: Job? = null
    private var observerRegistered = false
    private var pendingIntent: Intent? = null

    private val contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            scheduleRefresh(force = true, debounceMs = 250L)
        }
    }

    fun onPermissionChanged(granted: Boolean) {
        val wasGranted = _uiState.value.hasCalendarPermission
        _uiState.update { it.copy(hasCalendarPermission = granted) }
        if (granted) {
            registerObserverIfNeeded()
            if (!wasGranted || _uiState.value.calendars.isEmpty()) {
                scope.launch {
                    _uiState.update { it.copy(isLoading = true) }
                    val calendars = repository.ensureLocalCalendarIfNeeded()
                    _uiState.update { it.copy(calendars = calendars) }
                    refreshInstancesLocked(force = true)
                    repository.rescheduleUpcomingReminders()
                    pendingIntent?.let { intent ->
                        pendingIntent = null
                        processIntent(intent)
                    }
                }
            }
        }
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

                val startZdt = if (beginMs > 0L) {
                    Instant.ofEpochMilli(beginMs).atZone(zone)
                } else {
                    LocalDate.now().atTime(nextWholeHour()).atZone(zone)
                }
                val endZdt = if (endMs > beginMs && beginMs > 0L) {
                    Instant.ofEpochMilli(endMs).atZone(zone)
                } else {
                    startZdt.plusHours(1)
                }

                scope.launch {
                    val calendarId = resolveDefaultWritableCalendarId() ?: return@launch
                    _uiState.update {
                        it.copy(
                            selectedDate = startZdt.toLocalDate(),
                            visibleMonth = YearMonth.from(startZdt.toLocalDate()),
                            editorDraft = EventDraft(
                                calendarId = calendarId,
                                title = title,
                                description = description,
                                location = location,
                                startDate = startZdt.toLocalDate(),
                                startTime = startZdt.toLocalTime().withSecond(0).withNano(0),
                                endDate = endZdt.toLocalDate(),
                                endTime = endZdt.toLocalTime().withSecond(0).withNano(0),
                                allDay = allDay,
                                recurrence = RecurrenceOption.NONE,
                                reminderMinutes = 10,
                            ),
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
                            openEditEventEditor(detail)
                        }
                    }
                }
            }

            Intent.ACTION_VIEW -> {
                val eventId = extractEventId(data)
                if (eventId != null) {
                    val beginOverride = intent.getLongExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, 0L)
                        .takeIf { it > 0L }
                    val endOverride = intent.getLongExtra(CalendarContract.EXTRA_EVENT_END_TIME, 0L)
                        .takeIf { it > 0L }
                    openEventDetailById(eventId, beginOverride, endOverride)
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
    ) {
        scope.launch {
            val calendars = ensureCalendarsLoaded()
            val detail = repository.loadEventDetail(
                eventId = eventId,
                calendarsById = calendars.associateBy { it.id },
                overrideStartMillis = overrideStartMillis,
                overrideEndMillis = overrideEndMillis,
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
            val startTime = if (startHour != null) {
                LocalTime.of(startHour.coerceIn(0, 23), 0)
            } else {
                nextWholeHour()
            }
            val endDateTime = date.atTime(startTime).plusHours(1)
            _uiState.update {
                it.copy(
                    selectedEventDetail = null,
                    editorDraft = EventDraft(
                        calendarId = calendarId,
                        startDate = date,
                        startTime = startTime,
                        endDate = endDateTime.toLocalDate(),
                        endTime = endDateTime.toLocalTime(),
                        allDay = false,
                        recurrence = RecurrenceOption.NONE,
                        reminderMinutes = 10,
                    ),
                )
            }
        }
    }

    fun openEditEventEditor(detail: EventDetail) {
        val zone = ZoneId.systemDefault()
        val startZdt = Instant.ofEpochMilli(detail.startMillis).atZone(zone)
        val endDate: LocalDate
        val endTime: LocalTime
        if (detail.allDay) {
            val adj = if (detail.endMillis > detail.startMillis) detail.endMillis - 1L else detail.startMillis
            endDate = Instant.ofEpochMilli(adj).atZone(zone).toLocalDate()
            endTime = LocalTime.of(10, 0)
        } else {
            val endZdt = Instant.ofEpochMilli(detail.endMillis).atZone(zone)
            endDate = endZdt.toLocalDate()
            endTime = endZdt.toLocalTime().withSecond(0).withNano(0)
        }
        val parsedRecurrence = RecurrenceOption.fromRrule(detail.rrule)
        val customRrule = if (parsedRecurrence == RecurrenceOption.NONE && !detail.rrule.isNullOrBlank()) {
            detail.rrule
        } else {
            null
        }

        _uiState.update {
            it.copy(
                selectedEventDetail = null,
                editorDraft = EventDraft(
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
                    reminderMinutes = detail.reminderMinutes.firstOrNull(),
                ),
            )
        }
    }

    fun dismissEventEditor() {
        _uiState.update { it.copy(editorDraft = null) }
    }

    fun saveEvent(draft: EventDraft) {
        scope.launch {
            val savedId = repository.saveEvent(draft)
            if (savedId != null) {
                _uiState.update {
                    it.copy(
                        editorDraft = null,
                        selectedDate = draft.startDate,
                        visibleMonth = YearMonth.from(draft.startDate),
                    )
                }
                refreshInstancesLocked(force = true)
                showSnackbar(appContext.getString(R.string.event_saved))
            } else {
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

    fun setCalendarManagerVisible(visible: Boolean) {
        _uiState.update { it.copy(showCalendarManager = visible) }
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
                val start = state.selectedDate.minusDays(14)
                val end = state.selectedDate.plusDays(180)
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

        _uiState.update { it.copy(isLoading = true) }
        val calendars = if (force || state.calendars.isEmpty()) {
            repository.loadCalendars().also { loaded ->
                _uiState.update { it.copy(calendars = loaded) }
            }
        } else {
            state.calendars
        }
        val instances = repository.loadInstances(
            startDate = desiredStart,
            endDateInclusive = desiredEnd,
            calendarsById = calendars.associateBy { it.id },
        )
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

    private fun nextWholeHour(): LocalTime {
        val now = LocalTime.now()
        val nextHour = (now.hour + 1) % 24
        return LocalTime.of(nextHour, 0)
    }

    fun destroy() {
        if (observerRegistered) {
            runCatching { appContext.contentResolver.unregisterContentObserver(contentObserver) }
            observerRegistered = false
        }
        scope.cancel()
    }
}
