# ShizukuSetup calls Shizuku.newProcess by reflection.
-keepclassmembers class rikka.shizuku.Shizuku {
    private static *** newProcess(...);
}
