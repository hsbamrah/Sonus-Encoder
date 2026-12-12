# Changelog

All notable changes to **Sonus Encoder** for Android are documented in this file.

---

## [v1.5] — 2026-12-10

### Added — 5-Tab Navigation, Merged Encode Studio, Atom Inspector & Single-File Workflow
- **5 Bottom Navigation Pages (`Encode` · `Output` · `Extract` · `Compare` · `Settings`)**: Expanded the navigation shell (`NavigationBar` on phones, `NavigationRail` on tablets `>= 600dp`) with a dedicated **Output** destination so encoded and extracted results stay neatly separated from encoding controls.
- **Merged Media + Format Encode Page & Encoding Done Popup**: Combined file selection, working input audio preview, track picker, and full codec/bitrate/channel/sample-rate/container controls on a single streamlined **Encode** screen. When encoding finishes, an expressive **Encoding Done** modal pops up with compression metrics, **Open Output**, **Compare A/B**, and **Re-encode** (which jumps straight back into Format settings).
- **Single-File Workspace Mode**: Selecting or sharing a new file cleanly replaces the active project and immediately purges previous cached outputs to keep the workspace fast, focused, and clutter-free.
- **Full Atom & Bitstream Inspector Alongside MediaInfo**: Ported the full streaming binary container Atom Inspector (`ftyp`, `moov`, `mvhd`, `trak`, `stsd`, `mp4a`, `esds` AOT 42 verification, `dOps`, `ludt`, `mdat`, RFC 7845 `OpusHead`/`OpusTags`/`OggEOS`, `fLaC`/`STREAMINFO`, Dolby `AC-3`/`E-AC-3`, `ID3v2`/MPEG, and Matroska EBML) directly into the unified **MediaInfo | Atom Inspector** screen with zero-OOM `FileChannel` scanning.
- **Native Android Back Gestures**: Wired `BackHandler` and Android 15–17 `PredictiveBackHandler` across sheets, the Encoding Done popup, the unified Inspector, and tab back-stack history (`Output`/`Extract`/`Compare`/`Settings` → `Encode`).

### Fixed & Accelerated
- **Input Playback Fixed**: Registered 1-channel and 2-channel identity matrices (`ChannelMixingMatrix`) alongside multi-channel downmix matrices on `ChannelMixingAudioProcessor` (resolving `UnhandledAudioFormatException` on mono/stereo inputs), disabled video renderers on audio-only `ExoPlayer` playback of 4K/HDR MKV/MP4 containers, and added a `content://` `MediaPlayer` safety fallback.
- **Fixed Extracted Output Playback Seconds Racing**: Replaced `+1 µs` timestamp bumps on laced Matroska audio packets with exact nominal codec frame durations (`1024 / sampleRate` for AAC, `20 ms` for Opus) during lossless remuxing so extracted tracks play and scrub at true `1.0×` clock speed.
- **Ultra-Fast Lossless Audio Extraction**: Extended the native C++ `MediaExtractor` fast path to direct raw elementary stream copying (`AC-3`, `E-AC-3`, `Atmos JOC`, `FLAC`, `MP3`, `DTS`) with `1 MB` `BufferedOutputStream` (skipping 100% of video gigabytes on MP4/MOV), optimized `BufferedFdDataSource` to single-syscall `256 KB` reads, throttled UI progress updates, and removed the redundant 40-seek post-extraction waveform scan.

---

## [v1.4] — 2026-12-10

### Added — 4-Tab Dedicated Navigation, Guided 3-Step Flow & Soft Expressive M3E
- **4-Tab Bottom Navigation (`Encode` · `Extract` · `Compare` · `Settings`)**: Reorganized the app into four single-purpose destinations (`NavigationBar` on phones, `NavigationRail` on tablets `>= 600dp`) so encoding, lossless video extraction, and A/B comparison each have their own clean space.
- **Guided 3-Step Encode Workflow (`1. Media` → `2. Format` → `3. Encode`)**: Replaced separate Queue/Studio tab switching with a smooth step-by-step flow featuring a pill progress strip, clean grouped media cards, clutter-free format controls, and an expressive results summary that links directly into A/B Compare.
- **Dedicated Extract Tab**: Focused lossless video-audio demuxer for MKV, MP4, MOV, TS, and M2TS files with inline multi-track selection, bit-for-bit extraction, fixed Dolby wavy scrubbing, and Save/Share/A/B controls.
- **Dedicated Compare A/B Deck**: Full-screen listening view with a soft palette-tinted hero surface that shifts cleanly between **A · Original** (`secondaryContainer`) and **B · Output** (`primaryContainer`), instant zero-gap A/B toggle, wavy scrubber, before/after spec comparison, and one-tap Save/Share/MediaInfo.
- **Soft Expressive M3E Visual Language**: Uses variable-corner grouped cards (`24dp` outer / `8dp` inner), soft tonal surfaces, crisp unboxed inline metadata, and smooth spring transitions without extra badges or visual clutter.

---

## [v1.3] — 2026-12-10

### Added — Clean Material 3 Expressive Redesign & Navigation
- **Bottom Navigation Bar (`Queue` · `Studio` · `Settings`)**: Rebuilt the entire Compose UI from scratch with a clean, uncluttered Material 3 Expressive `NavigationBar` on phones and `NavigationRail` on tablets (`>= 600dp`), keeping Queue, Encoding Studio, and Settings cleanly separated.
- **Unified Settings Hub (Appearance, Changelog & About)**: Moved **About** (with codec & library release dates), **Changelog** (expandable `v1.3`–`v1.0` history), and live **Theming Options** (Light/Dark/System mode, Android 12+ Dynamic Color toggle, and 4 expressive color palettes: *Ocean Teal*, *Studio Indigo*, *Forest Sage*, *Amber Copper*) into the dedicated Settings tab, persisted across launches.

### Fixed
- **Seamless Zero-Gap A/B Playback**: Replaced single-player reload switching with dual lockstep-synchronized `ExoPlayer` instances (`inputExoPlayer` + `outputExoPlayer`) that swap volume (`1f / 0f`) instantaneously in under 1 ms at the exact same timestamp, with automatic drift correction.
- **Dolby AC-3 / E-AC-3 Scrubbing Fix**: Added native AC-3 & E-AC-3 (including Atmos dependent substreams) syncframe parsing to compute exact duration and frame-aligned byte seek offsets, and fixed `SeekableExtractorWrapper` timestamp rebasing after every seek so scrubbing never jumps back to `0:00`.
- **USAC 5.1 Surround Playback Fix**: Prioritized `c2.android.xaac` / `c2.android.aac` software decoders, configured `MediaFormat.KEY_AAC_MAX_OUTPUT_CHANNEL_COUNT = 2`, attached an ITU-R BS.775 `ChannelMixingAudioProcessor` (`5→2`, `6→2`, `8→2`) on `DefaultAudioSink`, and added automatic multi-tier FFmpeg fallback so 5.1 MPEG-D USAC outputs play reliably on all Android devices.

### Removed & Streamlined
- **Removed Queue Swipe Gestures**: Removed Swipe-to-Encode and Swipe-to-Delete gestures in favor of explicit, clutter-free action controls.
- **Cleaner Encoding Studio**: Removed codec specialty tags (`Ultra-Low`, `Archival`, `Compact`, `Universal`, `Legacy`, `Lossless`), removed pre-encode estimated output size cards, removed the manual bitrate text input box (retaining the interactive bitrate slider and preset chips), and removed Loudness Normalization and Trim Leading/Trailing Silence DSP controls.
- **Sample Rate Cleanup**: Kept `24 kHz` and `32 kHz` excluded from AAC (`xHE-AAC`, `HE-AAC v2`) and `MPEG-D USAC` encoders, and kept `5.1` excluded from `exhale v1.2.2` with the inline USAC 5.1 note.

---

## [v1.2] — 2026-12-10

### Added — Material 3 Expressive & Android 17 Overhaul (28 Features)
- **Material 3 Expressive Theme & Dual Spring Physics**: Upgraded to Jetpack Compose BOM `2025.12.00` (`material3:1.4.0`), `MaterialExpressiveTheme(motionScheme = MotionScheme.expressive())`, bouncy Spatial springs vs. critically damped Effects springs, and tabular numerals (`tnum`) across all timers, bitrates, and percentages.
- **Material 3 Expressive Wavy Scrubbing Bars**: Replaced vertical waveform bar charts with animated sinusoidal M3 Expressive wavy scrubbers (`ExpressiveWavyScrubber`) that animate while playing, flatten smoothly when paused, feature an expanding pill thumb, floating `A · IN / B · OUT · MM:SS` drag tooltips, haptic ticks, and a compact sliding tactile `A / B` toggle with `secondary` vs `primary` color wash.
- **Real Organic Shape Morphing (`androidx.graphics.shapes:1.1.0`)**: Added `ExpressiveMorphBadge` (Squircle ↔ SoftBurst ↔ Clover4 ↔ Circle) and continuous multi-polygon `ExpressivePolygonLoadingIndicator`.
- **Two-Segment Pipeline Progress & Live Speed/ETA**: Added `ExpressiveTwoSegmentWavyProgress` (Decode → Encode) with live speed multiplier & ETA readout (`4.8× · 6s left`).
- **Android 16 / 17 Live Updates**: Upgraded `EncodingForegroundService` with `Notification.ProgressStyle`, `setRequestPromotedOngoing(true)`, `POST_PROMOTED_NOTIFICATIONS`, and status-bar progress chip support on Android 16/17 (with clean `NotificationCompat` fallback on Android 8–15).
- **Floating Toolbar + Detached Vibrant Split FAB**: Replaced the docked bar with a frosted translucent floating toolbar (`Add`, `Studio`) paired with a detached Split FAB (`Encode` / `Re-encode` + rotating chevron batch menu for *Encode All Ready*, *Re-encode Modified*, and *Extract All Video Audio*) plus scroll-aware tucking and scrimless bottom edge fade (`ExpressiveBottomEdgeFade`).
- **Connected Button Groups & Queue Split Buttons**: Added spring-expanding `ExpressiveConnectedButtonGroup` for Engine, Channels, Sample Rate, Container, Loudness, and MediaInfo modes, plus `ExpressiveSplitActionButton` on queue cards.
- **Interactive Encoding Studio**: Added 2-column Codec Specialty Cards, Interactive Bitrate Spectrum `Slider` with magnetic preset chips, live Quality Tier badges, and real-time **Estimated Output Size Preview**.
- **Adaptive Two-Pane Layout & Drag-and-Drop**: Added `BoxWithConstraints` `>= 720.dp` two-pane layout (Queue + always-live Studio / MediaInfo right pane) for tablets, foldables, and Android 17 Desktop Mode, plus native `dragAndDropTarget` media import with glow drop-zone overlay.
- **True Predictive Back Gesture (`PredictiveBackHandler`)**: MediaInfo Inspector now scales, slides, and rounds its corners in real time during Android 15–17 edge swipe-back gestures.
- **Dual-Direction Queue Swipe Gestures & Grouped Variable-Corner Cards**: Swipe right on any card to quick Encode/Save (`primaryContainer`), swipe left to Delete & Purge Cache (`errorContainer`), styled with `24.dp` outer / `8.dp` inner grouped card corners and hero `-XX%` compression delta callouts.
- **Album-Art Palette Tinting & Bottom-Sheet Tag Editor**: Integrated `androidx.palette:palette-ktx:1.1.0` to tint expanded cards from embedded cover art, and converted **About (`v1.2`)** and **Metadata Tag Editor** (with live cover art thumbnail preview & image picker) into ergonomic `ModalBottomSheet`s.
- **Upgraded MediaInfo Inspector**: Added a 4-tile Quick-Spec Summary Strip (*Codec*, *Bitrate*, *Audio Spec*, *Length & Size*), sticky section filter chips, live inline search bar, grouped variable-corner rows, and tap-any-row copy with check-mark morph.
- **Rich Android 14–17 Haptics & Animated Empty State**: Added `SonusHaptics` (`SEGMENT_FREQUENT_TICK`, `TOGGLE_ON`/`OFF`, `CONFIRM`, `REJECT`) and a breathing morphing empty state with dual actions (*Pick Media* & *Inspect File*).
- **Automated GitHub Releases CI**: Updated `.github/workflows/build-apk.yml` to automatically publish tagged **GitHub Releases** (`v1.2`) with `sonus-encoder-v1.2-arm64.apk`, SHA-256 checksum, and release notes extracted straight from `CHANGELOG.md`.

### Changed
- **Removed Waveform Bar Charts**: Replaced all vertical waveform bar visualizations with M3 Expressive wavy scrubbing bars for cleaner readability and smoother 120fps touch scrubbing.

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
