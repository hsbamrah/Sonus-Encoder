package com.sonususac.app.audio

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Additional on-device audio encoders:
 * 1. NativeAndroidHeAacV2Encoder: Platform MediaCodec HE-AAC v2 (SBR+PS for stereo <=64 kbps, SBR HE-AAC v1 otherwise) -> .m4a / .mp4
 * 2. OnDeviceFlacEncoder: Android c2.android.flac.encoder with automatic pure-Kotlin RFC 9639 lossless FLAC fallback -> .flac
 */
object AdditionalEncoders {

    private data class WavMeta(
        val sampleRate: Int,
        val channels: Int,
        val dataBytes: Long
    )

    private fun readExact(input: BufferedInputStream, buf: ByteArray, offset: Int, len: Int): Int {
        var total = 0
        while (total < len) {
            val r = input.read(buf, offset + total, len - total)
            if (r <= 0) break
            total += r
        }
        return total
    }

    private fun parseWavHeader(input: BufferedInputStream): WavMeta {
        val riff = ByteArray(12)
        if (readExact(input, riff, 0, 12) < 12) {
            throw IllegalArgumentException("Input WAV file is truncated.")
        }
        var sampleRate = 48000
        var channels = 2
        var dataSize = -1L
        val chunkHdr = ByteArray(8)
        while (dataSize < 0L) {
            if (readExact(input, chunkHdr, 0, 8) < 8) {
                throw IllegalArgumentException("Unexpected EOF parsing WAV header.")
            }
            val id = String(chunkHdr, 0, 4, Charsets.US_ASCII)
            val size = ByteBuffer.wrap(chunkHdr, 4, 4)
                .order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
            when (id) {
                "fmt " -> {
                    val fmt = ByteArray(size.toInt())
                    readExact(input, fmt, 0, fmt.size)
                    val bb = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN)
                    bb.short
                    channels = bb.short.toInt() and 0xFFFF
                    sampleRate = bb.int
                    if ((size and 1L) != 0L) input.skip(1)
                }
                "data" -> dataSize = size
                else -> {
                    var skip = size + (size and 1L)
                    while (skip > 0L) {
                        val s = input.skip(skip)
                        if (s <= 0L) {
                            if (input.read() < 0) break
                            skip--
                        } else {
                            skip -= s
                        }
                    }
                }
            }
        }
        return WavMeta(sampleRate.coerceAtLeast(8000), channels.coerceAtLeast(1), dataSize.coerceAtLeast(0L))
    }

    // =========================================================================
    // 1. Native Android HE-AAC v2 / v1 Encoder (MediaCodec + MediaMuxer -> .m4a / .mp4)
    // =========================================================================

    fun encodeHeAacV2(
        inputWavFile: File,
        outputMp4File: File,
        bitrateKbps: Int,
        aacProfileMode: Int = 0,
        bitrateMode: Int = 0,
        onProgressPercent: (Int) -> Unit
    ): AndroidEncodeResult {
        if (outputMp4File.exists()) outputMp4File.delete()
        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            onProgressPercent(0)
            BufferedInputStream(FileInputStream(inputWavFile), 262144).use { wavIn ->
                val wav = parseWavHeader(wavIn)
                val bytesPerFrame = wav.channels * 2
                val maxKbps = if (aacProfileMode == 3) {
                    if (wav.channels <= 1) 160 else 320
                } else {
                    EncodingCatalog.bitrateRangeFor(TargetFormat.HE_AAC_V2, wav.channels).last
                }
                val minKbps = EncodingCatalog.bitrateRangeFor(TargetFormat.HE_AAC_V2, wav.channels).first
                val clampedKbps = bitrateKbps.coerceIn(minKbps, maxKbps)

                val preferredProfiles: List<Pair<Int, String>> = when (aacProfileMode) {
                    1 -> listOf(
                        MediaCodecInfo.CodecProfileLevel.AACObjectHE_PS to "HE-AAC v2 (SBR+PS)",
                        MediaCodecInfo.CodecProfileLevel.AACObjectHE to "HE-AAC v1 (SBR)",
                        MediaCodecInfo.CodecProfileLevel.AACObjectLC to "AAC-LC Fallback"
                    )
                    2 -> listOf(
                        MediaCodecInfo.CodecProfileLevel.AACObjectHE to "HE-AAC v1 (SBR)",
                        MediaCodecInfo.CodecProfileLevel.AACObjectLC to "AAC-LC Fallback"
                    )
                    3 -> listOf(
                        MediaCodecInfo.CodecProfileLevel.AACObjectLC to "AAC-LC"
                    )
                    else -> if (wav.channels == 2 && clampedKbps <= 64) {
                        listOf(
                            MediaCodecInfo.CodecProfileLevel.AACObjectHE_PS to "HE-AAC v2 (SBR+PS)",
                            MediaCodecInfo.CodecProfileLevel.AACObjectHE to "HE-AAC v1 (SBR)",
                            MediaCodecInfo.CodecProfileLevel.AACObjectLC to "AAC-LC Fallback"
                        )
                    } else {
                        listOf(
                            MediaCodecInfo.CodecProfileLevel.AACObjectHE to "HE-AAC v1 (SBR)",
                            MediaCodecInfo.CodecProfileLevel.AACObjectLC to "AAC-LC Fallback"
                        )
                    }
                }

                var activeProfileLabel = "HE-AAC v2"
                var codecName = "Android HE-AAC"
                var configured = false
                var lastConfigError: Throwable? = null

                for ((aacProfile, profileLabel) in preferredProfiles) {
                    var candidate: MediaCodec? = null
                    try {
                        fun buildFormat(applyBitrateMode: Boolean): MediaFormat =
                            MediaFormat.createAudioFormat(
                                MediaFormat.MIMETYPE_AUDIO_AAC,
                                wav.sampleRate,
                                wav.channels
                            ).apply {
                                setInteger(MediaFormat.KEY_BIT_RATE, clampedKbps * 1000)
                                setInteger(MediaFormat.KEY_AAC_PROFILE, aacProfile)
                                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, max(16384, wav.channels * 4096))
                                if (applyBitrateMode && bitrateMode == 1) {
                                    setInteger(
                                        MediaFormat.KEY_BITRATE_MODE,
                                        MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
                                    )
                                }
                            }
                        candidate = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
                        codecName = try { candidate.name } catch (_: Exception) { "Android MediaCodec" }
                        try {
                            candidate.configure(buildFormat(applyBitrateMode = bitrateMode == 1), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                        } catch (_: Throwable) {
                            candidate.reset()
                            candidate.configure(buildFormat(applyBitrateMode = false), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                        }
                        candidate.start()
                        codec = candidate
                        activeProfileLabel = profileLabel
                        configured = true
                        break
                    } catch (ex: Throwable) {
                        lastConfigError = ex
                        try { candidate?.release() } catch (_: Exception) {}
                    }
                }

                if (!configured || codec == null) {
                    throw IllegalStateException(
                        "Device MediaCodec rejected HE-AAC encoding at ${clampedKbps} kbps / ${wav.channels}ch.",
                        lastConfigError
                    )
                }

                muxer = MediaMuxer(outputMp4File.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val bufferInfo = MediaCodec.BufferInfo()
                var trackIndex = -1
                var inputDone = false
                var outputDone = false
                var totalRead = 0L
                var totalFrames = 0L
                var lastPct = 0
                var sumSq = 0.0
                var peakAbs = 0.0
                var totalSamples = 0L
                val staging = ByteArray(16384)

                while (!outputDone) {
                    if (Thread.currentThread().isInterrupted) {
                        throw InterruptedException("HE-AAC encoding cancelled.")
                    }
                    if (!inputDone) {
                        val inIdx = codec!!.dequeueInputBuffer(5_000)
                        if (inIdx >= 0) {
                            val inBuf = codec!!.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                inBuf.clear()
                                val rem = if (wav.dataBytes > 0L) wav.dataBytes - totalRead else staging.size.toLong()
                                val cap = (inBuf.capacity() / bytesPerFrame) * bytesPerFrame
                                val chunk = ((min(min(cap.toLong(), staging.size.toLong()), rem).toInt()) / bytesPerFrame) * bytesPerFrame
                                val n = if (chunk > 0) readExact(wavIn, staging, 0, chunk) else 0
                                if (n <= 0) {
                                    val eosPts = (totalFrames * 1_000_000L) / wav.sampleRate
                                    codec!!.queueInputBuffer(inIdx, 0, 0, eosPts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inputDone = true
                                } else {
                                    val valid = (n / bytesPerFrame) * bytesPerFrame
                                    var b = 0
                                    while (b + 1 < valid) {
                                        val s = ((staging[b + 1].toInt() shl 8) or (staging[b].toInt() and 0xFF)).toShort()
                                        val norm = s / 32768.0
                                        sumSq += norm * norm
                                        val a = abs(norm)
                                        if (a > peakAbs) peakAbs = a
                                        totalSamples++
                                        b += 2
                                    }
                                    inBuf.put(staging, 0, valid)
                                    val pts = (totalFrames * 1_000_000L) / wav.sampleRate
                                    codec!!.queueInputBuffer(inIdx, 0, valid, pts, 0)
                                    totalRead += valid
                                    totalFrames += valid / bytesPerFrame
                                    if (wav.dataBytes > 0L) {
                                        val pct = ((totalRead.toDouble() / wav.dataBytes) * 99.0).toInt().coerceIn(0, 99)
                                        if (pct > lastPct) {
                                            lastPct = pct
                                            onProgressPercent(pct)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val outIdx = codec!!.dequeueOutputBuffer(bufferInfo, 5_000)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            trackIndex = muxer!!.addTrack(codec!!.outputFormat)
                            muxer!!.start()
                            muxerStarted = true
                        }
                        outIdx >= 0 -> {
                            val outBuf = codec!!.getOutputBuffer(outIdx)
                            val isConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            if (!isConfig && outBuf != null && bufferInfo.size > 0 && muxerStarted) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                muxer!!.writeSampleData(trackIndex, outBuf, bufferInfo)
                            }
                            codec!!.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        }
                    }
                }

                if (!muxerStarted) {
                    throw IllegalStateException("Android HE-AAC encoder produced no output frames.")
                }
                muxer!!.stop()
                muxerStarted = false
                muxer!!.release()
                muxer = null
                onProgressPercent(100)

                val durSec = totalFrames.toDouble() / wav.sampleRate
                val avgKbps = if (durSec > 0.0) (outputMp4File.length() * 8.0) / (durSec * 1000.0) else clampedKbps.toDouble()
                val rms = if (totalSamples > 0L) sqrt(sumSq / totalSamples) else 0.0
                val lufs = if (rms > 1e-9) 20.0 * log10(rms) - 0.691 else -96.0
                val peak = if (peakAbs > 1e-9) 20.0 * log10(peakAbs) else -96.0

                return AndroidEncodeResult(
                    stats = ExhaleStats(
                        averageBitrateKbps = avgKbps,
                        integratedLoudnessLufs = lufs,
                        samplePeakDbfs = peak,
                        rawLog = String.format(Locale.US, "%s (%s) %.1f kbps", activeProfileLabel, codecName, avgKbps)
                    ),
                    codecName = "$activeProfileLabel ($codecName)"
                )
            }
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            if (muxer != null) {
                try { if (muxerStarted) muxer?.stop() } catch (_: Exception) {}
                try { muxer?.release() } catch (_: Exception) {}
            }
        }
    }

    // =========================================================================
    // 2. Lossless FLAC Encoder (Android MediaCodec audio/flac + RFC 9639 fallback)
    // =========================================================================

    private fun findFlacEncoderName(): String? {
        return try {
            val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            list.codecInfos.firstOrNull { info ->
                info.isEncoder && info.supportedTypes.any { it.equals(MediaFormat.MIMETYPE_AUDIO_FLAC, ignoreCase = true) }
            }?.name
        } catch (_: Throwable) {
            null
        }
    }

    fun encodeFlac(
        inputWavFile: File,
        outputFlacFile: File,
        compressionLevel: Int = 5,
        onProgressPercent: (Int) -> Unit
    ): AndroidEncodeResult {
        val clampedLevel = compressionLevel.coerceIn(0, 8)
        val codecName = findFlacEncoderName()
        if (codecName != null) {
            try {
                return encodeFlacWithMediaCodec(codecName, inputWavFile, outputFlacFile, clampedLevel, onProgressPercent)
            } catch (ie: InterruptedException) {
                if (outputFlacFile.exists()) outputFlacFile.delete()
                throw ie
            } catch (_: Throwable) {
                if (outputFlacFile.exists()) outputFlacFile.delete()
            }
        }
        return encodeFlacPureKotlin(inputWavFile, outputFlacFile, onProgressPercent)
    }

    private fun encodeFlacWithMediaCodec(
        codecName: String,
        inputWavFile: File,
        outputFlacFile: File,
        compressionLevel: Int,
        onProgressPercent: (Int) -> Unit
    ): AndroidEncodeResult {
        if (outputFlacFile.exists()) outputFlacFile.delete()
        var codec: MediaCodec? = null
        try {
            onProgressPercent(0)
            BufferedInputStream(FileInputStream(inputWavFile), 262144).use { wavIn ->
                val wav = parseWavHeader(wavIn)
                val bytesPerFrame = wav.channels * 2
                val format = MediaFormat.createAudioFormat(
                    MediaFormat.MIMETYPE_AUDIO_FLAC,
                    wav.sampleRate,
                    wav.channels
                ).apply {
                    setInteger(MediaFormat.KEY_FLAC_COMPRESSION_LEVEL, compressionLevel.coerceIn(0, 8))
                    setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, max(16384, wav.channels * 4096))
                }

                codec = MediaCodec.createByCodecName(codecName)
                codec!!.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                codec!!.start()

                val bufferInfo = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                var totalRead = 0L
                var totalFrames = 0L
                var lastPct = 0
                var sumSq = 0.0
                var peakAbs = 0.0
                var totalSamples = 0L
                val staging = ByteArray(16384)
                val outScratch = ByteArray(65536)

                BufferedOutputStream(FileOutputStream(outputFlacFile), 524288).use { bos ->
                    while (!outputDone) {
                        if (Thread.currentThread().isInterrupted) {
                            throw InterruptedException("FLAC encoding cancelled.")
                        }
                        if (!inputDone) {
                            val inIdx = codec!!.dequeueInputBuffer(5_000)
                            if (inIdx >= 0) {
                                val inBuf = codec!!.getInputBuffer(inIdx)
                                if (inBuf != null) {
                                    inBuf.clear()
                                    val rem = if (wav.dataBytes > 0L) wav.dataBytes - totalRead else staging.size.toLong()
                                    val cap = (inBuf.capacity() / bytesPerFrame) * bytesPerFrame
                                    val chunk = ((min(min(cap.toLong(), staging.size.toLong()), rem).toInt()) / bytesPerFrame) * bytesPerFrame
                                    val n = if (chunk > 0) readExact(wavIn, staging, 0, chunk) else 0
                                    if (n <= 0) {
                                        val eosPts = (totalFrames * 1_000_000L) / wav.sampleRate
                                        codec!!.queueInputBuffer(inIdx, 0, 0, eosPts, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                        inputDone = true
                                    } else {
                                        val valid = (n / bytesPerFrame) * bytesPerFrame
                                        var b = 0
                                        while (b + 1 < valid) {
                                            val s = ((staging[b + 1].toInt() shl 8) or (staging[b].toInt() and 0xFF)).toShort()
                                            val norm = s / 32768.0
                                            sumSq += norm * norm
                                            val a = abs(norm)
                                            if (a > peakAbs) peakAbs = a
                                            totalSamples++
                                            b += 2
                                        }
                                        inBuf.put(staging, 0, valid)
                                        val pts = (totalFrames * 1_000_000L) / wav.sampleRate
                                        codec!!.queueInputBuffer(inIdx, 0, valid, pts, 0)
                                        totalRead += valid
                                        totalFrames += valid / bytesPerFrame
                                        if (wav.dataBytes > 0L) {
                                            val pct = ((totalRead.toDouble() / wav.dataBytes) * 99.0).toInt().coerceIn(0, 99)
                                            if (pct > lastPct) {
                                                lastPct = pct
                                                onProgressPercent(pct)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        val outIdx = codec!!.dequeueOutputBuffer(bufferInfo, 5_000)
                        if (outIdx >= 0) {
                            val outBuf = codec!!.getOutputBuffer(outIdx)
                            if (outBuf != null && bufferInfo.size > 0) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                var left = bufferInfo.size
                                while (left > 0) {
                                    val take = min(left, outScratch.size)
                                    outBuf.get(outScratch, 0, take)
                                    bos.write(outScratch, 0, take)
                                    left -= take
                                }
                            }
                            codec!!.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        }
                    }
                    bos.flush()
                }

                if (!outputFlacFile.exists() || outputFlacFile.length() < 42L) {
                    throw IllegalStateException("MediaCodec FLAC output too small")
                }
                patchFlacStreamInfoTotalSamples(outputFlacFile, totalFrames)
                onProgressPercent(100)

                val durSec = totalFrames.toDouble() / wav.sampleRate
                val avgKbps = if (durSec > 0.0) (outputFlacFile.length() * 8.0) / (durSec * 1000.0) else null
                val rms = if (totalSamples > 0L) sqrt(sumSq / totalSamples) else 0.0
                val lufs = if (rms > 1e-9) 20.0 * log10(rms) - 0.691 else -96.0
                val peak = if (peakAbs > 1e-9) 20.0 * log10(peakAbs) else -96.0

                return AndroidEncodeResult(
                    stats = ExhaleStats(
                        averageBitrateKbps = avgKbps,
                        integratedLoudnessLufs = lufs,
                        samplePeakDbfs = peak,
                        rawLog = "FLAC Lossless ($codecName) · Level ${compressionLevel.coerceIn(0, 8)}"
                    ),
                    codecName = "FLAC Lossless ($codecName)"
                )
            }
        } finally {
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
        }
    }

    private fun patchFlacStreamInfoTotalSamples(flacFile: File, totalSamples: Long) {
        try {
            RandomAccessFile(flacFile, "rw").use { raf ->
                val magic = ByteArray(4)
                raf.readFully(magic)
                if (String(magic, Charsets.US_ASCII) != "fLaC") return
                raf.seek(21L)
                val b21 = raf.read() and 0xF0
                val top4 = ((totalSamples ushr 32) and 0x0F).toInt()
                raf.seek(21L)
                raf.write(b21 or top4)
                raf.write(((totalSamples ushr 24) and 0xFF).toInt())
                raf.write(((totalSamples ushr 16) and 0xFF).toInt())
                raf.write(((totalSamples ushr 8) and 0xFF).toInt())
                raf.write((totalSamples and 0xFF).toInt())
            }
        } catch (_: Exception) {
        }
    }

    private fun encodeFlacPureKotlin(
        inputWavFile: File,
        outputFlacFile: File,
        onProgressPercent: (Int) -> Unit
    ): AndroidEncodeResult {
        if (outputFlacFile.exists()) outputFlacFile.delete()
        onProgressPercent(0)
        BufferedInputStream(FileInputStream(inputWavFile), 262144).use { wavIn ->
            val wav = parseWavHeader(wavIn)
            val blockSize = 4096
            val bytesPerFrame = wav.channels * 2
            val totalFrames = wav.dataBytes / bytesPerFrame
            val md5 = MessageDigest.getInstance("MD5")
            var sumSq = 0.0
            var peakAbs = 0.0
            var totalSamples = 0L
            var framesEncoded = 0L
            var frameIndex = 0L
            var lastPct = 0

            val pcmBlock = ByteArray(blockSize * bytesPerFrame)
            BufferedOutputStream(FileOutputStream(outputFlacFile), 524288).use { bos ->
                bos.write(ByteArray(42))

                while (framesEncoded < totalFrames) {
                    if (Thread.currentThread().isInterrupted) {
                        throw InterruptedException("FLAC encoding cancelled.")
                    }
                    val toFrames = min(blockSize.toLong(), totalFrames - framesEncoded).toInt()
                    val toBytes = toFrames * bytesPerFrame
                    val n = readExact(wavIn, pcmBlock, 0, toBytes)
                    if (n <= 0) break
                    val actualFrames = n / bytesPerFrame
                    md5.update(pcmBlock, 0, actualFrames * bytesPerFrame)

                    var b = 0
                    while (b + 1 < actualFrames * bytesPerFrame) {
                        val s = ((pcmBlock[b + 1].toInt() shl 8) or (pcmBlock[b].toInt() and 0xFF)).toShort()
                        val norm = s / 32768.0
                        sumSq += norm * norm
                        val a = abs(norm)
                        if (a > peakAbs) peakAbs = a
                        totalSamples++
                        b += 2
                    }

                    val frameBytes = buildVerbatimFlacFrame(pcmBlock, actualFrames, wav.channels, wav.sampleRate, frameIndex)
                    bos.write(frameBytes)

                    framesEncoded += actualFrames
                    frameIndex++
                    val pct = ((framesEncoded.toDouble() / max(1L, totalFrames)) * 99.0).toInt().coerceIn(0, 99)
                    if (pct > lastPct) {
                        lastPct = pct
                        onProgressPercent(pct)
                    }
                }
                bos.flush()
            }

            val digest = md5.digest()
            val header = ByteArray(42)
            header[0] = 'f'.code.toByte()
            header[1] = 'L'.code.toByte()
            header[2] = 'a'.code.toByte()
            header[3] = 'C'.code.toByte()
            header[4] = 0x80.toByte()
            header[5] = 0
            header[6] = 0
            header[7] = 34
            header[8] = 0x10; header[9] = 0x00
            header[10] = 0x10; header[11] = 0x00
            val sr = wav.sampleRate
            val chMinus1 = (wav.channels - 1) and 0x07
            val bpsMinus1 = 15
            header[18] = ((sr ushr 12) and 0xFF).toByte()
            header[19] = ((sr ushr 4) and 0xFF).toByte()
            header[20] = (((sr and 0x0F) shl 4) or (chMinus1 shl 1) or (bpsMinus1 ushr 4)).toByte()
            header[21] = (((bpsMinus1 and 0x0F) shl 4) or ((framesEncoded ushr 32) and 0x0F).toInt()).toByte()
            header[22] = ((framesEncoded ushr 24) and 0xFF).toByte()
            header[23] = ((framesEncoded ushr 16) and 0xFF).toByte()
            header[24] = ((framesEncoded ushr 8) and 0xFF).toByte()
            header[25] = (framesEncoded and 0xFF).toByte()
            System.arraycopy(digest, 0, header, 26, 16)

            RandomAccessFile(outputFlacFile, "rw").use { raf ->
                raf.seek(0L)
                raf.write(header)
            }
            onProgressPercent(100)

            val durSec = framesEncoded.toDouble() / wav.sampleRate
            val avgKbps = if (durSec > 0.0) (outputFlacFile.length() * 8.0) / (durSec * 1000.0) else null
            val rms = if (totalSamples > 0L) sqrt(sumSq / totalSamples) else 0.0
            val lufs = if (rms > 1e-9) 20.0 * log10(rms) - 0.691 else -96.0
            val peak = if (peakAbs > 1e-9) 20.0 * log10(peakAbs) else -96.0

            return AndroidEncodeResult(
                stats = ExhaleStats(
                    averageBitrateKbps = avgKbps,
                    integratedLoudnessLufs = lufs,
                    samplePeakDbfs = peak,
                    rawLog = "FLAC Lossless (Sonus RFC 9639)"
                ),
                codecName = "FLAC Lossless (RFC 9639)"
            )
        }
    }

    private fun buildVerbatimFlacFrame(
        pcm: ByteArray,
        frames: Int,
        channels: Int,
        sampleRate: Int,
        frameNum: Long
    ): ByteArray {
        val baos = ByteArrayOutputStream(frames * channels * 2 + 32)
        baos.write(0xFF)
        baos.write(0xF8)
        val blockCode = if (frames == 4096) 0x0C else 0x07
        val srCode = when (sampleRate) {
            44100 -> 0x09
            48000 -> 0x0A
            32000 -> 0x07
            24000 -> 0x06
            else -> 0x00
        }
        baos.write((blockCode shl 4) or srCode)
        val chCode = (channels - 1) and 0x0F
        val sizeCode = 0x04
        baos.write((chCode shl 4) or (sizeCode shl 1))
        writeUtf8Number(baos, frameNum)
        if (blockCode == 0x07) {
            val bsMinus1 = frames - 1
            baos.write((bsMinus1 ushr 8) and 0xFF)
            baos.write(bsMinus1 and 0xFF)
        }
        val headerBytes = baos.toByteArray()
        baos.write(flacCrc8(headerBytes))

        for (c in 0 until channels) {
            baos.write(0x02)
            for (f in 0 until frames) {
                val off = (f * channels + c) * 2
                baos.write(pcm[off + 1].toInt() and 0xFF)
                baos.write(pcm[off].toInt() and 0xFF)
            }
        }

        val withoutCrc16 = baos.toByteArray()
        val crc16 = flacCrc16(withoutCrc16)
        baos.write((crc16 ushr 8) and 0xFF)
        baos.write(crc16 and 0xFF)
        return baos.toByteArray()
    }

    private fun writeUtf8Number(out: ByteArrayOutputStream, value: Long) {
        when {
            value < 0x80L -> out.write(value.toInt())
            value < 0x800L -> {
                out.write((0xC0 or ((value ushr 6) and 0x1F).toInt()))
                out.write((0x80 or (value and 0x3F).toInt()))
            }
            value < 0x10000L -> {
                out.write((0xE0 or ((value ushr 12) and 0x0F).toInt()))
                out.write((0x80 or ((value ushr 6) and 0x3F).toInt()))
                out.write((0x80 or (value and 0x3F).toInt()))
            }
            else -> {
                out.write((0xF0 or ((value ushr 18) and 0x07).toInt()))
                out.write((0x80 or ((value ushr 12) and 0x3F).toInt()))
                out.write((0x80 or ((value ushr 6) and 0x3F).toInt()))
                out.write((0x80 or (value and 0x3F).toInt()))
            }
        }
    }

    private fun flacCrc8(data: ByteArray): Int {
        var crc = 0
        for (b in data) {
            crc = crc xor (b.toInt() and 0xFF)
            for (i in 0 until 8) {
                crc = if ((crc and 0x80) != 0) ((crc shl 1) xor 0x07) and 0xFF else (crc shl 1) and 0xFF
            }
        }
        return crc
    }

    private fun flacCrc16(data: ByteArray): Int {
        var crc = 0
        for (b in data) {
            crc = crc xor ((b.toInt() and 0xFF) shl 8)
            for (i in 0 until 8) {
                crc = if ((crc and 0x8000) != 0) ((crc shl 1) xor 0x8005) and 0xFFFF else (crc shl 1) and 0xFFFF
            }
        }
        return crc
    }
}
