package com.sonususac.app.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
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
    val mimeType: String
)

/**
 * Decodes MP3, FLAC, WAV, OGG, Opus, M4A, or AAC directly on-device using Android's
 * MediaExtractor + MediaCodec pipeline, resamples to a valid target sample rate
 * (24/32/44.1/48 kHz), remixes channels (1/2/6), and writes a 16-bit PCM WAV file.
 */
object OnDeviceAudioDecoder {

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
        inputSizeBytes: Long = 0L,
        onProgressPercent: (Int) -> Unit
    ): DecodedAudioMetadata {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null

        try {
            onProgressPercent(0)
            extractor.setDataSource(context, sourceUri, null)

            var audioTrackIndex = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    inputFormat = fmt
                    break
                }
            }

            if (audioTrackIndex < 0 || inputFormat == null) {
                throw IllegalArgumentException("No supported audio track found in the selected file.")
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME) ?: "audio/unknown"
            var sourceSampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var sourceChannels = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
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

            var targetSampleRate = EncodingCatalog.snapSampleRate(sourceSampleRate, sampleRateOption, targetFormat)
            var targetChannels = EncodingCatalog.resolveChannels(sourceChannels, channelOption)

            codec = MediaCodec.createDecoderByType(mime)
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
                                    } else if (inputSizeBytes > 0L) {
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
                                sourceSampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                                targetSampleRate = EncodingCatalog.snapSampleRate(sourceSampleRate, sampleRateOption, targetFormat)
                            }
                            if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                sourceChannels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                targetChannels = EncodingCatalog.resolveChannels(sourceChannels, channelOption)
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
                mimeType = mime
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
        return when (pcmEncoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> {
                val sampleCount = byteCount / 4
                val out = FloatArray(sampleCount)
                for (i in 0 until sampleCount) {
                    out[i] = buffer.float.coerceIn(-1f, 1f)
                }
                out
            }

            AudioFormat.ENCODING_PCM_8BIT -> {
                val out = FloatArray(byteCount)
                for (i in 0 until byteCount) {
                    val unsigned = buffer.get().toInt() and 0xFF
                    out[i] = ((unsigned - 128) / 128f).coerceIn(-1f, 1f)
                }
                out
            }

            else -> {
                val sampleCount = (byteCount / 2) - ((byteCount / 2) % max(1, channels))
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
                    if (srcChannels == 1) {
                        val v = input[sBase]
                        output[dBase] = v
                        output[dBase + 1] = v
                    } else if (srcChannels >= 6) {
                        // ITU-R BS.775 5.1 -> Stereo downmix (L, R, C, LFE, Ls, Rs)
                        val l = input[sBase]
                        val r = input[sBase + 1]
                        val c = input[sBase + 2] * 0.7071f
                        val ls = input[sBase + 4] * 0.7071f
                        val rs = input[sBase + 5] * 0.7071f
                        output[dBase] = ((l + c + ls) * 0.65f).coerceIn(-1f, 1f)
                        output[dBase + 1] = ((r + c + rs) * 0.65f).coerceIn(-1f, 1f)
                    } else {
                        output[dBase] = input[sBase]
                        output[dBase + 1] = input[sBase + 1]
                    }
                }

                6 -> {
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
