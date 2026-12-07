# Feature keep rules come from :core's consumer-rules.pro. Add app-only rules here.
# MuPDF's Java classes are called from its native code.
-keep class com.artifex.mupdf.fitz.** { *; }
# WebView pages (Markdown, the Friends panel) call these methods by name.
-keepclassmembers class * {
    @android.webkit.JavascriptInterface <methods>;
}
-keepattributes JavascriptInterface
# The Onyx pen and screen SDK is reached by reflection (EpdController) and from its own native code.
-keep class com.onyx.** { *; }
-dontwarn com.onyx.**
# The Onyx SDK's own dependencies: optional fastjson 1 bridge and Joda annotations, never used here.
-dontwarn com.alibaba.fastjson.**
-dontwarn org.joda.convert.**
# fastjson2 (used by the Onyx SDK) reads the SDK's classes by reflection.
-keep class com.alibaba.fastjson2.** { *; }
