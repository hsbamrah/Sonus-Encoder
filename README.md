# Sonus Encoder `v1.1` — On-Device Android Audio Studio (`arm64-v8a`)

> **GitHub Description:** Offline Android audio & video-stream encoding studio (`arm64-v8a`) — xHE-AAC, MPEG-D USAC, HE-AAC v2, Opus 1.6.1, LAME 4.0 MP3, FLAC, lossless stream extraction & MediaInfoLib v26.10.

Convert audio files and multi-track video audio streams directly on your Android device — **100% offline**, zero cloud uploads, built with Jetpack Compose Material 3 (Dynamic Color), AndroidX Media3 + FFmpeg software decoders, and native C++17 NDK encoders.

See **[CHANGELOG.md](./CHANGELOG.md)** for full `v1.1` release notes.

---

## Supported Codecs & Features

| Target / Tool | Engine Backend | Channels & Bitrate | Output Container |
| --- | --- | --- | --- |
| **xHE-AAC (eSBR)** | `exhale v1.2.2` or Android 15+ MediaCodec | 1.0 / 2.0 (`18–54k` mono · `36–108k` stereo; `12–400k` native) — *use USAC for 5.1* | `.m4a`, `.mp4` |
| **MPEG-D USAC** | `exhale v1.2.2` (Full-Bandwidth Core) | 1.0 / 2.0 / 5.1 (`24–96k` · `48–192k` · `120–480k`) | `.m4a`, `.mp4` |
| **HE-AAC v2** | Android MediaCodec (`SBR + PS`) | 1.0 / 2.0 / 5.1 (`16–64k` · `24–96k` · `96–256k`) | `.m4a`, `.mp4` |
| **Opus 1.6.1** | Xiph `libopus 1.6.1` (VBR Complexity 10) | 1.0 / 2.0 / 5.1 (`6–510 kbps`) | `.opus`, `.ogg` |
| **MP3 (Legacy)** | Native NDK **LAME 4.0** (CBR + ID3v2 + Xing) | 1.0 / 2.0 (`32–160k` mono · `64–320k` stereo) | `.mp3` |
| **FLAC Lossless** | Android MediaCodec + RFC 9639 Fallback | 1.0 / 2.0 / 5.1 (Bit-exact 16-bit PCM) | `.flac` |
| **Extract Stream** | Two-Pass Lossless Demuxer (Separate from Codecs) | Bit-for-bit copy from MKV, MP4, MOV, TS, M2TS | Original codec (`.eac3`, `.ac3`, `.dts`, `.m4a`, `.flac`, `.opus`, etc.) |

---

## Native Libraries & Release Dates

| Library | Version | Release Date | Role |
| --- | --- | --- | --- |
| **exhale** | `v1.2.2` | Dec 20, 2025 | xHE-AAC (eSBR) & MPEG-D USAC encoder (ISO/IEC 23003-3) |
| **libopus** | `1.6.1` | Jan 14, 2026 | Opus VBR encoder (RFC 6716 / 7845) |
| **LAME** | `4.0` | Jul 11, 2026 | MPEG-1/2 Layer III MP3 encoder |
| **MediaInfoLib** | `v26.10` | Oct 6, 2026 | Container & bitstream metadata inspector |
| **ZenLib** | `v0.4.41` | Apr 5, 2023 | MediaInfo core utility library |
| **AndroidX Media3** | `1.9.0` | Dec 17, 2025 | ExoPlayer playback, demuxers & DRC bypass |
| **Jellyfin FFmpeg Decoder** | `1.9.0+1` | Dec 29, 2025 | Dolby AC-3 / E-AC-3, DTS, TrueHD & FLAC decoding |
| **Android MediaCodec** | System API | Oct 2024 *(Android 15 xHE-AAC)* | HE-AAC v2, FLAC & Android 15+ native xHE-AAC |

---

## Architecture Highlights

- **Fast Large-File Decoding (`OnDeviceAudioDecoder.kt`, `Media3FfmpegAudioDecoder.kt`)**: 1 MB buffered streaming I/O, zero-allocation PCM copy, WAV pass-through, and fixed-point integer downmixing supporting MKV, MP4, Dolby AC-3/E-AC-3/TrueHD, DTS, FLAC, Opus, MP3, and WAV.
- **Reference-Loudness A/B Playback (`ConverterViewModel.kt`)**: Bypasses Android's MPEG-D DRC attenuation (`LoudnessCodecController = null` + `EXT_LOUDNESS_INFO` omitted in `exhale`) so xHE-AAC and USAC play at full desktop-matched loudness, paired with `SeekableExtractorWrapper` for smooth scrubbing on raw extracted Dolby streams.
- **Instant Cache Cleanup (`ConversionRepository.kt`)**: Project-scoped cache files in `cacheDir/encoded/` are purged immediately whenever a project is removed, cancelling any active job and closing playback handles first.
- **arm64-v8a NDK Build (`app/build.gradle.kts`, `CMakeLists.txt`)**: Targets `arm64-v8a` only (NDK 27 / Clang 18 / CMake 3.22.1 / C++17). CMake automatically fetches `opus-1.6.1`, `lame-4.0`, `ZenLib-0.4.41`, and `MediaInfoLib-26.10` at build time so the repository stays lightweight (~305 KB).

---

## How to Build the APK (`v1.1` · `arm64-v8a`)

### Option 1: GitHub Actions (Recommended — Zero Local Setup)
1. Upload or push this folder (`sonus-encoder-v1.1`) to a GitHub repository.
2. Open the **Actions** tab and run **Build Sonus Encoder APK (v1.1 · arm64-v8a)** (or push to `main`/`master`).
3. Download the **`sonus-encoder-v1.1-arm64-debug-apk`** artifact and install the APK on any `arm64-v8a` Android 8.0+ (API 26+) device.

### Option 2: Android Studio (Local)
1. Install **Android Studio** (Ladybug or newer) with **Android SDK 35**, **NDK 27.0.12077973**, and **CMake 3.22.1**.
2. Open this project folder in Android Studio and wait for Gradle Sync to complete.
3. Run **Build → Build Bundle(s) / APK(s) → Build APK(s)** (or `./gradlew assembleDebug`).
4. Locate the APK at `app/build/outputs/apk/debug/app-debug.apk`.
