# Sonus Encoder `v1.5` — On-Device Android Audio Studio (`arm64-v8a`)

> **GitHub Description:** Soft Expressive Material 3 offline Android audio & video-stream studio (`arm64-v8a`) — 5-tab navigation (`Encode`, `Output`, `Extract`, `Compare`, `Settings`), merged Media + Format studio with Encoding Done Re-encode popup, single-file mode, built-in ISO BMFF/Ogg/FLAC/Dolby/MKV Atom Inspector + MediaInfoLib v26.10, native Android back gestures, fixed Input playback, ultra-fast lossless extraction, xHE-AAC, MPEG-D USAC, HE-AAC v2, Opus 1.6.1, LAME 4.0 MP3 & FLAC.

Convert audio files and multi-track video audio streams directly on your Android device — **100% offline**, zero cloud uploads, built with a **Soft Expressive Material 3 (`material3:1.4.0`)** 5-tab layout, merged single-file Encode workspace, Android 16/17 **Live Updates**, **Predictive Back**, **AndroidX Media3 1.9.0 + FFmpeg** software decoders, and native C++17 NDK encoders.

See **[CHANGELOG.md](./CHANGELOG.md)** for full `v1.5` release notes.

---

## What's New in `v1.5`

- **5-Tab Bottom Navigation (`Encode` · `Output` · `Extract` · `Compare` · `Settings`)**: Clean single-purpose destinations (`NavigationBar` on phones, `NavigationRail` on tablets `>= 600dp`).
- **Merged Media + Format Encode Screen & Encoding Done Popup**: Pick your file, preview Input audio, pick the audio track, and configure codec/bitrate/channels/rate/container all on one screen. When finished, an **Encoding Done** sheet pops up with a **Re-encode** button that jumps straight back into Format settings.
- **Single-File Workspace Mode**: Keeps one active file at a time and immediately purges previous cached output when replacing or removing files.
- **Built-in Atom Inspector + MediaInfo**: Unified tabbed inspector (`MediaInfo` | `Atom Inspector`) with zero-OOM `FileChannel` box hierarchy scanning (`ftyp`, `moov`, `esds` AOT 42, `dOps`, `ludt`, `OpusHead`, `fLaC`, `AC-3`/`E-AC-3`, `ID3v2`, Matroska EBML).
- **Native Android Back Gestures**: Full `BackHandler` + `PredictiveBackHandler` support across sheets, Encoding Done modal, Inspector, and tab back history.
- **Fixed Input Playback & Ultra-Fast Accurate Extraction**: Fixed mono/stereo `ChannelMixingAudioProcessor` identity matrices and audio-only MKV/MP4 playback, eliminated laced-PTS fast-running seconds on extracted tracks, and accelerated lossless extraction via native C++ `MediaExtractor` + `1 MB` buffered writes.

---

## Supported Codecs & Features

| Target / Tool | Engine Backend | Channels & Bitrate | Output Container |
| --- | --- | --- | --- |
| **xHE-AAC (eSBR)** | `exhale v1.2.2` or Android 15+ MediaCodec | 1.0 / 2.0 (`18–54k` mono · `36–108k` stereo; `12–400k` native) — *use USAC for 5.1* | `.m4a`, `.mp4` |
| **MPEG-D USAC** | `exhale v1.2.2` (Full-Bandwidth Core) | 1.0 / 2.0 / 5.1 (`24–96k` · `48–192k` · `120–480k`) | `.m4a`, `.mp4` |
| **HE-AAC v2** | Android MediaCodec (`SBR + PS`) | 1.0 / 2.0 / 5.1 (`16–64k` · `24–96k` · `96–256k`) | `.m4a`, `.mp4` |
| **Opus 1.6.1** | Xiph `libopus 1.6.1` (VBR Complexity 10) | 1.0 / 2.0 / 5.1 (`6–510 kbps`) | `.opus`, `.ogg` |
| **MP3** | Native NDK **LAME 4.0** (CBR + ID3v2 + Xing) | 1.0 / 2.0 (`32–160k` mono · `64–320k` stereo) | `.mp3` |
| **FLAC** | Android MediaCodec + RFC 9639 Fallback | 1.0 / 2.0 / 5.1 (Bit-exact 16-bit PCM) | `.flac` |
| **Extract Tab** | Native C++ `MediaExtractor` + Media3 Fallback | Ultra-fast bit-for-bit copy from MKV, MP4, MOV, TS, M2TS | Original codec (`.eac3`, `.ac3`, `.dts`, `.m4a`, `.flac`, `.opus`, etc.) |

---

## Native Libraries & Release Dates

| Library | Version | Release Date | Role |
| --- | --- | --- | --- |
| **exhale** | `v1.2.2` | Dec 20, 2025 | xHE-AAC (eSBR) & MPEG-D USAC encoder (ISO/IEC 23003-3) |
| **libopus** | `1.6.1` | Jan 14, 2026 | Opus VBR encoder (RFC 6716 / 7845) |
| **LAME** | `4.0` | Jul 11, 2026 | MPEG-1/2 Layer III MP3 encoder |
| **MediaInfoLib** | `v26.10` | Oct 6, 2026 | Container & bitstream metadata inspector |
| **ZenLib** | `v0.4.41` | Apr 5, 2023 | MediaInfo core utility library |
| **AndroidX Media3** | `1.9.0` | Dec 17, 2025 | Dual-player seamless A/B, Dolby seeking & USAC 5.1 downmix |
| **Jellyfin FFmpeg Decoder** | `1.9.0+1` | Dec 29, 2025 | Dolby AC-3 / E-AC-3, DTS, TrueHD & FLAC decoding |
| **Android MediaCodec** | System API | Oct 2024 *(Android 15 xHE-AAC)* | HE-AAC v2, FLAC & Android 15+ native xHE-AAC |

---

## How to Build & Publish Releases (`v1.5` · `arm64-v8a`)

### Option 1: GitHub Actions + Automatic GitHub Releases (Recommended)
1. Upload or push this folder (`sonus-encoder-v1.5`) to a GitHub repository.
2. Push to `main`/`master` or run **Build & Release Sonus Encoder APK (arm64-v8a)** from the **Actions** tab.
3. GitHub Actions automatically compiles `arm64-v8a`, uploads the Actions artifact, and creates/updates the **`v1.5` GitHub Release** with `sonus-encoder-v1.5-arm64.apk`, `sonus-encoder-v1.5-arm64.apk.sha256`, and changelog notes from `CHANGELOG.md`.

### Option 2: Android Studio (Local)
1. Install **Android Studio** (Ladybug or newer) with **Android SDK 35**, **NDK 27.0.12077973**, and **CMake 3.22.1**.
2. Open this project folder in Android Studio and wait for Gradle Sync to complete.
3. Run **Build → Build Bundle(s) / APK(s) → Build APK(s)** (or `./gradlew assembleDebug`).
4. Locate the APK at `app/build/outputs/apk/debug/app-debug.apk`.
