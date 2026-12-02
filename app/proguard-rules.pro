# ==============================================================================
# Knyhochyt (ua.knyhochyt.reader) R8 / ProGuard Rules
# ==============================================================================

# Keep Room database, DAOs, Entities, TypeConverters, and Enums
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class ua.knyhochyt.reader.data.local.** { *; }
-dontwarn androidx.room.paging.**

# Keep ViewModel constructors and Factories
-keepclassmembers class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}

# Keep Kotlin Metadata & Enums used with Room / Compose state
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Keep XML / SAX parser handlers & Backup models/codec
-keep class * extends org.xml.sax.helpers.DefaultHandler { *; }
-keep class ua.knyhochyt.reader.data.parser.** { *; }
-keep class ua.knyhochyt.reader.data.content.** { *; }
-keep class ua.knyhochyt.reader.data.backup.** { *; }

# Keep Coil image loader classes
-keep class coil.** { *; }
-dontwarn coil.**

# Suppress harmless warnings from optional coroutines/reflect annotations
-dontwarn kotlin.reflect.**
-dontwarn kotlinx.coroutines.**
-dontwarn org.codehaus.mojo.animal_sniffer.**
