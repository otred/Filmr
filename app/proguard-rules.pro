-keepattributes *Annotation*
-keepclassmembers class * {
    @kotlinx.serialization.SerialName <fields>;
}
-dontwarn org.mozilla.javascript.**
-keep class com.filmr.tv.domain.model.** { *; }
-keep class com.filmr.tv.core.plugin.** { *; }
