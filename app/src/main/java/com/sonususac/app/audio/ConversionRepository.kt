package com.sonususac.app.audio

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import com.sonususac.app.nativebridge.SonusNativeEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.util.UUID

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
    val exhaleStats: ExhaleStats,
    val inspection: Mp4InspectionSummary
)

class ConversionRepository(private val context: Context) {

    fun queryFileInfo(uri: Uri): Pair<String, Long> {
        var name = "audio_track"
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

    suspend fun convertOnDevice(
        sourceUri: Uri,
        originalName: String,
        inputSizeBytes: Long,
        settings: EncodingSettings,
        onProgress: (ConversionProgressUpdate) -> Unit
    ): ConversionOutput = withContext(Dispatchers.IO) {
        val workDir = File(context.cacheDir, "encoded").apply { mkdirs() }
        val jobId = UUID.randomUUID().toString()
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
                    stageLabel = "Decoding audio (0%)",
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
                inputSizeBytes = inputSizeBytes,
                onProgressPercent = { decodePct ->
                    onProgress(
                        ConversionProgressUpdate(
                            phase = ConversionPhase.DECODING,
                            stageLabel = "Decoding audio ($decodePct%)",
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

            onProgress(
                ConversionProgressUpdate(
                    phase = ConversionPhase.ENCODING,
                    stageLabel = "Encoding ${settings.format.shortLabel} (0%)",
                    decodePercent = 100,
                    encodePercent = 0
                )
            )

            val progressListener = com.sonususac.app.nativebridge.NativeProgressListener { encodePct ->
                val clamped = encodePct.coerceIn(0, 100)
                onProgress(
                    ConversionProgressUpdate(
                        phase = ConversionPhase.ENCODING,
                        stageLabel = "Encoding ${settings.format.shortLabel} ($clamped%)",
                        decodePercent = 100,
                        encodePercent = clamped
                    )
                )
            }

            val nativeRes = if (settings.format == TargetFormat.OPUS) {
                SonusNativeEncoder.nativeEncodeOpusWav(
                    bitrateKbps = effectiveKbps,
                    inputWavPath = tempWav.absolutePath,
                    outputOpusPath = outputFile.absolutePath,
                    progressListener = progressListener
                )
            } else {
                SonusNativeEncoder.nativeEncodeWav(
                    presetCode = settings.presetCode,
                    inputWavPath = tempWav.absolutePath,
                    outputMp4Path = outputFile.absolutePath,
                    progressListener = progressListener
                )
            }

            if (nativeRes.exitCode != 0 || !outputFile.exists() || outputFile.length() == 0L) {
                val detail = nativeRes.log
                    .replace(Regex("\\u001B\\[[0-9;]*m"), "")
                    .trim()
                    .ifBlank { "Native encoder exited with code ${nativeRes.exitCode}" }
                throw IllegalStateException("Encoding failed: $detail")
            }

            onProgress(
                ConversionProgressUpdate(
                    phase = ConversionPhase.INSPECTING,
                    stageLabel = "Verifying bitstream...",
                    decodePercent = 100,
                    encodePercent = 100
                )
            )
            val stats = EncodingCatalog.parseExhaleLog(nativeRes.log)
            val inspection = Mp4AtomInspector.inspect(outputFile)

            onProgress(
                ConversionProgressUpdate(
                    phase = ConversionPhase.COMPLETED,
                    stageLabel = "Completed",
                    decodePercent = 100,
                    encodePercent = 100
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
                exhaleStats = stats,
                inspection = inspection
            )
        } finally {
            if (tempWav.exists()) {
                tempWav.delete()
            }
        }
    }

    suspend fun saveToMusicFolder(output: ConversionOutput): String = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, output.outputFilename)
                put(MediaStore.Audio.Media.MIME_TYPE, output.mimeType)
                put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/SonusEncoder")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val itemUri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not create MediaStore entry.")

            resolver.openOutputStream(itemUri)?.use { out ->
                FileInputStream(output.outputFile).use { input ->
                    input.copyTo(out)
                }
            } ?: throw IllegalStateException("Could not open MediaStore output stream.")

            values.clear()
            values.put(MediaStore.Audio.Media.IS_PENDING, 0)
            resolver.update(itemUri, values, null, null)
            "Music/SonusEncoder/${output.outputFilename}"
        } else {
            val musicDir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_MUSIC),
                "SonusEncoder"
            ).apply { mkdirs() }
            val dest = File(musicDir, output.outputFilename)
            output.outputFile.copyTo(dest, overwrite = true)
            dest.absolutePath
        }
    }

    fun buildShareIntent(output: ConversionOutput): Intent {
        val contentUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            output.outputFile
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = output.mimeType
            putExtra(Intent.EXTRA_STREAM, contentUri)
            putExtra(Intent.EXTRA_TITLE, output.outputFilename)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
