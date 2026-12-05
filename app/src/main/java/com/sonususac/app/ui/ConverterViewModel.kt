package com.sonususac.app.ui

import android.app.Application
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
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
import java.util.UUID

enum class JobStatus {
    READY,
    PROCESSING,
    COMPLETED,
    ERROR
}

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

data class EncoderVersionInfo(
    val exhaleVersion: String,
    val opusVersion: String,
    val mediaInfoVersion: String,
    val androidXheAacCapability: AndroidXheAacCapability
)

data class MediaInfoPageState(
    val title: String,
    val sourceKind: String,
    val isLoading: Boolean = true,
    val report: MediaInfoReport? = null,
    val errorMessage: String? = null
)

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

class ConverterViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val repository = ConversionRepository(appContext)

    private val _uiState = MutableStateFlow(ConverterUiState())
    val uiState: StateFlow<ConverterUiState> = _uiState.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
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
        EncoderVersionInfo(
            exhaleVersion = exhaleVer,
            opusVersion = opusVer,
            mediaInfoVersion = mediaInfoVer,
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

    fun addAudioUris(uris: List<Uri>) {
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
                statusBanner = null
            )
        }
        // Probe media durations in background so input scrub bars have exact ranges immediately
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
    // MediaInfo Inspector Page
    // =========================================================================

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
    // Playback & Scrubbing (Input + Output)
    // =========================================================================

    fun togglePlayInput(id: String) {
        val key = "$id:input"
        val currentState = _uiState.value
        if (currentState.activePlaybackKey == key) {
            togglePauseResumeActive()
            return
        }
        val item = currentState.queue.firstOrNull { it.id == id } ?: return
        startPlayback(
            key = key,
            itemId = id,
            isOutput = false,
            startPositionMs = item.inputPositionMs
        ) { player ->
            player.setDataSource(appContext, item.uri)
        }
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
        if (!outputFile.exists()) {
            showBanner("Encoded file is no longer available for playback.")
            return
        }
        startPlayback(
            key = key,
            itemId = id,
            isOutput = true,
            startPositionMs = item.outputPositionMs
        ) { player ->
            player.setDataSource(outputFile.absolutePath)
        }
    }

    fun seekInput(id: String, positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        updateItem(id) { item ->
            val maxDur = item.inputDurationMs
            val target = if (maxDur > 0L) clamped.coerceIn(0L, maxDur) else clamped
            item.copy(inputPositionMs = target)
        }
        val key = "$id:input"
        if (_uiState.value.activePlaybackKey == key) {
            try {
                mediaPlayer?.seekTo(clamped.toInt())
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
        val key = "$id:output"
        if (_uiState.value.activePlaybackKey == key) {
            try {
                mediaPlayer?.seekTo(clamped.toInt())
            } catch (_: Exception) {
            }
        }
    }

    private fun togglePauseResumeActive() {
        val player = mediaPlayer ?: run {
            stopPlayback()
            return
        }
        try {
            if (player.isPlaying) {
                player.pause()
                playbackTickerJob?.cancel()
                _uiState.update { it.copy(isPlaybackPaused = true) }
            } else {
                player.start()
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

    fun stopPlayback() {
        playbackTickerJob?.cancel()
        playbackTickerJob = null
        val prevKey = _uiState.value.activePlaybackKey
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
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

    private fun startPlayback(
        key: String,
        itemId: String,
        isOutput: Boolean,
        startPositionMs: Long,
        configureSource: (MediaPlayer) -> Unit
    ) {
        playbackTickerJob?.cancel()
        playbackTickerJob = null
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null

        val player = MediaPlayer()
        try {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            configureSource(player)
            player.setOnCompletionListener {
                stopPlayback()
            }
            player.setOnErrorListener { _, _, _ ->
                stopPlayback()
                showBanner("Audio playback is not supported for this format on this Android device.")
                true
            }
            player.prepare()
            val durationMs = player.duration.toLong().coerceAtLeast(0L)
            val safeSeek = if (durationMs > 500L && startPositionMs in 1L until (durationMs - 250L)) {
                startPositionMs
            } else {
                0L
            }
            if (safeSeek > 0L) {
                player.seekTo(safeSeek.toInt())
            }
            player.start()
            mediaPlayer = player

            updateItem(itemId) { item ->
                if (isOutput) {
                    item.copy(
                        outputDurationMs = if (durationMs > 0L) durationMs else item.outputDurationMs,
                        outputPositionMs = safeSeek
                    )
                } else {
                    item.copy(
                        inputDurationMs = if (durationMs > 0L) durationMs else item.inputDurationMs,
                        inputPositionMs = safeSeek
                    )
                }
            }
            _uiState.update { it.copy(activePlaybackKey = key, isPlaybackPaused = false) }
            startPositionTicker(itemId, isOutput)
        } catch (ex: Exception) {
            try {
                player.release()
            } catch (_: Exception) {
            }
            mediaPlayer = null
            _uiState.update { it.copy(activePlaybackKey = null, isPlaybackPaused = false) }
            showBanner("Playback failed: ${ex.message ?: "unsupported audio format"}")
        }
    }

    private fun startPositionTicker(itemId: String, isOutput: Boolean) {
        playbackTickerJob?.cancel()
        playbackTickerJob = viewModelScope.launch {
            while (isActive) {
                val player = mediaPlayer ?: break
                val pos = try {
                    if (player.isPlaying) player.currentPosition.toLong().coerceAtLeast(0L) else null
                } catch (_: Exception) {
                    null
                }
                if (pos != null) {
                    updateItem(itemId) { item ->
                        if (isOutput) item.copy(outputPositionMs = pos) else item.copy(inputPositionMs = pos)
                    }
                }
                delay(120L)
            }
        }
    }

    // =========================================================================
    // Conversion Execution
    // =========================================================================

    fun convertSingle(id: String) {
        if (_uiState.value.isBatchRunning) return
        val item = _uiState.value.queue.firstOrNull { it.id == id } ?: return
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
        updateItem(item.id) {
            it.copy(
                status = JobStatus.PROCESSING,
                phase = ConversionPhase.DECODING,
                stageLabel = "Decoding audio stream (0%)",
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
            val probedOutputDuration = withContext(Dispatchers.IO) {
                probeFileDurationMs(result.outputFile.absolutePath)
            }
            updateItem(item.id) {
                it.copy(
                    status = JobStatus.COMPLETED,
                    phase = ConversionPhase.COMPLETED,
                    stageLabel = "Encoded",
                    decodePercent = 100,
                    encodePercent = 100,
                    output = result,
                    outputDurationMs = if (probedOutputDuration > 0L) probedOutputDuration else it.inputDurationMs,
                    outputPositionMs = 0L,
                    errorMessage = null
                )
            }
            showBanner("Encoded ${result.outputFilename}")
        } catch (ex: Exception) {
            updateItem(item.id) {
                it.copy(
                    status = JobStatus.ERROR,
                    phase = ConversionPhase.ERROR,
                    stageLabel = "Error",
                    decodePercent = 0,
                    encodePercent = 0,
                    errorMessage = ex.message ?: "Unexpected on-device encoding error."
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
