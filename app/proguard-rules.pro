-keep class com.sonususac.app.nativebridge.SonusNativeEncoder { *; }
-keep class com.sonususac.app.nativebridge.NativeEncodeResult { *; }
-keep interface com.sonususac.app.nativebridge.NativeProgressListener { *; }
-keep class * implements com.sonususac.app.nativebridge.NativeProgressListener { *; }

# Keep Media3 FFmpeg software decoder classes (loaded dynamically by DefaultRenderersFactory)
-keep class androidx.media3.decoder.ffmpeg.** { *; }
