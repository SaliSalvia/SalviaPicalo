# Preserve line numbers for readable crash reports
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod
-keepattributes *Annotation*,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations

# Room entities and database classes
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class * { *; }
-dontwarn androidx.room.paging.**

# OkHttp / Okio
-dontwarn okhttp3.**
-dontwarn okio.**
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase

# SalviaPicalo domain models, provider adapters, and app entry points
-keep class com.salviapicalo.core.model.** { *; }
-keep class com.salviapicalo.providers.** { *; }
-keep class com.salviapicalo.app.SalviaPicaloApp { *; }
-keep class com.salviapicalo.core.security.** { *; }
