package com.sonususac.app.audio

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import com.sonususac.app.nativebridge.SonusNativeEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID

@Immutable
data class ConversionOutput(
    val outputFile: File,
    val outputFilename: String,
    val mimeType: String,
    val inputSizeBytes: Long,
    val outputSizeBytes: Long,
    val elapsedMs: Long,
    val resolvedSampleRateHz: Int,
    val resolvedChannels: Int,
    val effectiveTargetKbps: Int,
    val encoderEngineLabel: String,
    val exhaleStats: ExhaleStats,
    val inspection: Mp4InspectionSummary,
    val waveformPeaks: List<Float> = emptyList(),
    val durationMs: Long = 0L,
    val isExtractedStream: Boolean = false
)

data class MediaProbeSummary(
    val isVideo: Boolean,
    val audioTracks: List<AudioTrackInfo>,
    val tags: AudioMetadataTags,
    val coverArtBytes: ByteArray?,
    val waveformPeaks: List<Float>
)

class ConversionRepository(private val context: Context) {

    fun queryFileInfo(uri: Uri): Pair<String, Long> {
        var name = "media_track"
        var size = 0L
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
            if (cursor.moveToFirst()) {
                if (nameIdx >= 0) {
                    name = cursor.getString(nameIdx) ?: name
                }
                if (sizeIdx >= 0) {
                    size = cursor.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }

    suspend fun probeMediaDetails(uri: Uri, displayName: String): MediaProbeSummary = withContext(Dispatchers.IO) {
        val isVideo = AudioMetadataHelper.hasVideoTrack(context, uri)
        val tracks = AudioMetadataHelper.probeAudioTracks(context, uri)
        val (tags, art) = AudioMetadataHelper.readTagsAndArt(context, uri)
        val waveform = AudioDspProcessor.defaultWaveform(displayName, 40)
        MediaProbeSummary(
            isVideo = isVideo,
            audioTracks = tracks,
            tags = tags,
            coverArtBytes = art,
            waveformPeaks = waveform
        )
    }

    suspend fun inspectInputMediaInfo(
        uri: Uri,
        displayName: String,
        sizeBytes: Long
    ): MediaInfoReport = withContext(Dispatchers.IO) {
        MediaInfoInspector.inspectUri(context, uri, displayName, sizeBytes)
    }

    suspend fun inspectOutputMediaInfo(
        file: File,
        displayName: String
    ): MediaInfoReport = withContext(Dispatchers.IO) {
        MediaInfoInspector.inspectFile(file, displayName)
    }

    suspend fun inspectInputAtoms(
        uri: Uri,
        displayName: String,
        sizeBytes: Long
    ): AtomInspectionReport = withContext(Dispatchers.IO) {
        Mp4AtomInspector.inspectUriDetailed(context, uri, displayName, "Input Media", sizeBytes)
    }

    suspend fun inspectOutputAtoms(
        file: File,
        displayName: String,
        sourceKind: String = "Encoded Output"
    ): AtomInspectionReport = withContext(Dispatchers.IO) {
        Mp4AtomInspector.inspectFileDetailed(file, displayName, sourceKind)
    }

    private fun encodedCacheDir(): File = File(context.cacheDir, "encoded").apply { mkdirs() }

    private fun buildJobId(projectId: String): String {
        val safeId = projectId.replace(Regex("[^a-zA-Z0-9_-]"), "").take(48)
        return if (safeId.isNotEmpty()) {
            "proj_${safeId}_${UUID.randomUUID()}"
        } else {
            UUID.randomUUID().toString()
        }
    }

    /**
     * Immediately removes all cached output and temporary files associated with a deleted project.
     */
    suspend fun deleteProjectCache(
        projectId: String,
        outputFile: File? = null,
        clearAllIfQueueEmpty: Boolean = false
    ) = withContext(Dispatchers.IO) {
        try {
            if (outputFile != null) {
                val baseName = outputFile.name
                val parent = outputFile.parentFile
                try {
                    if (outputFile.exists()) outputFile.delete()
                } catch (_: Exception) {
                }
                if (parent != null && parent.isDirectory) {
                    parent.listFiles()?.forEach { sibling ->
                        if (sibling.name.startsWith("$baseName.") || sibling.name == baseName) {
                            try { sibling.delete() } catch (_: Exception) {}
                        }
                    }
                }
            }

            val workDir = File(context.cacheDir, "encoded")
            if (workDir.exists() && workDir.isDirectory) {
                val safeId = projectId.replace(Regex("[^a-zA-Z0-9_-]"), "").take(48)
                val marker = if (safeId.isNotEmpty()) "proj_${safeId}_" else ""
                workDir.listFiles()?.forEach { cached ->
                    val shouldDelete = clearAllIfQueueEmpty ||
                        (marker.isNotEmpty() && cached.name.contains(marker))
                    if (shouldDelete) {
                        try { cached.delete() } catch (_: Exception) {}
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    /**
     * Copies an extracted audio file into a dedicated reencode_inputs cache folder
     * (outside encoded/ cleanup) and returns a FileProvider content:// URI so the
     * user can load it directly into the Encoder without losing the source bytes.
     */
    suspend fun stageFileForReencode(
        sourceFile: File,
        desiredFilename: String
    ): Pair<Uri, File> = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "reencode_inputs").apply { mkdirs() }
        val safeName = desiredFilename
            .replace(Regex("[/\\\\:*?\"<>|\\r\\n]+"), "_")
            .trim()
            .ifBlank { sourceFile.name.ifBlank { "extracted_audio.m4a" } }
        val destFile = File(dir, "${System.currentTimeMillis()}_$safeName")

        // Copy extracted stream bytes before pruning any older staged re-encode inputs
        FileInputStream(sourceFile).use { input ->
            FileOutputStream(destFile).use { output ->
                val buf = ByteArray(128 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    output.write(buf, 0, n)
                }
                output.flush()
            }
        }
        dir.listFiles()?.forEach { old ->
            if (old.absolutePath != destFile.absolutePath) {
                try { old.delete() } catch (_: Exception) {}
            }
        }
        val uri = try {
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                destFile
            )
        } catch (_: Exception) {
            Uri.fromFile(destFile)
        }
        uri to destFile
    }

    /**
     * Standalone lossless audio stream extraction (kept separate from codec encoding).
     */
    suspend fun extractAudioStream(
        sourceUri: Uri,
        originalName: String,
        inputSizeBytes: Long,
        preferredAudioStreamOrder: Int = 0,
        projectId: String = "",
        atomInspectionEnabled: Boolean = false,
        onProgress: (ConversionProgressUpdate) -> Unit
    ): ConversionOutput = withContext(Dispatchers.IO) {
        val workDir = encodedCacheDir()
        val jobId = buildJobId(projectId)
        val startMs = System.currentTimeMillis()

        try {
            onProgress(
                ConversionProgressUpdate(
                    phase = ConversionPhase.ENCODING,
                    stageLabel = "Extracting audio stream (0%)",
                    decodePercent = 0,
                    encodePercent = 0,
                    verifyPercent = 0
                )
            )
            val extracted = AudioStreamExtractor.extractLossless(
                context = context,
                sourceUri = sourceUri,
                originalName = originalName,
                workDir = workDir,
                jobId = jobId,
                inputSizeBytes = inputSizeBytes,
                preferredAudioStreamOrder = preferredAudioStreamOrder,
                onProgressPercent = { pct ->
                    val clamped = pct.coerceIn(0, 100)
                    onProgress(
                        ConversionProgressUpdate(
                            phase = ConversionPhase.ENCODING,
                            stageLabel = "Extracting audio stream ($clamped%)",
                            decodePercent = clamped,
                            encodePercent = clamped,
                            verifyPercent = 0
                        )
                    )
                }
            )
            val inspection = if (atomInspectionEnabled) {
                onProgress(
                    ConversionProgressUpdate(
                        phase = ConversionPhase.INSPECTING,
                        stageLabel = "Verifying bitstream (0%)",
                        decodePercent = 100,
                        encodePercent = 100,
                        verifyPercent = 0
                    )
                )
                Mp4AtomInspector.inspect(extracted.outputFile) { vPct ->
                    onProgress(
                        ConversionProgressUpdate(
                            phase = ConversionPhase.INSPECTING,
                            stageLabel = "Verifying bitstream ($vPct%)",
                            decodePercent = 100,
                            encodePercent = 100,
                            verifyPercent = vPct
                        )
                    )
                }
            } else {
                Mp4InspectionSummary(
                    majorBrand = extracted.outputFilename.substringAfterLast('.', "RAW").uppercase(),
                    codecString = extracted.codecLabel,
                    audioObjectType = null,
                    isUsacVerified = false,
                    isOpusVerified = false,
                    atoms = emptyList()
                )
            }
            onProgress(
                ConversionProgressUpdate(
                    phase = ConversionPhase.COMPLETED,
                    stageLabel = "Extracted",
                    decodePercent = 100,
                    encodePercent = 100,
                    verifyPercent = if (atomInspectionEnabled) 100 else 0
                )
            )
            ConversionOutput(
                outputFile = extracted.outputFile,
                outputFilename = extracted.outputFilename,
                mimeType = extracted.mimeType,
                inputSizeBytes = inputSizeBytes,
                outputSizeBytes = extracted.outputFile.length(),
                elapsedMs = System.currentTimeMillis() - startMs,
                resolvedSampleRateHz = extracted.sampleRateHz,
                resolvedChannels = extracted.channels,
                effectiveTargetKbps = extracted.averageBitrateKbps?.toInt() ?: 0,
                encoderEngineLabel = extracted.codecLabel,
                exhaleStats = ExhaleStats(
                    averageBitrateKbps = extracted.averageBitrateKbps,
                    rawLog = "Lossless audio stream extraction (zero re-encoding)."
                ),
                inspection = inspection,
                waveformPeaks = emptyList(),
                durationMs = extracted.durationMs,
                isExtractedStream = true
            )
        } catch (t: Throwable) {
            workDir.listFiles()?.forEach { f ->
                if (f.name.startsWith(jobId)) {
                    try { f.delete() } catch (_: Exception) {}
                }
            }
            throw t
        }
    }

    suspend fun convertOnDevice(
        sourceUri: Uri,
        originalName: String,
        inputSizeBytes: Long,
        settings: EncodingSettings,
        processingOptions: ItemProcessingOptions = ItemProcessingOptions(),
        metadataTags: AudioMetadataTags = AudioMetadataTags(),
        coverArtBytes: ByteArray? = null,
        projectId: String = "",
        atomInspectionEnabled: Boolean = false,
        onProgress: (ConversionProgressUpdate) -> Unit
    ): ConversionOutput = withContext(Dispatchers.IO) {
        val workDir = encodedCacheDir()
        val jobId = buildJobId(projectId)
        val tempWav = File(workDir, "tmp_$jobId.wav")
        val outputName = EncodingCatalog.buildOutputName(
            originalName,
            settings.format,
            settings.container
        )
        val outputFile = File(workDir, "${jobId}_$outputName")

        val startMs = System.currentTimeMillis()
        try {
            onProgress(
                ConversionProgressUpdate(
                    phase = ConversionPhase.DECODING,
                    stageLabel = "Decoding audio stream (0%)",
                    decodePercent = 0,
                    encodePercent = 0
                )
            )

            val decoded = OnDeviceAudioDecoder.decodeToWav(
                context = context,
                sourceUri = sourceUri,
                outputWavFile = tempWav,
                sampleRateOption = settings.sampleRate,
                channelOption = settings.channels,
                targetFormat = settings.format,
                xheAacEngine = settings.xheAacEngine,
                inputSizeBytes = inputSizeBytes,
                preferredAudioStreamOrder = processingOptions.selectedAudioStreamOrder,
                onProgressPercent = { decodePct ->
                    onProgress(
                        ConversionProgressUpdate(
                            phase = ConversionPhase.DECODING,
                            stageLabel = "Decoding audio stream ($decodePct%)",
                            decodePercent = decodePct,
                            encodePercent = 0
                        )
                    )
                }
            )

            val effectiveKbps = EncodingCatalog.resolveTargetBitrateKbps(
                settings,
                decoded.targetChannels
            )

            val useAndroidNativeXhe = EncodingCatalog.isAndroidNativeXheAac(settings)
            val encodingLabel = when {
                useAndroidNativeXhe -> "${settings.format.shortLabel} · Android Native"
                settings.format == TargetFormat.XHE_AAC -> "${settings.format.shortLabel} · exhale"
                else -> settings.format.shortLabel
            }

            onProgress(
                ConversionProgressUpdate(
                    phase = ConversionPhase.ENCODING,
                    stageLabel = "Encoding $encodingLabel (0%)",
                    decodePercent = 100,
                    encodePercent = 0
                )
            )

            val stats: ExhaleStats
            val engineLabel: String

            val adv = settings.advanced
            val willPostTag = settings.preserveMetadata &&
                settings.container.supportsMetadata &&
                settings.format != TargetFormat.MP3 &&
                settings.format != TargetFormat.OPUS
            val maxEncPct = if (willPostTag) 98 else 100
            val scaleEncodePct: (Int) -> Int = { rawPct ->
                ((rawPct.coerceIn(0, 100) * maxEncPct) / 100).coerceIn(0, maxEncPct)
            }

            when {
                useAndroidNativeXhe -> {
                    val androidRes = NativeAndroidXheAacEncoder.encodeWavToMp4(
                        inputWavFile = tempWav,
                        outputMp4File = outputFile,
                        bitrateKbps = effectiveKbps,
                        bitrateMode = adv.androidXheBitrateMode.nativeCode,
                        preserveLoudnessMeta = adv.androidXhePreserveLoudness,
                        onProgressPercent = { encodePct ->
                            val scaled = scaleEncodePct(encodePct)
                            onProgress(
                                ConversionProgressUpdate(
                                    phase = ConversionPhase.ENCODING,
                                    stageLabel = "Encoding $encodingLabel ($scaled%)",
                                    decodePercent = 100,
                                    encodePercent = scaled
                                )
                            )
                        }
                    )
                    stats = androidRes.stats
                    engineLabel = "Android MediaCodec (${androidRes.codecName})"
                }

                settings.format == TargetFormat.HE_AAC_V2 -> {
                    val aacRes = AdditionalEncoders.encodeHeAacV2(
                        inputWavFile = tempWav,
                        outputMp4File = outputFile,
                        bitrateKbps = effectiveKbps,
                        aacProfileMode = adv.heAacProfile.nativeCode,
                        bitrateMode = if (adv.heAacCbrMode) 1 else 0,
                        onProgressPercent = { encodePct ->
                            val scaled = scaleEncodePct(encodePct)
                            onProgress(
                                ConversionProgressUpdate(
                                    phase = ConversionPhase.ENCODING,
                                    stageLabel = "Encoding HE-AAC v2 ($scaled%)",
                                    decodePercent = 100,
                                    encodePercent = scaled
                                )
                            )
                        }
                    )
                    stats = aacRes.stats
                    engineLabel = aacRes.codecName
                }

                settings.format == TargetFormat.FLAC -> {
                    val flacRes = AdditionalEncoders.encodeFlac(
                        inputWavFile = tempWav,
                        outputFlacFile = outputFile,
                        compressionLevel = adv.flacCompressionLevel,
                        onProgressPercent = { encodePct ->
                            val scaled = scaleEncodePct(encodePct)
                            onProgress(
                                ConversionProgressUpdate(
                                    phase = ConversionPhase.ENCODING,
                                    stageLabel = "Encoding FLAC Lossless ($scaled%)",
                                    decodePercent = 100,
                                    encodePercent = scaled
                                )
                            )
                        }
                    )
                    stats = flacRes.stats
                    engineLabel = flacRes.codecName
                }

                settings.format == TargetFormat.MP3 -> {
                    val progressListener = com.sonususac.app.nativebridge.NativeProgressListener { encodePct ->
                        val scaled = scaleEncodePct(encodePct)
                        onProgress(
                            ConversionProgressUpdate(
                                phase = ConversionPhase.ENCODING,
                                stageLabel = "Encoding MP3 ($scaled%)",
                                decodePercent = 100,
                                encodePercent = scaled
                            )
                        )
                    }
                    val tags = if (settings.preserveMetadata) metadataTags else AudioMetadataTags()
                    val artBytes = if (settings.preserveMetadata) coverArtBytes else null
                    val nativeRes = SonusNativeEncoder.nativeEncodeMp3Wav(
                        bitrateKbps = effectiveKbps,
                        inputWavPath = tempWav.absolutePath,
                        outputMp3Path = outputFile.absolutePath,
                        rateMode = adv.mp3RateMode.nativeCode,
                        vbrQuality = adv.mp3VbrQuality,
                        stereoMode = adv.mp3StereoMode.nativeCode,
                        algorithmQuality = adv.mp3AlgorithmQuality,
                        lowpassHz = adv.mp3Lowpass.hz,
                        title = tags.title,
                        artist = tags.artist,
                        album = tags.album,
                        year = tags.year,
                        genre = tags.genre,
                        coverArtBytes = artBytes,
                        progressListener = progressListener
                    )
                    if (nativeRes.exitCode == -99) {
                        throw kotlinx.coroutines.CancellationException("MP3 encoding cancelled.")
                    }
                    if (nativeRes.exitCode != 0 || !outputFile.exists() || outputFile.length() == 0L) {
                        val detail = nativeRes.log.trim().ifBlank { "LAME exited with code ${nativeRes.exitCode}" }
                        throw IllegalStateException("MP3 encoding failed: $detail")
                    }
                    val durSec = decoded.durationMs / 1000.0
                    val avgKbps = if (durSec > 0.0) {
                        (outputFile.length() * 8.0) / (durSec * 1000.0)
                    } else {
                        effectiveKbps.toDouble()
                    }
                    stats = ExhaleStats(
                        averageBitrateKbps = avgKbps,
                        rawLog = nativeRes.log
                    )
                    engineLabel = "LAME 4.0 MP3"
                }

                else -> {
                    val progressListener = com.sonususac.app.nativebridge.NativeProgressListener { encodePct ->
                        val scaled = scaleEncodePct(encodePct)
                        onProgress(
                            ConversionProgressUpdate(
                                phase = ConversionPhase.ENCODING,
                                stageLabel = "Encoding $encodingLabel ($scaled%)",
                                decodePercent = 100,
                                encodePercent = scaled
                            )
                        )
                    }

                    val nativeRes = if (settings.format == TargetFormat.OPUS) {
                        val tags = if (settings.preserveMetadata) metadataTags else AudioMetadataTags()
                        val artBytes = if (settings.preserveMetadata) coverArtBytes else null
                        SonusNativeEncoder.nativeEncodeOpusWav(
                            bitrateKbps = effectiveKbps,
                            inputWavPath = tempWav.absolutePath,
                            outputOpusPath = outputFile.absolutePath,
                            rateMode = adv.opusRateMode.nativeCode,
                            application = adv.opusApplication.nativeCode,
                            signalHint = adv.opusSignalHint.nativeCode,
                            complexity = adv.opusComplexity,
                            frameDurationTenthsMs = adv.opusFrameDuration.tenthsMs,
                            maxBandwidth = adv.opusMaxBandwidth.nativeCode,
                            dtxEnabled = adv.opusDtxEnabled,
                            title = tags.title,
                            artist = tags.artist,
                            album = tags.album,
                            year = tags.year,
                            genre = tags.genre,
                            coverArtBytes = artBytes,
                            progressListener = progressListener
                        )
                    } else {
                        SonusNativeEncoder.nativeEncodeWav(
                            presetCode = settings.presetCode,
                            noiseFilling = adv.exhaleNoiseFilling,
                            indepFramePeriod = adv.exhaleIndepPeriod.periodValue,
                            inputWavPath = tempWav.absolutePath,
                            outputMp4Path = outputFile.absolutePath,
                            progressListener = progressListener
                        )
                    }

                    if (nativeRes.exitCode == -99) {
                        throw kotlinx.coroutines.CancellationException("Encoding cancelled.")
                    }
                    if (nativeRes.exitCode != 0 || !outputFile.exists() || outputFile.length() == 0L) {
                        val detail = nativeRes.log
                            .replace(Regex("\\u001B\\[[0-9;]*m"), "")
                            .trim()
                            .ifBlank { "Native encoder exited with code ${nativeRes.exitCode}" }
                        throw IllegalStateException("Encoding failed: $detail")
                    }

                    stats = EncodingCatalog.parseExhaleLog(nativeRes.log)
                    engineLabel = if (settings.format == TargetFormat.OPUS) {
                        "libopus 1.6.1"
                    } else {
                        "exhale v1.2.2"
                    }
                }
            }

            // Preserve / inject metadata tags & cover art only when container supports it
            if (willPostTag) {
                onProgress(
                    ConversionProgressUpdate(
                        phase = ConversionPhase.ENCODING,
                        stageLabel = "Writing metadata tags (99%)",
                        decodePercent = 100,
                        encodePercent = 99,
                        verifyPercent = 0
                    )
                )
                AudioMetadataHelper.applyMetadataIfSupported(outputFile, metadataTags, coverArtBytes)
            }

            onProgress(
                ConversionProgressUpdate(
                    phase = if (atomInspectionEnabled) ConversionPhase.INSPECTING else ConversionPhase.ENCODING,
                    stageLabel = if (atomInspectionEnabled) "Verifying bitstream (0%)" else "Encoding $encodingLabel (100%)",
                    decodePercent = 100,
                    encodePercent = 100,
                    verifyPercent = 0
                )
            )

            val inspection = if (atomInspectionEnabled) {
                Mp4AtomInspector.inspect(outputFile) { vPct ->
                    onProgress(
                        ConversionProgressUpdate(
                            phase = ConversionPhase.INSPECTING,
                            stageLabel = "Verifying bitstream ($vPct%)",
                            decodePercent = 100,
                            encodePercent = 100,
                            verifyPercent = vPct
                        )
                    )
                }
            } else {
                Mp4InspectionSummary(
                    majorBrand = settings.container.extension.uppercase(),
                    codecString = settings.format.shortLabel,
                    audioObjectType = null,
                    isUsacVerified = false,
                    isOpusVerified = false,
                    atoms = emptyList()
                )
            }

            onProgress(
                ConversionProgressUpdate(
                    phase = ConversionPhase.COMPLETED,
                    stageLabel = "Completed",
                    decodePercent = 100,
                    encodePercent = 100,
                    verifyPercent = if (atomInspectionEnabled) 100 else 0
                )
            )
            ConversionOutput(
                outputFile = outputFile,
                outputFilename = outputName,
                mimeType = settings.container.mimeType,
                inputSizeBytes = inputSizeBytes,
                outputSizeBytes = outputFile.length(),
                elapsedMs = System.currentTimeMillis() - startMs,
                resolvedSampleRateHz = decoded.targetSampleRateHz,
                resolvedChannels = decoded.targetChannels,
                effectiveTargetKbps = effectiveKbps,
                encoderEngineLabel = engineLabel,
                exhaleStats = stats,
                inspection = inspection,
                waveformPeaks = emptyList(),
                durationMs = decoded.durationMs
            )
        } catch (t: Throwable) {
            try {
                if (outputFile.exists()) outputFile.delete()
            } catch (_: Exception) {
            }
            throw t
        } finally {
            if (tempWav.exists()) {
                tempWav.delete()
            }
        }
    }

    data class SavedFileResult(
        val displayPath: String,
        val uri: Uri?,
        val mimeType: String
    )

    suspend fun saveToMusicFolder(
        output: ConversionOutput,
        onProgressPercent: (Int) -> Unit = {}
    ): SavedFileResult = withContext(Dispatchers.IO) {
        if (!output.outputFile.exists() || output.outputFile.length() == 0L) {
            throw IllegalStateException("Output file is missing or empty.")
        }
        onProgressPercent(0)

        val safeFilename = output.outputFilename
            .replace(Regex("[/\\\\:*?\"<>|]"), "_")
            .trim()
            .ifBlank { "sonus_output.audio" }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver

            val audioUri = tryInsertIntoMediaStore(
                resolver = resolver,
                collectionUri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                displayName = safeFilename,
                mimeType = output.mimeType,
                relativePath = "${Environment.DIRECTORY_MUSIC}/SonusEncoder",
                sourceFile = output.outputFile,
                onProgressPercent = onProgressPercent
            )
            if (audioUri != null) {
                onProgressPercent(100)
                return@withContext SavedFileResult(
                    displayPath = "Music/SonusEncoder/$safeFilename",
                    uri = audioUri,
                    mimeType = output.mimeType
                )
            }

            val downloadsUri = tryInsertIntoMediaStore(
                resolver = resolver,
                collectionUri = MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                displayName = safeFilename,
                mimeType = output.mimeType,
                relativePath = "${Environment.DIRECTORY_DOWNLOADS}/SonusEncoder",
                sourceFile = output.outputFile,
                onProgressPercent = onProgressPercent
            ) ?: tryInsertIntoMediaStore(
                resolver = resolver,
                collectionUri = MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                displayName = safeFilename,
                mimeType = "application/octet-stream",
                relativePath = "${Environment.DIRECTORY_DOWNLOADS}/SonusEncoder",
                sourceFile = output.outputFile,
                onProgressPercent = onProgressPercent
            )
            if (downloadsUri != null) {
                onProgressPercent(100)
                return@withContext SavedFileResult(
                    displayPath = "Downloads/SonusEncoder/$safeFilename",
                    uri = downloadsUri,
                    mimeType = output.mimeType
                )
            }

            throw IllegalStateException("Could not save $safeFilename to Music or Downloads storage.")
        } else {
            val targetDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "SonusEncoder").apply { mkdirs() }
            val dest = File(targetDir, safeFilename)
            val total = output.outputFile.length().coerceAtLeast(1L)
            var copied = 0L
            var lastPct = 0
            FileInputStream(output.outputFile).use { input ->
                FileOutputStream(dest).use { out ->
                    val buf = ByteArray(128 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        copied += n.toLong()
                        val pct = ((copied * 99L) / total).toInt().coerceIn(1, 99)
                        if (pct > lastPct) {
                            lastPct = pct
                            onProgressPercent(pct)
                        }
                    }
                    out.flush()
                }
            }
            onProgressPercent(100)
            SavedFileResult(
                displayPath = dest.absolutePath,
                uri = null,
                mimeType = output.mimeType
            )
        }
    }

    private fun tryInsertIntoMediaStore(
        resolver: android.content.ContentResolver,
        collectionUri: Uri,
        displayName: String,
        mimeType: String,
        relativePath: String,
        sourceFile: File,
        onProgressPercent: (Int) -> Unit
    ): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        var itemUri: Uri? = null
        return try {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            itemUri = resolver.insert(collectionUri, values) ?: return null

            val outStream = resolver.openOutputStream(itemUri, "w") ?: run {
                resolver.delete(itemUri, null, null)
                return null
            }
            val total = sourceFile.length().coerceAtLeast(1L)
            var copied = 0L
            var lastPct = 0
            outStream.use { out ->
                FileInputStream(sourceFile).use { input ->
                    val buf = ByteArray(128 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        copied += n.toLong()
                        val pct = ((copied * 99L) / total).toInt().coerceIn(1, 99)
                        if (pct > lastPct) {
                            lastPct = pct
                            onProgressPercent(pct)
                        }
                    }
                    out.flush()
                }
            }

            val finalizeValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(itemUri, finalizeValues, null, null)
            itemUri
        } catch (_: Throwable) {
            if (itemUri != null) {
                try {
                    resolver.delete(itemUri, null, null)
                } catch (_: Exception) {
                }
            }
            null
        }
    }

    fun buildOpenSavedFileIntent(savedUri: Uri?, output: ConversionOutput): Intent {
        val targetUri = savedUri ?: FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            output.outputFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(targetUri, output.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun buildShareIntent(output: ConversionOutput): Intent =
        buildShareIntentForFile(output.outputFile, output.outputFilename, output.mimeType)

    fun buildShareIntentForFile(file: File, filename: String, mimeType: String): Intent {
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_TITLE, filename)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
