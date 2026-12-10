# Changelog

All notable changes to **Sonus Encoder** for Android are documented in this file.

---

## [v1.1] — 2026-12-09

### Added
- **LAME 4.0 MP3 Encoder**: Upgraded native NDK MP3 engine from LAME 3.100 to **LAME 4.0** (CBR 32–320 kbps, ID3v2 tags, Xing header) for car stereos and legacy players.
- **Redesigned About Dialog**: Organized encoders, decoders, and inspection libraries into clean grouped sections with official release/publish dates (`exhale v1.2.2`, `libopus 1.6.1`, `LAME 4.0`, `MediaInfoLib v26.10`, `ZenLib v0.4.41`, `AndroidX Media3 1.9.0`, `Jellyfin FFmpeg 1.9.0+1`, and `Android MediaCodec`).
- **Exhale eSBR Multichannel Notice**: Added an inline notice under Channel selection explaining that `exhale v1.2.2` cannot encode multichannel audio with eSBR and guiding users to **MPEG-D USAC** for 5.1 encoding.
- **HE-AAC v2 & FLAC Lossless**: Added HE-AAC v2 (SBR + Parametric Stereo) and bit-exact RFC 9639 FLAC lossless encoding.
- **Standalone Lossless Stream Extraction**: Separated bit-for-bit audio stream extraction from target codecs onto video cards with live progress bar and multi-track selector.
- **Animated Save Progress & Smart Re-encode**: Save button now animates live background progress (`Saving…` → `Saved`), and the main action button automatically switches to **Re-encode** whenever settings or tracks change.

### Changed
- **arm64-v8a Only APK**: Streamlined NDK ABI targets and GitHub Actions workflow to build strictly for `arm64-v8a` devices, cutting compile time and APK size.
- **Removed 5.1 Surround from Exhale xHE-AAC**: Restricted xHE-AAC channel selection (both `exhale` eSBR and Android Native) to Mono and Stereo (`Auto (Max Stereo)` clamps multichannel sources cleanly); 5.1 remains available in **USAC**, **HE-AAC v2**, **Opus**, and **FLAC**.
- **Instant Project Cache Cleanup**: Deleting a project from the queue now immediately cancels active work on that item, releases playback handles, and removes all associated output and temporary files from `cacheDir/encoded`.
- **Streamlined Studio UI**: Made the A/B comparison toggle compact with color feedback for Input vs. Output, displayed output file sizes clearly, removed History, Saved Profiles, Trim/Fade, Remux, ALAC, and Terracotta theme clutter.

### Fixed
- **xHE-AAC & USAC Playback Volume**: Disabled Android's MPEG-D DRC loudness attenuation (`LoudnessCodecController = null` and omitting `EXT_LOUDNESS_INFO` in `exhale`) so playback loudness matches desktop players like `mpv`.
- **Truncated Extracted & Video-Encoded Streams**: Fixed two-pass Media3 elementary extraction (`AudioStreamExtractor`) and progress-aware `Media3FfmpegAudioDecoder` rendering so extracted Dolby/DTS/AAC streams and video-sourced encodes never stop early or go silent midway.
- **Raw Dolby Playback Scrubber**: Added byte-proportional `SeekableExtractorWrapper` with timestamp rebasing so extracted `.ac3` / `.eac3` / `.ac4` / `.dts` files scrub reliably.
- **Channel-Reactive Bitrate Chips**: Fixed bitrate preset chips and range labels to dynamically rescale when switching between Mono, Stereo, and 5.1.
- **Faster Large-File Decoding**: Upgraded decoder I/O with 1 MB buffered streams, zero-allocation PCM copy, WAV pass-through, and fixed-point integer downmixing.

---

## [v1.0] — Initial Release
- Initial on-device Android Jetpack Compose audio converter featuring `exhale v1.2.2` (xHE-AAC / USAC), `libopus 1.6.1`, `MediaInfoLib v26.10`, on-device A/B playback, and GitHub Actions APK workflow.
