# R8 / ProGuard rules for RedNote Notify Evo.

# Preserve stack trace line numbers without leaking developer source file paths.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# Enums persisted by name or saved via Serializable (rememberSaveable) across upgrades.
-keep enum com.huimaotech.rednotenotifyevo.** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
    <fields>;
}

# Room databases and generated implementations.
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-keep @androidx.room.Dao interface *

# ViewModels instantiated reflectively by androidx.lifecycle.viewmodel.
-keep class * extends androidx.lifecycle.ViewModel {
    <init>(...);
}
-keep class * extends androidx.lifecycle.AndroidViewModel {
    <init>(...);
}
