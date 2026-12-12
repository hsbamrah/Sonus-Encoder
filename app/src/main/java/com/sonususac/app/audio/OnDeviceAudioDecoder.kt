package com.sonususac.app.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import java.io.BufferedInputStream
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
 * Reusable zero-allocation scratch buffer holder for high-speed PCM decoding,
 * channel downmixing, and PCM16 packing on large audio/video files.
 */
internal class PcmFastScratch {
    var byteScratch = ByteArray(131072)
    var outByteScratch = ByteArray(131072)
    var floatScratch = FloatArray(32768)
    var remixFloatScratch = FloatArray(32768)

    fun ensureByteScratch(size: Int): ByteArray {
        if (byteScratch.size < size) {
            byteScratch = ByteArray(max(size, byteScratch.size * 2))
        }
        return byteScratch
    }

    fun ensureOutByteScratch(size: Int): ByteArray {
        if (outByteScratch.size < size) {
            outByteScratch = ByteArray(max(size, outByteScratch.size * 2))
        }
        return outByteScratch
    }

    fun ensureFloatScratch(size: Int): FloatArray {
        if (floatScratch.size < size) {
            floatScratch = FloatArray(max(size, floatScratch.size * 2))
        }
        return floatScratch
    }

    fun ensureRemixFloatScratch(size: Int): FloatArray {
        if (remixFloatScratch.size < size) {
            remixFloatScratch = FloatArray(max(size, remixFloatScratch.size * 2))
        }
        return remixFloatScratch
    }
}

/**
 * Unified high-speed on-device audio & video-audio decoder:
 * 1. Instant 1 MB streaming pass-through for uncompressed 16-bit PCM WAV files when rate & channels match.
 * 2. Software FFmpeg decoding via Media3FfmpegAudioDecoder (1 MB read-ahead + zero-allocation float/downmix)
 *    for DTS, DTS-HD, DTS-UHD, Dolby AC-3, E-AC-3 (Atmos JOC), TrueHD, MLP, 5ch/24-bit FLAC, ALAC, AAC, and MP3
 *    inside MKV, MP4, MOV, WebM, MPEG-TS, M2TS, or elementary streams.
 * 3. Fast MediaExtractor + MediaCodec pipeline with zero-allocation PCM16 copy & fast integer downmix
 *    for Opus, Vorbis, WAV, AAC, MP3, and OEM Dolby AC-4 decoders.
 */
object OnDeviceAudioDecoder {

    // Defined inline for minSdk = 26 compatibility (official AudioFormat constants added in API 31)
    internal const val ENCODING_PCM_24BIT_PACKED = 21
    internal const val ENCODING_PCM_32BIT = 22

    private const val MIME_AC3 = "audio/ac3"
    private const val MIME_EAC3 = "audio/eac3"
    private const val MIME_EAC3_JOC = "audio/eac3-joc"
    private const val MIME_AC4 = "audio/ac4"
    private const val MIME_TRUEHD = "audio/true-hd"
    private const val MIME_DTS = "audio/vnd.dts"
    private const val MIME_DTS_HD = "audio/vnd.dts.hd"
    private const val MIME_DTS_UHD = "audio/vnd.dts.uhd"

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
        MIME_DTS -> "DTS (audio/vnd.dts)"
        MIME_DTS_HD -> "DTS-HD (audio/vnd.dts.hd)"
        MIME_DTS_UHD -> "DTS:X / DTS-UHD (audio/vnd.dts.uhd)"
        "audio/flac" -> "FLAC (audio/flac)"
        "audio/mp4a-latm" -> "AAC (audio/mp4a-latm)"
        "audio/opus" -> "Opus (audio/opus)"
        "audio/vorbis" -> "Vorbis (audio/vorbis)"
        "audio/mpeg" -> "MP3 (audio/mpeg)"
        else -> mime
    }

    private fun selectDecodableAudioTrack(tracks: List<CandidateAudioTrack>): DecoderSelection {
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

    /**
     * Ultra-fast direct streaming copy for large 16-bit PCM WAV files when no resampling or channel remix is needed.
     * Bypasses MediaCodec / FFmpeg completely (up to 50x faster for multi-hundred-MB WAV masters).
     */
    private fun tryFastWavPassThrough(
        context: Context,
        sourceUri: Uri,
        outputWavFile: File,
        sampleRateOption: SampleRateOption,
        channelOption: ChannelOption,
        targetFormat: TargetFormat,
        xheAacEngine: XheAacEngine,
        onProgressPercent: (Int) -> Unit
    ): DecodedAudioMetadata? {
        return try {
            val rawStream = context.contentResolver.openInputStream(sourceUri) ?: return null
            BufferedInputStream(rawStream, 1024 * 1024).use { bis ->
                val riff = ByteArray(12)
                if (readFullyStream(bis, riff, 0, 12) < 12) return null
                if (String(riff, 0, 4, Charsets.US_ASCII) != "RIFF" ||
                    String(riff, 8, 4, Charsets.US_ASCII) != "WAVE"
                ) {
                    return null
                }

                var audioFormat = 0
                var channels = 0
                var sampleRate = 0
                var bitsPerSample = 0
                var dataBytes = -1L
                val chunkHdr = ByteArray(8)
                while (dataBytes < 0L) {
                    if (readFullyStream(bis, chunkHdr, 0, 8) < 8) return null
                    val id = String(chunkHdr, 0, 4, Charsets.US_ASCII)
                    val sz = ByteBuffer.wrap(chunkHdr, 4, 4)
                        .order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
                    when (id) {
                        "fmt " -> {
                            if (sz < 16L || sz > 4096L) return null
                            val fmt = ByteArray(sz.toInt())
                            if (readFullyStream(bis, fmt, 0, fmt.size) < 16) return null
                            val bb = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
                            audioFormat = bb.short.toInt() and 0xFFFF
                            channels = bb.short.toInt() and 0xFFFF
                            sampleRate = bb.int
                            bb.int // byteRate
                            bb.short // blockAlign
                            bitsPerSample = bb.short.toInt() and 0xFFFF
                            if ((sz and 1L) != 0L) bis.skip(1L)
                        }
                        "data" -> dataBytes = sz
                        else -> {
                            var skip = sz + (sz and 1L)
                            while (skip > 0L) {
                                val s = bis.skip(skip)
                                if (s <= 0L) {
                                    if (bis.read() < 0) return null
                                    skip--
                                } else {
                                    skip -= s
                                }
                            }
                        }
                    }
                }

                if (audioFormat != 1 || bitsPerSample != 16 || channels !in 1..6 || sampleRate < 8000 || dataBytes <= 0L) {
                    return null
                }

                val targetSr = EncodingCatalog.snapSampleRate(sampleRate, sampleRateOption, targetFormat, xheAacEngine)
                val targetCh = EncodingCatalog.resolveChannels(channels, channelOption, targetFormat, xheAacEngine)
                if (targetSr != sampleRate || targetCh != channels) {
                    return null
                }

                onProgressPercent(0)
                val copyBuf = ByteArray(512 * 1024)
                var copied = 0L
                var lastPct = 0
                BufferedOutputStream(FileOutputStream(outputWavFile), 1024 * 1024).use { bos ->
                    bos.write(ByteArray(44))
                    var remaining = dataBytes
                    while (remaining > 0L) {
                        val toRead = min(copyBuf.size.toLong(), remaining).toInt()
                        val n = bis.read(copyBuf, 0, toRead)
                        if (n <= 0) break
                        bos.write(copyBuf, 0, n)
                        copied += n.toLong()
                        remaining -= n.toLong()
                        val pct = ((copied.toDouble() / dataBytes.toDouble()) * 99.0).toInt().coerceIn(0, 99)
                        if (pct > lastPct) {
                            lastPct = pct
                            onProgressPercent(pct)
                        }
                    }
                    bos.flush()
                }
                if (copied <= 0L) return null
                writeWavHeader(outputWavFile, sampleRate, channels, copied)
                onProgressPercent(100)
                val bytesPerSec = sampleRate.toLong() * channels.toLong() * 2L
                val durMs = if (bytesPerSec > 0L) (copied * 1000L) / bytesPerSec else 0L
                DecodedAudioMetadata(
                    sourceSampleRateHz = sampleRate,
                    sourceChannels = channels,
                    targetSampleRateHz = sampleRate,
                    targetChannels = channels,
                    durationMs = durMs,
                    mimeType = "audio/raw",
                    extractedFromVideo = false
                )
            }
        } catch (_: Throwable) {
            if (outputWavFile.exists()) outputWavFile.delete()
            null
        }
    }

    private fun readFullyStream(bis: BufferedInputStream, dst: ByteArray, off: Int, len: Int): Int {
        var total = 0
        while (total < len) {
            val r = bis.read(dst, off + total, len - total)
            if (r <= 0) break
            total += r
        }
        return total
    }

    private fun requiresSoftwareFfmpeg(mime: String, format: MediaFormat): Boolean {
        val m = mime.lowercase()
        if (m == MIME_AC3 || m == MIME_EAC3 || m == MIME_EAC3_JOC || m == MIME_TRUEHD ||
            m == MIME_DTS || m == MIME_DTS_HD || m == MIME_DTS_UHD ||
            m == "audio/alac" || m == "audio/mlp" || m.startsWith("audio/vnd.dts")
        ) {
            return true
        }
        if (m == "audio/flac") {
            val ch = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else {
                2
            }
            val pcmEnc = if (format.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                format.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }
            if (ch > 2 || pcmEnc != AudioFormat.ENCODING_PCM_16BIT) {
                return true
            }
        }
        return false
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
        preferredAudioStreamOrder: Int = 0,
        onProgressPercent: (Int) -> Unit
    ): DecodedAudioMetadata {
        // 0. Instant 1 MB streaming pass-through for matching 16-bit PCM WAV files
        if (preferredAudioStreamOrder == 0) {
            val wavFast = tryFastWavPassThrough(
                context = context,
                sourceUri = sourceUri,
                outputWavFile = outputWavFile,
                sampleRateOption = sampleRateOption,
                channelOption = channelOption,
                targetFormat = targetFormat,
                xheAacEngine = xheAacEngine,
                onProgressPercent = onProgressPercent
            )
            if (wavFast != null) {
                return wavFast
            }
        }

        var preferFfmpegFirst = false
        val probeExtractor = MediaExtractor()
        try {
            probeExtractor.setDataSource(context, sourceUri, null)
            var hasVideoTrack = false
            val foundAudioFormats = mutableListOf<Pair<String, MediaFormat>>()
            for (i in 0 until probeExtractor.trackCount) {
                val fmt = probeExtractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/", ignoreCase = true)) {
                    hasVideoTrack = true
                } else if (mime.startsWith("audio/", ignoreCase = true)) {
                    foundAudioFormats.add(mime to fmt)
                }
            }
            if (foundAudioFormats.isEmpty()) {
                preferFfmpegFirst = true
            } else {
                val chosen = foundAudioFormats.getOrNull(preferredAudioStreamOrder) ?: foundAudioFormats.first()
                val ffmpegSupportsChosen = isFfmpegAvailableForMime(chosen.first)
                if (requiresSoftwareFfmpeg(chosen.first, chosen.second) ||
                    findDecoderNameForMime(chosen.first) == null ||
                    (hasVideoTrack && ffmpegSupportsChosen)
                ) {
                    preferFfmpegFirst = true
                }
            }
        } catch (_: Throwable) {
            preferFfmpegFirst = true
        } finally {
            try {
                probeExtractor.release()
            } catch (_: Exception) {
            }
        }

        var ffmpegError: Throwable? = null
        if (preferFfmpegFirst) {
            try {
                val softwareDecoded = Media3FfmpegAudioDecoder.tryDecodeToWav(
                    context = context,
                    sourceUri = sourceUri,
                    outputWavFile = outputWavFile,
                    sampleRateOption = sampleRateOption,
                    channelOption = channelOption,
                    targetFormat = targetFormat,
                    xheAacEngine = xheAacEngine,
                    inputSizeBytes = inputSizeBytes,
                    preferredAudioStreamOrder = preferredAudioStreamOrder,
                    onProgressPercent = onProgressPercent
                )
                if (softwareDecoded != null) {
                    return softwareDecoded
                }
            } catch (ex: Throwable) {
                ffmpegError = ex
                if (outputWavFile.exists()) {
                    outputWavFile.delete()
                }
            }
        }

        return try {
            decodeWithNativeMediaCodec(
                context = context,
                sourceUri = sourceUri,
                outputWavFile = outputWavFile,
                sampleRateOption = sampleRateOption,
                channelOption = channelOption,
                targetFormat = targetFormat,
                xheAacEngine = xheAacEngine,
                inputSizeBytes = inputSizeBytes,
                preferredAudioStreamOrder = preferredAudioStreamOrder,
                priorFfmpegError = ffmpegError,
                onProgressPercent = onProgressPercent
            )
        } catch (nativeEx: Throwable) {
            if (!preferFfmpegFirst) {
                if (outputWavFile.exists()) {
                    outputWavFile.delete()
                }
                val softwareDecoded = Media3FfmpegAudioDecoder.tryDecodeToWav(
                    context = context,
                    sourceUri = sourceUri,
                    outputWavFile = outputWavFile,
                    sampleRateOption = sampleRateOption,
                    channelOption = channelOption,
                    targetFormat = targetFormat,
                    xheAacEngine = xheAacEngine,
                    inputSizeBytes = inputSizeBytes,
                    preferredAudioStreamOrder = preferredAudioStreamOrder,
                    onProgressPercent = onProgressPercent
                )
                if (softwareDecoded != null) {
                    return softwareDecoded
                }
            }
            throw nativeEx
        }
    }

    @OptIn(UnstableApi::class)
    private fun isFfmpegAvailableForMime(mime: String): Boolean {
        return try {
            FfmpegLibrary.isAvailable() && FfmpegLibrary.supportsFormat(mime)
        } catch (_: Throwable) {
            false
        }
    }

    private fun decodeWithNativeMediaCodec(
        context: Context,
        sourceUri: Uri,
        outputWavFile: File,
        sampleRateOption: SampleRateOption,
        channelOption: ChannelOption,
        targetFormat: TargetFormat,
        xheAacEngine: XheAacEngine,
        inputSizeBytes: Long,
        preferredAudioStreamOrder: Int = 0,
        priorFfmpegError: Throwable?,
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
                val fallbackMsg = priorFfmpegError?.message
                throw IllegalArgumentException(
                    fallbackMsg ?: "No supported audio track found in the selected file."
                )
            }

            val prioritizedTracks = if (preferredAudioStreamOrder in audioTracks.indices) {
                listOf(audioTracks[preferredAudioStreamOrder]) + audioTracks.filterIndexed { idx, _ -> idx != preferredAudioStreamOrder }
            } else {
                audioTracks
            }
            val selection = selectDecodableAudioTrack(prioritizedTracks)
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

            val chosenDecoder = selection.decoderName
            codec = try {
                if (chosenDecoder != null) {
                    MediaCodec.createByCodecName(chosenDecoder)
                } else {
                    MediaCodec.createDecoderByType(selection.decoderMime)
                }
            } catch (ex: Exception) {
                val trackSummary = audioTracks.joinToString(", ") { friendlyCodecName(it.mime) }
                throw IllegalStateException(
                    "Could not decode $trackSummary on this device. Software FFmpeg supports DTS, AC-3, E-AC-3, TrueHD, FLAC, ALAC, MP3, and AAC; Dolby AC-4 requires a device with a built-in AC-4 MediaCodec decoder.",
                    ex
                )
            }

            if (selection.decoderMime.equals(MediaFormat.MIMETYPE_AUDIO_AAC, ignoreCase = true)) {
                try {
                    inputFormat.setInteger(MediaFormat.KEY_AAC_DRC_TARGET_REFERENCE_LEVEL, -1)
                    inputFormat.setInteger(MediaFormat.KEY_AAC_DRC_ATTENUATION_FACTOR, 0)
                    inputFormat.setInteger(MediaFormat.KEY_AAC_DRC_BOOST_FACTOR, 0)
                    inputFormat.setInteger(MediaFormat.KEY_AAC_DRC_HEAVY_COMPRESSION, 0)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        inputFormat.setInteger(MediaFormat.KEY_AAC_DRC_EFFECT_TYPE, -1)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        inputFormat.setInteger(MediaFormat.KEY_AAC_DRC_ALBUM_MODE, 0)
                    }
                } catch (_: Exception) {
                }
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
            val scratch = PcmFastScratch()

            BufferedOutputStream(FileOutputStream(outputWavFile), 1024 * 1024).use { out ->
                out.write(ByteArray(44))

                while (!outputDone) {
                    // Feed up to 8 input buffers back-to-back with minimal wait
                    var fedCount = 0
                    while (!inputDone && fedCount < 8) {
                        val inIdx = codec.dequeueInputBuffer(if (fedCount == 0) 500L else 0L)
                        if (inIdx < 0) break
                        fedCount++
                        val inputBuf = codec.getInputBuffer(inIdx)
                        if (inputBuf != null) {
                            inputBuf.clear()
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

                    // Drain all ready output buffers back-to-back
                    var drainedAny = false
                    while (!outputDone) {
                        val outIdx = codec.dequeueOutputBuffer(bufferInfo, if (drainedAny) 0L else 500L)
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
                                drainedAny = true
                            }

                            outIdx >= 0 -> {
                                drainedAny = true
                                val outBuf = codec.getOutputBuffer(outIdx)
                                if (outBuf != null && bufferInfo.size > 0) {
                                    outBuf.position(bufferInfo.offset)
                                    outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                    val slice = outBuf.slice().order(ByteOrder.LITTLE_ENDIAN)

                                    if (sourceSampleRate == targetSampleRate) {
                                        totalDataBytes += writeDecodedPcmSameRateFast(
                                            buffer = slice,
                                            byteCount = bufferInfo.size,
                                            srcChannels = sourceChannels,
                                            dstChannels = targetChannels,
                                            pcmEncoding = pcmEncoding,
                                            scratch = scratch,
                                            out = out
                                        )
                                    } else {
                                        val floatFrames = decodePcmToNormalizedFloats(
                                            slice,
                                            bufferInfo.size,
                                            sourceChannels,
                                            pcmEncoding
                                        )
                                        val remixed = remixChannels(floatFrames, sourceChannels, targetChannels)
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
                                        val pcmBytes = floatsToPcm16Bytes(resampledBuf)
                                        out.write(pcmBytes)
                                        totalDataBytes += pcmBytes.size
                                    }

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

                            else -> break
                        }
                    }
                }
                out.flush()
            }

            if (totalDataBytes == 0L) {
                throw IllegalStateException("Decoded audio stream contained zero PCM samples.")
            }

            val bytesPerSec = targetSampleRate.toLong() * targetChannels.toLong() * 2L
            val decodedDurationUs = if (bytesPerSec > 0L) (totalDataBytes * 1_000_000L) / bytesPerSec else 0L
            if (durationUs > 5_000_000L && decodedDurationUs > 0L && decodedDurationUs < (durationUs * 90L) / 100L) {
                if (outputWavFile.exists()) {
                    outputWavFile.delete()
                }
                throw IllegalStateException(
                    "Android MediaExtractor stopped early (${decodedDurationUs / 1000L} ms of ${durationUs / 1000L} ms); falling back to software FFmpeg demuxer."
                )
            }

            writeWavHeader(outputWavFile, targetSampleRate, targetChannels, totalDataBytes)
            onProgressPercent(100)

            val actualDecodedMs = if (bytesPerSec > 0L) (totalDataBytes * 1000L) / bytesPerSec else 0L
            val computedDurationMs = if (actualDecodedMs > 0L) {
                actualDecodedMs
            } else if (durationUs > 0L) {
                durationUs / 1000L
            } else {
                0L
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

    /**
     * Zero-allocation high-speed PCM pipeline when sourceSampleRate == targetSampleRate.
     * Handles:
     * - Direct 16-bit PCM passthrough (no conversion)
     * - Fast integer PCM16 downmix (6->2, 6->1, 2->1, 1->2) with zero float/array allocations
     * - Fused float32 / 24-bit / 32-bit PCM -> (optional channel remix) -> PCM16 bytes using reusable scratch arrays
     */
    internal fun writeDecodedPcmSameRateFast(
        buffer: ByteBuffer,
        byteCount: Int,
        srcChannels: Int,
        dstChannels: Int,
        pcmEncoding: Int,
        scratch: PcmFastScratch,
        out: BufferedOutputStream
    ): Long {
        if (pcmEncoding == AudioFormat.ENCODING_PCM_16BIT) {
            if (srcChannels == dstChannels) {
                return writePcm16Direct(buffer, byteCount, srcChannels, scratch.byteScratch, out)
            }
            if ((srcChannels == 6 && (dstChannels == 2 || dstChannels == 1)) ||
                (srcChannels == 2 && dstChannels == 1) ||
                (srcChannels == 1 && dstChannels == 2)
            ) {
                return writePcm16IntegerRemix(buffer, byteCount, srcChannels, dstChannels, scratch, out)
            }
        }

        // Fast zero-allocation float path for ENCODING_PCM_FLOAT (FFmpeg AC-3/E-AC-3/DTS/MP3/AAC) & 24/32-bit PCM
        val ch = max(1, srcChannels)
        val sampleCount: Int
        val floats: FloatArray

        when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> {
                val rawSamples = byteCount / 4
                sampleCount = rawSamples - (rawSamples % ch)
                if (sampleCount <= 0) return 0L
                floats = scratch.ensureFloatScratch(sampleCount)
                val fb = buffer.asFloatBuffer()
                fb.get(floats, 0, sampleCount)
            }
            ENCODING_PCM_24BIT_PACKED -> {
                val rawSamples = byteCount / 3
                sampleCount = rawSamples - (rawSamples % ch)
                if (sampleCount <= 0) return 0L
                val rawBytes = scratch.ensureByteScratch(sampleCount * 3)
                buffer.get(rawBytes, 0, sampleCount * 3)
                floats = scratch.ensureFloatScratch(sampleCount)
                var j = 0
                for (i in 0 until sampleCount) {
                    val b0 = rawBytes[j].toInt() and 0xFF
                    val b1 = rawBytes[j + 1].toInt() and 0xFF
                    val b2 = rawBytes[j + 2].toInt()
                    j += 3
                    floats[i] = ((b2 shl 16) or (b1 shl 8) or b0) * (1f / 8388608f)
                }
            }
            ENCODING_PCM_32BIT -> {
                val rawSamples = byteCount / 4
                sampleCount = rawSamples - (rawSamples % ch)
                if (sampleCount <= 0) return 0L
                floats = scratch.ensureFloatScratch(sampleCount)
                val ib = buffer.asIntBuffer()
                for (i in 0 until sampleCount) {
                    floats[i] = (ib.get() * (1.0 / 2147483648.0)).toFloat()
                }
            }
            AudioFormat.ENCODING_PCM_8BIT -> {
                sampleCount = byteCount - (byteCount % ch)
                if (sampleCount <= 0) return 0L
                val rawBytes = scratch.ensureByteScratch(sampleCount)
                buffer.get(rawBytes, 0, sampleCount)
                floats = scratch.ensureFloatScratch(sampleCount)
                for (i in 0 until sampleCount) {
                    floats[i] = ((rawBytes[i].toInt() and 0xFF) - 128) * (1f / 128f)
                }
            }
            else -> {
                val rawSamples = byteCount / 2
                sampleCount = rawSamples - (rawSamples % ch)
                if (sampleCount <= 0) return 0L
                floats = scratch.ensureFloatScratch(sampleCount)
                val sb = buffer.asShortBuffer()
                for (i in 0 until sampleCount) {
                    floats[i] = sb.get() * (1f / 32768f)
                }
            }
        }

        val frameCount = sampleCount / ch
        val outSampleCount = frameCount * dstChannels
        val outByteCount = outSampleCount * 2
        val outBytes = scratch.ensureOutByteScratch(outByteCount)

        if (ch == dstChannels) {
            var j = 0
            for (i in 0 until sampleCount) {
                val v = floats[i]
                val clamped = when {
                    v >= 1f -> 32767
                    v <= -1f -> -32768
                    else -> (v * 32767f).toInt()
                }
                outBytes[j++] = (clamped and 0xFF).toByte()
                outBytes[j++] = ((clamped shr 8) and 0xFF).toByte()
            }
        } else {
            val remixed = scratch.ensureRemixFloatScratch(outSampleCount)
            remixChannelsInto(floats, frameCount, ch, dstChannels, remixed)
            var j = 0
            for (i in 0 until outSampleCount) {
                val v = remixed[i]
                val clamped = when {
                    v >= 1f -> 32767
                    v <= -1f -> -32768
                    else -> (v * 32767f).toInt()
                }
                outBytes[j++] = (clamped and 0xFF).toByte()
                outBytes[j++] = ((clamped shr 8) and 0xFF).toByte()
            }
        }

        out.write(outBytes, 0, outByteCount)
        return outByteCount.toLong()
    }

    private fun writePcm16IntegerRemix(
        buffer: ByteBuffer,
        byteCount: Int,
        srcChannels: Int,
        dstChannels: Int,
        scratch: PcmFastScratch,
        out: BufferedOutputStream
    ): Long {
        val srcFrameBytes = srcChannels * 2
        val frameCount = byteCount / srcFrameBytes
        if (frameCount <= 0) return 0L
        val inBytesCount = frameCount * srcFrameBytes
        val inBuf = scratch.ensureByteScratch(inBytesCount)
        buffer.get(inBuf, 0, inBytesCount)

        val outByteCount = frameCount * dstChannels * 2
        val outBuf = scratch.ensureOutByteScratch(outByteCount)
        var s = 0
        var d = 0

        when {
            srcChannels == 6 && dstChannels == 2 -> {
                for (f in 0 until frameCount) {
                    val l = ((inBuf[s + 1].toInt() shl 8) or (inBuf[s].toInt() and 0xFF)).toShort().toInt()
                    val r = ((inBuf[s + 3].toInt() shl 8) or (inBuf[s + 2].toInt() and 0xFF)).toShort().toInt()
                    val c = ((inBuf[s + 5].toInt() shl 8) or (inBuf[s + 4].toInt() and 0xFF)).toShort().toInt()
                    val lfe = ((inBuf[s + 7].toInt() shl 8) or (inBuf[s + 6].toInt() and 0xFF)).toShort().toInt()
                    val ls = ((inBuf[s + 9].toInt() shl 8) or (inBuf[s + 8].toInt() and 0xFF)).toShort().toInt()
                    val rs = ((inBuf[s + 11].toInt() shl 8) or (inBuf[s + 10].toInt() and 0xFF)).toShort().toInt()
                    s += 12
                    // Match playback ITU-R BS.775 matrix: 0.48*L + 0.34*C + 0.16*LFE + 0.34*Ls
                    val ol = ((492 * l + 348 * c + 164 * lfe + 348 * ls) shr 10).coerceIn(-32768, 32767)
                    val or = ((492 * r + 348 * c + 164 * lfe + 348 * rs) shr 10).coerceIn(-32768, 32767)
                    outBuf[d++] = (ol and 0xFF).toByte()
                    outBuf[d++] = ((ol shr 8) and 0xFF).toByte()
                    outBuf[d++] = (or and 0xFF).toByte()
                    outBuf[d++] = ((or shr 8) and 0xFF).toByte()
                }
            }
            srcChannels == 6 && dstChannels == 1 -> {
                for (f in 0 until frameCount) {
                    var sum = 0
                    for (c in 0 until 6) {
                        sum += ((inBuf[s + 1].toInt() shl 8) or (inBuf[s].toInt() and 0xFF)).toShort().toInt()
                        s += 2
                    }
                    val m = (sum / 6).coerceIn(-32768, 32767)
                    outBuf[d++] = (m and 0xFF).toByte()
                    outBuf[d++] = ((m shr 8) and 0xFF).toByte()
                }
            }
            srcChannels == 2 && dstChannels == 1 -> {
                for (f in 0 until frameCount) {
                    val l = ((inBuf[s + 1].toInt() shl 8) or (inBuf[s].toInt() and 0xFF)).toShort().toInt()
                    val r = ((inBuf[s + 3].toInt() shl 8) or (inBuf[s + 2].toInt() and 0xFF)).toShort().toInt()
                    s += 4
                    val m = (l + r) shr 1
                    outBuf[d++] = (m and 0xFF).toByte()
                    outBuf[d++] = ((m shr 8) and 0xFF).toByte()
                }
            }
            else -> { // 1 -> 2
                for (f in 0 until frameCount) {
                    val b0 = inBuf[s++]
                    val b1 = inBuf[s++]
                    outBuf[d++] = b0
                    outBuf[d++] = b1
                    outBuf[d++] = b0
                    outBuf[d++] = b1
                }
            }
        }

        out.write(outBuf, 0, outByteCount)
        return outByteCount.toLong()
    }

    internal fun writePcm16Direct(
        buffer: ByteBuffer,
        byteCount: Int,
        channels: Int,
        scratch: ByteArray,
        out: BufferedOutputStream
    ): Long {
        val frameBytes = max(1, channels) * 2
        var remaining = byteCount - (byteCount % frameBytes)
        var written = 0L
        while (remaining > 0) {
            val chunk = min(remaining, scratch.size)
            buffer.get(scratch, 0, chunk)
            out.write(scratch, 0, chunk)
            remaining -= chunk
            written += chunk.toLong()
        }
        return written
    }

    internal fun decodePcmToNormalizedFloats(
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
                buffer.asFloatBuffer().get(out, 0, sampleCount)
                out
            }

            ENCODING_PCM_24BIT_PACKED -> {
                val rawSamples = byteCount / 3
                val sampleCount = rawSamples - (rawSamples % ch)
                val out = FloatArray(sampleCount)
                for (i in 0 until sampleCount) {
                    val b0 = buffer.get().toInt() and 0xFF
                    val b1 = buffer.get().toInt() and 0xFF
                    val b2 = buffer.get().toInt()
                    val signed24 = (b2 shl 16) or (b1 shl 8) or b0
                    out[i] = (signed24 / 8388608f).coerceIn(-1f, 1f)
                }
                out
            }

            ENCODING_PCM_32BIT -> {
                val rawSamples = byteCount / 4
                val sampleCount = rawSamples - (rawSamples % ch)
                val out = FloatArray(sampleCount)
                val ib = buffer.asIntBuffer()
                for (i in 0 until sampleCount) {
                    out[i] = (ib.get() / 2147483648.0).toFloat().coerceIn(-1f, 1f)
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
                val sb = buffer.asShortBuffer()
                for (i in 0 until sampleCount) {
                    out[i] = (sb.get() / 32768f).coerceIn(-1f, 1f)
                }
                out
            }
        }
    }

    internal fun remixChannels(
        input: FloatArray,
        srcChannels: Int,
        dstChannels: Int
    ): FloatArray {
        if (srcChannels == dstChannels || srcChannels <= 0) return input
        val frameCount = input.size / srcChannels
        val output = FloatArray(frameCount * dstChannels)
        remixChannelsInto(input, frameCount, srcChannels, dstChannels, output)
        return output
    }

    private fun remixChannelsInto(
        input: FloatArray,
        frameCount: Int,
        srcChannels: Int,
        dstChannels: Int,
        output: FloatArray
    ) {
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
                            val l = input[sBase]
                            val r = input[sBase + 1]
                            val c = input[sBase + 2]
                            output[dBase] = (0.60f * l + 0.42f * c).coerceIn(-1f, 1f)
                            output[dBase + 1] = (0.60f * r + 0.42f * c).coerceIn(-1f, 1f)
                        }

                        4 -> {
                            val l = input[sBase]
                            val r = input[sBase + 1]
                            val bl = input[sBase + 2]
                            val br = input[sBase + 3]
                            output[dBase] = (0.60f * l + 0.42f * bl).coerceIn(-1f, 1f)
                            output[dBase + 1] = (0.60f * r + 0.42f * br).coerceIn(-1f, 1f)
                        }

                        5 -> {
                            val l = input[sBase]
                            val r = input[sBase + 1]
                            val c = input[sBase + 2]
                            val bl = input[sBase + 3]
                            val br = input[sBase + 4]
                            output[dBase] = (0.50f * l + 0.35f * c + 0.35f * bl).coerceIn(-1f, 1f)
                            output[dBase + 1] = (0.50f * r + 0.35f * c + 0.35f * br).coerceIn(-1f, 1f)
                        }

                        6 -> {
                            val l = input[sBase]
                            val r = input[sBase + 1]
                            val c = input[sBase + 2]
                            val lfe = input[sBase + 3]
                            val ls = input[sBase + 4]
                            val rs = input[sBase + 5]
                            output[dBase] = (0.48f * l + 0.34f * c + 0.16f * lfe + 0.34f * ls).coerceIn(-1f, 1f)
                            output[dBase + 1] = (0.48f * r + 0.34f * c + 0.16f * lfe + 0.34f * rs).coerceIn(-1f, 1f)
                        }

                        7 -> {
                            val l = input[sBase]
                            val r = input[sBase + 1]
                            val c = input[sBase + 2]
                            val lfe = input[sBase + 3]
                            val bc = input[sBase + 4]
                            val sl = input[sBase + 5]
                            val sr = input[sBase + 6]
                            output[dBase] = (0.45f * l + 0.32f * c + 0.15f * lfe + 0.24f * bc + 0.32f * sl).coerceIn(-1f, 1f)
                            output[dBase + 1] = (0.45f * r + 0.32f * c + 0.15f * lfe + 0.24f * bc + 0.32f * sr).coerceIn(-1f, 1f)
                        }

                        else -> {
                            val l = input[sBase]
                            val r = input[sBase + 1]
                            val c = input[sBase + 2]
                            val lfe = input[sBase + 3]
                            val bl = input[sBase + 4]
                            val br = input[sBase + 5]
                            val sl = input[sBase + 6]
                            val sr = input[sBase + 7]
                            output[dBase] = (0.42f * l + 0.30f * c + 0.14f * lfe + 0.30f * bl + 0.30f * sl).coerceIn(-1f, 1f)
                            output[dBase + 1] = (0.42f * r + 0.30f * c + 0.14f * lfe + 0.30f * br + 0.30f * sr).coerceIn(-1f, 1f)
                        }
                    }
                }

                6 -> {
                    when (srcChannels) {
                        5 -> {
                            output[dBase] = input[sBase]
                            output[dBase + 1] = input[sBase + 1]
                            output[dBase + 2] = input[sBase + 2]
                            output[dBase + 3] = 0f
                            output[dBase + 4] = input[sBase + 3]
                            output[dBase + 5] = input[sBase + 4]
                        }

                        7 -> {
                            val bc = input[sBase + 4] * 0.7071f
                            output[dBase] = input[sBase]
                            output[dBase + 1] = input[sBase + 1]
                            output[dBase + 2] = input[sBase + 2]
                            output[dBase + 3] = input[sBase + 3]
                            output[dBase + 4] = ((input[sBase + 5] + bc) * 0.75f).coerceIn(-1f, 1f)
                            output[dBase + 5] = ((input[sBase + 6] + bc) * 0.75f).coerceIn(-1f, 1f)
                        }

                        in 8..Int.MAX_VALUE -> {
                            output[dBase] = input[sBase]
                            output[dBase + 1] = input[sBase + 1]
                            output[dBase + 2] = input[sBase + 2]
                            output[dBase + 3] = input[sBase + 3]
                            output[dBase + 4] = ((input[sBase + 4] + input[sBase + 6]) * 0.7071f).coerceIn(-1f, 1f)
                            output[dBase + 5] = ((input[sBase + 5] + input[sBase + 7]) * 0.7071f).coerceIn(-1f, 1f)
                        }

                        4 -> {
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
    }

    internal data class ResampleResult(
        val samples: FloatArray,
        val nextPhase: Double,
        val lastFrame: FloatArray?
    )

    internal fun resampleLinear(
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

    internal fun floatsToPcm16Bytes(floats: FloatArray): ByteArray {
        val bytes = ByteArray(floats.size * 2)
        var j = 0
        for (sample in floats) {
            val clamped = (sample * 32767f).roundToInt().coerceIn(-32768, 32767)
            bytes[j++] = (clamped and 0xFF).toByte()
            bytes[j++] = ((clamped shr 8) and 0xFF).toByte()
        }
        return bytes
    }

    internal fun writeWavHeader(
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
        header.putInt(16)
        header.putShort(1)
        header.putShort(channels.toShort())
        header.putInt(sampleRate)
        header.putInt(byteRate)
        header.putShort(blockAlign.toShort())
        header.putShort(16)
        header.put("data".toByteArray(Charsets.US_ASCII))
        header.putInt(dataChunkSize)

        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0)
            raf.write(header.array())
        }
    }
}
