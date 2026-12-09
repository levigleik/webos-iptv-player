# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses, Signature
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.lennylxx.iptv.tv.**$$serializer { *; }
-keepclassmembers class com.lennylxx.iptv.tv.** {
    *** Companion;
}
-keepclasseswithmembers class com.lennylxx.iptv.tv.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Media3 / ExoPlayer / MediaSession
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Room & SQLite
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Hilt / WorkManager
-keep class * extends androidx.work.ListenableWorker { *; }
-keep class * extends androidx.work.WorkerParameters { *; }
-keep class com.lennylxx.iptv.tv.CatalogRefreshWorker { *; }
-keep class com.lennylxx.iptv.tv.ReminderBootReceiver { *; }

# Ktor CIO embedded LAN setup server & Coroutines
-keep class io.ktor.** { *; }
-dontwarn io.ktor.**
-dontwarn kotlinx.atomicfu.**
-dontwarn org.slf4j.**
-dontwarn java.lang.instrument.**
-dontwarn java.lang.management.**

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-dontwarn javax.annotation.**
-dontwarn org.conscrypt.**
-dontwarn org.openjsse.**
-dontwarn org.bouncycastle.**

# ZXing QR generator
-keep class com.google.zxing.** { *; }

# Android TV Provider (Watch Next)
-keep class androidx.tvprovider.** { *; }
