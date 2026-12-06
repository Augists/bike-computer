# ── Room ────────────────────────────────────────────────────────────────
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**
-keepclassmembers class com.augists.bikecomputer.core.data.** { *; }

# ── MapLibre Native Android (JNI 回调与底层原生桥接类必须保留) ───────────
-keep class org.maplibre.** { *; }
-keep interface org.maplibre.** { *; }
-dontwarn org.maplibre.**
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# ── Kotlin Coroutines & DataStore ───────────────────────────────────────
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembers class kotlinx.coroutines.** {
    volatile <fields>;
}
-dontwarn kotlinx.coroutines.**

# ── AndroidX FileProvider & 四大组件安全保留 ────────────────────────────
-keep class androidx.core.content.FileProvider { *; }
-keep class com.augists.bikecomputer.BikeComputerApp { *; }
-keep class com.augists.bikecomputer.MainActivity { *; }
-keep class com.augists.bikecomputer.service.RecordingService { *; }
