package com.sonususac.app.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.AudioAttributes as AndroidAudioAttributes
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.Handler
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.ChannelMixingAudioProcessor
import androidx.media3.common.audio.ChannelMixingMatrix
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.MediaCodecAudioRenderer
import androidx.media3.exoplayer.mediacodec.LoudnessCodecController
import androidx.media3.exoplayer.mediacodec.MediaCodecAdapter
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput
import androidx.palette.graphics.Palette
import com.sonususac.app.audio.AdvancedCodecOptions
import com.sonususac.app.audio.AndroidXheAacCapability
import com.sonususac.app.audio.AtomInspectionReport
import com.sonususac.app.audio.AudioDspProcessor
import com.sonususac.app.audio.AudioMetadataTags
import com.sonususac.app.audio.AudioTrackInfo
import com.sonususac.app.audio.ChannelOption
import com.sonususac.app.audio.ContainerFormat
import com.sonususac.app.audio.ConversionOutput
import com.sonususac.app.audio.ConversionPhase
import com.sonususac.app.audio.ConversionRepository
import com.sonususac.app.audio.EncodingCatalog
import com.sonususac.app.audio.EncodingForegroundService
import com.sonususac.app.audio.EncodingServiceBridge
import com.sonususac.app.audio.EncodingSettings
import com.sonususac.app.audio.ItemProcessingOptions
import com.sonususac.app.audio.MediaInfoInspector
import com.sonususac.app.audio.MediaInfoReport
import com.sonususac.app.audio.NativeAndroidXheAacEncoder
import com.sonususac.app.audio.OpusApplication
import com.sonususac.app.audio.OpusFrameDuration
import com.sonususac.app.audio.SampleRateOption
import com.sonususac.app.audio.TargetFormat
import com.sonususac.app.audio.XheAacEngine
import com.sonususac.app.nativebridge.SonusNativeEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

enum class JobStatus {
    READY,
    PROCESSING,
    COMPLETED,
    ERROR
}

@Immutable
data class AudioQueueItem(
    val id: String,
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val isVideo: Boolean = false,
    val audioTracks: List<AudioTrackInfo> = emptyList(),
    val processingOptions: ItemProcessingOptions = ItemProcessingOptions(),
    val metadataTags: AudioMetadataTags = AudioMetadataTags(),
    val waveformPeaks: List<Float> = emptyList(),
    val artAccentColorArgb: Int? = null,
    val coverArtRevision: Int = 0,
    val isExpanded: Boolean = false,
    val inputDurationMs: Long = 0L,
    val outputDurationMs: Long = 0L,
    val inputFrameAlignBytes: Int = 0,
    val outputFrameAlignBytes: Int = 0,
    val inputPositionMs: Long = 0L,
    val outputPositionMs: Long = 0L,
    val status: JobStatus = JobStatus.READY,
    val phase: ConversionPhase = ConversionPhase.IDLE,
    val stageLabel: String = "Ready",
    val speedLabel: String? = null,
    val activeFormatLabel: String? = null,
    val isExtractingTask: Boolean = false,
    val decodePercent: Int = 0,
    val encodePercent: Int = 0,
    val verifyPercent: Int = 0,
    val output: ConversionOutput? = null,
    val encodedSettings: EncodingSettings? = null,
    val encodedTrackOrder: Int? = null,
    val saveProgressPercent: Int? = null,
    val savedLocation: String? = null,
    val savedUri: Uri? = null,
    val errorMessage: String? = null
) {
    fun needsReencode(currentSettings: EncodingSettings): Boolean {
        val out = output ?: return false
        if (status != JobStatus.COMPLETED || out.isExtractedStream) return false
        return encodedSettings != currentSettings ||
            encodedTrackOrder != processingOptions.selectedAudioStreamOrder
    }
}

@Immutable
data class EncoderVersionInfo(
    val exhaleVersion: String,
    val opusVersion: String,
    val lameVersion: String,
    val mediaInfoVersion: String,
    val ffmpegVersion: String,
    val androidXheAacCapability: AndroidXheAacCapability
)

enum class InspectorTab(val label: String) {
    MEDIAINFO("MediaInfo"),
    ATOMS("Atom Inspector")
}

@Immutable
data class MediaInfoPageState(
    val title: String,
    val sourceKind: String,
    val initialTab: InspectorTab = InspectorTab.MEDIAINFO,
    val isLoading: Boolean = true,
    val report: MediaInfoReport? = null,
    val atomReport: AtomInspectionReport? = null,
    val errorMessage: String? = null
)

@Immutable
data class ConverterUiState(
    val settings: EncodingSettings = EncodingSettings(),
    val queue: List<AudioQueueItem> = emptyList(),
    val isBatchRunning: Boolean = false,
    val completedOutputEventId: Long = 0L,
    val statusBanner: String? = null,
    val statusBannerId: Long = 0L,
    val activePlaybackKey: String? = null,
    val isPlaybackPaused: Boolean = false,
    val activeMediaInfoPage: MediaInfoPageState? = null,
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
    val useDynamicColor: Boolean = true,
    val paletteSeed: SonusPaletteSeed = SonusPaletteSeed.OCEAN_TEAL,
    val atomInspectionEnabled: Boolean = false
) {
    val activeItem: AudioQueueItem?
        get() = queue.firstOrNull()
}

private data class DolbyStreamProbe(
    val durationMs: Long,
    val frameAlignBytes: Int
)

@OptIn(UnstableApi::class)
class ConverterViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val repository = ConversionRepository(appContext)
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _uiState = MutableStateFlow(loadInitialState())
    val uiState: StateFlow<ConverterUiState> = _uiState.asStateFlow()

    private val coverArtMap = HashMap<String, ByteArray>()

    // Synchronized dual ExoPlayer instances for zero-gap seamless A/B comparison
    private var inputExoPlayer: ExoPlayer? = null
    private var outputExoPlayer: ExoPlayer? = null
    private var fallbackMediaPlayer: MediaPlayer? = null
    private var activePlaybackItemId: String? = null
    private var activeStreamIsOutput: Boolean = false
    private var playbackTickerJob: Job? = null
    private var mediaInfoJob: Job? = null
    private var activeConversionJob: Job? = null
    private var nextBannerId = 1L
    private var nextCompletedOutputEventId = 1L

    init {
        // Ensure no stale foreground notification lingers from a previously killed process
        EncodingForegroundService.stop(appContext)
        EncodingServiceBridge.setCancelHandler {
            cancelActiveConversion()
        }
    }

    private fun loadInitialState(): ConverterUiState {
        val savedTheme = prefs.getString(KEY_THEME_MODE, AppThemeMode.SYSTEM.name)
            ?.let { name -> AppThemeMode.entries.firstOrNull { it.name == name } }
            ?: AppThemeMode.SYSTEM
        val savedDynamic = prefs.getBoolean(KEY_DYNAMIC_COLOR, true)
        val savedPalette = prefs.getString(KEY_PALETTE_SEED, SonusPaletteSeed.OCEAN_TEAL.name)
            ?.let { name -> SonusPaletteSeed.entries.firstOrNull { it.name == name } }
            ?: SonusPaletteSeed.OCEAN_TEAL
        val savedAtomInspection = prefs.getBoolean(KEY_ATOM_INSPECTION, false)
        return ConverterUiState(
            themeMode = savedTheme,
            useDynamicColor = savedDynamic,
            paletteSeed = savedPalette,
            atomInspectionEnabled = savedAtomInspection
        )
    }

    val androidXheAacCapability: AndroidXheAacCapability by lazy {
        NativeAndroidXheAacEncoder.probeDeviceSupport()
    }

    val encoderVersions: EncoderVersionInfo by lazy {
        val exhaleVer = try {
            SonusNativeEncoder.nativeGetVersion()
        } catch (_: Throwable) {
            "exhale 1.2.2 (ISO/IEC 23003-3 USAC / xHE-AAC NDK)"
        }
        val opusVer = try {
            SonusNativeEncoder.nativeGetOpusVersion()
        } catch (_: Throwable) {
            "libopus 1.6.1"
        }
        val lameVer = try {
            SonusNativeEncoder.nativeGetLameVersion()
        } catch (_: Throwable) {
            "LAME 4.0 (MPEG-1/2 Layer III MP3)"
        }
        val mediaInfoVer = MediaInfoInspector.getLibraryVersion()
        val ffmpegVer = try {
            val v = FfmpegLibrary.getVersion()
            if (!v.isNullOrBlank()) "Media3 1.9.0 + FFmpeg $v" else "Media3 1.9.0 + FFmpeg"
        } catch (_: Throwable) {
            "Media3 1.9.0 + FFmpeg"
        }
        EncoderVersionInfo(
            exhaleVersion = exhaleVer,
            opusVersion = opusVer,
            lameVersion = lameVer,
            mediaInfoVersion = mediaInfoVer,
            ffmpegVersion = ffmpegVer,
            androidXheAacCapability = androidXheAacCapability
        )
    }

    private fun showBanner(message: String) {
        val id = nextBannerId++
        _uiState.update { it.copy(statusBanner = message, statusBannerId = id) }
    }

    fun reportError(message: String) {
        showBanner(message)
    }

    fun dismissStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    // =========================================================================
    // Appearance & Theme Preferences
    // =========================================================================

    fun selectThemeMode(mode: AppThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun toggleDynamicColor() {
        val next = !_uiState.value.useDynamicColor
        prefs.edit().putBoolean(KEY_DYNAMIC_COLOR, next).apply()
        _uiState.update { it.copy(useDynamicColor = next) }
    }

    fun selectPaletteSeed(seed: SonusPaletteSeed) {
        prefs.edit().putString(KEY_PALETTE_SEED, seed.name).apply()
        _uiState.update { it.copy(paletteSeed = seed) }
    }

    fun toggleAtomInspection() {
        val next = !_uiState.value.atomInspectionEnabled
        prefs.edit().putBoolean(KEY_ATOM_INSPECTION, next).apply()
        _uiState.update { state ->
            state.copy(
                atomInspectionEnabled = next,
                activeMediaInfoPage = state.activeMediaInfoPage?.let { page ->
                    if (!next && page.initialTab == InspectorTab.ATOMS) {
                        page.copy(initialTab = InspectorTab.MEDIAINFO, atomReport = null)
                    } else {
                        page
                    }
                }
            )
        }
    }

    // =========================================================================
    // Queue Management, Per-Item Track Picker & Metadata Tags
    // =========================================================================

    private fun probeDurationAndDolby(uri: Uri, fileLengthBytes: Long): DolbyStreamProbe {
        val mmrDur = run {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(appContext, uri)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } catch (_: Exception) {
                0L
            } finally {
                try { retriever.release() } catch (_: Exception) {}
            }
        }
        val dolby = try {
            appContext.contentResolver.openInputStream(uri)?.use { stream ->
                val header = ByteArray(65536)
                val read = stream.read(header)
                if (read >= 16) parseDolbySyncStream(header, read, fileLengthBytes) else null
            }
        } catch (_: Exception) {
            null
        }
        val effectiveDur = when {
            mmrDur > 0L -> mmrDur
            dolby != null && dolby.durationMs > 0L -> dolby.durationMs
            else -> 0L
        }
        return DolbyStreamProbe(
            durationMs = effectiveDur,
            frameAlignBytes = dolby?.frameAlignBytes ?: 0
        )
    }

    private fun probeFileDurationAndDolby(file: File): DolbyStreamProbe {
        val mmrDur = run {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } catch (_: Exception) {
                0L
            } finally {
                try { retriever.release() } catch (_: Exception) {}
            }
        }
        val dolby = try {
            FileInputStream(file).use { stream ->
                val header = ByteArray(65536)
                val read = stream.read(header)
                if (read >= 16) parseDolbySyncStream(header, read, file.length()) else null
            }
        } catch (_: Exception) {
            null
        }
        val effectiveDur = when {
            mmrDur > 0L -> mmrDur
            dolby != null && dolby.durationMs > 0L -> dolby.durationMs
            else -> 0L
        }
        return DolbyStreamProbe(
            durationMs = effectiveDur,
            frameAlignBytes = dolby?.frameAlignBytes ?: 0
        )
    }

    /**
     * Parses raw Dolby Digital (AC-3) and Dolby Digital Plus (E-AC-3 / Atmos JOC) syncframes
     * (0x0B 0x77) to derive exact frame-aligned byte offsets and total duration for CBR seeking.
     */
    private fun parseDolbySyncStream(buf: ByteArray, len: Int, fileLengthBytes: Long): DolbyStreamProbe? {
        if (len < 8 || fileLengthBytes <= 0L) return null
        // Locate first 0x0B 0x77 syncword near the beginning (tolerates small ID3/padding lead-in)
        var start = -1
        val scanLimit = minOf(len - 8, 4096)
        for (i in 0..scanLimit) {
            if ((buf[i].toInt() and 0xFF) == 0x0B && (buf[i + 1].toInt() and 0xFF) == 0x77) {
                start = i
                break
            }
        }
        if (start < 0) return null

        val bsid = (buf[start + 5].toInt() and 0xFF) ushr 3
        if (bsid <= 10) {
            // Standard AC-3 (ATSC A/52 Table 5.18)
            val fscod = (buf[start + 4].toInt() and 0xC0) ushr 6
            val frmsizecod = buf[start + 4].toInt() and 0x3F
            if (fscod > 2 || frmsizecod >= AC3_FRAME_SIZE_WORDS_48K.size) return null
            val sampleRate = when (fscod) {
                0 -> 48000
                1 -> 44100
                else -> 32000
            }
            val words = when (fscod) {
                0 -> AC3_FRAME_SIZE_WORDS_48K[frmsizecod]
                1 -> AC3_FRAME_SIZE_WORDS_44K[frmsizecod]
                else -> AC3_FRAME_SIZE_WORDS_32K[frmsizecod]
            }
            val frameBytes = words * 2
            if (frameBytes <= 0) return null
            // Verify second syncword if buffer allows so we don't match false 0x0B77 in non-AC3 files
            if (start + frameBytes + 2 <= len) {
                val b0 = buf[start + frameBytes].toInt() and 0xFF
                val b1 = buf[start + frameBytes + 1].toInt() and 0xFF
                if (b0 != 0x0B || b1 != 0x77) return null
            }
            val frameDurUs = (1536L * 1_000_000L) / sampleRate
            val totalFrames = fileLengthBytes / frameBytes.toLong()
            val totalDurationMs = (totalFrames * frameDurUs) / 1000L
            return DolbyStreamProbe(durationMs = totalDurationMs, frameAlignBytes = frameBytes)
        } else if (bsid in 11..16) {
            // E-AC-3 (Dolby Digital Plus / JOC)
            val firstFrmSiz = (((buf[start + 2].toInt() and 0x07) shl 8) or (buf[start + 3].toInt() and 0xFF))
            val firstFrameBytes = (firstFrmSiz + 1) * 2
            if (firstFrameBytes < 8 || start + firstFrameBytes + 6 > len) return null
            val fscod = (buf[start + 4].toInt() and 0xC0) ushr 6
            val sampleRate: Int
            val numBlocks: Int
            if (fscod == 3) {
                val fscod2 = (buf[start + 4].toInt() and 0x30) ushr 4
                sampleRate = when (fscod2) {
                    0 -> 24000
                    1 -> 22050
                    2 -> 16000
                    else -> return null
                }
                numBlocks = 6
            } else {
                sampleRate = when (fscod) {
                    0 -> 48000
                    1 -> 44100
                    else -> 32000
                }
                val numblkscod = (buf[start + 4].toInt() and 0x30) ushr 4
                numBlocks = when (numblkscod) {
                    0 -> 1
                    1 -> 2
                    2 -> 3
                    else -> 6
                }
            }
            // Sum any immediately following dependent substreams (strmtyp == 1) into one complete sync block
            var syncBlockBytes = firstFrameBytes
            var pos = start + firstFrameBytes
            var guard = 0
            while (pos + 6 <= len && guard < 8) {
                val b0 = buf[pos].toInt() and 0xFF
                val b1 = buf[pos + 1].toInt() and 0xFF
                if (b0 != 0x0B || b1 != 0x77) return null
                val nextStrmTyp = (buf[pos + 2].toInt() and 0xC0) ushr 6
                if (nextStrmTyp != 1) break
                val depFrmSiz = (((buf[pos + 2].toInt() and 0x07) shl 8) or (buf[pos + 3].toInt() and 0xFF))
                val depBytes = (depFrmSiz + 1) * 2
                syncBlockBytes += depBytes
                pos += depBytes
                guard++
            }
            val blockDurUs = (numBlocks * 256L * 1_000_000L) / sampleRate
            val totalBlocks = fileLengthBytes / syncBlockBytes.toLong()
            val totalDurationMs = (totalBlocks * blockDurUs) / 1000L
            return DolbyStreamProbe(durationMs = totalDurationMs, frameAlignBytes = syncBlockBytes)
        }
        return null
    }

    /**
     * Single-file mode: selecting a new media file replaces the current file cleanly
     * and immediately purges any cached artifacts from the previous project.
     */
    fun addAudioUris(uris: List<Uri>, fromShare: Boolean = false) {
        val uri = uris.firstOrNull() ?: return
        if (_uiState.value.isBatchRunning) {
            runCatching { SonusNativeEncoder.nativeRequestCancel() }
            activeConversionJob?.cancel()
            activeConversionJob = null
            EncodingForegroundService.stop(appContext)
        }
        stopPlayback()
        val previousItems = _uiState.value.queue
        coverArtMap.clear()

        val (name, size) = repository.queryFileInfo(uri)
        val item = AudioQueueItem(
            id = UUID.randomUUID().toString(),
            uri = uri,
            displayName = name,
            sizeBytes = size,
            waveformPeaks = emptyList(),
            isExpanded = true
        )

        _uiState.update { state ->
            state.copy(
                queue = listOf(item),
                isBatchRunning = false,
                statusBanner = null,
                activeMediaInfoPage = null
            )
        }

        if (previousItems.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                previousItems.forEach { old ->
                    repository.deleteProjectCache(
                        projectId = old.id,
                        outputFile = old.output?.outputFile,
                        clearAllIfQueueEmpty = true
                    )
                }
            }
        }

        viewModelScope.launch {
            val durProbe = withContext(Dispatchers.IO) { probeDurationAndDolby(item.uri, item.sizeBytes) }
            val probe = repository.probeMediaDetails(item.uri, item.displayName)
            var accentArgb: Int? = null
            if (probe.coverArtBytes != null) {
                coverArtMap[item.id] = probe.coverArtBytes
                accentArgb = withContext(Dispatchers.Default) {
                    extractArtAccentArgb(probe.coverArtBytes)
                }
            }
            updateItem(item.id) {
                it.copy(
                    inputDurationMs = if (durProbe.durationMs > 0L) durProbe.durationMs else it.inputDurationMs,
                    inputFrameAlignBytes = durProbe.frameAlignBytes,
                    isVideo = probe.isVideo,
                    audioTracks = probe.audioTracks,
                    metadataTags = probe.tags,
                    waveformPeaks = emptyList(),
                    artAccentColorArgb = accentArgb ?: it.artAccentColorArgb,
                    coverArtRevision = if (probe.coverArtBytes != null) it.coverArtRevision + 1 else it.coverArtRevision
                )
            }
        }
    }

    private fun extractArtAccentArgb(bytes: ByteArray): Int? {
        return try {
            val opts = BitmapFactory.Options().apply { inSampleSize = 4 }
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) ?: return null
            val palette = Palette.from(bmp).maximumColorCount(8).generate()
            bmp.recycle()
            palette.vibrantSwatch?.rgb
                ?: palette.mutedSwatch?.rgb
                ?: palette.dominantSwatch?.rgb
        } catch (_: Throwable) {
            null
        }
    }

    fun getCoverArtBytes(id: String): ByteArray? = coverArtMap[id]

    fun updateItemCoverArt(id: String, artUri: Uri) {
        viewModelScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                try {
                    appContext.contentResolver.openInputStream(artUri)?.use { it.readBytes() }
                } catch (_: Exception) {
                    null
                }
            } ?: return@launch
            if (bytes.isEmpty() || bytes.size > 12 * 1024 * 1024) return@launch
            coverArtMap[id] = bytes
            val accent = withContext(Dispatchers.Default) { extractArtAccentArgb(bytes) }
            updateItem(id) {
                it.copy(
                    metadataTags = it.metadataTags.copy(hasCoverArt = true),
                    artAccentColorArgb = accent ?: it.artAccentColorArgb,
                    coverArtRevision = it.coverArtRevision + 1
                )
            }
        }
    }

    fun toggleItemExpanded(id: String) {
        updateItem(id) { it.copy(isExpanded = !it.isExpanded) }
    }

    fun selectAudioTrack(id: String, streamOrder: Int) {
        updateItem(id) {
            it.copy(processingOptions = it.processingOptions.copy(selectedAudioStreamOrder = streamOrder))
        }
    }

    fun updateItemTags(id: String, tags: AudioMetadataTags) {
        updateItem(id) { it.copy(metadataTags = tags) }
    }

    // =========================================================================
    // Encoding Settings
    // =========================================================================

    private fun sanitizeAndApplySettings(candidate: EncodingSettings) {
        val allowedContainers = EncodingCatalog.containersFor(candidate.format)
        val nextContainer = if (candidate.container in allowedContainers) {
            candidate.container
        } else {
            EncodingCatalog.defaultContainerFor(candidate.format)
        }

        val allowedRates = EncodingCatalog.sampleRatesFor(candidate)
        val nextSampleRate = if (candidate.sampleRate in allowedRates) {
            candidate.sampleRate
        } else {
            SampleRateOption.AUTO
        }

        val allowedChannels = EncodingCatalog.channelsFor(candidate)
        val nextChannels = if (candidate.channels in allowedChannels) {
            candidate.channels
        } else {
            ChannelOption.STEREO
        }

        val normalized = candidate.copy(
            container = nextContainer,
            sampleRate = nextSampleRate,
            channels = nextChannels
        )
        _uiState.update { state -> state.copy(settings = normalized) }
    }

    fun selectFormat(format: TargetFormat) {
        val current = _uiState.value.settings
        val defaultCode = EncodingCatalog.defaultPresetCodeFor(format, current.xheAacEngine)
        sanitizeAndApplySettings(
            current.copy(
                format = format,
                presetCode = defaultCode,
                customBitrateKbps = null
            )
        )
    }

    fun selectXheAacEngine(engine: XheAacEngine) {
        val current = _uiState.value.settings
        if (current.xheAacEngine == engine && current.format == TargetFormat.XHE_AAC) return
        val defaultCode = EncodingCatalog.defaultPresetCodeFor(TargetFormat.XHE_AAC, engine)
        sanitizeAndApplySettings(
            current.copy(
                format = TargetFormat.XHE_AAC,
                xheAacEngine = engine,
                presetCode = defaultCode,
                customBitrateKbps = null
            )
        )
    }

    fun selectPresetCode(code: String) {
        val current = _uiState.value.settings
        val preset = EncodingCatalog.presetForCode(current.format, code, current.xheAacEngine)
        _uiState.update { state ->
            state.copy(
                settings = state.settings.copy(
                    presetCode = preset.code,
                    customBitrateKbps = null
                )
            )
        }
    }

    fun selectBitrateKbps(targetKbps: Int) {
        val current = _uiState.value.settings
        if (current.format.isLossless) return
        val channels = current.channels.count ?: 2
        val snapped = EncodingCatalog.nearestPresetForBitrate(
            current.format,
            targetKbps,
            channels,
            current.xheAacEngine
        )
        val customKbps = if (EncodingCatalog.supportsCustomBitrate(current)) {
            val range = EncodingCatalog.bitrateRangeFor(
                current.format,
                channels,
                current.xheAacEngine,
                current.advanced.heAacProfile
            )
            targetKbps.coerceIn(range.first, range.last)
        } else {
            null
        }
        _uiState.update { state ->
            state.copy(
                settings = state.settings.copy(
                    presetCode = snapped.code,
                    customBitrateKbps = customKbps
                )
            )
        }
    }

    fun selectSampleRate(option: SampleRateOption) {
        _uiState.update { state ->
            state.copy(settings = state.settings.copy(sampleRate = option))
        }
    }

    fun selectChannels(option: ChannelOption) {
        _uiState.update { state ->
            state.copy(
                settings = state.settings.copy(
                    channels = option,
                    customBitrateKbps = null
                )
            )
        }
    }

    fun selectContainer(container: ContainerFormat) {
        _uiState.update { state ->
            state.copy(settings = state.settings.copy(container = container))
        }
    }

    fun togglePreserveMetadata() {
        _uiState.update { state ->
            state.copy(settings = state.settings.copy(preserveMetadata = !state.settings.preserveMetadata))
        }
    }

    fun updateAdvancedOptions(transform: (AdvancedCodecOptions) -> AdvancedCodecOptions) {
        _uiState.update { state ->
            val rawNext = transform(state.settings.advanced)
            val clampedFrame = if (
                rawNext.opusApplication == OpusApplication.LOW_DELAY &&
                rawNext.opusFrameDuration.tenthsMs > 200
            ) {
                OpusFrameDuration.MS_20
            } else {
                rawNext.opusFrameDuration
            }
            val nextAdv = rawNext.copy(
                opusComplexity = rawNext.opusComplexity.coerceIn(0, 10),
                opusFrameDuration = clampedFrame,
                mp3VbrQuality = rawNext.mp3VbrQuality.coerceIn(0, 9),
                mp3AlgorithmQuality = rawNext.mp3AlgorithmQuality.coerceIn(0, 9),
                flacCompressionLevel = rawNext.flacCompressionLevel.coerceIn(0, 8)
            )
            state.copy(settings = state.settings.copy(advanced = nextAdv))
        }
    }

    fun resetAdvancedOptionsForCurrentCodec() {
        _uiState.update { state ->
            val reset = state.settings.advanced.resetFor(
                state.settings.format,
                state.settings.xheAacEngine
            )
            state.copy(settings = state.settings.copy(advanced = reset))
        }
    }

    fun removeItem(id: String) {
        val target = _uiState.value.queue.firstOrNull { it.id == id }
        val wasProcessing = target?.status == JobStatus.PROCESSING
        if (wasProcessing) {
            runCatching { SonusNativeEncoder.nativeRequestCancel() }
            activeConversionJob?.cancel()
            activeConversionJob = null
            EncodingForegroundService.stop(appContext)
        }
        val activeKey = _uiState.value.activePlaybackKey
        if (activeKey != null && activeKey.startsWith("$id:")) {
            stopPlayback()
        }
        coverArtMap.remove(id)
        _uiState.update { state ->
            state.copy(
                isBatchRunning = if (wasProcessing) false else state.isBatchRunning,
                queue = state.queue.filterNot { it.id == id }
            )
        }
        val targetOutputFile = target?.output?.outputFile
        val queueNowEmpty = _uiState.value.queue.isEmpty() && !_uiState.value.isBatchRunning
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteProjectCache(
                projectId = id,
                outputFile = targetOutputFile,
                clearAllIfQueueEmpty = queueNowEmpty
            )
        }
    }

    // =========================================================================
    // MediaInfo Inspector Page
    // =========================================================================

    fun openExternalMediaInfo(uri: Uri, initialTab: InspectorTab = InspectorTab.MEDIAINFO) {
        val (name, size) = repository.queryFileInfo(uri)
        mediaInfoJob?.cancel()
        _uiState.update {
            it.copy(
                activeMediaInfoPage = MediaInfoPageState(
                    title = name,
                    sourceKind = "Shared Media",
                    initialTab = initialTab,
                    isLoading = true
                )
            )
        }
        mediaInfoJob = viewModelScope.launch {
            try {
                val report = repository.inspectInputMediaInfo(uri, name, size)
                val atoms = repository.inspectInputAtoms(uri, name, size).copy(sourceKind = "Shared Media")
                _uiState.update { state ->
                    val current = state.activeMediaInfoPage ?: return@update state
                    state.copy(
                        activeMediaInfoPage = current.copy(
                            isLoading = false,
                            report = report.copy(sourceKind = "Shared Media"),
                            atomReport = atoms,
                            errorMessage = null
                        )
                    )
                }
            } catch (ex: Exception) {
                _uiState.update { state ->
                    val current = state.activeMediaInfoPage ?: return@update state
                    state.copy(
                        activeMediaInfoPage = current.copy(
                            isLoading = false,
                            report = null,
                            errorMessage = ex.message ?: "Failed to inspect shared file."
                        )
                    )
                }
            }
        }
    }

    fun openInputMediaInfo(id: String, initialTab: InspectorTab = InspectorTab.MEDIAINFO) {
        val item = _uiState.value.queue.firstOrNull { it.id == id } ?: return
        val allowAtoms = _uiState.value.atomInspectionEnabled
        val effectiveTab = if (allowAtoms) initialTab else InspectorTab.MEDIAINFO
        mediaInfoJob?.cancel()
        _uiState.update {
            it.copy(
                activeMediaInfoPage = MediaInfoPageState(
                    title = item.displayName,
                    sourceKind = "Input Media",
                    initialTab = effectiveTab,
                    isLoading = true
                )
            )
        }
        mediaInfoJob = viewModelScope.launch {
            try {
                val report = repository.inspectInputMediaInfo(item.uri, item.displayName, item.sizeBytes)
                val atoms = if (allowAtoms) {
                    repository.inspectInputAtoms(item.uri, item.displayName, item.sizeBytes)
                } else {
                    null
                }
                _uiState.update { state ->
                    val current = state.activeMediaInfoPage ?: return@update state
                    state.copy(
                        activeMediaInfoPage = current.copy(
                            isLoading = false,
                            report = report,
                            atomReport = atoms,
                            errorMessage = null
                        )
                    )
                }
            } catch (ex: Exception) {
                _uiState.update { state ->
                    val current = state.activeMediaInfoPage ?: return@update state
                    state.copy(
                        activeMediaInfoPage = current.copy(
                            isLoading = false,
                            report = null,
                            errorMessage = ex.message ?: "Failed to inspect input media."
                        )
                    )
                }
            }
        }
    }

    fun openOutputMediaInfo(id: String, initialTab: InspectorTab = InspectorTab.MEDIAINFO) {
        val output = _uiState.value.queue.firstOrNull { it.id == id }?.output ?: return
        val allowAtoms = _uiState.value.atomInspectionEnabled
        val effectiveTab = if (allowAtoms) initialTab else InspectorTab.MEDIAINFO
        val kind = if (output.isExtractedStream) "Extracted Audio" else "Encoded Output"
        mediaInfoJob?.cancel()
        _uiState.update {
            it.copy(
                activeMediaInfoPage = MediaInfoPageState(
                    title = output.outputFilename,
                    sourceKind = kind,
                    initialTab = effectiveTab,
                    isLoading = true
                )
            )
        }
        mediaInfoJob = viewModelScope.launch {
            try {
                val report = repository.inspectOutputMediaInfo(output.outputFile, output.outputFilename)
                val atoms = if (allowAtoms) {
                    repository.inspectOutputAtoms(output.outputFile, output.outputFilename, kind)
                } else {
                    null
                }
                _uiState.update { state ->
                    val current = state.activeMediaInfoPage ?: return@update state
                    state.copy(
                        activeMediaInfoPage = current.copy(
                            isLoading = false,
                            report = report,
                            atomReport = atoms,
                            errorMessage = null
                        )
                    )
                }
            } catch (ex: Exception) {
                _uiState.update { state ->
                    val current = state.activeMediaInfoPage ?: return@update state
                    state.copy(
                        activeMediaInfoPage = current.copy(
                            isLoading = false,
                            report = null,
                            errorMessage = ex.message ?: "Failed to inspect output file."
                        )
                    )
                }
            }
        }
    }

    fun closeMediaInfo() {
        mediaInfoJob?.cancel()
        _uiState.update { it.copy(activeMediaInfoPage = null) }
    }

    // =========================================================================
    // Seamless Dual-Player A/B Playback, Dolby Seeking & 5.1 USAC Downmix
    // =========================================================================

    fun togglePlayInput(id: String) {
        val key = "$id:input"
        val currentState = _uiState.value
        if (currentState.activePlaybackKey == key) {
            togglePauseResumeActive()
            return
        }
        val item = currentState.queue.firstOrNull { it.id == id } ?: return
        // If dual players are already active for this item, instantly flip to A!
        if (activePlaybackItemId == id && inputExoPlayer != null && fallbackMediaPlayer == null) {
            switchDualStreamInstant(id, toOutput = false)
            return
        }
        startPlaybackSession(item = item, startWithOutput = false, startPositionMs = item.inputPositionMs)
    }

    fun togglePlayOutput(id: String) {
        val key = "$id:output"
        val currentState = _uiState.value
        if (currentState.activePlaybackKey == key) {
            togglePauseResumeActive()
            return
        }
        val item = currentState.queue.firstOrNull { it.id == id } ?: return
        val outputFile = item.output?.outputFile ?: return
        if (!outputFile.exists() || outputFile.length() == 0L) {
            showBanner("Output file is no longer available for playback.")
            return
        }
        // If dual players are already active for this item, instantly flip to B!
        if (activePlaybackItemId == id && outputExoPlayer != null && fallbackMediaPlayer == null) {
            switchDualStreamInstant(id, toOutput = true)
            return
        }
        startPlaybackSession(item = item, startWithOutput = true, startPositionMs = item.outputPositionMs)
    }

    /**
     * Truly seamless zero-gap A/B switching: both Input (A) and Output (B) ExoPlayer instances
     * run in lockstep; toggling A/B instantly flips volume (1f <-> 0f) with <1ms latency.
     */
    fun toggleAbCompare(id: String) {
        val state = _uiState.value
        val item = state.queue.firstOrNull { it.id == id } ?: return
        val output = item.output ?: return
        if (output.isExtractedStream) return
        val outputFile = output.outputFile
        if (!outputFile.exists() || outputFile.length() == 0L) {
            showBanner("Output file is no longer available for playback.")
            return
        }

        val currentlyOutput = state.activePlaybackKey == "$id:output"
        val targetOutput = !currentlyOutput

        // Fast path: dual synchronized players are already running for this item -> instant mute/unmute!
        if (
            activePlaybackItemId == id &&
            fallbackMediaPlayer == null &&
            ((targetOutput && outputExoPlayer != null) || (!targetOutput && inputExoPlayer != null))
        ) {
            switchDualStreamInstant(id, toOutput = targetOutput)
            return
        }

        val syncPosMs = if (currentlyOutput) item.outputPositionMs else item.inputPositionMs
        updateItem(id) { it.copy(inputPositionMs = syncPosMs, outputPositionMs = syncPosMs) }
        startPlaybackSession(item = item, startWithOutput = targetOutput, startPositionMs = syncPosMs)
    }

    private fun switchDualStreamInstant(id: String, toOutput: Boolean) {
        val fromPlayer = if (activeStreamIsOutput) outputExoPlayer else inputExoPlayer
        val toPlayer = if (toOutput) outputExoPlayer else inputExoPlayer
        if (toPlayer == null) return

        val curPos = try {
            fromPlayer?.currentPosition?.coerceAtLeast(0L)
        } catch (_: Exception) {
            null
        }
        if (curPos != null) {
            try {
                val targetPos = toPlayer.currentPosition.coerceAtLeast(0L)
                if (abs(targetPos - curPos) > 120L) {
                    toPlayer.seekTo(curPos)
                }
            } catch (_: Exception) {
            }
        }

        val paused = _uiState.value.isPlaybackPaused
        // Instant volume cross-flip (<1 ms, zero audio gap)
        try {
            inputExoPlayer?.volume = if (toOutput) 0f else 1f
            outputExoPlayer?.volume = if (toOutput) 1f else 0f
            if (!paused) {
                if (toPlayer.playbackState == Player.STATE_READY && !toPlayer.isPlaying) {
                    toPlayer.play()
                }
            }
        } catch (_: Exception) {
        }

        activeStreamIsOutput = toOutput
        val nextKey = "$id:${if (toOutput) "output" else "input"}"
        _uiState.update { it.copy(activePlaybackKey = nextKey) }
        if (curPos != null) {
            updateItem(id) { it.copy(inputPositionMs = curPos, outputPositionMs = curPos) }
        }
    }

    fun seekInput(id: String, positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        updateItem(id) { item ->
            val maxDur = item.inputDurationMs.takeIf { it > 0L } ?: item.outputDurationMs
            val target = if (maxDur > 0L) clamped.coerceIn(0L, maxDur) else clamped
            if (activePlaybackItemId == id && outputExoPlayer != null) {
                item.copy(inputPositionMs = target, outputPositionMs = target)
            } else {
                item.copy(inputPositionMs = target)
            }
        }
        if (activePlaybackItemId == id) {
            try { inputExoPlayer?.seekTo(clamped) } catch (_: Exception) {}
            try { outputExoPlayer?.seekTo(clamped) } catch (_: Exception) {}
        }
    }

    fun seekOutput(id: String, positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        updateItem(id) { item ->
            val maxDur = item.outputDurationMs.takeIf { it > 0L } ?: item.inputDurationMs
            val target = if (maxDur > 0L) clamped.coerceIn(0L, maxDur) else clamped
            if (activePlaybackItemId == id && inputExoPlayer != null) {
                item.copy(inputPositionMs = target, outputPositionMs = target)
            } else {
                item.copy(outputPositionMs = target)
            }
        }
        if (activePlaybackItemId == id) {
            try { outputExoPlayer?.seekTo(clamped) } catch (_: Exception) {}
            try { inputExoPlayer?.seekTo(clamped) } catch (_: Exception) {}
            try { fallbackMediaPlayer?.seekTo(clamped.toInt()) } catch (_: Exception) {}
        }
    }

    private fun togglePauseResumeActive() {
        val mp = fallbackMediaPlayer
        if (mp != null) {
            try {
                if (mp.isPlaying) {
                    mp.pause()
                    playbackTickerJob?.cancel()
                    _uiState.update { it.copy(isPlaybackPaused = true) }
                } else {
                    mp.start()
                    _uiState.update { it.copy(isPlaybackPaused = false) }
                    activePlaybackItemId?.let { startPositionTicker(it) }
                }
            } catch (_: Exception) {
                stopPlayback()
            }
            return
        }

        val activePlayer = (if (activeStreamIsOutput) outputExoPlayer else inputExoPlayer)
            ?: outputExoPlayer
            ?: inputExoPlayer
            ?: run {
                stopPlayback()
                return
            }

        try {
            if (activePlayer.isPlaying) {
                inputExoPlayer?.pause()
                outputExoPlayer?.pause()
                playbackTickerJob?.cancel()
                _uiState.update { it.copy(isPlaybackPaused = true) }
            } else {
                val anchorPos = activePlayer.currentPosition.coerceAtLeast(0L)
                inputExoPlayer?.let { p ->
                    if (abs(p.currentPosition - anchorPos) > 120L) p.seekTo(anchorPos)
                    p.play()
                }
                outputExoPlayer?.let { p ->
                    if (abs(p.currentPosition - anchorPos) > 120L) p.seekTo(anchorPos)
                    p.play()
                }
                _uiState.update { it.copy(isPlaybackPaused = false) }
                activePlaybackItemId?.let { startPositionTicker(it) }
            }
        } catch (_: Exception) {
            stopPlayback()
        }
    }

    private fun releasePlayersOnly() {
        playbackTickerJob?.cancel()
        playbackTickerJob = null
        activePlaybackItemId = null

        try { inputExoPlayer?.stop() } catch (_: Exception) {}
        try { inputExoPlayer?.release() } catch (_: Exception) {}
        inputExoPlayer = null

        try { outputExoPlayer?.stop() } catch (_: Exception) {}
        try { outputExoPlayer?.release() } catch (_: Exception) {}
        outputExoPlayer = null

        try { if (fallbackMediaPlayer?.isPlaying == true) fallbackMediaPlayer?.stop() } catch (_: Exception) {}
        try { fallbackMediaPlayer?.release() } catch (_: Exception) {}
        fallbackMediaPlayer = null
    }

    fun stopPlayback() {
        val prevId = activePlaybackItemId
        releasePlayersOnly()
        _uiState.update { it.copy(activePlaybackKey = null, isPlaybackPaused = false) }
        if (prevId != null) {
            updateItem(prevId) { item ->
                item.copy(inputPositionMs = 0L, outputPositionMs = 0L)
            }
        }
    }

    private fun buildConfiguredExoPlayer(
        knownDurationMs: Long,
        fileLengthBytes: Long,
        frameAlignBytes: Int,
        handleAudioFocus: Boolean,
        drcMode: DrcBypassMode = DrcBypassMode.STRICT_OFF,
        preferExtensionRenderer: Boolean = false
    ): ExoPlayer {
        val renderersFactory = DrcBypassRenderersFactory(
            context = appContext,
            drcMode = drcMode
        ).setExtensionRendererMode(
            if (preferExtensionRenderer) {
                DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
            } else {
                DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
            }
        ).setEnableDecoderFallback(true)

        val extractorsFactory = SeekableExtractorsFactory(
            knownDurationMs = knownDurationMs,
            fileLengthBytes = fileLengthBytes,
            frameAlignBytes = frameAlignBytes
        )
        val mediaSourceFactory = DefaultMediaSourceFactory(appContext, extractorsFactory)

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(appContext, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttrs, handleAudioFocus)
            .build()
        // Strictly disable video & subtitle tracks so 4K/HDR MKV/MP4 inputs play audio instantly without Surface stalls
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        return player
    }

    private fun startPlaybackSession(
        item: AudioQueueItem,
        startWithOutput: Boolean,
        startPositionMs: Long
    ) {
        releasePlayersOnly()

        val outputFile = item.output?.outputFile?.takeIf { it.exists() && it.length() > 0L }
        val isExtracted = item.output?.isExtractedStream == true
        val effectiveStartOutput = startWithOutput && outputFile != null
        val wantDual = outputFile != null && !isExtracted
        val needInputPlayer = !effectiveStartOutput || wantDual
        val needOutputPlayer = (effectiveStartOutput || wantDual) && outputFile != null

        activePlaybackItemId = item.id
        activeStreamIsOutput = effectiveStartOutput

        // Build Input (A) player — owns Android AudioFocus when active or in dual A/B mode
        if (needInputPlayer) {
            val inputKnownDur = item.inputDurationMs
                .takeIf { it > 0L }
                ?: item.outputDurationMs.takeIf { it > 0L }
                ?: item.output?.durationMs
                ?: 0L

            try {
                val inPlayer = buildConfiguredExoPlayer(
                    knownDurationMs = inputKnownDur,
                    fileLengthBytes = item.sizeBytes,
                    frameAlignBytes = item.inputFrameAlignBytes,
                    handleAudioFocus = true,
                    drcMode = DrcBypassMode.STRICT_OFF,
                    preferExtensionRenderer = false
                )
                attachInputPlayerListener(inPlayer, item, canRetryWithExtension = true)
                inPlayer.volume = if (effectiveStartOutput) 0f else 1f
                inPlayer.setMediaItem(MediaItem.fromUri(item.uri))
                if (startPositionMs > 0L) inPlayer.seekTo(startPositionMs)
                inPlayer.prepare()
                inPlayer.play()
                inputExoPlayer = inPlayer
            } catch (ex: Exception) {
                if (!effectiveStartOutput) {
                    releasePlayersOnly()
                    _uiState.update { it.copy(activePlaybackKey = null, isPlaybackPaused = false) }
                    showBanner("Playback failed: ${ex.message ?: "unsupported audio format"}")
                    return
                }
            }
        }

        // Build Output (B) player (single player for extracted output, lockstep dual player for encoded A/B)
        if (needOutputPlayer && outputFile != null) {
            val outKnownDur = item.outputDurationMs
                .takeIf { it > 0L }
                ?: item.output?.durationMs?.takeIf { it > 0L }
                ?: item.inputDurationMs
            try {
                val outPlayer = buildConfiguredExoPlayer(
                    knownDurationMs = outKnownDur,
                    fileLengthBytes = outputFile.length(),
                    frameAlignBytes = item.outputFrameAlignBytes,
                    handleAudioFocus = inputExoPlayer == null,
                    drcMode = DrcBypassMode.STRICT_OFF,
                    preferExtensionRenderer = false
                )
                attachOutputPlayerListener(
                    player = outPlayer,
                    item = item,
                    outputFile = outputFile,
                    outKnownDur = outKnownDur,
                    retryStage = 0
                )
                outPlayer.volume = if (effectiveStartOutput) 1f else 0f
                outPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(outputFile)))
                if (startPositionMs > 0L) outPlayer.seekTo(startPositionMs)
                outPlayer.prepare()
                outPlayer.play()
                outputExoPlayer = outPlayer
            } catch (_: Exception) {
                if (effectiveStartOutput) {
                    startFallbackMediaPlayer("${item.id}:output", item.id, outputFile.absolutePath, startPositionMs)
                    return
                }
            }
        }

        val key = "${item.id}:${if (effectiveStartOutput) "output" else "input"}"
        _uiState.update { it.copy(activePlaybackKey = key, isPlaybackPaused = false) }
        startPositionTicker(item.id)
    }

    private fun attachInputPlayerListener(
        player: ExoPlayer,
        item: AudioQueueItem,
        canRetryWithExtension: Boolean
    ) {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (inputExoPlayer !== player) return
                if (playbackState == Player.STATE_READY) {
                    val dur = player.duration
                    if (dur != C.TIME_UNSET && dur > 0L) {
                        updateItem(item.id) { it.copy(inputDurationMs = dur) }
                    }
                } else if (playbackState == Player.STATE_ENDED && !activeStreamIsOutput) {
                    stopPlayback()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (inputExoPlayer !== player) return
                if (canRetryWithExtension) {
                    val resumePos = try { player.currentPosition.coerceAtLeast(0L) } catch (_: Exception) { 0L }
                    val wasPaused = _uiState.value.isPlaybackPaused
                    try { player.stop() } catch (_: Exception) {}
                    try { player.release() } catch (_: Exception) {}
                    try {
                        val retryPlayer = buildConfiguredExoPlayer(
                            knownDurationMs = item.inputDurationMs,
                            fileLengthBytes = item.sizeBytes,
                            frameAlignBytes = item.inputFrameAlignBytes,
                            handleAudioFocus = true,
                            drcMode = DrcBypassMode.COMPAT_OFF,
                            preferExtensionRenderer = true
                        )
                        attachInputPlayerListener(retryPlayer, item, canRetryWithExtension = false)
                        retryPlayer.volume = if (activeStreamIsOutput) 0f else 1f
                        retryPlayer.setMediaItem(MediaItem.fromUri(item.uri))
                        if (resumePos > 0L) retryPlayer.seekTo(resumePos)
                        retryPlayer.prepare()
                        if (!wasPaused) retryPlayer.play()
                        inputExoPlayer = retryPlayer
                        return
                    } catch (_: Exception) {
                    }
                }
                if (activeStreamIsOutput && outputExoPlayer != null) {
                    // Background input player failed; release it quietly without interrupting Output B
                    try { player.release() } catch (_: Exception) {}
                    inputExoPlayer = null
                } else {
                    // Final safety fallback to Android MediaPlayer on content:// URI
                    startFallbackMediaPlayerUri("${item.id}:input", item.id, item.uri, item.inputPositionMs)
                }
            }
        })
    }

    private fun startFallbackMediaPlayerUri(
        key: String,
        itemId: String,
        uri: Uri,
        startPositionMs: Long
    ) {
        releasePlayersOnly()
        activePlaybackItemId = itemId
        activeStreamIsOutput = false
        try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AndroidAudioAttributes.Builder()
                    .setUsage(AndroidAudioAttributes.USAGE_MEDIA)
                    .setContentType(AndroidAudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            mp.setDataSource(appContext, uri)
            mp.setOnPreparedListener { prepared ->
                val dur = try { prepared.duration.toLong().coerceAtLeast(0L) } catch (_: Exception) { 0L }
                if (dur > 0L) {
                    updateItem(itemId) { it.copy(inputDurationMs = dur) }
                }
                if (startPositionMs > 0L) {
                    try { prepared.seekTo(startPositionMs.toInt()) } catch (_: Exception) {}
                }
                prepared.start()
                _uiState.update { it.copy(activePlaybackKey = key, isPlaybackPaused = false) }
                startPositionTicker(itemId)
            }
            mp.setOnCompletionListener { stopPlayback() }
            mp.setOnErrorListener { _, _, _ ->
                stopPlayback()
                showBanner("Input playback failed: unsupported audio format on this device.")
                true
            }
            fallbackMediaPlayer = mp
            _uiState.update { it.copy(activePlaybackKey = key, isPlaybackPaused = false) }
            mp.prepareAsync()
        } catch (ex: Exception) {
            releasePlayersOnly()
            _uiState.update { it.copy(activePlaybackKey = null, isPlaybackPaused = false) }
            showBanner("Input playback failed: ${ex.message ?: "unsupported audio format"}")
        }
    }

    /**
     * Multi-tier USAC 5.1 / multichannel output error recovery:
     * - Stage 0 fails -> retry with bypassDrc = false + FFmpeg software extension preferred + 5.1->2.0 downmix.
     * - Stage 1 fails -> fall back to Android MediaPlayer.
     */
    private fun attachOutputPlayerListener(
        player: ExoPlayer,
        item: AudioQueueItem,
        outputFile: File,
        outKnownDur: Long,
        retryStage: Int
    ) {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (outputExoPlayer !== player) return
                if (playbackState == Player.STATE_READY) {
                    val dur = player.duration
                    if (dur != C.TIME_UNSET && dur > 0L) {
                        updateItem(item.id) { it.copy(outputDurationMs = dur) }
                    }
                } else if (playbackState == Player.STATE_ENDED && activeStreamIsOutput) {
                    stopPlayback()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (outputExoPlayer !== player) return
                val resumePos = try {
                    (if (activeStreamIsOutput) player.currentPosition else inputExoPlayer?.currentPosition ?: 0L)
                        .coerceAtLeast(0L)
                } catch (_: Exception) {
                    0L
                }
                val wasPaused = _uiState.value.isPlaybackPaused

                if (retryStage <= 1) {
                    // Stage 0 -> COMPAT_OFF (effectType=NONE, targetRefLevel=-1 keeps loudness norm OFF!)
                    // Stage 1 -> FFmpeg extension preferred + COMPAT_OFF
                    try { player.stop() } catch (_: Exception) {}
                    try { player.release() } catch (_: Exception) {}
                    try {
                        val nextStage = retryStage + 1
                        val retryPlayer = buildConfiguredExoPlayer(
                            knownDurationMs = outKnownDur,
                            fileLengthBytes = outputFile.length(),
                            frameAlignBytes = item.outputFrameAlignBytes,
                            handleAudioFocus = inputExoPlayer == null,
                            drcMode = DrcBypassMode.COMPAT_OFF,
                            preferExtensionRenderer = nextStage >= 2
                        )
                        attachOutputPlayerListener(retryPlayer, item, outputFile, outKnownDur, retryStage = nextStage)
                        retryPlayer.volume = if (activeStreamIsOutput) 1f else 0f
                        retryPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(outputFile)))
                        if (resumePos > 0L) retryPlayer.seekTo(resumePos)
                        retryPlayer.prepare()
                        if (!wasPaused) retryPlayer.play()
                        outputExoPlayer = retryPlayer
                        return
                    } catch (_: Exception) {
                    }
                }

                if (activeStreamIsOutput) {
                    startFallbackMediaPlayer("${item.id}:output", item.id, outputFile.absolutePath, resumePos)
                } else {
                    // Background output player failed while playing A; release silently until user switches to B
                    try { player.release() } catch (_: Exception) {}
                    outputExoPlayer = null
                }
            }
        })
    }

    private fun startFallbackMediaPlayer(
        key: String,
        itemId: String,
        filePath: String,
        startPositionMs: Long
    ) {
        releasePlayersOnly()
        activePlaybackItemId = itemId
        activeStreamIsOutput = true
        try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AndroidAudioAttributes.Builder()
                    .setUsage(AndroidAudioAttributes.USAGE_MEDIA)
                    .setContentType(AndroidAudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            mp.setDataSource(filePath)
            mp.setOnPreparedListener { prepared ->
                val dur = try { prepared.duration.toLong().coerceAtLeast(0L) } catch (_: Exception) { 0L }
                if (dur > 0L) {
                    updateItem(itemId) { it.copy(outputDurationMs = dur) }
                }
                if (startPositionMs > 0L) {
                    try { prepared.seekTo(startPositionMs.toInt()) } catch (_: Exception) {}
                }
                prepared.start()
                _uiState.update { it.copy(activePlaybackKey = key, isPlaybackPaused = false) }
                startPositionTicker(itemId)
            }
            mp.setOnCompletionListener { stopPlayback() }
            mp.setOnErrorListener { _, _, _ ->
                stopPlayback()
                showBanner("Playback failed: this device cannot decode the output format.")
                true
            }
            fallbackMediaPlayer = mp
            _uiState.update { it.copy(activePlaybackKey = key, isPlaybackPaused = false) }
            mp.prepareAsync()
        } catch (ex: Exception) {
            releasePlayersOnly()
            _uiState.update { it.copy(activePlaybackKey = null, isPlaybackPaused = false) }
            showBanner("Playback failed: ${ex.message ?: "unsupported audio format"}")
        }
    }

    private fun startPositionTicker(itemId: String) {
        playbackTickerJob?.cancel()
        playbackTickerJob = viewModelScope.launch {
            while (isActive) {
                val activeExo = if (activeStreamIsOutput) outputExoPlayer else inputExoPlayer
                val passiveExo = if (activeStreamIsOutput) inputExoPlayer else outputExoPlayer
                val mp = fallbackMediaPlayer
                if (activeExo == null && mp == null) break

                val pos: Long? = try {
                    when {
                        activeExo != null -> activeExo.currentPosition.coerceAtLeast(0L)
                        mp != null && mp.isPlaying -> mp.currentPosition.toLong().coerceAtLeast(0L)
                        else -> null
                    }
                } catch (_: Exception) { null }

                val dur: Long = try {
                    when {
                        activeExo != null -> {
                            val d = activeExo.duration
                            if (d != C.TIME_UNSET && d > 0L) d else 0L
                        }
                        mp != null -> mp.duration.toLong().coerceAtLeast(0L)
                        else -> 0L
                    }
                } catch (_: Exception) { 0L }

                // Gently keep the muted companion stream synchronized if buffering introduced >350ms drift
                if (pos != null && passiveExo != null && !_uiState.value.isPlaybackPaused) {
                    try {
                        if (passiveExo.playbackState == Player.STATE_READY) {
                            val passivePos = passiveExo.currentPosition.coerceAtLeast(0L)
                            if (abs(passivePos - pos) > 350L) {
                                passiveExo.seekTo(pos)
                            }
                        }
                    } catch (_: Exception) {
                    }
                }

                if (pos != null) {
                    val isOut = activeStreamIsOutput
                    val hasDual = inputExoPlayer != null && outputExoPlayer != null
                    updateItem(itemId) { item ->
                        if (isOut) {
                            val nextDur = if (dur > 0L) dur else item.outputDurationMs
                            val nextInPos = if (hasDual) pos else item.inputPositionMs
                            if (item.outputPositionMs == pos && item.outputDurationMs == nextDur && item.inputPositionMs == nextInPos) {
                                item
                            } else {
                                item.copy(
                                    outputPositionMs = pos,
                                    outputDurationMs = nextDur,
                                    inputPositionMs = nextInPos
                                )
                            }
                        } else {
                            val nextDur = if (dur > 0L) dur else item.inputDurationMs
                            val nextOutPos = if (hasDual) pos else item.outputPositionMs
                            if (item.inputPositionMs == pos && item.inputDurationMs == nextDur && item.outputPositionMs == nextOutPos) {
                                item
                            } else {
                                item.copy(
                                    inputPositionMs = pos,
                                    inputDurationMs = nextDur,
                                    outputPositionMs = nextOutPos
                                )
                            }
                        }
                    }
                }
                delay(120L)
            }
        }
    }

    // =========================================================================
    // Conversion, Standalone Stream Extraction & Foreground Service Execution
    // =========================================================================

    fun cancelActiveConversion() {
        runCatching { SonusNativeEncoder.nativeRequestCancel() }
        activeConversionJob?.cancel()
        activeConversionJob = null
        EncodingForegroundService.stop(appContext)
        _uiState.update { state ->
            state.copy(
                isBatchRunning = false,
                queue = state.queue.map { item ->
                    if (item.status == JobStatus.PROCESSING) {
                        item.copy(
                            status = JobStatus.READY,
                            phase = ConversionPhase.IDLE,
                            stageLabel = "Cancelled",
                            isExtractingTask = false,
                            decodePercent = 0,
                            encodePercent = 0,
                            verifyPercent = 0
                        )
                    } else {
                        item
                    }
                }
            )
        }
    }

    fun convertSingle(id: String) {
        if (_uiState.value.isBatchRunning) return
        val item = _uiState.value.queue.firstOrNull { it.id == id } ?: return
        if (activePlaybackItemId == id) stopPlayback()
        activeConversionJob = viewModelScope.launch {
            _uiState.update { it.copy(isBatchRunning = true, statusBanner = null) }
            try {
                runItemConversion(item, _uiState.value.settings)
            } finally {
                EncodingForegroundService.stop(appContext)
                _uiState.update { it.copy(isBatchRunning = false) }
            }
        }
    }

    fun extractSingle(id: String) {
        if (_uiState.value.isBatchRunning) return
        val item = _uiState.value.queue.firstOrNull { it.id == id } ?: return
        if (activePlaybackItemId == id) stopPlayback()
        activeConversionJob = viewModelScope.launch {
            _uiState.update { it.copy(isBatchRunning = true, statusBanner = null) }
            try {
                runItemExtraction(item)
            } finally {
                EncodingForegroundService.stop(appContext)
                _uiState.update { it.copy(isBatchRunning = false) }
            }
        }
    }

    fun convertOrReencodeAll() {
        if (_uiState.value.isBatchRunning) return
        val snapshotSettings = _uiState.value.settings
        val ready = _uiState.value.queue.filter { it.status == JobStatus.READY || it.status == JobStatus.ERROR }
        val targets = if (ready.isNotEmpty()) {
            ready
        } else {
            _uiState.value.queue.filter { it.needsReencode(snapshotSettings) }
        }
        if (targets.isEmpty()) return

        activeConversionJob = viewModelScope.launch {
            _uiState.update { it.copy(isBatchRunning = true, statusBanner = null) }
            try {
                for (item in targets) {
                    if (!isActive) break
                    if (activePlaybackItemId == item.id) stopPlayback()
                    runItemConversion(item, snapshotSettings)
                }
            } finally {
                EncodingForegroundService.stop(appContext)
                _uiState.update { it.copy(isBatchRunning = false) }
            }
        }
    }

    fun extractAllVideos() {
        if (_uiState.value.isBatchRunning) return
        val targets = _uiState.value.queue.filter { it.isVideo }
        if (targets.isEmpty()) {
            showBanner("No video containers in queue to extract.")
            return
        }
        activeConversionJob = viewModelScope.launch {
            _uiState.update { it.copy(isBatchRunning = true, statusBanner = null) }
            try {
                for (item in targets) {
                    if (!isActive) break
                    if (activePlaybackItemId == item.id) stopPlayback()
                    runItemExtraction(item)
                }
            } finally {
                EncodingForegroundService.stop(appContext)
                _uiState.update { it.copy(isBatchRunning = false) }
            }
        }
    }

    private suspend fun runItemExtraction(item: AudioQueueItem) {
        val previousOutputFile: File? = item.output?.outputFile
        val verifyEnabled = _uiState.value.atomInspectionEnabled

        updateItem(item.id) {
            it.copy(
                status = JobStatus.PROCESSING,
                phase = ConversionPhase.DECODING,
                stageLabel = "Extracting audio stream (0%)",
                speedLabel = null,
                activeFormatLabel = "Extract",
                isExtractingTask = true,
                decodePercent = 0,
                encodePercent = 0,
                verifyPercent = 0,
                errorMessage = null,
                saveProgressPercent = null,
                savedLocation = null,
                savedUri = null,
                isExpanded = true
            )
        }

        EncodingForegroundService.updateProgress(
            appContext,
            item.displayName,
            "Extracting audio stream...",
            2,
            EncodingForegroundService.PHASE_EXTRACT
        )

        var lastServiceNotifPct = -1

        try {
            val latestItem = _uiState.value.queue.firstOrNull { it.id == item.id } ?: item
            val result = repository.extractAudioStream(
                sourceUri = latestItem.uri,
                originalName = latestItem.displayName,
                inputSizeBytes = latestItem.sizeBytes,
                preferredAudioStreamOrder = latestItem.processingOptions.selectedAudioStreamOrder,
                projectId = latestItem.id,
                atomInspectionEnabled = verifyEnabled,
                onProgress = { update ->
                    val pct = if (verifyEnabled) {
                        ((update.decodePercent * 90 + update.verifyPercent * 10) / 100).coerceIn(0, 100)
                    } else {
                        update.decodePercent.coerceIn(0, 100)
                    }
                    updateItem(item.id) {
                        it.copy(
                            phase = update.phase,
                            stageLabel = update.stageLabel,
                            speedLabel = null,
                            decodePercent = update.decodePercent,
                            encodePercent = update.encodePercent,
                            verifyPercent = update.verifyPercent
                        )
                    }
                    if (pct - lastServiceNotifPct >= 2 || pct == 100) {
                        lastServiceNotifPct = pct
                        EncodingForegroundService.updateProgress(
                            appContext,
                            latestItem.displayName,
                            update.stageLabel,
                            pct,
                            EncodingForegroundService.PHASE_EXTRACT
                        )
                    }
                }
            )
            if (previousOutputFile != null && previousOutputFile.absolutePath != result.outputFile.absolutePath) {
                try { previousOutputFile.delete() } catch (_: Exception) {}
            }
            val outProbe = withContext(Dispatchers.IO) {
                probeFileDurationAndDolby(result.outputFile)
            }
            updateItem(item.id) {
                val resolvedDur = when {
                    outProbe.durationMs > 0L -> outProbe.durationMs
                    result.durationMs > 0L -> result.durationMs
                    else -> it.inputDurationMs
                }
                it.copy(
                    status = JobStatus.COMPLETED,
                    phase = ConversionPhase.COMPLETED,
                    stageLabel = "Extracted",
                    isExtractingTask = false,
                    decodePercent = 100,
                    encodePercent = 100,
                    verifyPercent = if (verifyEnabled) 100 else 0,
                    output = result,
                    encodedSettings = null,
                    encodedTrackOrder = latestItem.processingOptions.selectedAudioStreamOrder,
                    outputDurationMs = resolvedDur,
                    outputFrameAlignBytes = outProbe.frameAlignBytes,
                    outputPositionMs = 0L,
                    errorMessage = null
                )
            }
            // Keep extracted audio right on the Extract page (do not auto-jump to Output)
        } catch (ce: CancellationException) {
            throw ce
        } catch (ex: Exception) {
            updateItem(item.id) {
                it.copy(
                    status = JobStatus.ERROR,
                    phase = ConversionPhase.ERROR,
                    stageLabel = "Error",
                    isExtractingTask = false,
                    decodePercent = 0,
                    encodePercent = 0,
                    verifyPercent = 0,
                    errorMessage = ex.message ?: "Unexpected audio extraction error."
                )
            }
        }
    }

    private suspend fun runItemConversion(item: AudioQueueItem, settings: EncodingSettings) {
        val previousOutputFile: File? = item.output?.outputFile
        val verifyEnabled = _uiState.value.atomInspectionEnabled

        updateItem(item.id) {
            it.copy(
                status = JobStatus.PROCESSING,
                phase = ConversionPhase.DECODING,
                stageLabel = "Decoding audio stream (0%)",
                speedLabel = null,
                activeFormatLabel = settings.format.shortLabel,
                isExtractingTask = false,
                decodePercent = 0,
                encodePercent = 0,
                verifyPercent = 0,
                errorMessage = null,
                saveProgressPercent = null,
                savedLocation = null,
                savedUri = null,
                isExpanded = true
            )
        }

        EncodingForegroundService.updateProgress(
            appContext,
            item.displayName,
            "Decoding audio...",
            2,
            EncodingForegroundService.PHASE_DECODE
        )

        var lastServiceNotifPct = -1

        try {
            val latestItem = _uiState.value.queue.firstOrNull { it.id == item.id } ?: item
            val result = repository.convertOnDevice(
                sourceUri = latestItem.uri,
                originalName = latestItem.displayName,
                inputSizeBytes = latestItem.sizeBytes,
                settings = settings,
                processingOptions = latestItem.processingOptions,
                metadataTags = latestItem.metadataTags,
                coverArtBytes = coverArtMap[latestItem.id],
                projectId = latestItem.id,
                atomInspectionEnabled = verifyEnabled,
                onProgress = { update ->
                    val overallPct = if (verifyEnabled) {
                        ((update.decodePercent * 45 + update.encodePercent * 45 + update.verifyPercent * 10) / 100)
                            .coerceIn(0, 100)
                    } else {
                        ((update.decodePercent + update.encodePercent) / 2).coerceIn(0, 100)
                    }
                    updateItem(item.id) {
                        it.copy(
                            phase = update.phase,
                            stageLabel = update.stageLabel,
                            speedLabel = null,
                            decodePercent = update.decodePercent,
                            encodePercent = update.encodePercent,
                            verifyPercent = update.verifyPercent
                        )
                    }
                    if (overallPct - lastServiceNotifPct >= 2 || overallPct == 100) {
                        lastServiceNotifPct = overallPct
                        val svcPhase = when (update.phase) {
                            ConversionPhase.DECODING -> EncodingForegroundService.PHASE_DECODE
                            else -> EncodingForegroundService.PHASE_ENCODE
                        }
                        EncodingForegroundService.updateProgress(
                            appContext,
                            latestItem.displayName,
                            update.stageLabel,
                            overallPct,
                            svcPhase
                        )
                    }
                }
            )
            if (previousOutputFile != null && previousOutputFile.absolutePath != result.outputFile.absolutePath) {
                try { previousOutputFile.delete() } catch (_: Exception) {}
            }
            val outProbe = withContext(Dispatchers.IO) {
                probeFileDurationAndDolby(result.outputFile)
            }
            updateItem(item.id) {
                val resolvedDur = when {
                    outProbe.durationMs > 0L -> outProbe.durationMs
                    result.durationMs > 0L -> result.durationMs
                    else -> it.inputDurationMs
                }
                it.copy(
                    status = JobStatus.COMPLETED,
                    phase = ConversionPhase.COMPLETED,
                    stageLabel = "Encoded",
                    isExtractingTask = false,
                    decodePercent = 100,
                    encodePercent = 100,
                    verifyPercent = if (verifyEnabled) 100 else 0,
                    output = result,
                    encodedSettings = settings,
                    encodedTrackOrder = latestItem.processingOptions.selectedAudioStreamOrder,
                    outputDurationMs = resolvedDur,
                    outputFrameAlignBytes = outProbe.frameAlignBytes,
                    outputPositionMs = 0L,
                    errorMessage = null
                )
            }
            val completedEventId = nextCompletedOutputEventId++
            _uiState.update { it.copy(completedOutputEventId = completedEventId) }
        } catch (ce: CancellationException) {
            throw ce
        } catch (ex: Exception) {
            updateItem(item.id) {
                it.copy(
                    status = JobStatus.ERROR,
                    phase = ConversionPhase.ERROR,
                    stageLabel = "Error",
                    isExtractingTask = false,
                    decodePercent = 0,
                    encodePercent = 0,
                    verifyPercent = 0,
                    errorMessage = ex.message ?: "Unexpected on-device encoding error."
                )
            }
        }
    }

    fun saveItemToMusic(id: String) {
        val item = _uiState.value.queue.firstOrNull { it.id == id } ?: return
        if (item.saveProgressPercent != null) return
        val output = item.output ?: return
        viewModelScope.launch {
            updateItem(id) { it.copy(saveProgressPercent = 5) }
            try {
                val saved = repository.saveToMusicFolder(output) { pct ->
                    updateItem(id) { it.copy(saveProgressPercent = pct.coerceIn(5, 99)) }
                }
                updateItem(id) {
                    it.copy(
                        saveProgressPercent = null,
                        savedLocation = saved.displayPath,
                        savedUri = saved.uri
                    )
                }
            } catch (ex: Exception) {
                updateItem(id) { it.copy(saveProgressPercent = null) }
                showBanner("Save failed: ${ex.message ?: "storage error"}")
            }
        }
    }

    /**
     * Quick-renames the pending output filename before saving/sharing while preserving
     * its container extension and resetting any prior saved-location state.
     */
    fun renameOutputFilename(id: String, newBaseName: String) {
        val cleanedBase = newBaseName
            .replace(Regex("[/\\\\:*?\"<>|\\r\\n]+"), "_")
            .trim()
            .trim('.')
        if (cleanedBase.isBlank()) return
        updateItem(id) { item ->
            val currentOut = item.output ?: return@updateItem item
            val currentName = currentOut.outputFilename
            val dotIdx = currentName.lastIndexOf('.')
            val ext = if (dotIdx > 0 && dotIdx < currentName.length - 1) {
                currentName.substring(dotIdx)
            } else {
                ""
            }
            val nextFilename = "$cleanedBase$ext"
            if (nextFilename == currentName) {
                item
            } else {
                item.copy(
                    output = currentOut.copy(outputFilename = nextFilename),
                    savedLocation = null,
                    savedUri = null
                )
            }
        }
    }

    /**
     * Stages an extracted audio file into a dedicated re-encode input slot and loads it
     * directly into the Encoder queue so the user can re-encode the extracted track.
     */
    fun loadExtractedOutputIntoEncoder(id: String, onReady: () -> Unit = {}) {
        val currentItem = _uiState.value.queue.firstOrNull { it.id == id } ?: return
        val extracted = currentItem.output ?: return
        if (!extracted.outputFile.exists()) {
            showBanner("Extracted file is no longer available in cache. Please extract again.")
            return
        }
        if (_uiState.value.isBatchRunning) {
            activeConversionJob?.cancel()
            activeConversionJob = null
            EncodingForegroundService.stop(appContext)
        }
        stopPlayback()

        val previousItems = _uiState.value.queue
        val desiredName = extracted.outputFilename
        val initialDuration = currentItem.outputDurationMs.takeIf { it > 0L } ?: extracted.durationMs

        viewModelScope.launch {
            try {
                val (stagedUri, stagedFile) = repository.stageFileForReencode(extracted.outputFile, desiredName)
                coverArtMap.clear()

                val newItem = AudioQueueItem(
                    id = UUID.randomUUID().toString(),
                    uri = stagedUri,
                    displayName = desiredName,
                    sizeBytes = stagedFile.length(),
                    isVideo = false,
                    inputDurationMs = initialDuration,
                    waveformPeaks = emptyList(),
                    isExpanded = true
                )

                _uiState.update { state ->
                    state.copy(
                        queue = listOf(newItem),
                        isBatchRunning = false,
                        statusBanner = null,
                        activeMediaInfoPage = null
                    )
                }

                onReady()

                if (previousItems.isNotEmpty()) {
                    launch(Dispatchers.IO) {
                        previousItems.forEach { old ->
                            repository.deleteProjectCache(
                                projectId = old.id,
                                outputFile = old.output?.outputFile,
                                clearAllIfQueueEmpty = true
                            )
                        }
                    }
                }

                val durProbe = withContext(Dispatchers.IO) {
                    probeFileDurationAndDolby(stagedFile)
                }
                val probe = repository.probeMediaDetails(stagedUri, desiredName)
                var accentArgb: Int? = null
                if (probe.coverArtBytes != null) {
                    coverArtMap[newItem.id] = probe.coverArtBytes
                    accentArgb = withContext(Dispatchers.Default) {
                        extractArtAccentArgb(probe.coverArtBytes)
                    }
                }
                updateItem(newItem.id) {
                    it.copy(
                        inputDurationMs = if (durProbe.durationMs > 0L) durProbe.durationMs else it.inputDurationMs,
                        inputFrameAlignBytes = durProbe.frameAlignBytes,
                        isVideo = false,
                        audioTracks = probe.audioTracks,
                        metadataTags = probe.tags,
                        waveformPeaks = emptyList(),
                        artAccentColorArgb = accentArgb ?: it.artAccentColorArgb,
                        coverArtRevision = if (probe.coverArtBytes != null) it.coverArtRevision + 1 else it.coverArtRevision
                    )
                }
            } catch (ex: Exception) {
                showBanner("Could not load extracted audio into encoder: ${ex.message ?: "file error"}")
            }
        }
    }

    fun openSavedFileIntentFor(id: String): Intent? {
        val item = _uiState.value.queue.firstOrNull { it.id == id } ?: return null
        val output = item.output ?: return null
        return repository.buildOpenSavedFileIntent(item.savedUri, output)
    }

    fun shareIntentFor(id: String): Intent? {
        val output = _uiState.value.queue.firstOrNull { it.id == id }?.output ?: return null
        return repository.buildShareIntent(output)
    }

    private fun updateItem(id: String, transform: (AudioQueueItem) -> AudioQueueItem) {
        _uiState.update { state ->
            state.copy(
                queue = state.queue.map { if (it.id == id) transform(it) else it }
            )
        }
    }

    override fun onCleared() {
        EncodingServiceBridge.setCancelHandler(null)
        runCatching { SonusNativeEncoder.nativeRequestCancel() }
        EncodingForegroundService.stop(appContext)
        activeConversionJob?.cancel()
        mediaInfoJob?.cancel()
        stopPlayback()
        super.onCleared()
    }

    companion object {
        private const val PREFS_NAME = "sonus_encoder_prefs"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
        private const val KEY_PALETTE_SEED = "palette_seed"
        private const val KEY_ATOM_INSPECTION = "atom_inspection_enabled"

        // ATSC A/52 Table 5.18: AC-3 frame sizes in 16-bit words for 48 kHz, 44.1 kHz, and 32 kHz
        private val AC3_FRAME_SIZE_WORDS_48K = intArrayOf(
            64, 64, 80, 80, 96, 96, 112, 112, 128, 128, 160, 160, 192, 192, 224, 224,
            256, 256, 320, 320, 384, 384, 448, 448, 512, 512, 640, 640, 768, 768, 896, 896,
            1024, 1024, 1152, 1152, 1280, 1280
        )
        private val AC3_FRAME_SIZE_WORDS_44K = intArrayOf(
            69, 70, 87, 88, 104, 105, 121, 122, 139, 140, 174, 175, 208, 209, 243, 244,
            278, 279, 348, 349, 417, 418, 487, 488, 557, 558, 696, 697, 835, 836, 975, 976,
            1114, 1115, 1253, 1254, 1393, 1394
        )
        private val AC3_FRAME_SIZE_WORDS_32K = intArrayOf(
            96, 96, 120, 120, 144, 144, 168, 168, 192, 192, 240, 240, 288, 288, 336, 336,
            384, 384, 480, 480, 576, 576, 672, 672, 768, 768, 960, 960, 1152, 1152, 1344, 1344,
            1536, 1536, 1728, 1728, 1920, 1920
        )
    }
}

/**
 * Custom RenderersFactory that:
 * 1. Prioritizes Android's Google software XAAC/AAC decoders (c2.android.xaac / c2.android.aac)
 *    for MPEG-D USAC & xHE-AAC streams (including 5.1 USAC) over OEM hardware decoders.
 * 2. Disables Android's aggressive MPEG-D DRC loudness attenuation (with safe retry fallback).
 * 3. Configures multichannel-to-stereo downmix BOTH inside the AAC/USAC decoder
 *    (KEY_AAC_MAX_OUTPUT_CHANNEL_COUNT = 2) AND inside DefaultAudioSink via
 *    ChannelMixingAudioProcessor (ITU-R BS.775 5.0/5.1/7.1 -> 2.0) so 5.1 USAC, 5.1 Opus,
 *    5.1 FLAC, and 5.1 Dolby always play cleanly on phone speakers & stereo headphones.
 */
private enum class DrcBypassMode {
    STRICT_OFF,
    COMPAT_OFF
}

@OptIn(UnstableApi::class)
private class DrcBypassRenderersFactory(
    context: Context,
    private val drcMode: DrcBypassMode = DrcBypassMode.STRICT_OFF
) : DefaultRenderersFactory(context) {

    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: androidx.media3.exoplayer.video.VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: ArrayList<Renderer>
    ) {
        // Audio-only player: never instantiate video codecs when playing audio from 4K/HDR MKV/MP4 inputs!
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean
    ): AudioSink {
        val mixer = ChannelMixingAudioProcessor().apply {
            // CRITICAL: Register 1ch and 2ch identity matrices! Without these, Media3's
            // ChannelMixingAudioProcessor throws UnhandledAudioFormatException on ALL mono & stereo streams!
            putChannelMixingMatrix(ChannelMixingMatrix(1, 1, floatArrayOf(1f)))
            putChannelMixingMatrix(
                ChannelMixingMatrix(
                    2,
                    2,
                    floatArrayOf(
                        1f, 0f,
                        0f, 1f
                    )
                )
            )
            // 3.0 (L, R, C) -> Stereo
            putChannelMixingMatrix(
                ChannelMixingMatrix(
                    3,
                    2,
                    floatArrayOf(
                        0.58f, 0.00f,
                        0.00f, 0.58f,
                        0.41f, 0.41f
                    )
                )
            )
            // 4.0 (FL, FR, SL, SR) -> Stereo
            putChannelMixingMatrix(
                ChannelMixingMatrix(
                    4,
                    2,
                    floatArrayOf(
                        0.55f, 0.00f,
                        0.00f, 0.55f,
                        0.45f, 0.00f,
                        0.00f, 0.45f
                    )
                )
            )
            // 5.0 (FL, FR, FC, SL, SR) -> Stereo (L, R)
            putChannelMixingMatrix(
                ChannelMixingMatrix(
                    5,
                    2,
                    floatArrayOf(
                        0.50f, 0.00f,
                        0.00f, 0.50f,
                        0.3536f, 0.3536f,
                        0.3536f, 0.00f,
                        0.00f, 0.3536f
                    )
                )
            )
            // 5.1 (FL, FR, FC, LFE, SL, SR) -> Stereo (L, R) ITU-R BS.775 normalized
            putChannelMixingMatrix(
                ChannelMixingMatrix(
                    6,
                    2,
                    floatArrayOf(
                        0.48f, 0.00f,
                        0.00f, 0.48f,
                        0.34f, 0.34f,
                        0.16f, 0.16f,
                        0.34f, 0.00f,
                        0.00f, 0.34f
                    )
                )
            )
            // 6.1 (7ch) -> Stereo
            putChannelMixingMatrix(
                ChannelMixingMatrix(
                    7,
                    2,
                    floatArrayOf(
                        0.45f, 0.00f,
                        0.00f, 0.45f,
                        0.32f, 0.32f,
                        0.15f, 0.15f,
                        0.30f, 0.30f,
                        0.30f, 0.00f,
                        0.00f, 0.30f
                    )
                )
            )
            // 7.1 (FL, FR, FC, LFE, BL, BR, SL, SR) -> Stereo (L, R)
            putChannelMixingMatrix(
                ChannelMixingMatrix(
                    8,
                    2,
                    floatArrayOf(
                        0.42f, 0.00f,
                        0.00f, 0.42f,
                        0.30f, 0.30f,
                        0.14f, 0.14f,
                        0.26f, 0.00f,
                        0.00f, 0.26f,
                        0.26f, 0.00f,
                        0.00f, 0.26f
                    )
                )
            )
        }
        return DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioOutputPlaybackParameters(enableAudioTrackPlaybackParams)
            .setAudioProcessors(arrayOf<AudioProcessor>(mixer))
            .build()
    }

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>
    ) {
        val usacAwareSelector = MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
            val infos = mediaCodecSelector.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
            if (mimeType == MimeTypes.AUDIO_AAC && infos.size > 1) {
                infos.sortedBy { info ->
                    val n = info.name.lowercase(Locale.US)
                    when {
                        n.contains("c2.android.xaac") -> 0
                        n.contains("c2.android.aac") -> 1
                        n.contains("omx.google.aac") -> 2
                        n.startsWith("c2.android.") -> 3
                        else -> 4
                    }
                }
            } else {
                infos
            }
        }

        val built = ArrayList<Renderer>()
        super.buildAudioRenderers(
            context,
            extensionRendererMode,
            usacAwareSelector,
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            built
        )
        for (renderer in built) {
            if (renderer is MediaCodecAudioRenderer) {
                out.add(
                    DrcBypassMediaCodecAudioRenderer(
                        context = context,
                        codecAdapterFactory = getCodecAdapterFactory(),
                        mediaCodecSelector = usacAwareSelector,
                        enableDecoderFallback = enableDecoderFallback,
                        eventHandler = eventHandler,
                        eventListener = eventListener,
                        audioSink = audioSink,
                        drcMode = drcMode
                    )
                )
            } else {
                out.add(renderer)
            }
        }
    }
}

@OptIn(UnstableApi::class)
private class DrcBypassMediaCodecAudioRenderer(
    context: Context,
    codecAdapterFactory: MediaCodecAdapter.Factory,
    mediaCodecSelector: MediaCodecSelector,
    enableDecoderFallback: Boolean,
    eventHandler: Handler?,
    eventListener: AudioRendererEventListener?,
    audioSink: AudioSink,
    private val drcMode: DrcBypassMode
) : MediaCodecAudioRenderer(
    context,
    codecAdapterFactory,
    mediaCodecSelector,
    enableDecoderFallback,
    eventHandler,
    eventListener,
    audioSink,
    /* loudnessCodecController= */ null as LoudnessCodecController?
) {
    override fun getMediaFormat(
        format: Format,
        codecMimeType: String,
        codecMaxInputSize: Int,
        codecOperatingRate: Float
    ): MediaFormat {
        val mediaFormat = super.getMediaFormat(format, codecMimeType, codecMaxInputSize, codecOperatingRate)
        if (codecMimeType == MimeTypes.AUDIO_AAC) {
            // Instruct Android's XAAC / FDK-AAC decoder to downmix 5.1 USAC to stereo cleanly
            // (values > stream channels are ignored by Android, so mono/stereo stay untouched).
            if (format.channelCount > 2 || format.channelCount == Format.NO_VALUE) {
                mediaFormat.setInteger(MediaFormat.KEY_AAC_MAX_OUTPUT_CHANNEL_COUNT, 2)
            }
            // Keep MPEG-D DRC loudness normalization strictly disabled in BOTH modes so xHE-AAC
            // plays back at exact 0 dB unity volume matching the original input.
            mediaFormat.setInteger(MediaFormat.KEY_AAC_DRC_TARGET_REFERENCE_LEVEL, -1)
            mediaFormat.setInteger(MediaFormat.KEY_AAC_DRC_ATTENUATION_FACTOR, 0)
            mediaFormat.setInteger(MediaFormat.KEY_AAC_DRC_BOOST_FACTOR, 0)
            mediaFormat.setInteger(MediaFormat.KEY_AAC_DRC_HEAVY_COMPRESSION, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                mediaFormat.setInteger(
                    MediaFormat.KEY_AAC_DRC_EFFECT_TYPE,
                    if (drcMode == DrcBypassMode.STRICT_OFF) -1 else 0
                )
            }
            if (drcMode == DrcBypassMode.STRICT_OFF && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                mediaFormat.setInteger(MediaFormat.KEY_AAC_DRC_ALBUM_MODE, 0)
            }
        }
        return mediaFormat
    }
}

/**
 * Wraps DefaultExtractorsFactory so raw Dolby (.ac3/.eac3/.ac4/.dts) streams that emit
 * SeekMap.Unseekable receive a frame-aligned byte-proportional SeekMap with accurate PTS rebasing.
 */
@OptIn(UnstableApi::class)
private class SeekableExtractorsFactory(
    private val knownDurationMs: Long,
    private val fileLengthBytes: Long,
    private val frameAlignBytes: Int
) : ExtractorsFactory {

    private val delegate = DefaultExtractorsFactory()
        .setConstantBitrateSeekingEnabled(true)

    override fun createExtractors(): Array<Extractor> {
        return delegate.createExtractors().map { wrap(it) }.toTypedArray()
    }

    override fun createExtractors(
        uri: Uri,
        responseHeaders: Map<String, List<String>>
    ): Array<Extractor> {
        return delegate.createExtractors(uri, responseHeaders).map { wrap(it) }.toTypedArray()
    }

    private fun wrap(extractor: Extractor): Extractor {
        if (knownDurationMs <= 0L || fileLengthBytes <= 0L) return extractor
        return SeekableExtractorWrapper(
            delegate = extractor,
            fallbackDurationUs = knownDurationMs * 1000L,
            fileLengthBytes = fileLengthBytes,
            frameAlignBytes = frameAlignBytes
        )
    }
}

@OptIn(UnstableApi::class)
private class SeekableExtractorWrapper(
    private val delegate: Extractor,
    private val fallbackDurationUs: Long,
    private val fileLengthBytes: Long,
    private val frameAlignBytes: Int
) : Extractor by delegate {
    private var substitutedLinearSeekMap = false
    private var pendingSeekTimeUs = 0L
    private var needsTimeRebase = false
    private var timeOffsetUs = 0L

    override fun init(output: ExtractorOutput) {
        delegate.init(
            object : ExtractorOutput by output {
                override fun track(id: Int, type: Int): TrackOutput {
                    val baseTrack = output.track(id, type)
                    return object : TrackOutput by baseTrack {
                        override fun sampleMetadata(
                            timeUs: Long,
                            flags: Int,
                            size: Int,
                            offset: Int,
                            cryptoData: TrackOutput.CryptoData?
                        ) {
                            var adjustedTimeUs = timeUs
                            if (substitutedLinearSeekMap && timeUs != C.TIME_UNSET) {
                                if (needsTimeRebase) {
                                    needsTimeRebase = false
                                    timeOffsetUs = pendingSeekTimeUs - timeUs
                                }
                                adjustedTimeUs = (timeUs + timeOffsetUs).coerceAtLeast(0L)
                            }
                            baseTrack.sampleMetadata(adjustedTimeUs, flags, size, offset, cryptoData)
                        }
                    }
                }

                override fun seekMap(seekMap: SeekMap) {
                    val invalidDur = seekMap.durationUs == C.TIME_UNSET || seekMap.durationUs <= 0L
                    if ((!seekMap.isSeekable || invalidDur) && fileLengthBytes > 0L && fallbackDurationUs > 0L) {
                        substitutedLinearSeekMap = true
                        output.seekMap(LinearByteSeekMap(fileLengthBytes, fallbackDurationUs, frameAlignBytes))
                    } else {
                        substitutedLinearSeekMap = false
                        output.seekMap(seekMap)
                    }
                }
            }
        )
    }

    override fun seek(position: Long, timeUs: Long) {
        if (substitutedLinearSeekMap) {
            pendingSeekTimeUs = timeUs.coerceAtLeast(0L)
            needsTimeRebase = true
            timeOffsetUs = 0L
        }
        delegate.seek(position, timeUs)
    }
}

@OptIn(UnstableApi::class)
private class LinearByteSeekMap(
    private val fileLengthBytes: Long,
    private val durationUs: Long,
    private val frameAlignBytes: Int
) : SeekMap {
    override fun isSeekable(): Boolean = fileLengthBytes > 0L && durationUs > 0L
    override fun getDurationUs(): Long = durationUs
    override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
        val clampedUs = timeUs.coerceIn(0L, durationUs)
        var bytePos = ((clampedUs.toDouble() / durationUs.toDouble()) * fileLengthBytes.toDouble())
            .toLong()
            .coerceIn(0L, (fileLengthBytes - 1L).coerceAtLeast(0L))
        if (frameAlignBytes > 1) {
            bytePos = (bytePos / frameAlignBytes.toLong()) * frameAlignBytes.toLong()
        }
        return SeekMap.SeekPoints(SeekPoint(clampedUs, bytePos))
    }
}
