# Sonus Encoder — On-Device xHE-AAC, USAC and Opus Android Audio Converter

Convert MP3, FLAC, WAV, OGG, Opus, and M4A audio directly on your Android phone into genuine **ISO/IEC 23003-3 xHE-AAC v3 (eSBR)**, **MPEG-D USAC**, and **Opus 1.6.1 (RFC 6716 / RFC 7845)** files — 100% offline, with zero cloud uploads.

## Architecture

- **On-Device Decoding & Resampling (`OnDeviceAudioDecoder.kt`)**: Uses Android's built-in `MediaExtractor` and `MediaCodec` to decode MP3, FLAC, OGG, Opus, AAC, and WAV into 16-bit PCM WAV, with linear resampling (`24 / 32 / 44.1 / 48 kHz`) and channel remixing (`Mono / Stereo / 5.1`).
- **Native C++11 NDK Encoders (`app/src/main/cpp/`)**:
  - Bundles official **`exhale` v1.2.2** for ISO/IEC 23003-3 xHE-AAC v3 (eSBR) and full-bandwidth MPEG-D USAC (`.m4a` / `.mp4`).
  - Bundles official **Xiph `libopus` 1.6.1** + RFC 7845 Ogg Opus muxer (`opus_bridge.cpp`) for Opus 1.6.1 VBR complexity 10 encoding (`6–510 kbps`, Mono / Stereo / 5.1 surround, `.opus` / `.ogg`).
  - Compiled natively via CMake into `libsonus_exhale.so` (`arm64-v8a`, `armeabi-v7a`, `x86_64`).
- **Bitstream Inspector (`Mp4AtomInspector.kt`)**: Parses both ISO BMFF (`mp4a.40.42` / Audio Object Type 42) and RFC 7845 Ogg Opus (`OpusHead` + `OpusTags` `libopus 1.6.1`) headers on-device alongside measured LUFS loudness, peak dBFS, and actual average bitrate.
- **Material 3 Expressive Compose UI (`SonusTheme.kt`, `ConverterScreen.kt`)**: Supports Android 12+ Dynamic Color alongside custom Material 3 Expressive light/dark tonal palettes, expressive typography, spring-morphing connected button groups and selection tiles, a floating pill action toolbar, swipe-to-dismiss status banner, on-device A/B playback for both input and encoded output audio, an About dialog displaying native xHE-AAC v3, USAC, and Opus encoder versions, animated wavy linear progress bars for both **Decoding (0–100%)** and **Native C++ Encoding (0–100%)**, spring-expandable Bitrate Guide with bitrate explanations, and full Android 15+ edge-to-edge safe insets (`statusBarsPadding()` + `navigationBarsPadding()`).

## How to Build the APK

### Option 1: Android Studio (Local)
1. Install **Android Studio** (Ladybug or newer) with **Android SDK 35**, **NDK**, and **CMake 3.22.1** (via *SDK Manager -> SDK Tools*).
2. Open this folder (`SonusUSAC-Android`) in Android Studio and wait for Gradle Sync to finish.
3. Click **Build -> Build Bundle(s) / APK(s) -> Build APK(s)**.
4. Find the generated APK at `app/build/outputs/apk/debug/app-debug.apk` and install it on your Android 8.0+ (API 26+) device.

### Option 2: GitHub Actions (No Local Android Studio Required)
1. Push this folder to a GitHub repository.
2. Open the **Actions** tab and run **Build Android APK**.
3. Download the `sonus-usac-debug-apk` artifact directly from the workflow run.
