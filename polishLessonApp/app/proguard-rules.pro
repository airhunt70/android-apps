# Keep rules for the release build (R8 full mode). Room/Compose ship consumer rules, but the
# database and its entities are kept explicitly so the generated `AppDatabase_Impl` lookup and
# Room's reflective schema validation keep working after shrinking.

# Room: the generated database implementation extends RoomDatabase and is loaded by name.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep @androidx.room.Entity class * { *; }

# Enum type converters resolve values by name at runtime (`LearningState.valueOf`).
-keepclassmembers enum * {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}

# Compose runtime keeps its inline/reflectively-touched members via its own consumer rules; silence
# the optional tooling/paging references that are not on the runtime classpath.
-dontwarn androidx.room.paging.**
-dontwarn androidx.compose.ui.tooling.**
