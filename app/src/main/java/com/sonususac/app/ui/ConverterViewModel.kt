package com.sonususac.app.ui

import android.app.Application
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.sonususac.app.audio.ChannelOption
import com.sonususac.app.audio.ContainerFormat
import com.sonususac.app.audio.ConversionOutput
import com.sonususac.app.audio.ConversionPhase
import com.sonususac.app.audio.ConversionRepository
import com.sonususac.app.audio.EncodingCatalog
import com.sonususac.app.audio.EncodingSettings
import com.sonususac.app.audio.SampleRateOption
import com.sonususac.app.audio.TargetFormat
import com.sonususac.app.nativebridge.SonusNativeEncoder
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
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
    val opusVersion: String
)

data class ConverterUiState(
    val settings: EncodingSettings = EncodingSettings(),
    val bitrateInputText: String = "60",
    val queue: List<AudioQueueItem> = emptyList(),
    val isBatchRunning: Boolean = false,
    val statusBanner: String? = null,
    val statusBannerId: Long = 0L,
    val activePlaybackKey: String? = null
)

class ConverterViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val repository = ConversionRepository(appContext)

    private val _uiState = MutableStateFlow(ConverterUiState())
    val uiState: StateFlow<ConverterUiState> = _uiState.asStateFlow()

    private var mediaPlayer: MediaPlayer? = null
    private var nextBannerId = 1L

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
        EncoderVersionInfo(
            exhaleVersion = exhaleVer,
            opusVersion = opusVer
        )
    }

    private fun showBanner(message: String) {
        val id = nextBannerId++
        _uiState.update { it.copy(statusBanner = message, statusBannerId = id) }
    }

    fun dismissStatusBanner() {
        _uiState.update { it.copy(statusBanner = null) }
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
    }

    fun selectFormat(format: TargetFormat) {
        val current = _uiState.value.settings
        val defaultCode = when (format) {
            TargetFormat.XHE_AAC -> "c"
            TargetFormat.USAC -> "5"
            TargetFormat.OPUS -> "o96"
        }
        val preset = EncodingCatalog.presetForCode(format, defaultCode)
        val channels = current.channels.count ?: 2
        val effective = EncodingCatalog.effectiveBitrateKbps(preset.stereoKbps, channels, format)
        val allowedContainers = EncodingCatalog.containersFor(format)
        val nextContainer = if (current.container in allowedContainers) {
            current.container
        } else {
            EncodingCatalog.defaultContainerFor(format)
        }
        val allowedRates = EncodingCatalog.sampleRatesFor(format)
        val nextSampleRate = if (current.sampleRate in allowedRates) {
            current.sampleRate
        } else {
            SampleRateOption.AUTO
        }

        _uiState.update { state ->
            state.copy(
                settings = state.settings.copy(
                    format = format,
                    presetCode = defaultCode,
                    customBitrateKbps = null,
                    sampleRate = nextSampleRate,
                    container = nextContainer
                ),
                bitrateInputText = effective.toString()
            )
        }
    }

    fun selectPresetCode(code: String) {
        val current = _uiState.value.settings
        val preset = EncodingCatalog.presetForCode(current.format, code)
        val channels = current.channels.count ?: 2
        val effective = EncodingCatalog.effectiveBitrateKbps(preset.stereoKbps, channels, current.format)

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
            val snapped = EncodingCatalog.nearestPresetForBitrate(current.format, parsed, channels)
            val customOpus = if (current.format == TargetFormat.OPUS) {
                parsed.coerceIn(EncodingCatalog.OPUS_MIN_KBPS, EncodingCatalog.OPUS_MAX_KBPS)
            } else {
                null
            }
            _uiState.update { state ->
                state.copy(
                    bitrateInputText = digits,
                    settings = state.settings.copy(
                        presetCode = snapped.code,
                        customBitrateKbps = customOpus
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
        val preset = EncodingCatalog.presetForCode(current.format, current.presetCode)
        val effective = EncodingCatalog.effectiveBitrateKbps(
            preset.stereoKbps,
            option.count ?: 2,
            current.format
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

    fun togglePlayInput(id: String) {
        val key = "$id:input"
        if (_uiState.value.activePlaybackKey == key) {
            stopPlayback()
            return
        }
        val item = _uiState.value.queue.firstOrNull { it.id == id } ?: return
        startPlayback(key = key) { player ->
            player.setDataSource(appContext, item.uri)
        }
    }

    fun togglePlayOutput(id: String) {
        val key = "$id:output"
        if (_uiState.value.activePlaybackKey == key) {
            stopPlayback()
            return
        }
        val outputFile = _uiState.value.queue.firstOrNull { it.id == id }?.output?.outputFile ?: return
        if (!outputFile.exists()) {
            showBanner("Encoded file is no longer available for playback.")
            return
        }
        startPlayback(key = key) { player ->
            player.setDataSource(outputFile.absolutePath)
        }
    }

    fun stopPlayback() {
        try {
            mediaPlayer?.stop()
        } catch (_: Exception) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        _uiState.update { it.copy(activePlaybackKey = null) }
    }

    private fun startPlayback(key: String, configureSource: (MediaPlayer) -> Unit) {
        stopPlayback()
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
            player.start()
            mediaPlayer = player
            _uiState.update { it.copy(activePlaybackKey = key) }
        } catch (ex: Exception) {
            try {
                player.release()
            } catch (_: Exception) {
            }
            mediaPlayer = null
            _uiState.update { it.copy(activePlaybackKey = null) }
            showBanner("Playback failed: ${ex.message ?: "unsupported audio format"}")
        }
    }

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
                stageLabel = "Decoding audio (0%)",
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
            updateItem(item.id) {
                it.copy(
                    status = JobStatus.COMPLETED,
                    phase = ConversionPhase.COMPLETED,
                    stageLabel = "Encoded",
                    decodePercent = 100,
                    encodePercent = 100,
                    output = result,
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
        stopPlayback()
        super.onCleared()
    }
}
