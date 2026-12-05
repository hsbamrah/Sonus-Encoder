-keep class com.sonususac.app.nativebridge.SonusNativeEncoder { *; }
-keep class com.sonususac.app.nativebridge.NativeEncodeResult { *; }
-keep interface com.sonususac.app.nativebridge.NativeProgressListener { *; }
-keep class * implements com.sonususac.app.nativebridge.NativeProgressListener { *; }

# Keep MediaInfoLib JNI wrapper classes & enums
-keep class net.mediaarea.mediainfo.lib.** { *; }
-keepclassmembers enum net.mediaarea.mediainfo.lib.MediaInfo$** {
    public static **[] values();
    public static ** valueOf(java.lang.String);
}
