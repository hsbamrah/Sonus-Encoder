package com.sonususac.app.ui

import android.app.Application
import android.content.Context
import android.content.Intent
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
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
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
import com.sonususac.app.audio.AndroidXheAacCapability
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
import com.sonususac.app.audio.LoudnessTarget
import com.sonususac.app.audio.MediaInfoInspector
import com.sonususac.app.audio.MediaInfoReport
import com.sonususac.app.audio.NativeAndroidXheAacEncoder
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
import java.util.UUID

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
    val isExpanded: Boolean = false,
    val inputDurationMs: Long = 0L,
    val outputDurationMs: Long = 0L,
    val inputPositionMs: Long = 0L,
    val outputPositionMs: Long = 0L,
    val status: JobStatus = JobStatus.READY,
    val phase: ConversionPhase = ConversionPhase.IDLE,
    val stageLabel: String = "Ready",
    val activeFormatLabel: String? = null,
    val isExtractingTask: Boolean = false,
    val decodePercent: Int = 0,
    val encodePercent: Int = 0,
    val output: ConversionOutput? = null,
    val encodedSettings: EncodingSettings? = null,
    val encodedTrackOrder: Int? = null,
    val saveProgressPercent: Int? = null,
    val savedLocation: String? = null,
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

@Immutable
data class MediaInfoPageState(
    val title: String,
    val sourceKind: String,
    val isLoading: Boolean = true,
    val report: MediaInfoReport? = null,
    val errorMessage: String? = null
)

@Immutable
data class ConverterUiState(
    val settings: EncodingSettings = EncodingSettings(),
    val bitrateInputText: String = "60",
    val queue: List<AudioQueueItem> = emptyList(),
    val isBatchRunning: Boolean = false,
    val statusBanner: String? = null,
    val statusBannerId: Long = 0L,
    val activePlaybackKey: String? = null,
    val isPlaybackPaused: Boolean = false,
    val activeMediaInfoPage: MediaInfoPageState? = null
)

@OptIn(UnstableApi::class)
class ConverterViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val repository = ConversionRepository(appContext)

    private val _uiState = MutableStateFlow(ConverterUiState())
    val uiState: StateFlow<ConverterUiState> = _uiState.asStateFlow()

    private val coverArtMap = HashMap<String, ByteArray>()

    private var exoPlayer: ExoPlayer? = null
    private var fallbackMediaPlayer: MediaPlayer? = null
    private var playbackTickerJob: Job? = null
    private var mediaInfoJob: Job? = null
    private var activeConversionJob: Job? = null
    private var nextBannerId = 1L

    init {
        EncodingServiceBridge.setCancelHandler {
            cancelActiveConversion()
        }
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

    fun dismissStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
    }

    // =========================================================================
    // Queue Management, Per-Item Track Picker & Metadata Tags
    // =========================================================================

    private fun probeDurationMs(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    private fun probeFileDurationMs(path: String): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(path)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    fun addAudioUris(uris: List<Uri>, fromShare: Boolean = false) {
        if (uris.isEmpty()) return
        val newItems = uris.mapIndexed { idx, uri ->
            val (name, size) = repository.queryFileInfo(uri)
            AudioQueueItem(
                id = UUID.randomUUID().toString(),
                uri = uri,
                displayName = name,
                sizeBytes = size,
                waveformPeaks = AudioDspProcessor.defaultWaveform(name, 40),
                isExpanded = idx == 0 && _uiState.value.queue.isEmpty()
            )
        }
        _uiState.update { state ->
            state.copy(
                queue = newItems + state.queue,
                statusBanner = null,
                activeMediaInfoPage = null
            )
        }
        if (fromShare) {
            val label = if (newItems.size == 1) {
                "Shared ${newItems.first().displayName}"
            } else {
                "Loaded ${newItems.size} shared files"
            }
            showBanner(label)
        }
        viewModelScope.launch {
            newItems.forEach { item ->
                val dur = withContext(Dispatchers.IO) { probeDurationMs(item.uri) }
                val probe = repository.probeMediaDetails(item.uri, item.displayName)
                if (probe.coverArtBytes != null) {
                    coverArtMap[item.id] = probe.coverArtBytes
                }
                updateItem(item.id) {
                    it.copy(
                        inputDurationMs = if (dur > 0L) dur else it.inputDurationMs,
                        isVideo = probe.isVideo,
                        audioTracks = probe.audioTracks,
                        metadataTags = probe.tags,
                        waveformPeaks = probe.waveformPeaks
                    )
                }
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
        showBanner("Updated metadata tags")
    }

    // =========================================================================
    // Encoding Settings & DSP Controls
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
        val refChannels = nextChannels.count ?: 2
        val effective = EncodingCatalog.resolveTargetBitrateKbps(normalized, refChannels)

        _uiState.update { state ->
            state.copy(
                settings = normalized,
                bitrateInputText = if (effective > 0) effective.toString() else "Lossless"
            )
        }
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
        val channels = current.channels.count ?: 2
        val effective = EncodingCatalog.effectiveBitrateKbps(
            preset.stereoKbps,
            channels,
            current.format,
            current.xheAacEngine
        )

        _uiState.update { state ->
            state.copy(
                settings = state.settings.copy(
                    presetCode = preset.code,
                    customBitrateKbps = null
                ),
                bitrateInputText = effective.toString()
            )
        }
    }

    fun updateManualBitrateText(raw: String) {
        val digits = raw.filter { it.isDigit() }.take(4)
        val parsed = digits.toIntOrNull()
        val current = _uiState.value.settings
        val channels = current.channels.count ?: 2

        if (parsed != null && parsed > 0) {
            val snapped = EncodingCatalog.nearestPresetForBitrate(
                current.format,
                parsed,
                channels,
                current.xheAacEngine
            )
            val customKbps = if (EncodingCatalog.supportsCustomBitrate(current)) {
                val range = EncodingCatalog.bitrateRangeFor(
                    current.format,
                    channels,
                    current.xheAacEngine
                )
                parsed.coerceIn(range.first, range.last)
            } else {
                null
            }
            _uiState.update { state ->
                state.copy(
                    bitrateInputText = digits,
                    settings = state.settings.copy(
                        presetCode = snapped.code,
                        customBitrateKbps = customKbps
                    )
                )
            }
        } else {
            _uiState.update { it.copy(bitrateInputText = digits) }
        }
    }

    fun selectSampleRate(option: SampleRateOption) {
        _uiState.update { state ->
            state.copy(settings = state.settings.copy(sampleRate = option))
        }
    }

    fun selectChannels(option: ChannelOption) {
        val current = _uiState.value.settings
        val preset = EncodingCatalog.presetForCode(current)
        val effective = EncodingCatalog.effectiveBitrateKbps(
            preset.stereoKbps,
            option.count ?: 2,
            current.format,
            current.xheAacEngine
        )
        _uiState.update { state ->
            state.copy(
                settings = state.settings.copy(
                    channels = option,
                    customBitrateKbps = null
                ),
                bitrateInputText = if (effective > 0) effective.toString() else "Lossless"
            )
        }
    }

    fun selectContainer(container: ContainerFormat) {
        _uiState.update { state ->
            state.copy(settings = state.settings.copy(container = container))
        }
    }

    fun selectLoudnessTarget(target: LoudnessTarget) {
        _uiState.update { state ->
            state.copy(settings = state.settings.copy(loudnessTarget = target))
        }
    }

    fun toggleTrimSilence() {
        _uiState.update { state ->
            state.copy(settings = state.settings.copy(trimSilence = !state.settings.trimSilence))
        }
    }

    fun togglePreserveMetadata() {
        _uiState.update { state ->
            state.copy(settings = state.settings.copy(preserveMetadata = !state.settings.preserveMetadata))
        }
    }

    fun removeItem(id: String) {
        val target = _uiState.value.queue.firstOrNull { it.id == id }
        val wasProcessing = target?.status == JobStatus.PROCESSING
        if (wasProcessing) {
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

    fun openExternalMediaInfo(uri: Uri) {
        val (name, size) = repository.queryFileInfo(uri)
        mediaInfoJob?.cancel()
        _uiState.update {
            it.copy(
                activeMediaInfoPage = MediaInfoPageState(
                    title = name,
                    sourceKind = "Shared Media",
                    isLoading = true
                )
            )
        }
        mediaInfoJob = viewModelScope.launch {
            try {
                val report = repository.inspectInputMediaInfo(uri, name, size)
                _uiState.update { state ->
                    val current = state.activeMediaInfoPage ?: return@update state
                    state.copy(
                        activeMediaInfoPage = current.copy(
                            isLoading = false,
                            report = report.copy(sourceKind = "Shared Media"),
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
                            errorMessage = ex.message ?: "Failed to inspect shared file with MediaInfo."
                        )
                    )
                }
            }
        }
    }

    fun openInputMediaInfo(id: String) {
        val item = _uiState.value.queue.firstOrNull { it.id == id } ?: return
        mediaInfoJob?.cancel()
        _uiState.update {
            it.copy(
                activeMediaInfoPage = MediaInfoPageState(
                    title = item.displayName,
                    sourceKind = "Input Media",
                    isLoading = true
                )
            )
        }
        mediaInfoJob = viewModelScope.launch {
            try {
                val report = repository.inspectInputMediaInfo(item.uri, item.displayName, item.sizeBytes)
                _uiState.update { state ->
                    val current = state.activeMediaInfoPage ?: return@update state
                    state.copy(
                        activeMediaInfoPage = current.copy(isLoading = false, report = report, errorMessage = null)
                    )
                }
            } catch (ex: Exception) {
                _uiState.update { state ->
                    val current = state.activeMediaInfoPage ?: return@update state
                    state.copy(
                        activeMediaInfoPage = current.copy(
                            isLoading = false,
                            report = null,
                            errorMessage = ex.message ?: "Failed to inspect input media with MediaInfo."
                        )
                    )
                }
            }
        }
    }

    fun openOutputMediaInfo(id: String) {
        val output = _uiState.value.queue.firstOrNull { it.id == id }?.output ?: return
        mediaInfoJob?.cancel()
        _uiState.update {
            it.copy(
                activeMediaInfoPage = MediaInfoPageState(
                    title = output.outputFilename,
                    sourceKind = if (output.isExtractedStream) "Extracted Audio" else "Encoded Output",
                    isLoading = true
                )
            )
        }
        mediaInfoJob = viewModelScope.launch {
            try {
                val report = repository.inspectOutputMediaInfo(output.outputFile, output.outputFilename)
                _uiState.update { state ->
                    val current = state.activeMediaInfoPage ?: return@update state
                    state.copy(
                        activeMediaInfoPage = current.copy(isLoading = false, report = report, errorMessage = null)
                    )
                }
            } catch (ex: Exception) {
                _uiState.update { state ->
                    val current = state.activeMediaInfoPage ?: return@update state
                    state.copy(
                        activeMediaInfoPage = current.copy(
                            isLoading = false,
                            report = null,
                            errorMessage = ex.message ?: "Failed to inspect output file with MediaInfo."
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
    // Playback, Waveform Scrubbing (with Dolby CBR SeekMap + xHE-AAC DRC Bypass)
    // =========================================================================

    fun togglePlayInput(id: String) {
        val key = "$id:input"
        val currentState = _uiState.value
        if (currentState.activePlaybackKey == key) {
            togglePauseResumeActive()
            return
        }
        val item = currentState.queue.firstOrNull { it.id == id } ?: return
        startExoPlayback(
            key = key,
            itemId = id,
            isOutput = false,
            mediaItem = MediaItem.fromUri(item.uri),
            startPositionMs = item.inputPositionMs,
            knownDurationMs = item.inputDurationMs,
            fileLengthBytes = item.sizeBytes
        )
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
        val knownDur = item.outputDurationMs
            .takeIf { it > 0L }
            ?: item.output.durationMs.takeIf { it > 0L }
            ?: item.inputDurationMs
        startExoPlayback(
            key = key,
            itemId = id,
            isOutput = true,
            mediaItem = MediaItem.fromUri(Uri.fromFile(outputFile)),
            startPositionMs = item.outputPositionMs,
            outputFilePath = outputFile.absolutePath,
            knownDurationMs = knownDur,
            fileLengthBytes = outputFile.length()
        )
    }

    /**
     * Compact one-tap A/B compare: flips cleanly between Input (A) and Output (B)
     * at the exact same timestamp.
     */
    fun toggleAbCompare(id: String) {
        val state = _uiState.value
        val item = state.queue.firstOrNull { it.id == id } ?: return
        val outputFile = item.output?.outputFile ?: return
        val currentlyOutput = state.activePlaybackKey == "$id:output"
        val syncPosMs = if (currentlyOutput) item.outputPositionMs else item.inputPositionMs

        updateItem(id) {
            it.copy(inputPositionMs = syncPosMs, outputPositionMs = syncPosMs)
        }
        if (currentlyOutput) {
            startExoPlayback(
                key = "$id:input",
                itemId = id,
                isOutput = false,
                mediaItem = MediaItem.fromUri(item.uri),
                startPositionMs = syncPosMs,
                knownDurationMs = item.inputDurationMs,
                fileLengthBytes = item.sizeBytes
            )
        } else {
            val knownDur = item.outputDurationMs
                .takeIf { it > 0L }
                ?: item.output.durationMs.takeIf { it > 0L }
                ?: item.inputDurationMs
            startExoPlayback(
                key = "$id:output",
                itemId = id,
                isOutput = true,
                mediaItem = MediaItem.fromUri(Uri.fromFile(outputFile)),
                startPositionMs = syncPosMs,
                outputFilePath = outputFile.absolutePath,
                knownDurationMs = knownDur,
                fileLengthBytes = outputFile.length()
            )
        }
    }

    fun seekInput(id: String, positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        updateItem(id) { item ->
            val maxDur = item.inputDurationMs
            val target = if (maxDur > 0L) clamped.coerceIn(0L, maxDur) else clamped
            item.copy(inputPositionMs = target)
        }
        if (_uiState.value.activePlaybackKey == "$id:input") {
            try { exoPlayer?.seekTo(clamped) } catch (_: Exception) {}
        }
    }

    fun seekOutput(id: String, positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        updateItem(id) { item ->
            val maxDur = item.outputDurationMs.takeIf { it > 0L } ?: item.inputDurationMs
            val target = if (maxDur > 0L) clamped.coerceIn(0L, maxDur) else clamped
            item.copy(outputPositionMs = target)
        }
        if (_uiState.value.activePlaybackKey == "$id:output") {
            try {
                exoPlayer?.seekTo(clamped)
                fallbackMediaPlayer?.seekTo(clamped.toInt())
            } catch (_: Exception) {}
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
                    val activeKey = _uiState.value.activePlaybackKey
                    if (activeKey != null) {
                        val parts = activeKey.split(":")
                        if (parts.size == 2) startPositionTicker(parts[0], parts[1] == "output")
                    }
                }
            } catch (_: Exception) {
                stopPlayback()
            }
            return
        }

        val player = exoPlayer ?: run {
            stopPlayback()
            return
        }
        try {
            if (player.isPlaying) {
                player.pause()
                playbackTickerJob?.cancel()
                _uiState.update { it.copy(isPlaybackPaused = true) }
            } else {
                player.play()
                _uiState.update { it.copy(isPlaybackPaused = false) }
                val activeKey = _uiState.value.activePlaybackKey
                if (activeKey != null) {
                    val parts = activeKey.split(":")
                    if (parts.size == 2) startPositionTicker(parts[0], parts[1] == "output")
                }
            }
        } catch (_: Exception) {
            stopPlayback()
        }
    }

    private fun releasePlayersOnly() {
        playbackTickerJob?.cancel()
        playbackTickerJob = null
        try { exoPlayer?.stop() } catch (_: Exception) {}
        try { exoPlayer?.release() } catch (_: Exception) {}
        exoPlayer = null

        try { if (fallbackMediaPlayer?.isPlaying == true) fallbackMediaPlayer?.stop() } catch (_: Exception) {}
        try { fallbackMediaPlayer?.release() } catch (_: Exception) {}
        fallbackMediaPlayer = null
    }

    fun stopPlayback() {
        val prevKey = _uiState.value.activePlaybackKey
        releasePlayersOnly()
        _uiState.update { it.copy(activePlaybackKey = null, isPlaybackPaused = false) }
        if (prevKey != null) {
            val parts = prevKey.split(":")
            if (parts.size == 2) {
                val id = parts[0]
                val isOutput = parts[1] == "output"
                updateItem(id) { item ->
                    if (isOutput) item.copy(outputPositionMs = 0L) else item.copy(inputPositionMs = 0L)
                }
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun startExoPlayback(
        key: String,
        itemId: String,
        isOutput: Boolean,
        mediaItem: MediaItem,
        startPositionMs: Long,
        outputFilePath: String? = null,
        knownDurationMs: Long = 0L,
        fileLengthBytes: Long = 0L
    ) {
        releasePlayersOnly()

        try {
            // Custom RenderersFactory disables Android's aggressive MPEG-D DRC loudness attenuation
            // on xHE-AAC / USAC playback so volume matches mpv / FFmpeg players.
            val renderersFactory = DrcBypassRenderersFactory(appContext)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)

            // Custom ExtractorsFactory guarantees seekability on raw extracted Dolby (.ac3/.eac3/.ac4/.dts)
            // streams where Media3's default Ac3Extractor otherwise emits SeekMap.Unseekable.
            val extractorsFactory = SeekableExtractorsFactory(
                knownDurationMs = knownDurationMs,
                fileLengthBytes = fileLengthBytes
            )
            val mediaSourceFactory = DefaultMediaSourceFactory(appContext, extractorsFactory)

            val audioAttrs = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build()

            val player = ExoPlayer.Builder(appContext, renderersFactory)
                .setMediaSourceFactory(mediaSourceFactory)
                .setAudioAttributes(audioAttrs, true)
                .build()

            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) {
                        val dur = player.duration
                        if (dur != C.TIME_UNSET && dur > 0L) {
                            updateItem(itemId) { item ->
                                if (isOutput) item.copy(outputDurationMs = dur) else item.copy(inputDurationMs = dur)
                            }
                        }
                    } else if (playbackState == Player.STATE_ENDED) {
                        stopPlayback()
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (isOutput && outputFilePath != null) {
                        startFallbackMediaPlayer(key, itemId, outputFilePath, startPositionMs)
                    } else {
                        stopPlayback()
                        showBanner("Playback failed: ${error.localizedMessage ?: "unsupported audio format"}")
                    }
                }
            })

            player.setMediaItem(mediaItem)
            if (startPositionMs > 0L) player.seekTo(startPositionMs)
            player.prepare()
            player.play()
            exoPlayer = player

            _uiState.update { it.copy(activePlaybackKey = key, isPlaybackPaused = false) }
            startPositionTicker(itemId, isOutput)
        } catch (ex: Exception) {
            if (isOutput && outputFilePath != null) {
                startFallbackMediaPlayer(key, itemId, outputFilePath, startPositionMs)
            } else {
                releasePlayersOnly()
                _uiState.update { it.copy(activePlaybackKey = null, isPlaybackPaused = false) }
                showBanner("Playback failed: ${ex.message ?: "unsupported audio format"}")
            }
        }
    }

    private fun startFallbackMediaPlayer(
        key: String,
        itemId: String,
        filePath: String,
        startPositionMs: Long
    ) {
        releasePlayersOnly()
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
                startPositionTicker(itemId, isOutput = true)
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

    private fun startPositionTicker(itemId: String, isOutput: Boolean) {
        playbackTickerJob?.cancel()
        playbackTickerJob = viewModelScope.launch {
            while (isActive) {
                val exo = exoPlayer
                val mp = fallbackMediaPlayer
                if (exo == null && mp == null) break

                val pos: Long? = try {
                    when {
                        exo != null -> exo.currentPosition.coerceAtLeast(0L)
                        mp != null && mp.isPlaying -> mp.currentPosition.toLong().coerceAtLeast(0L)
                        else -> null
                    }
                } catch (_: Exception) { null }
                val dur: Long = try {
                    when {
                        exo != null -> {
                            val d = exo.duration
                            if (d != C.TIME_UNSET && d > 0L) d else 0L
                        }
                        mp != null -> mp.duration.toLong().coerceAtLeast(0L)
                        else -> 0L
                    }
                } catch (_: Exception) { 0L }

                if (pos != null) {
                    updateItem(itemId) { item ->
                        if (isOutput) {
                            val nextDur = if (dur > 0L) dur else item.outputDurationMs
                            if (item.outputPositionMs == pos && item.outputDurationMs == nextDur) item
                            else item.copy(outputPositionMs = pos, outputDurationMs = nextDur)
                        } else {
                            val nextDur = if (dur > 0L) dur else item.inputDurationMs
                            if (item.inputPositionMs == pos && item.inputDurationMs == nextDur) item
                            else item.copy(inputPositionMs = pos, inputDurationMs = nextDur)
                        }
                    }
                }
                delay(150L)
            }
        }
    }

    // =========================================================================
    // Conversion, Standalone Stream Extraction & Foreground Service Execution
    // =========================================================================

    fun cancelActiveConversion() {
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
                            encodePercent = 0
                        )
                    } else {
                        item
                    }
                }
            )
        }
        showBanner("Operation cancelled.")
    }

    fun convertSingle(id: String) {
        if (_uiState.value.isBatchRunning) return
        val item = _uiState.value.queue.firstOrNull { it.id == id } ?: return
        if (_uiState.value.activePlaybackKey == "$id:output") stopPlayback()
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

    /**
     * Standalone lossless audio extraction from video containers (kept separate from codecs).
     */
    fun extractSingle(id: String) {
        if (_uiState.value.isBatchRunning) return
        val item = _uiState.value.queue.firstOrNull { it.id == id } ?: return
        if (_uiState.value.activePlaybackKey == "$id:output") stopPlayback()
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

    /**
     * Converts ready/errored items; if all items are already encoded and encoding settings
     * or selected tracks changed since last encode, re-encodes those modified items.
     */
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
                    if (_uiState.value.activePlaybackKey == "${item.id}:output") stopPlayback()
                    runItemConversion(item, snapshotSettings)
                }
            } finally {
                EncodingForegroundService.stop(appContext)
                _uiState.update { it.copy(isBatchRunning = false) }
            }
        }
    }

    private suspend fun runItemExtraction(item: AudioQueueItem) {
        val previousOutputFile: File? = item.output?.outputFile

        updateItem(item.id) {
            it.copy(
                status = JobStatus.PROCESSING,
                phase = ConversionPhase.DECODING,
                stageLabel = "Extracting audio stream (0%)",
                activeFormatLabel = "Extract",
                isExtractingTask = true,
                decodePercent = 0,
                encodePercent = 0,
                errorMessage = null,
                saveProgressPercent = null,
                savedLocation = null,
                isExpanded = true
            )
        }

        EncodingForegroundService.updateProgress(
            appContext,
            item.displayName,
            "Extracting audio stream...",
            2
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
                onProgress = { update ->
                    updateItem(item.id) {
                        it.copy(
                            phase = update.phase,
                            stageLabel = update.stageLabel,
                            decodePercent = update.decodePercent,
                            encodePercent = update.encodePercent
                        )
                    }
                    val pct = update.decodePercent.coerceIn(0, 100)
                    if (pct - lastServiceNotifPct >= 4 || pct == 100) {
                        lastServiceNotifPct = pct
                        EncodingForegroundService.updateProgress(
                            appContext,
                            latestItem.displayName,
                            update.stageLabel,
                            pct
                        )
                    }
                }
            )
            if (previousOutputFile != null && previousOutputFile.absolutePath != result.outputFile.absolutePath) {
                try { previousOutputFile.delete() } catch (_: Exception) {}
            }
            val probedOutputDuration = withContext(Dispatchers.IO) {
                probeFileDurationMs(result.outputFile.absolutePath)
            }
            updateItem(item.id) {
                val resolvedDur = when {
                    probedOutputDuration > 0L -> probedOutputDuration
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
                    output = result,
                    encodedSettings = null,
                    encodedTrackOrder = latestItem.processingOptions.selectedAudioStreamOrder,
                    outputDurationMs = resolvedDur,
                    outputPositionMs = 0L,
                    errorMessage = null
                )
            }
            showBanner("Extracted ${result.outputFilename}")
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
                    errorMessage = ex.message ?: "Unexpected audio extraction error."
                )
            }
        }
    }

    private suspend fun runItemConversion(item: AudioQueueItem, settings: EncodingSettings) {
        val previousOutputFile: File? = item.output?.outputFile

        updateItem(item.id) {
            it.copy(
                status = JobStatus.PROCESSING,
                phase = ConversionPhase.DECODING,
                stageLabel = "Decoding audio stream (0%)",
                activeFormatLabel = settings.format.shortLabel,
                isExtractingTask = false,
                decodePercent = 0,
                encodePercent = 0,
                errorMessage = null,
                saveProgressPercent = null,
                savedLocation = null,
                isExpanded = true
            )
        }

        EncodingForegroundService.updateProgress(
            appContext,
            item.displayName,
            "Decoding audio...",
            2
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
                onProgress = { update ->
                    updateItem(item.id) {
                        it.copy(
                            phase = update.phase,
                            stageLabel = update.stageLabel,
                            decodePercent = update.decodePercent,
                            encodePercent = update.encodePercent
                        )
                    }
                    val overallPct = ((update.decodePercent + update.encodePercent) / 2).coerceIn(0, 100)
                    if (overallPct - lastServiceNotifPct >= 4 || overallPct == 100) {
                        lastServiceNotifPct = overallPct
                        EncodingForegroundService.updateProgress(
                            appContext,
                            latestItem.displayName,
                            update.stageLabel,
                            overallPct
                        )
                    }
                }
            )
            if (previousOutputFile != null && previousOutputFile.absolutePath != result.outputFile.absolutePath) {
                try { previousOutputFile.delete() } catch (_: Exception) {}
            }
            val probedOutputDuration = withContext(Dispatchers.IO) {
                probeFileDurationMs(result.outputFile.absolutePath)
            }
            updateItem(item.id) {
                val resolvedDur = when {
                    probedOutputDuration > 0L -> probedOutputDuration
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
                    output = result,
                    encodedSettings = settings,
                    encodedTrackOrder = latestItem.processingOptions.selectedAudioStreamOrder,
                    outputDurationMs = resolvedDur,
                    outputPositionMs = 0L,
                    errorMessage = null
                )
            }
            showBanner("Encoded ${result.outputFilename}")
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
                val path = repository.saveToMusicFolder(output) { pct ->
                    updateItem(id) { it.copy(saveProgressPercent = pct.coerceIn(5, 99)) }
                }
                updateItem(id) { it.copy(saveProgressPercent = null, savedLocation = path) }
                showBanner("Saved to $path")
            } catch (ex: Exception) {
                updateItem(id) { it.copy(saveProgressPercent = null) }
                showBanner("Save failed: ${ex.message ?: "storage error"}")
            }
        }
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
        EncodingForegroundService.stop(appContext)
        activeConversionJob?.cancel()
        mediaInfoJob?.cancel()
        stopPlayback()
        super.onCleared()
    }
}

/**
 * Custom RenderersFactory that disables Android's MPEG-D DRC loudness attenuation on AAC /
 * xHE-AAC / USAC decoders so playback loudness matches desktop players like mpv / FFmpeg.
 */
@OptIn(UnstableApi::class)
private class DrcBypassRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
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
        val built = ArrayList<Renderer>()
        super.buildAudioRenderers(
            context,
            extensionRendererMode,
            mediaCodecSelector,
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
                        mediaCodecSelector = mediaCodecSelector,
                        enableDecoderFallback = enableDecoderFallback,
                        eventHandler = eventHandler,
                        eventListener = eventListener,
                        audioSink = audioSink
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
    audioSink: AudioSink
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
            // -1 disables loudness normalization (prevents Android's -16/-24 LKFS drop on xHE-AAC/USAC)
            mediaFormat.setInteger(MediaFormat.KEY_AAC_DRC_TARGET_REFERENCE_LEVEL, -1)
            mediaFormat.setInteger(MediaFormat.KEY_AAC_DRC_ATTENUATION_FACTOR, 0)
            mediaFormat.setInteger(MediaFormat.KEY_AAC_DRC_BOOST_FACTOR, 0)
            mediaFormat.setInteger(MediaFormat.KEY_AAC_DRC_HEAVY_COMPRESSION, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                // -1 = EFFECT_TYPE_OFF: disables MPEG-D dynamic range compression completely
                mediaFormat.setInteger(MediaFormat.KEY_AAC_DRC_EFFECT_TYPE, -1)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                mediaFormat.setInteger(MediaFormat.KEY_AAC_DRC_ALBUM_MODE, 0)
            }
        }
        return mediaFormat
    }
}

/**
 * Wraps DefaultExtractorsFactory so raw extracted Dolby (.ac3/.eac3/.ac4/.dts) files that emit
 * SeekMap.Unseekable automatically receive a byte-proportional SeekMap using the known duration
 * and file length, keeping ExoPlayer's scrubber responsive on every extracted file.
 */
@OptIn(UnstableApi::class)
private class SeekableExtractorsFactory(
    private val knownDurationMs: Long,
    private val fileLengthBytes: Long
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
        return SeekableExtractorWrapper(extractor, knownDurationMs * 1000L, fileLengthBytes)
    }
}

@OptIn(UnstableApi::class)
private class SeekableExtractorWrapper(
    private val delegate: Extractor,
    private val fallbackDurationUs: Long,
    private val fileLengthBytes: Long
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
                                    timeOffsetUs = if (
                                        pendingSeekTimeUs > 0L &&
                                        timeUs < pendingSeekTimeUs - 500_000L
                                    ) {
                                        pendingSeekTimeUs - timeUs
                                    } else {
                                        0L
                                    }
                                }
                                adjustedTimeUs = timeUs + timeOffsetUs
                            }
                            baseTrack.sampleMetadata(adjustedTimeUs, flags, size, offset, cryptoData)
                        }
                    }
                }

                override fun seekMap(seekMap: SeekMap) {
                    if (!seekMap.isSeekable && fileLengthBytes > 0L && fallbackDurationUs > 0L) {
                        substitutedLinearSeekMap = true
                        output.seekMap(LinearByteSeekMap(fileLengthBytes, fallbackDurationUs))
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
    private val durationUs: Long
) : SeekMap {
    override fun isSeekable(): Boolean = fileLengthBytes > 0L && durationUs > 0L
    override fun getDurationUs(): Long = durationUs
    override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
        val clampedUs = timeUs.coerceIn(0L, durationUs)
        val bytePos = ((clampedUs.toDouble() / durationUs.toDouble()) * fileLengthBytes.toDouble())
            .toLong()
            .coerceIn(0L, (fileLengthBytes - 1L).coerceAtLeast(0L))
        return SeekMap.SeekPoints(SeekPoint(clampedUs, bytePos))
    }
}
