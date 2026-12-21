# Keep broadcast receivers, ViewModels, and application entry points
-keep class org.avium.calendar.AviumCalendarApp { *; }
-keep class org.avium.calendar.CalendarActivity { *; }
-keep class org.avium.calendar.CalendarController { *; }
-keep class org.avium.calendar.receiver.** { *; }

# Keep Kotlin coroutines ServiceLoader & Compose runtime classes used reflectively
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keep class * implements kotlinx.coroutines.internal.MainDispatcherFactory { *; }
-keep class kotlinx.coroutines.android.AndroidDispatcherFactory { *; }
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keep class * implements kotlinx.coroutines.CoroutineExceptionHandler { *; }

# Keep ViewModel constructors instantiated reflectively by ViewModelProvider
-keepclassmembers class * extends androidx.lifecycle.AndroidViewModel {
    public <init>(android.app.Application);
}
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    public <init>();
}
