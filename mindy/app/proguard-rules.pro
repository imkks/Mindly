# Mindy ProGuard / R8 rules
# Add keep rules here before enabling isMinifyEnabled = true in release builds.

# Room entities & DAOs
-keepclassmembers class * extends androidx.room.RoomDatabase {
    void <init>();
}
-keep @androidx.room.Entity class * { *; }

# Keep Kotlin metadata for reflection/DI tools
-keepattributes RuntimeVisibleAnnotations, RuntimeVisibleParameterAnnotations, Signature, InnerClasses, EnclosingMethod
