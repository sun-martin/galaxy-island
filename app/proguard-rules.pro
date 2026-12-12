# Services and receivers are referenced from the manifest and kept by AAPT rules.
-keep class com.galaxyisland.service.** { *; }
-dontwarn org.jetbrains.annotations.**
-keep class org.osmdroid.** { *; }
-dontwarn org.osmdroid.**
