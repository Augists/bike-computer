# Room
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# Keep entity field names for Room schema
-keepclassmembers class com.augists.bikecomputer.core.data.** { *; }
