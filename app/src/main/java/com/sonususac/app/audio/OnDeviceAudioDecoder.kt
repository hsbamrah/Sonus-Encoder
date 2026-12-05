package com.sonususac.app.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class DecodedAudioMetadata(
    val sourceSampleRateHz: Int,
    val sourceChannels: Int,
    val targetSampleRateHz: Int,
    val targetChannels: Int,
    val durationMs: Long,
    val mimeType: String,
    val extractedFromVideo: Boolean = false
)

/**
 * Decodes audio files AND audio streams embedded in video containers (MP4, MKV, WebM, MOV,
 * M4V, MPEG-TS, AVI, 3GP) directly on-device via Android's MediaExtractor + MediaCodec pipeline.
 *
 * Supports MP3, FLAC (including 5-channel 5.0 and 24-bit/32-bit high-res FLAC), WAV/PCM, OGG,
 * Opus, AAC/M4A, and Dolby streams (AC-3, E-AC-3, E-AC-3 JOC / Atmos fallback, and AC-4 when a
 * platform/OEM Dolby decoder is available). Resamples and remixes channels (1 / 2 / 3 / 4 / 5.0 /
 * 5.1 / 6.1 / 7.1 -> 1 / 2 / 6ch) into a 16-bit PCM WAV file for encoding.
 */
object OnDeviceAudioDecoder {

    // Defined inline for minSdk = 26 compatibility (official AudioFormat constants added in API 31)
    private const val ENCODING_PCM_24BIT_PACKED = 21
    private const val ENCODING_PCM_32BIT = 22

    private const val MIME_AC3 = "audio/ac3"
    private const val MIME_EAC3 = "audio/eac3"
    private const val MIME_EAC3_JOC = "audio/eac3-joc"
    private const val MIME_AC4 = "audio/ac4"
    private const val MIME_TRUEHD = "audio/true-hd"

    private data class CandidateAudioTrack(
        val trackIndex: Int,
        val format: MediaFormat,
        val mime: String
    )

    private data class DecoderSelection(
        val trackIndex: Int,
        val format: MediaFormat,
        val originalMime: String,
        val decoderName: String?,
        val decoderMime: String
    )

    private fun findDecoderNameForMime(mime: String): String? {
        return try {
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            val candidates = list.codecInfos.filter { info ->
                !info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
            }
            // Prefer platform/Dolby/Codec2 decoders deterministically
            val preferred = candidates.sortedWith(
                compareByDescending<android.media.MediaCodecInfo> {
                    it.name.contains("dolby", ignoreCase = true)
                }.thenByDescending {
                    it.name.startsWith("c2.", ignoreCase = true)
                }
            ).firstOrNull()
            preferred?.name
        } catch (_: Throwable) {
            null
        }
    }

    private fun friendlyCodecName(mime: String): String = when (mime.lowercase()) {
        MIME_AC3 -> "Dolby Digital (AC-3 / audio/ac3)"
        MIME_EAC3 -> "Dolby Digital Plus (E-AC-3 / audio/eac3)"
        MIME_EAC3_JOC -> "Dolby Digital Plus Atmos (E-AC-3 JOC / audio/eac3-joc)"
        MIME_AC4 -> "Dolby AC-4 (audio/ac4)"
        MIME_TRUEHD -> "Dolby TrueHD (audio/true-hd)"
        "audio/flac" -> "FLAC (audio/flac)"
        "audio/mp4a-latm" -> "AAC (audio/mp4a-latm)"
        "audio/opus" -> "Opus (audio/opus)"
        "audio/vorbis" -> "Vorbis (audio/vorbis)"
        "audio/mpeg" -> "MP3 (audio/mpeg)"
        else -> mime
    }

    private fun selectDecodableAudioTrack(tracks: List<CandidateAudioTrack>): DecoderSelection {
        // First pass: find a track with a direct MediaCodec decoder (or E-AC-3 JOC -> E-AC-3 fallback)
        for (track in tracks) {
            val direct = findDecoderNameForMime(track.mime)
            if (direct != null) {
                return DecoderSelection(
                    trackIndex = track.trackIndex,
                    format = track.format,
                    originalMime = track.mime,
                    decoderName = direct,
                    decoderMime = track.mime
                )
            }
            if (track.mime.equals(MIME_EAC3_JOC, ignoreCase = true)) {
                val eac3Fallback = findDecoderNameForMime(MIME_EAC3)
                if (eac3Fallback != null) {
                    track.format.setString(MediaFormat.KEY_MIME, MIME_EAC3)
                    return DecoderSelection(
                        trackIndex = track.trackIndex,
                        format = track.format,
                        originalMime = track.mime,
                        decoderName = eac3Fallback,
                        decoderMime = MIME_EAC3
                    )
                }
            }
        }

        // Second pass: let MediaCodec.createDecoderByType try the first audio track
        // (some OEM decoders only expose themselves through createDecoderByType)
        val first = tracks.first()
        val fallbackMime = if (first.mime.equals(MIME_EAC3_JOC, ignoreCase = true)) {
            first.format.setString(MediaFormat.KEY_MIME, MIME_EAC3)
            MIME_EAC3
        } else {
            first.mime
        }
        return DecoderSelection(
            trackIndex = first.trackIndex,
            format = first.format,
            originalMime = first.mime,
            decoderName = null,
            decoderMime = fallbackMime
        )
    }

    private fun probeFallbackDurationUs(context: Context, uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (ms > 0L) ms * 1000L else 0L
        } catch (_: Exception) {
            0L
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    fun decodeToWav(
        context: Context,
        sourceUri: Uri,
        outputWavFile: File,
        sampleRateOption: SampleRateOption,
        channelOption: ChannelOption,
        targetFormat: TargetFormat = TargetFormat.XHE_AAC,
        xheAacEngine: XheAacEngine = XheAacEngine.EXHALE,
        inputSizeBytes: Long = 0L,
        onProgressPercent: (Int) -> Unit
    ): DecodedAudioMetadata {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null

        try {
            onProgressPercent(0)
            extractor.setDataSource(context, sourceUri, null)

            var hasVideoTrack = false
            val audioTracks = mutableListOf<CandidateAudioTrack>()
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/", ignoreCase = true)) {
                    hasVideoTrack = true
                } else if (mime.startsWith("audio/", ignoreCase = true)) {
                    audioTracks.add(CandidateAudioTrack(i, fmt, mime))
                }
            }

            if (audioTracks.isEmpty()) {
                throw IllegalArgumentException("No supported audio track found in the selected file.")
            }

            val selection = selectDecodableAudioTrack(audioTracks)
            val inputFormat = selection.format
            extractor.selectTrack(selection.trackIndex)

            var sourceSampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            } else {
                48000
            }
            var sourceChannels = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            } else {
                2
            }
            var durationUs = if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                inputFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }
            if (durationUs <= 0L) {
                durationUs = probeFallbackDurationUs(context, sourceUri)
            }

            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
            if (inputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                pcmEncoding = inputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
            }

            var targetSampleRate = EncodingCatalog.snapSampleRate(
                sourceHz = sourceSampleRate,
                option = sampleRateOption,
                format = targetFormat,
                xheAacEngine = xheAacEngine
            )
            var targetChannels = EncodingCatalog.resolveChannels(
                sourceChannels = sourceChannels,
                option = channelOption,
                format = targetFormat,
                xheAacEngine = xheAacEngine
            )

            codec = try {
                if (selection.decoderName != null) {
                    MediaCodec.createByCodecName(selection.decoderName)
                } else {
                    MediaCodec.createDecoderByType(selection.decoderMime)
                }
            } catch (ex: Exception) {
                val trackSummary = audioTracks.joinToString(", ") { friendlyCodecName(it.mime) }
                throw IllegalStateException(
                    "No on-device Android MediaCodec decoder is available for $trackSummary. " +
                        "Dolby AC-4 / AC-3 / E-AC-3 decoding requires a device with built-in Dolby MediaCodec support.",
                    ex
                )
            }

            codec.configure(inputFormat, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var totalDataBytes = 0L
            var totalCompressedReadBytes = 0L
            var lastReportedPct = 0

            fun reportDecodePct(candidate: Int) {
                val clamped = candidate.coerceIn(0, 99)
                if (clamped > lastReportedPct) {
                    lastReportedPct = clamped
                    onProgressPercent(clamped)
                }
            }

            var resamplerPhase = 0.0
            var previousFrame = FloatArray(targetChannels)
            var hasPreviousFrame = false

            BufferedOutputStream(FileOutputStream(outputWavFile), 65536).use { out ->
                // Reserve 44-byte WAV header; patched with actual sizes after decode finishes
                out.write(ByteArray(44))

                while (!outputDone) {
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(10_000)
                        if (inIdx >= 0) {
                            val inputBuf = codec.getInputBuffer(inIdx)
                            if (inputBuf != null) {
                                val sampleSize = extractor.readSampleData(inputBuf, 0)
                                if (sampleSize < 0) {
                                    codec.queueInputBuffer(
                                        inIdx,
                                        0,
                                        0,
                                        0L,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                    )
                                    inputDone = true
                                } else {
                                    val pts = extractor.sampleTime
                                    totalCompressedReadBytes += sampleSize.toLong()
                                    codec.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                                    extractor.advance()
                                    if (durationUs > 0L && pts >= 0L) {
                                        val pct = ((pts.toDouble() / durationUs.toDouble()) * 99.0).toInt()
                                        reportDecodePct(pct)
                                    } else if (inputSizeBytes > 0L && !hasVideoTrack) {
                                        val pct = ((totalCompressedReadBytes.toDouble() / inputSizeBytes.toDouble()) * 98.0).toInt()
                                        reportDecodePct(pct)
                                    }
                                }
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val fmt = codec.outputFormat
                            if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                sourceSampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                                targetSampleRate = EncodingCatalog.snapSampleRate(
                                    sourceHz = sourceSampleRate,
                                    option = sampleRateOption,
                                    format = targetFormat,
                                    xheAacEngine = xheAacEngine
                                )
                            }
                            if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                sourceChannels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                                targetChannels = EncodingCatalog.resolveChannels(
                                    sourceChannels = sourceChannels,
                                    option = channelOption,
                                    format = targetFormat,
                                    xheAacEngine = xheAacEngine
                                )
                                if (previousFrame.size != targetChannels) {
                                    previousFrame = FloatArray(targetChannels)
                                    hasPreviousFrame = false
                                }
                            }
                            if (fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                pcmEncoding = fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            }
                        }

                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && bufferInfo.size > 0) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                val slice = outBuf.slice().order(ByteOrder.LITTLE_ENDIAN)

                                val floatFrames = decodePcmToNormalizedFloats(
                                    slice,
                                    bufferInfo.size,
                                    sourceChannels,
                                    pcmEncoding
                                )
                                val remixed = remixChannels(floatFrames, sourceChannels, targetChannels)

                                val resampled = if (sourceSampleRate == targetSampleRate) {
                                    remixed
                                } else {
                                    val step = sourceSampleRate.toDouble() / targetSampleRate.toDouble()
                                    val (resampledBuf, nextPhase, lastFrame) = resampleLinear(
                                        remixed,
                                        targetChannels,
                                        step,
                                        resamplerPhase,
                                        if (hasPreviousFrame) previousFrame else null
                                    )
                                    resamplerPhase = nextPhase
                                    if (lastFrame != null) {
                                        previousFrame = lastFrame
                                        hasPreviousFrame = true
                                    }
                                    resampledBuf
                                }

                                val pcmBytes = floatsToPcm16Bytes(resampled)
                                out.write(pcmBytes)
                                totalDataBytes += pcmBytes.size

                                if (durationUs > 0L) {
                                    val bytesPerSec = targetSampleRate.toLong() * targetChannels.toLong() * 2L
                                    if (bytesPerSec > 0L) {
                                        val decodedUs = (totalDataBytes * 1_000_000L) / bytesPerSec
                                        val pct = ((decodedUs.toDouble() / durationUs.toDouble()) * 99.0).toInt()
                                        reportDecodePct(pct)
                                    }
                                }
                            }

                            codec.releaseOutputBuffer(outIdx, false)

                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        }
                    }
                }
                out.flush()
            }

            if (totalDataBytes == 0L) {
                throw IllegalStateException("Decoded audio stream contained zero PCM samples.")
            }

            writeWavHeader(outputWavFile, targetSampleRate, targetChannels, totalDataBytes)
            onProgressPercent(100)

            val computedDurationMs = if (durationUs > 0L) {
                durationUs / 1000L
            } else {
                val bytesPerSec = targetSampleRate.toLong() * targetChannels.toLong() * 2L
                if (bytesPerSec > 0L) (totalDataBytes * 1000L) / bytesPerSec else 0L
            }

            return DecodedAudioMetadata(
                sourceSampleRateHz = sourceSampleRate,
                sourceChannels = sourceChannels,
                targetSampleRateHz = targetSampleRate,
                targetChannels = targetChannels,
                durationMs = computedDurationMs,
                mimeType = selection.originalMime,
                extractedFromVideo = hasVideoTrack
            )
        } finally {
            try {
                codec?.stop()
            } catch (_: Exception) {
            }
            try {
                codec?.release()
            } catch (_: Exception) {
            }
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun decodePcmToNormalizedFloats(
        buffer: ByteBuffer,
        byteCount: Int,
        channels: Int,
        pcmEncoding: Int
    ): FloatArray {
        val ch = max(1, channels)
        return when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> {
                val rawSamples = byteCount / 4
                val sampleCount = rawSamples - (rawSamples % ch)
                val out = FloatArray(sampleCount)
                for (i in 0 until sampleCount) {
                    out[i] = buffer.float.coerceIn(-1f, 1f)
                }
                out
            }

            ENCODING_PCM_24BIT_PACKED -> {
                val rawSamples = byteCount / 3
                val sampleCount = rawSamples - (rawSamples % ch)
                val out = FloatArray(sampleCount)
                for (i in 0 until sampleCount) {
                    val b0 = buffer.get().toInt() and 0xFF
                    val b1 = buffer.get().toInt() and 0xFF
                    val b2 = buffer.get().toInt() // sign-extended top byte
                    val signed24 = (b2 shl 16) or (b1 shl 8) or b0
                    out[i] = (signed24 / 8388608f).coerceIn(-1f, 1f)
                }
                out
            }

            ENCODING_PCM_32BIT -> {
                val rawSamples = byteCount / 4
                val sampleCount = rawSamples - (rawSamples % ch)
                val out = FloatArray(sampleCount)
                for (i in 0 until sampleCount) {
                    out[i] = (buffer.int / 2147483648.0).toFloat().coerceIn(-1f, 1f)
                }
                out
            }

            AudioFormat.ENCODING_PCM_8BIT -> {
                val sampleCount = byteCount - (byteCount % ch)
                val out = FloatArray(sampleCount)
                for (i in 0 until sampleCount) {
                    val unsigned = buffer.get().toInt() and 0xFF
                    out[i] = ((unsigned - 128) / 128f).coerceIn(-1f, 1f)
                }
                out
            }

            else -> {
                val rawSamples = byteCount / 2
                val sampleCount = rawSamples - (rawSamples % ch)
                val out = FloatArray(sampleCount)
                for (i in 0 until sampleCount) {
                    out[i] = (buffer.short / 32768f).coerceIn(-1f, 1f)
                }
                out
            }
        }
    }

    private fun remixChannels(
        input: FloatArray,
        srcChannels: Int,
        dstChannels: Int
    ): FloatArray {
        if (srcChannels == dstChannels || srcChannels <= 0) return input
        val frameCount = input.size / srcChannels
        val output = FloatArray(frameCount * dstChannels)

        for (f in 0 until frameCount) {
            val sBase = f * srcChannels
            val dBase = f * dstChannels

            when (dstChannels) {
                1 -> {
                    var sum = 0f
                    for (c in 0 until srcChannels) {
                        sum += input[sBase + c]
                    }
                    output[dBase] = (sum / srcChannels).coerceIn(-1f, 1f)
                }

                2 -> {
                    when (srcChannels) {
                        1 -> {
                            val v = input[sBase]
                            output[dBase] = v
                            output[dBase + 1] = v
                        }

                        3 -> {
                            // 3.0 (FL, FR, FC) -> Stereo
                            val l = input[sBase]
                            val r = input[sBase + 1]
                            val c = input[sBase + 2] * 0.7071f
                            output[dBase] = ((l + c) * 0.72f).coerceIn(-1f, 1f)
                            output[dBase + 1] = ((r + c) * 0.72f).coerceIn(-1f, 1f)
                        }

                        4 -> {
                            // Quad / 4.0 (FL, FR, BL, BR) -> Stereo
                            val l = input[sBase]
                            val r = input[sBase + 1]
                            val bl = input[sBase + 2] * 0.7071f
                            val br = input[sBase + 3] * 0.7071f
                            output[dBase] = ((l + bl) * 0.72f).coerceIn(-1f, 1f)
                            output[dBase + 1] = ((r + br) * 0.72f).coerceIn(-1f, 1f)
                        }

                        5 -> {
                            // 5.0 (FL, FR, FC, BL, BR — e.g. 5ch FLAC / 5.0 Dolby) -> ITU-R BS.775 Stereo
                            val l = input[sBase]
                            val r = input[sBase + 1]
                            val c = input[sBase + 2] * 0.7071f
                            val bl = input[sBase + 3] * 0.7071f
                            val br = input[sBase + 4] * 0.7071f
                            output[dBase] = ((l + c + bl) * 0.65f).coerceIn(-1f, 1f)
                            output[dBase + 1] = ((r + c + br) * 0.65f).coerceIn(-1f, 1f)
                        }

                        6 -> {
                            // 5.1 (FL, FR, FC, LFE, BL, BR) -> ITU-R BS.775 Stereo
                            val l = input[sBase]
                            val r = input[sBase + 1]
                            val c = input[sBase + 2] * 0.7071f
                            val ls = input[sBase + 4] * 0.7071f
                            val rs = input[sBase + 5] * 0.7071f
                            output[dBase] = ((l + c + ls) * 0.65f).coerceIn(-1f, 1f)
                            output[dBase + 1] = ((r + c + rs) * 0.65f).coerceIn(-1f, 1f)
                        }

                        7 -> {
                            // 6.1 (FL, FR, FC, LFE, BC, SL, SR) -> Stereo
                            val l = input[sBase]
                            val r = input[sBase + 1]
                            val c = input[sBase + 2] * 0.7071f
                            val bc = input[sBase + 4] * 0.5f
                            val sl = input[sBase + 5] * 0.7071f
                            val sr = input[sBase + 6] * 0.7071f
                            output[dBase] = ((l + c + sl + bc) * 0.6f).coerceIn(-1f, 1f)
                            output[dBase + 1] = ((r + c + sr + bc) * 0.6f).coerceIn(-1f, 1f)
                        }

                        else -> {
                            // 7.1+ (FL, FR, FC, LFE, BL, BR, SL, SR) -> Stereo
                            val l = input[sBase]
                            val r = input[sBase + 1]
                            val c = input[sBase + 2] * 0.7071f
                            val bl = input[sBase + 4] * 0.5f
                            val br = input[sBase + 5] * 0.5f
                            val sl = input[sBase + 6] * 0.5f
                            val sr = input[sBase + 7] * 0.5f
                            output[dBase] = ((l + c + bl + sl) * 0.6f).coerceIn(-1f, 1f)
                            output[dBase + 1] = ((r + c + br + sr) * 0.6f).coerceIn(-1f, 1f)
                        }
                    }
                }

                6 -> {
                    when (srcChannels) {
                        5 -> {
                            // 5.0 (FL, FR, FC, BL, BR) -> 5.1 (FL, FR, FC, silent LFE, BL, BR)
                            output[dBase] = input[sBase]
                            output[dBase + 1] = input[sBase + 1]
                            output[dBase + 2] = input[sBase + 2]
                            output[dBase + 3] = 0f
                            output[dBase + 4] = input[sBase + 3]
                            output[dBase + 5] = input[sBase + 4]
                        }

                        7 -> {
                            // 6.1 (FL, FR, FC, LFE, BC, SL, SR) -> 5.1
                            val bc = input[sBase + 4] * 0.7071f
                            output[dBase] = input[sBase]
                            output[dBase + 1] = input[sBase + 1]
                            output[dBase + 2] = input[sBase + 2]
                            output[dBase + 3] = input[sBase + 3]
                            output[dBase + 4] = ((input[sBase + 5] + bc) * 0.75f).coerceIn(-1f, 1f)
                            output[dBase + 5] = ((input[sBase + 6] + bc) * 0.75f).coerceIn(-1f, 1f)
                        }

                        in 8..Int.MAX_VALUE -> {
                            // 7.1 (FL, FR, FC, LFE, BL, BR, SL, SR) -> 5.1 fold-down
                            output[dBase] = input[sBase]
                            output[dBase + 1] = input[sBase + 1]
                            output[dBase + 2] = input[sBase + 2]
                            output[dBase + 3] = input[sBase + 3]
                            output[dBase + 4] = ((input[sBase + 4] + input[sBase + 6]) * 0.7071f).coerceIn(-1f, 1f)
                            output[dBase + 5] = ((input[sBase + 5] + input[sBase + 7]) * 0.7071f).coerceIn(-1f, 1f)
                        }

                        4 -> {
                            // 4.0 (FL, FR, BL, BR) -> 5.1
                            val l = input[sBase]
                            val r = input[sBase + 1]
                            output[dBase] = l
                            output[dBase + 1] = r
                            output[dBase + 2] = ((l + r) * 0.3535f).coerceIn(-1f, 1f)
                            output[dBase + 3] = 0f
                            output[dBase + 4] = input[sBase + 2]
                            output[dBase + 5] = input[sBase + 3]
                        }

                        3 -> {
                            // 3.0 (FL, FR, FC) -> 5.1
                            val l = input[sBase]
                            val r = input[sBase + 1]
                            output[dBase] = l
                            output[dBase + 1] = r
                            output[dBase + 2] = input[sBase + 2]
                            output[dBase + 3] = 0f
                            output[dBase + 4] = l * 0.4f
                            output[dBase + 5] = r * 0.4f
                        }

                        else -> {
                            // Up-mix mono or stereo into FL, FR, FC, LFE, BL, BR
                            val l = input[sBase]
                            val r = if (srcChannels > 1) input[sBase + 1] else l
                            val center = (l + r) * 0.5f
                            output[dBase] = l
                            output[dBase + 1] = r
                            output[dBase + 2] = center * 0.7071f
                            output[dBase + 3] = 0f
                            output[dBase + 4] = l * 0.5f
                            output[dBase + 5] = r * 0.5f
                        }
                    }
                }

                else -> {
                    for (c in 0 until dstChannels) {
                        output[dBase + c] = input[sBase + min(c, srcChannels - 1)]
                    }
                }
            }
        }
        return output
    }

    private data class ResampleResult(
        val samples: FloatArray,
        val nextPhase: Double,
        val lastFrame: FloatArray?
    )

    private fun resampleLinear(
        input: FloatArray,
        channels: Int,
        step: Double,
        startPhase: Double,
        prevFrame: FloatArray?
    ): ResampleResult {
        val inFrames = input.size / channels
        if (inFrames == 0) {
            return ResampleResult(FloatArray(0), startPhase, prevFrame)
        }

        val estimatedOut = max(1, ((inFrames.toDouble() - startPhase) / step).toInt() + 2)
        val out = FloatArray(estimatedOut * channels)
        var outFrames = 0
        var pos = startPhase

        while (pos < inFrames - 1e-9) {
            if (outFrames >= estimatedOut) break
            val idx0 = floor(pos).toInt()
            val frac = (pos - idx0).toFloat()
            val idx1 = min(idx0 + 1, inFrames - 1)

            val outBase = outFrames * channels
            for (c in 0 until channels) {
                val s0 = if (idx0 < 0 && prevFrame != null) {
                    prevFrame[c]
                } else {
                    input[max(0, idx0) * channels + c]
                }
                val s1 = input[idx1 * channels + c]
                out[outBase + c] = s0 + (s1 - s0) * frac
            }
            outFrames++
            pos += step
        }

        val lastFrame = FloatArray(channels)
        val lastBase = (inFrames - 1) * channels
        for (c in 0 until channels) {
            lastFrame[c] = input[lastBase + c]
        }

        return ResampleResult(
            samples = out.copyOf(outFrames * channels),
            nextPhase = pos - inFrames,
            lastFrame = lastFrame
        )
    }

    private fun floatsToPcm16Bytes(floats: FloatArray): ByteArray {
        val bytes = ByteArray(floats.size * 2)
        var j = 0
        for (sample in floats) {
            val clamped = (sample * 32767f).roundToInt().coerceIn(-32768, 32767)
            bytes[j++] = (clamped and 0xFF).toByte()
            bytes[j++] = ((clamped shr 8) and 0xFF).toByte()
        }
        return bytes
    }

    private fun writeWavHeader(
        file: File,
        sampleRate: Int,
        channels: Int,
        dataBytes: Long
    ) {
        val byteRate = sampleRate * channels * 2
        val blockAlign = channels * 2
        val riffChunkSize = min(0xFFFFFFFFL, 36L + dataBytes).toInt()
        val dataChunkSize = min(0xFFFFFFFFL, dataBytes).toInt()

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        header.put("RIFF".toByteArray(Charsets.US_ASCII))
        header.putInt(riffChunkSize)
        header.put("WAVE".toByteArray(Charsets.US_ASCII))
        header.put("fmt ".toByteArray(Charsets.US_ASCII))
        header.putInt(16) // PCM fmt chunk size
        header.putShort(1) // AudioFormat = 1 (PCM)
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate)
        header.putShort(blockAlign.toShort())
        header.putShort(16) // BitsPerSample
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataChunkSize)

        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0)
            raf.write(header.array())
        }
    }
}
