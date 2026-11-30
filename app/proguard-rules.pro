# ──────────────────────────────────────────────────────────────────────────────
# Kotlin
# ──────────────────────────────────────────────────────────────────────────────
-keepattributes *Annotation*, InnerClasses, EnclosingMethod, Signature
-keepattributes SourceFile, LineNumberTable   # readable crash stack traces
-renamesourcefileattribute SourceFile

# ──────────────────────────────────────────────────────────────────────────────
# kotlinx.coroutines
# ──────────────────────────────────────────────────────────────────────────────
-keepnames class kotlinx.coroutines.internal.MainDispatcherFactory {}
-keepnames class kotlinx.coroutines.CoroutineExceptionHandler {}
-keepclassmembernames class kotlinx.** { volatile <fields>; }
-dontwarn kotlinx.coroutines.**

# ──────────────────────────────────────────────────────────────────────────────
# kotlinx.serialization  (keep @Serializable classes and generated $serializer)
# ──────────────────────────────────────────────────────────────────────────────
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}

-keep,includedescriptorclasses class io.screenly.labs.anthias.**$$serializer { *; }
-keepclassmembers @kotlinx.serialization.Serializable class io.screenly.labs.anthias.** {
    *** Companion;
    static ** INSTANCE;
    static ** Companion;
}
-keepclasseswithmembers class io.screenly.labs.anthias.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# ──────────────────────────────────────────────────────────────────────────────
# Room  (entities, DAOs, and generated _Impl classes must survive shrinking)
# ──────────────────────────────────────────────────────────────────────────────
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-keep class * extends androidx.room.RoomDatabase$Callback { *; }
-keepclassmembers class * extends androidx.room.RoomDatabase {
    ** INSTANCE;
}

# ──────────────────────────────────────────────────────────────────────────────
# Ktor (CIO engine + plugins use reflection and SPI discovery)
# ──────────────────────────────────────────────────────────────────────────────
-keep class io.ktor.** { *; }
-keepclassmembers class io.ktor.** { *; }
-dontwarn io.ktor.**
-dontwarn kotlinx.io.**

# ──────────────────────────────────────────────────────────────────────────────
# SLF4J / Logback (pulled in by Ktor call-logging)
# ──────────────────────────────────────────────────────────────────────────────
-dontwarn org.slf4j.**
-dontwarn ch.qos.logback.**

# ──────────────────────────────────────────────────────────────────────────────
# Coil 3
# ──────────────────────────────────────────────────────────────────────────────
-dontwarn coil.**

# ──────────────────────────────────────────────────────────────────────────────
# Media3 / ExoPlayer
# ──────────────────────────────────────────────────────────────────────────────
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# ──────────────────────────────────────────────────────────────────────────────
# Android framework entry points (Activity, Service, BroadcastReceiver, etc.)
# are already kept by the default rules; nothing extra needed here.
# ──────────────────────────────────────────────────────────────────────────────
