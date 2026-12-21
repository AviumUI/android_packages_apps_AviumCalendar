# Keep broadcast receivers and application entry points
-keep class org.avium.calendar.AviumCalendarApp { *; }
-keep class org.avium.calendar.CalendarActivity { *; }
-keep class org.avium.calendar.receiver.** { *; }

# Keep Kotlin coroutines & Compose runtime classes used reflectively
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
