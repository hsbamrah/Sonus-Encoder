package com.sonususac.app.ui

import android.app.Application
import android.content.Intent
import android.media.AudioAttributes as AndroidAudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import com.sonususac.app.audio.AndroidXheAacCapability
import com.sonususac.app.audio.ChannelOption
import com.sonususac.app.audio.ContainerFormat
import com.sonususac.app.audio.ConversionOutput
import com.sonususac.app.audio.ConversionPhase
import com.sonususac.app.audio.ConversionRepository
import com.sonususac.app.audio.EncodingCatalog
import com.sonususac.app.audio.EncodingSettings
import com.sonususac.app.audio.MediaInfoInspector
import com.sonususac.app.audio.MediaInfoReport
import com.sonususac.app.audio.NativeAndroidXheAacEncoder
import com.sonususac.app.audio.SampleRateOption
import com.sonususac.app.audio.TargetFormat
import com.sonususac.app.audio.XheAacEngine
import com.sonususac.app.nativebridge.SonusNativeEncoder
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
    val inputDurationMs: Long = 0L,
    val outputDurationMs: Long = 0L,
    val inputPositionMs: Long = 0L,
    val outputPositionMs: Long = 0L,
    val status: JobStatus = JobStatus.READY,
    val phase: ConversionPhase = ConversionPhase.IDLE,
    val stageLabel: String = "Ready",
    val activeFormatLabel: String? = null,
    val decodePercent: Int = 0,
    val encodePercent: Int = 0,
    val output: ConversionOutput? = null,
    val savedLocation: String? = null,
    val errorMessage: String? = null
)

@Immutable
data class EncoderVersionInfo(
    val exhaleVersion: String,
    val opusVersion: String,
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

    private var exoPlayer: ExoPlayer? = null
    private var fallbackMediaPlayer: MediaPlayer? = null
    private var playbackTickerJob: Job? = null
    private var mediaInfoJob: Job? = null
    private var nextBannerId = 1L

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

    private fun probeDurationMs(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(appContext, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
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
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    fun addAudioUris(uris: List<Uri>, fromShare: Boolean = false) {
        if (uris.isEmpty()) return
        val newItems = uris.map { uri ->
            val (name, size) = repository.queryFileInfo(uri)
            AudioQueueItem(
                id = UUID.randomUUID().toString(),
                uri = uri,
                displayName = name,
                sizeBytes = size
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
                if (dur > 0L) {
                    updateItem(item.id) { it.copy(inputDurationMs = dur) }
                }
            }
        }
    }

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
                bitrateInputText = effective.toString()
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
            val customKbps = when {
                current.format == TargetFormat.OPUS ->
                    parsed.coerceIn(EncodingCatalog.OPUS_MIN_KBPS, EncodingCatalog.OPUS_MAX_KBPS)

                EncodingCatalog.isAndroidNativeXheAac(current) ->
                    parsed.coerceIn(EncodingCatalog.ANDROID_XHE_MIN_KBPS, EncodingCatalog.ANDROID_XHE_MAX_KBPS)

                else -> null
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
                bitrateInputText = effective.toString()
            )
        }
    }

    fun selectContainer(container: ContainerFormat) {
        _uiState.update { state ->
            state.copy(settings = state.settings.copy(container = container))
        }
    }

    fun resetSettings() {
        _uiState.update { state ->
            state.copy(
                settings = EncodingSettings(),
                bitrateInputText = "60"
            )
        }
    }

    fun removeItem(id: String) {
        val activeKey = _uiState.value.activePlaybackKey
        if (activeKey != null && activeKey.startsWith("$id:")) {
            stopPlayback()
        }
        _uiState.update { state ->
            val target = state.queue.firstOrNull { it.id == id }
            target?.output?.outputFile?.delete()
            state.copy(queue = state.queue.filterNot { it.id == id })
        }
    }

    // =========================================================================
    // MediaInfo Inspector Page (Queue Items + External Android Share Target)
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
                        activeMediaInfoPage = current.copy(
                            isLoading = false,
                            report = report,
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
                    sourceKind = "Encoded Output",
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
                        activeMediaInfoPage = current.copy(
                            isLoading = false,
                            report = report,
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
    // Media3 ExoPlayer + FFmpeg Playback & Scrubbing (Input + Output)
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
            startPositionMs = item.inputPositionMs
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
            showBanner("Encoded file is no longer available for playback.")
            return
        }
        startExoPlayback(
            key = key,
            itemId = id,
            isOutput = true,
            mediaItem = MediaItem.fromUri(Uri.fromFile(outputFile)),
            startPositionMs = item.outputPositionMs,
            outputFilePath = outputFile.absolutePath
        )
    }

    fun seekInput(id: String, positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        updateItem(id) { item ->
            val maxDur = item.inputDurationMs
            val target = if (maxDur > 0L) clamped.coerceIn(0L, maxDur) else clamped
            item.copy(inputPositionMs = target)
        }
        if (_uiState.value.activePlaybackKey == "$id:input") {
            try {
                exoPlayer?.seekTo(clamped)
            } catch (_: Exception) {
            }
        }
    }

    fun seekOutput(id: String, positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        updateItem(id) { item ->
            val maxDur = item.outputDurationMs
            val target = if (maxDur > 0L) clamped.coerceIn(0L, maxDur) else clamped
            item.copy(outputPositionMs = target)
        }
        if (_uiState.value.activePlaybackKey == "$id:output") {
            try {
                exoPlayer?.seekTo(clamped)
                fallbackMediaPlayer?.seekTo(clamped.toInt())
            } catch (_: Exception) {
            }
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
                        if (parts.size == 2) {
                            startPositionTicker(parts[0], parts[1] == "output")
                        }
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
                    if (parts.size == 2) {
                        startPositionTicker(parts[0], parts[1] == "output")
                    }
                }
            }
        } catch (_: Exception) {
            stopPlayback()
        }
    }

    private fun releasePlayersOnly() {
        playbackTickerJob?.cancel()
        playbackTickerJob = null
        try {
            exoPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            exoPlayer?.release()
        } catch (_: Exception) {
        }
        exoPlayer = null

        try {
            if (fallbackMediaPlayer?.isPlaying == true) {
                fallbackMediaPlayer?.stop()
            }
        } catch (_: Exception) {
        }
        try {
            fallbackMediaPlayer?.release()
        } catch (_: Exception) {
        }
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
        outputFilePath: String? = null
    ) {
        releasePlayersOnly()

        try {
            // EXTENSION_RENDERER_MODE_ON prefers Android's native MediaCodecAudioRenderer first
            // (which natively decodes xHE-AAC / USAC mp4a.40.42, Opus, AAC, MP3, standard FLAC)
            // while still using Jellyfin's FfmpegAudioRenderer automatically for DTS, Dolby
            // AC-3/E-AC-3/TrueHD/MLP, ALAC, and multichannel FLAC.
            val renderersFactory = DefaultRenderersFactory(appContext)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            val audioAttrs = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build()

            val player = ExoPlayer.Builder(appContext, renderersFactory)
                .setAudioAttributes(audioAttrs, true)
                .build()

            player.addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_READY) {
                        val dur = player.duration
                        if (dur != C.TIME_UNSET && dur > 0L) {
                            updateItem(itemId) { item ->
                                if (isOutput) {
                                    item.copy(outputDurationMs = dur)
                                } else {
                                    item.copy(inputDurationMs = dur)
                                }
                            }
                        }
                    } else if (playbackState == Player.STATE_ENDED) {
                        stopPlayback()
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (isOutput && outputFilePath != null) {
                        startFallbackMediaPlayer(
                            key = key,
                            itemId = itemId,
                            filePath = outputFilePath,
                            startPositionMs = startPositionMs
                        )
                    } else {
                        stopPlayback()
                        showBanner("Playback failed: ${error.localizedMessage ?: "unsupported audio format"}")
                    }
                }
            })

            player.setMediaItem(mediaItem)
            if (startPositionMs > 0L) {
                player.seekTo(startPositionMs)
            }
            player.prepare()
            player.play()
            exoPlayer = player

            _uiState.update { it.copy(activePlaybackKey = key, isPlaybackPaused = false) }
            startPositionTicker(itemId, isOutput)
        } catch (ex: Exception) {
            if (isOutput && outputFilePath != null) {
                startFallbackMediaPlayer(
                    key = key,
                    itemId = itemId,
                    filePath = outputFilePath,
                    startPositionMs = startPositionMs
                )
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
                val dur = try {
                    prepared.duration.toLong().coerceAtLeast(0L)
                } catch (_: Exception) {
                    0L
                }
                if (dur > 0L) {
                    updateItem(itemId) { it.copy(outputDurationMs = dur) }
                }
                if (startPositionMs > 0L) {
                    try {
                        prepared.seekTo(startPositionMs.toInt())
                    } catch (_: Exception) {
                    }
                }
                prepared.start()
                _uiState.update { it.copy(activePlaybackKey = key, isPlaybackPaused = false) }
                startPositionTicker(itemId, isOutput = true)
            }
            mp.setOnCompletionListener {
                stopPlayback()
            }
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
                } catch (_: Exception) {
                    null
                }
                val dur: Long = try {
                    when {
                        exo != null -> {
                            val d = exo.duration
                            if (d != C.TIME_UNSET && d > 0L) d else 0L
                        }
                        mp != null -> mp.duration.toLong().coerceAtLeast(0L)
                        else -> 0L
                    }
                } catch (_: Exception) {
                    0L
                }
                if (pos != null) {
                    updateItem(itemId) { item ->
                        if (isOutput) {
                            val nextDur = if (dur > 0L) dur else item.outputDurationMs
                            if (item.outputPositionMs == pos && item.outputDurationMs == nextDur) {
                                item
                            } else {
                                item.copy(outputPositionMs = pos, outputDurationMs = nextDur)
                            }
                        } else {
                            val nextDur = if (dur > 0L) dur else item.inputDurationMs
                            if (item.inputPositionMs == pos && item.inputDurationMs == nextDur) {
                                item
                            } else {
                                item.copy(inputPositionMs = pos, inputDurationMs = nextDur)
                            }
                        }
                    }
                }
                delay(150L)
            }
        }
    }

    // =========================================================================
    // Conversion & Re-encode Execution
    // =========================================================================

    fun convertSingle(id: String) {
        if (_uiState.value.isBatchRunning) return
        val item = _uiState.value.queue.firstOrNull { it.id == id } ?: return
        if (_uiState.value.activePlaybackKey == "$id:output") {
            stopPlayback()
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBatchRunning = true, statusBanner = null) }
            runItemConversion(item, _uiState.value.settings)
            _uiState.update { it.copy(isBatchRunning = false) }
        }
    }

    fun convertAllReady() {
        if (_uiState.value.isBatchRunning) return
        val ready = _uiState.value.queue.filter { it.status == JobStatus.READY || it.status == JobStatus.ERROR }
        if (ready.isEmpty()) return

        val snapshotSettings = _uiState.value.settings
        viewModelScope.launch {
            _uiState.update { it.copy(isBatchRunning = true, statusBanner = null) }
            for (item in ready) {
                runItemConversion(item, snapshotSettings)
            }
            _uiState.update { it.copy(isBatchRunning = false) }
        }
    }

    private suspend fun runItemConversion(item: AudioQueueItem, settings: EncodingSettings) {
        val previousOutputFile: File? = item.output?.outputFile
        val isExtract = settings.format == TargetFormat.EXTRACT

        updateItem(item.id) {
            it.copy(
                status = JobStatus.PROCESSING,
                phase = ConversionPhase.DECODING,
                stageLabel = if (isExtract) "Extracting audio stream (0%)" else "Decoding audio stream (0%)",
                activeFormatLabel = settings.format.shortLabel,
                decodePercent = 0,
                encodePercent = 0,
                errorMessage = null,
                savedLocation = null
            )
        }

        try {
            val result = repository.convertOnDevice(
                sourceUri = item.uri,
                originalName = item.displayName,
                inputSizeBytes = item.sizeBytes,
                settings = settings,
                onProgress = { update ->
                    updateItem(item.id) {
                        it.copy(
                            phase = update.phase,
                            stageLabel = update.stageLabel,
                            decodePercent = update.decodePercent,
                            encodePercent = update.encodePercent
                        )
                    }
                }
            )
            // Clean up older temporary encoded file when re-encoding the same input
            if (previousOutputFile != null && previousOutputFile.absolutePath != result.outputFile.absolutePath) {
                try {
                    previousOutputFile.delete()
                } catch (_: Exception) {
                }
            }
            val probedOutputDuration = withContext(Dispatchers.IO) {
                probeFileDurationMs(result.outputFile.absolutePath)
            }
            updateItem(item.id) {
                it.copy(
                    status = JobStatus.COMPLETED,
                    phase = ConversionPhase.COMPLETED,
                    stageLabel = if (isExtract) "Extracted" else "Encoded",
                    decodePercent = 100,
                    encodePercent = 100,
                    output = result,
                    outputDurationMs = if (probedOutputDuration > 0L) probedOutputDuration else it.inputDurationMs,
                    outputPositionMs = 0L,
                    errorMessage = null
                )
            }
            showBanner(if (isExtract) "Extracted ${result.outputFilename}" else "Encoded ${result.outputFilename}")
        } catch (ex: Exception) {
            updateItem(item.id) {
                it.copy(
                    status = JobStatus.ERROR,
                    phase = ConversionPhase.ERROR,
                    stageLabel = "Error",
                    decodePercent = 0,
                    encodePercent = 0,
                    errorMessage = ex.message ?: if (isExtract) {
                        "Unexpected audio extraction error."
                    } else {
                        "Unexpected on-device encoding error."
                    }
                )
            }
        }
    }

    fun saveItemToMusic(id: String) {
        val output = _uiState.value.queue.firstOrNull { it.id == id }?.output ?: return
        viewModelScope.launch {
            try {
                val path = repository.saveToMusicFolder(output)
                updateItem(id) { it.copy(savedLocation = path) }
                showBanner("Saved to $path")
            } catch (ex: Exception) {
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
        mediaInfoJob?.cancel()
        stopPlayback()
        super.onCleared()
    }
}
