package com.sonususac.app.audio

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class AndroidXheAacCapability(
    val isSupported: Boolean,
    val codecName: String?,
    val isHardwareAccelerated: Boolean,
    val minBitrateKbps: Int?,
    val maxBitrateKbps: Int?
)

data class AndroidEncodeResult(
    val stats: ExhaleStats,
    val codecName: String
)

/**
 * On-device Android platform MediaCodec xHE-AAC (AACObjectXHE / Audio Object Type 42)
 * encoder paired with MediaMuxer for ISO BMFF (.m4a / .mp4) container output.
 */
object NativeAndroidXheAacEncoder {

    // MediaCodecInfo.CodecProfileLevel.AACObjectXHE (42) — defined inline for API 26 compatibility
    private const val AAC_OBJECT_XHE_PROFILE = 42

    fun probeDeviceSupport(): AndroidXheAacCapability {
        return try {
            val codecList = MediaCodecList(MediaCodecList.REGULAR_CODECS)
            val candidates = mutableListOf<Pair<MediaCodecInfo, MediaCodecInfo.CodecCapabilities>>()

            for (info in codecList.codecInfos) {
                if (!info.isEncoder) continue
                val supportsAac = info.supportedTypes.any {
                    it.equals(MediaFormat.MIMETYPE_AUDIO_AAC, ignoreCase = true)
                }
                if (!supportsAac) continue

                val caps = try {
                    info.getCapabilitiesForType(MediaFormat.MIMETYPE_AUDIO_AAC)
                } catch (_: Exception) {
                    continue
                }

                val hasXheProfile = caps.profileLevels?.any {
                    it.profile == AAC_OBJECT_XHE_PROFILE
                } == true
                val hasXheName = info.name.contains("xheaac", ignoreCase = true)

                if (hasXheProfile || hasXheName) {
                    candidates.add(info to caps)
                }
            }

            if (candidates.isEmpty()) {
                return AndroidXheAacCapability(
                    isSupported = false,
                    codecName = null,
                    isHardwareAccelerated = false,
                    minBitrateKbps = null,
                    maxBitrateKbps = null
                )
            }

            // Prefer hardware-accelerated encoders, then platform Codec2 xheaac encoder
            val chosen = candidates.sortedWith(
                compareByDescending<Pair<MediaCodecInfo, MediaCodecInfo.CodecCapabilities>> {
                    isHardware(it.first)
                }.thenByDescending {
                    it.first.name.contains("xheaac", ignoreCase = true)
                }.thenByDescending {
                    it.first.name.startsWith("c2.", ignoreCase = true)
                }
            ).first()

            val info = chosen.first
            val bitrateRange = chosen.second.audioCapabilities?.bitrateRange
            AndroidXheAacCapability(
                isSupported = true,
                codecName = info.name,
                isHardwareAccelerated = isHardware(info),
                minBitrateKbps = bitrateRange?.lower?.div(1000)?.coerceAtLeast(6),
                maxBitrateKbps = bitrateRange?.upper?.div(1000)
            )
        } catch (_: Throwable) {
            AndroidXheAacCapability(
                isSupported = false,
                codecName = null,
                isHardwareAccelerated = false,
                minBitrateKbps = null,
                maxBitrateKbps = null
            )
        }
    }

    private fun isHardware(info: MediaCodecInfo): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            info.isHardwareAccelerated
        } else {
            false
        }
    }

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
        val riffTag = String(riff, 0, 4, Charsets.US_ASCII)
        val waveTag = String(riff, 8, 4, Charsets.US_ASCII)
        if (riffTag != "RIFF" || waveTag != "WAVE") {
            throw IllegalArgumentException("Input audio is not a standard RIFF WAVE file.")
        }

        var sampleRate = 0
        var channels = 0
        var bitsPerSample = 0
        var audioFormat = 0
        var dataSize = -1L

        val chunkHdr = ByteArray(8)
        while (dataSize < 0L) {
            if (readExact(input, chunkHdr, 0, 8) < 8) {
                throw IllegalArgumentException("Unexpected EOF while parsing WAV header.")
            }
            val chunkId = String(chunkHdr, 0, 4, Charsets.US_ASCII)
            val chunkSize = ByteBuffer.wrap(chunkHdr, 4, 4)
                .order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL

            when (chunkId) {
                "fmt " -> {
                    val fmtBytes = ByteArray(chunkSize.toInt())
                    if (readExact(input, fmtBytes, 0, fmtBytes.size) < fmtBytes.size) {
                        throw IllegalArgumentException("Truncated WAV fmt chunk.")
                    }
                    val bb = ByteBuffer.wrap(fmtBytes).order(ByteOrder.LITTLE_ENDIAN)
                    audioFormat = bb.short.toInt() and 0xFFFF
                    channels = bb.short.toInt() and 0xFFFF
                    sampleRate = bb.int
                    bb.int // byteRate
                    bb.short // blockAlign
                    bitsPerSample = bb.short.toInt() and 0xFFFF
                    if (audioFormat == 0xFFFE && fmtBytes.size >= 26) {
                        audioFormat = ByteBuffer.wrap(fmtBytes, 24, 2)
                            .order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
                    }
                    if ((chunkSize and 1L) != 0L) {
                        input.skip(1)
                    }
                }

                "data" -> {
                    dataSize = chunkSize
                }

                else -> {
                    var toSkip = chunkSize + (chunkSize and 1L)
                    while (toSkip > 0L) {
                        val skipped = input.skip(toSkip)
                        if (skipped <= 0L) {
                            if (input.read() < 0) {
                                throw IllegalArgumentException("Unexpected EOF while skipping WAV chunk.")
                            }
                            toSkip--
                        } else {
                            toSkip -= skipped
                        }
                    }
                }
            }
        }

        if (audioFormat != 1 || bitsPerSample != 16 || sampleRate <= 0 || channels <= 0) {
            throw IllegalArgumentException("Native Android encoder requires 16-bit linear PCM WAV input.")
        }

        return WavMeta(
            sampleRate = sampleRate,
            channels = channels,
            dataBytes = dataSize
        )
    }

    fun encodeWavToMp4(
        inputWavFile: File,
        outputMp4File: File,
        bitrateKbps: Int,
        bitrateMode: Int = 0,
        preserveLoudnessMeta: Boolean = false,
        onProgressPercent: (Int) -> Unit
    ): AndroidEncodeResult {
        val capability = probeDeviceSupport()
        if (!capability.isSupported || capability.codecName == null) {
            throw IllegalStateException(
                "No native Android xHE-AAC (AACObjectXHE / AOT 42) MediaCodec encoder was found on this device. Switch the xHE-AAC engine to exhale v1.2.2 for universal on-device encoding."
            )
        }

        if (outputMp4File.exists()) {
            outputMp4File.delete()
        }

        var codec: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            onProgressPercent(0)
            BufferedInputStream(FileInputStream(inputWavFile), 65536).use { wavIn ->
                val wav = parseWavHeader(wavIn)
                if (wav.channels !in 1..2) {
                    throw IllegalArgumentException(
                        "Android MediaCodec xHE-AAC encoder supports Mono (1.0) or Stereo (2.0) only (got ${wav.channels}ch)."
                    )
                }
                val bytesPerFrame = wav.channels * 2
                val clampedKbps = bitrateKbps.coerceIn(
                    capability.minBitrateKbps ?: EncodingCatalog.ANDROID_XHE_MIN_KBPS,
                    capability.maxBitrateKbps ?: EncodingCatalog.ANDROID_XHE_MAX_KBPS
                )

                fun buildMediaFormat(includeBitrateMode: Boolean): MediaFormat =
                    MediaFormat.createAudioFormat(
                        MediaFormat.MIMETYPE_AUDIO_AAC,
                        wav.sampleRate,
                        wav.channels
                    ).apply {
                        setInteger(MediaFormat.KEY_BIT_RATE, clampedKbps * 1000)
                        setInteger(MediaFormat.KEY_AAC_PROFILE, AAC_OBJECT_XHE_PROFILE)
                        setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, max(16384, wav.channels * 4096))
                        if (includeBitrateMode && bitrateMode != 0) {
                            val modeConst = when (bitrateMode) {
                                1 -> MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR
                                2 -> MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR
                                3 -> MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CQ
                                else -> null
                            }
                            if (modeConst != null) {
                                setInteger(MediaFormat.KEY_BITRATE_MODE, modeConst)
                            }
                        }
                    }

                codec = MediaCodec.createByCodecName(capability.codecName)
                try {
                    codec!!.configure(buildMediaFormat(includeBitrateMode = bitrateMode != 0), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                } catch (_: Throwable) {
                    codec!!.reset()
                    codec!!.configure(buildMediaFormat(includeBitrateMode = false), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                }
                codec!!.start()

                muxer = MediaMuxer(
                    outputMp4File.absolutePath,
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
                )

                val bufferInfo = MediaCodec.BufferInfo()
                var trackIndex = -1
                var inputDone = false
                var outputDone = false
                var totalPcmBytesRead = 0L
                var totalFramesFed = 0L
                var lastReportedPct = 0
                var sumSquares = 0.0
                var peakAbs = 0.0
                var totalScalarSamples = 0L
                val staging = ByteArray(16384)

                while (!outputDone) {
                    if (Thread.currentThread().isInterrupted) {
                        throw InterruptedException("Android xHE-AAC encoding cancelled.")
                    }
                    if (!inputDone) {
                        val inIdx = codec!!.dequeueInputBuffer(10_000)
                        if (inIdx >= 0) {
                            val inBuf = codec!!.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                inBuf.clear()
                                val remaining = if (wav.dataBytes > 0L) {
                                    wav.dataBytes - totalPcmBytesRead
                                } else {
                                    staging.size.toLong()
                                }
                                val capacityAligned = (inBuf.capacity() / bytesPerFrame) * bytesPerFrame
                                val maxChunk = min(
                                    min(capacityAligned.toLong(), staging.size.toLong()),
                                    remaining
                                ).toInt()
                                val alignedChunk = (maxChunk / bytesPerFrame) * bytesPerFrame

                                val readCount = if (alignedChunk > 0) {
                                    readExact(wavIn, staging, 0, alignedChunk)
                                } else {
                                    0
                                }

                                if (readCount <= 0) {
                                    val eosPtsUs = (totalFramesFed * 1_000_000L) / wav.sampleRate.toLong()
                                    codec!!.queueInputBuffer(
                                        inIdx,
                                        0,
                                        0,
                                        eosPtsUs,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                    )
                                    inputDone = true
                                } else {
                                    val validBytes = (readCount / bytesPerFrame) * bytesPerFrame
                                    // Measure RMS loudness and peak dBFS while streaming
                                    var b = 0
                                    while (b + 1 < validBytes) {
                                        val sample = ((staging[b + 1].toInt() shl 8) or (staging[b].toInt() and 0xFF)).toShort()
                                        val norm = sample.toDouble() / 32768.0
                                        sumSquares += norm * norm
                                        val a = abs(norm)
                                        if (a > peakAbs) peakAbs = a
                                        totalScalarSamples++
                                        b += 2
                                    }

                                    inBuf.put(staging, 0, validBytes)
                                    val ptsUs = (totalFramesFed * 1_000_000L) / wav.sampleRate.toLong()
                                    codec!!.queueInputBuffer(inIdx, 0, validBytes, ptsUs, 0)

                                    totalPcmBytesRead += validBytes.toLong()
                                    totalFramesFed += (validBytes / bytesPerFrame).toLong()

                                    if (wav.dataBytes > 0L) {
                                        val pct = ((totalPcmBytesRead.toDouble() / wav.dataBytes.toDouble()) * 99.0)
                                            .toInt()
                                            .coerceIn(0, 99)
                                        if (pct > lastReportedPct) {
                                            lastReportedPct = pct
                                            onProgressPercent(pct)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    val outIdx = codec!!.dequeueOutputBuffer(bufferInfo, 10_000)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (muxerStarted) {
                                throw IllegalStateException("Android MediaCodec output format changed twice.")
                            }
                            trackIndex = muxer!!.addTrack(codec!!.outputFormat)
                            muxer!!.start()
                            muxerStarted = true
                        }

                        outIdx >= 0 -> {
                            val outBuf = codec!!.getOutputBuffer(outIdx)
                            val isCodecConfig = (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            if (!isCodecConfig && outBuf != null && bufferInfo.size > 0 && muxerStarted) {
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
                    throw IllegalStateException("Android MediaCodec (${capability.codecName}) produced no output audio frames.")
                }

                muxer!!.stop()
                muxerStarted = false
                muxer!!.release()
                muxer = null

                // Neutralize any MPEG-D loudness (ludt) box by default so Android & third-party players
                // reproduce Android MediaCodec xHE-AAC at exact 0 dB unity volume matching original.
                if (!preserveLoudnessMeta) {
                    neutralizeLoudnessBoxesInPlace(outputMp4File)
                }

                onProgressPercent(100)

                val durationSec = totalFramesFed.toDouble() / wav.sampleRate.toDouble()
                val outSize = outputMp4File.length()
                val avgKbps = if (durationSec > 0.0 && outSize > 0L) {
                    (outSize.toDouble() * 8.0) / (durationSec * 1000.0)
                } else {
                    clampedKbps.toDouble()
                }
                val rms = if (totalScalarSamples > 0L) {
                    sqrt(sumSquares / totalScalarSamples.toDouble())
                } else {
                    0.0
                }
                val lufs = if (rms > 1e-9) 20.0 * log10(rms) else -96.0
                val peak = if (peakAbs > 1e-9) 20.0 * log10(peakAbs) else -96.0

                val logText = String.format(
                    Locale.US,
                    "Encoder: Android MediaCodec %s (AACObjectXHE / AOT 42)\nDone, actual average %.2f kbit/s\nInput statistics: File loudness %.2f LUFS, sample peak level %.2f dBFS",
                    capability.codecName,
                    avgKbps,
                    lufs,
                    peak
                )

                return AndroidEncodeResult(
                    stats = ExhaleStats(
                        averageBitrateKbps = avgKbps,
                        integratedLoudnessLufs = lufs,
                        samplePeakDbfs = peak,
                        rawLog = logText
                    ),
                    codecName = capability.codecName
                )
            }
        } finally {
            try {
                codec?.stop()
            } catch (_: Exception) {
            }
            try {
                codec?.release()
            } catch (_: Exception) {
            }
            if (muxer != null) {
                try {
                    if (muxerStarted) {
                        muxer?.stop()
                    }
                } catch (_: Exception) {
                }
                try {
                    muxer?.release()
                } catch (_: Exception) {
                }
            }
        }
    }

    /**
     * Replaces any ISO BMFF `ludt` (MPEG-D loudness) box 4CC inside `moov` / top-level with `free`
     * in place (preserving exact byte offsets / `stco` chunk tables) so external players and Android
     * MediaCodec decoders play back xHE-AAC at original unity volume.
     */
    private fun neutralizeLoudnessBoxesInPlace(mp4File: File) {
        if (!mp4File.exists() || mp4File.length() < 16L) return
        val containers = setOf("moov", "trak", "mdia", "minf", "stbl", "udta")
        try {
            RandomAccessFile(mp4File, "rw").use { raf ->
                val totalLen = raf.length()
                val hdr = ByteArray(16)

                fun scanRange(start: Long, end: Long, depth: Int) {
                    if (depth > 8) return
                    var pos = start
                    var guard = 0
                    while (pos + 8L <= end && guard < 256) {
                        guard++
                        raf.seek(pos)
                        val r = raf.read(hdr, 0, minOf(16L, end - pos).toInt())
                        if (r < 8) break
                        val rawSize = (((hdr[0].toLong() and 0xFFL) shl 24) or
                            ((hdr[1].toLong() and 0xFFL) shl 16) or
                            ((hdr[2].toLong() and 0xFFL) shl 8) or
                            (hdr[3].toLong() and 0xFFL))
                        val type = String(hdr, 4, 4, Charsets.ISO_8859_1)
                        var headerSize = 8L
                        val boxSize = when {
                            rawSize == 0L -> end - pos
                            rawSize == 1L && r >= 16 -> {
                                headerSize = 16L
                                ByteBuffer.wrap(hdr, 8, 8).order(ByteOrder.BIG_ENDIAN).long
                            }
                            else -> rawSize
                        }
                        if (boxSize < headerSize) break
                        val boxEnd = minOf(pos + boxSize, end)
                        if (boxEnd <= pos) break

                        if (type == "ludt" || type == "tlou" || type == "alou") {
                            raf.seek(pos + 4L)
                            raf.write(byteArrayOf('f'.code.toByte(), 'r'.code.toByte(), 'e'.code.toByte(), 'e'.code.toByte()))
                        } else if (type in containers) {
                            scanRange(pos + headerSize, boxEnd, depth + 1)
                        }
                        pos = boxEnd
                    }
                }

                scanRange(0L, totalLen, 0)
            }
        } catch (_: Exception) {
        }
    }
}
