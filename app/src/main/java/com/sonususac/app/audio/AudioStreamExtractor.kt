package com.sonususac.app.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.extractor.DefaultExtractorInput
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.TrackOutput
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer

data class ExtractedAudioResult(
    val outputFile: File,
    val outputFilename: String,
    val mimeType: String,
    val codecLabel: String,
    val sampleRateHz: Int,
    val channels: Int,
    val durationMs: Long,
    val averageBitrateKbps: Double?
)

/**
 * Lossless audio stream extractor that copies compressed audio packets directly out of
 * MP4, MKV, MOV, WebM, MPEG-TS, M2TS, or audio containers with ZERO re-encoding.
 *
 * - Uses native Android MediaExtractor + MediaMuxer for AAC (.m4a) and Opus/Vorbis (.ogg/.webm).
 * - Uses Media3 extractors + BufferedFdDataSource for MKV/TS/MP4 tracks with AC-3 (.ac3),
 *   E-AC-3/Atmos (.eac3), AC-4 (.ac4), DTS/DTS-HD (.dts), TrueHD (.thd), FLAC (.flac),
 *   MP3 (.mp3), or ADTS AAC (.aac).
 */
@OptIn(UnstableApi::class)
object AudioStreamExtractor {

    fun extractLossless(
        context: Context,
        sourceUri: Uri,
        originalName: String,
        workDir: File,
        jobId: String,
        onProgressPercent: (Int) -> Unit
    ): ExtractedAudioResult {
        onProgressPercent(0)
        val baseName = originalName.substringBeforeLast('.').ifBlank { "extracted_audio" }

        // 1. Try ultra-fast native MediaExtractor + MediaMuxer remux for MP4/M4A/OGG/WebM-compatible tracks
        val remuxed = tryNativeMediaMuxerRemux(
            context = context,
            sourceUri = sourceUri,
            baseName = baseName,
            workDir = workDir,
            jobId = jobId,
            onProgressPercent = onProgressPercent
        )
        if (remuxed != null) {
            return remuxed
        }

        // 2. Universal Media3 lossless demuxer (MKV/MP4/MOV/TS/M2TS -> .ac3, .eac3, .dts, .thd, .flac, .mp3, .aac, .ac4)
        return extractViaMedia3ElementaryStream(
            context = context,
            sourceUri = sourceUri,
            baseName = baseName,
            workDir = workDir,
            jobId = jobId,
            onProgressPercent = onProgressPercent
        )
    }

    private fun tryNativeMediaMuxerRemux(
        context: Context,
        sourceUri: Uri,
        baseName: String,
        workDir: File,
        jobId: String,
        onProgressPercent: (Int) -> Unit
    ): ExtractedAudioResult? {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var outFile: File? = null
        try {
            extractor.setDataSource(context, sourceUri, null)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            var audioMime = ""

            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/", ignoreCase = true)) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    audioMime = mime.lowercase()
                    break
                }
            }
            if (audioTrackIndex < 0 || audioFormat == null) return null

            // Only use MediaMuxer for codecs officially supported by Android MediaMuxer containers
            val candidateConfigs: List<Quad<Int, String, String, String>> = when (audioMime) {
                "audio/mp4a-latm" -> listOf(
                    Quad(
                        MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
                        "m4a",
                        "audio/mp4",
                        "AAC / xHE-AAC (Lossless Copy)"
                    )
                )
                "audio/opus" -> buildList {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        add(
                            Quad(
                                MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG,
                                "opus",
                                "audio/ogg",
                                "Opus (Lossless Copy)"
                            )
                        )
                    }
                    add(
                        Quad(
                            MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM,
                            "webm",
                            "audio/webm",
                            "Opus (Lossless Copy)"
                        )
                    )
                }
                "audio/vorbis" -> listOf(
                    Quad(
                        MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM,
                        "webm",
                        "audio/webm",
                        "Vorbis (Lossless Copy)"
                    )
                )
                else -> return null
            }

            extractor.selectTrack(audioTrackIndex)

            val durationUs = if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
                audioFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }
            val sampleRate = if (audioFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
            } else {
                48000
            }
            val channels = if (audioFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            } else {
                2
            }

            var chosenConfig: Quad<Int, String, String, String>? = null
            var muxTrackIdx = -1
            var targetFile: File? = null
            for (cfg in candidateConfigs) {
                val candidateFile = File(workDir, "${jobId}_${baseName}_extracted.${cfg.b}")
                var candidateMuxer: MediaMuxer? = null
                try {
                    candidateMuxer = MediaMuxer(candidateFile.absolutePath, cfg.a)
                    val trackIdx = candidateMuxer.addTrack(audioFormat)
                    candidateMuxer.start()
                    muxer = candidateMuxer
                    muxTrackIdx = trackIdx
                    targetFile = candidateFile
                    outFile = candidateFile
                    chosenConfig = cfg
                    break
                } catch (_: Throwable) {
                    try {
                        candidateMuxer?.release()
                    } catch (_: Exception) {
                    }
                    candidateFile.delete()
                }
            }
            val activeConfig = chosenConfig ?: return null
            val activeTargetFile = targetFile ?: return null
            val activeMuxer = muxer ?: return null
            val (_, ext, outMime, codecLabel) = activeConfig
            val outputName = "${baseName}_extracted.$ext"

            val maxInputSize = if (audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceIn(65536, 2 * 1024 * 1024)
            } else {
                256 * 1024
            }
            val buffer = ByteBuffer.allocateDirect(maxInputSize)
            val bufferInfo = MediaCodec.BufferInfo()
            var lastPtsUs = -1L
            var lastPct = 0
            var packetsWritten = 0L

            while (true) {
                buffer.clear()
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break

                val rawPts = extractor.sampleTime.coerceAtLeast(0L)
                val safePts = if (rawPts <= lastPtsUs) lastPtsUs + 1L else rawPts
                lastPtsUs = safePts

                bufferInfo.offset = 0
                bufferInfo.size = sampleSize
                bufferInfo.presentationTimeUs = safePts
                val extractorFlags = extractor.sampleFlags
                bufferInfo.flags = if ((extractorFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else {
                    0
                }

                activeMuxer.writeSampleData(muxTrackIdx, buffer, bufferInfo)
                packetsWritten++
                extractor.advance()

                if (durationUs > 0L) {
                    val pct = ((safePts.toDouble() / durationUs.toDouble()) * 99.0).toInt().coerceIn(0, 99)
                    if (pct > lastPct) {
                        lastPct = pct
                        onProgressPercent(pct)
                    }
                }
            }

            activeMuxer.stop()
            activeMuxer.release()
            muxer = null

            if (packetsWritten == 0L || !activeTargetFile.exists() || activeTargetFile.length() == 0L) {
                activeTargetFile.delete()
                return null
            }

            onProgressPercent(100)
            val durationMs = if (durationUs > 0L) durationUs / 1000L else (lastPtsUs / 1000L).coerceAtLeast(0L)
            val avgKbps = if (durationMs > 0L) {
                (activeTargetFile.length().toDouble() * 8.0) / durationMs.toDouble()
            } else {
                null
            }

            return ExtractedAudioResult(
                outputFile = activeTargetFile,
                outputFilename = outputName,
                mimeType = outMime,
                codecLabel = codecLabel,
                sampleRateHz = sampleRate,
                channels = channels,
                durationMs = durationMs,
                averageBitrateKbps = avgKbps
            )
        } catch (_: Throwable) {
            try {
                muxer?.release()
            } catch (_: Exception) {
            }
            try {
                outFile?.delete()
            } catch (_: Exception) {
            }
            return null
        } finally {
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun extractViaMedia3ElementaryStream(
        context: Context,
        sourceUri: Uri,
        baseName: String,
        workDir: File,
        jobId: String,
        onProgressPercent: (Int) -> Unit
    ): ExtractedAudioResult {
        val (dataSource, releaseDataSource) = Media3FfmpegAudioDecoder.openFastDataSource(context, sourceUri)
        var extractor: Extractor? = null

        try {
            val contentLength = dataSource.open(DataSpec(sourceUri))

            fun seekDataSource(pos: Long): DefaultExtractorInput {
                if (dataSource is BufferedFdDataSource) {
                    dataSource.seekTo(pos)
                } else {
                    dataSource.close()
                    dataSource.open(DataSpec.Builder().setUri(sourceUri).setPosition(pos).build())
                }
                return DefaultExtractorInput(dataSource, pos, contentLength)
            }

            var extractorInput = DefaultExtractorInput(dataSource, 0L, contentLength)
            val candidates = DefaultExtractorsFactory().createExtractors(sourceUri, emptyMap())

            var matchedExtractor: Extractor? = null
            for (cand in candidates) {
                try {
                    if (cand.sniff(extractorInput)) {
                        matchedExtractor = cand
                        break
                    }
                } catch (_: EOFException) {
                } finally {
                    extractorInput.resetPeekPosition()
                }
            }

            if (matchedExtractor == null) {
                throw IllegalStateException("Unsupported container format for lossless audio extraction.")
            }
            extractor = matchedExtractor

            var selectedTrackId = -1
            var selectedFormat: Format? = null
            var tracksEnded = false
            var durationUs = C.TIME_UNSET
            var packetWriter: ((ByteArray, Long) -> Unit)? = null

            val tracks = linkedMapOf<Int, TrackOutput>()
            val discardBuf = ByteArray(65536)

            val output = object : ExtractorOutput {
                override fun track(id: Int, type: Int): TrackOutput {
                    return tracks.getOrPut(id) {
                        val staging = ByteArrayOutputStream(16384)
                        object : TrackOutput {
                            override fun format(format: Format) {
                                val mime = format.sampleMimeType
                                if (selectedTrackId < 0 && mime != null && MimeTypes.isAudio(mime)) {
                                    selectedTrackId = id
                                    selectedFormat = format
                                }
                            }

                            override fun sampleData(
                                input: DataReader,
                                length: Int,
                                allowEndOfInput: Boolean,
                                sampleDataPart: Int
                            ): Int {
                                val writer = packetWriter
                                if (writer == null || id != selectedTrackId) {
                                    if (input is ExtractorInput) {
                                        val skipped = input.skip(length)
                                        if (skipped == C.RESULT_END_OF_INPUT) {
                                            if (allowEndOfInput) return C.RESULT_END_OF_INPUT
                                            throw EOFException()
                                        }
                                        return skipped
                                    }
                                    val n = input.read(discardBuf, 0, minOf(length, discardBuf.size))
                                    if (n == C.RESULT_END_OF_INPUT) {
                                        if (allowEndOfInput) return C.RESULT_END_OF_INPUT
                                        throw EOFException()
                                    }
                                    return n
                                }
                                val toRead = minOf(length, discardBuf.size)
                                val read = input.read(discardBuf, 0, toRead)
                                if (read == C.RESULT_END_OF_INPUT) {
                                    if (allowEndOfInput) return C.RESULT_END_OF_INPUT
                                    throw EOFException()
                                }
                                if (read > 0) staging.write(discardBuf, 0, read)
                                return read
                            }

                            override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
                                if (packetWriter != null && id == selectedTrackId && length > 0) {
                                    staging.write(data.data, data.position, length)
                                }
                                data.skipBytes(length)
                            }

                            override fun sampleMetadata(
                                timeUs: Long,
                                flags: Int,
                                size: Int,
                                offset: Int,
                                cryptoData: TrackOutput.CryptoData?
                            ) {
                                val writer = packetWriter
                                if (writer == null || id != selectedTrackId) {
                                    if (staging.size() > 0) staging.reset()
                                    return
                                }
                                val raw = staging.toByteArray()
                                staging.reset()
                                if (raw.isEmpty() || size <= 0) return
                                val end = (raw.size - offset).coerceIn(0, raw.size)
                                val start = (end - size).coerceIn(0, end)
                                if (end > start) {
                                    val payload = if (start == 0 && end == raw.size) raw else raw.copyOfRange(start, end)
                                    writer(payload, timeUs)
                                }
                            }
                        }
                    }
                }

                override fun endTracks() {
                    tracksEnded = true
                }

                override fun seekMap(seekMap: SeekMap) {
                    if (seekMap.durationUs != C.TIME_UNSET) {
                        durationUs = seekMap.durationUs
                    }
                }
            }

            matchedExtractor.init(output)
            val positionHolder = PositionHolder()
            var headerReads = 0
            var eof = false
            while ((!tracksEnded || selectedFormat == null) && !eof && headerReads < 2000) {
                headerReads++
                when (matchedExtractor.read(extractorInput, positionHolder)) {
                    Extractor.RESULT_END_OF_INPUT -> eof = true
                    Extractor.RESULT_SEEK -> extractorInput = seekDataSource(positionHolder.position)
                }
            }

            val audioFormat = selectedFormat
                ?: throw IllegalStateException("No audio stream found inside the selected container.")
            val mime = audioFormat.sampleMimeType ?: "audio/unknown"
            val (ext, outMime, codecLabel) = mapElementaryStreamSpec(mime)
            val outputName = "${baseName}_extracted.$ext"
            val outFile = File(workDir, "${jobId}_$outputName")

            // Rewind to start of file and dump raw audio packets losslessly
            extractorInput = seekDataSource(0L)
            matchedExtractor.seek(0L, 0L)
            eof = false

            val sampleRate = if (audioFormat.sampleRate > 0) audioFormat.sampleRate else 48000
            val channels = if (audioFormat.channelCount > 0) audioFormat.channelCount else 2
            val isAac = mime.equals(MimeTypes.AUDIO_AAC, ignoreCase = true)
            val isFlac = mime.equals(MimeTypes.AUDIO_FLAC, ignoreCase = true)
            val aacAsc = if (isAac) audioFormat.initializationData.firstOrNull() else null
            val adtsHeader = ByteArray(7)

            var bytesWritten = 0L
            var lastPtsUs = 0L
            var lastPct = 0

            BufferedOutputStream(FileOutputStream(outFile), 262144).use { bos ->
                // Write FLAC header if container stored STREAMINFO separately in initializationData
                if (isFlac && audioFormat.initializationData.isNotEmpty()) {
                    val csd0 = audioFormat.initializationData.first()
                    if (csd0.size >= 4 &&
                        csd0[0] == 'f'.code.toByte() &&
                        csd0[1] == 'L'.code.toByte() &&
                        csd0[2] == 'a'.code.toByte() &&
                        csd0[3] == 'C'.code.toByte()
                    ) {
                        bos.write(csd0)
                        bytesWritten += csd0.size
                    } else if (csd0.size >= 34) {
                        bos.write(byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte()))
                        // Last-metadata-block flag (0x80) | STREAMINFO (0x00), length = 34 (0x000022)
                        bos.write(byteArrayOf(0x80.toByte(), 0x00, 0x00, 0x22))
                        bos.write(csd0, 0, 34)
                        bytesWritten += 42
                    }
                }

                packetWriter = { payload, ptsUs ->
                    if (ptsUs > lastPtsUs) lastPtsUs = ptsUs
                    if (isAac && !startsWithAdtsSync(payload)) {
                        fillAdtsHeader(adtsHeader, payload.size, sampleRate, channels, aacAsc)
                        bos.write(adtsHeader)
                        bytesWritten += 7
                    }
                    bos.write(payload)
                    bytesWritten += payload.size

                    if (durationUs > 0L && ptsUs > 0L) {
                        val pct = ((ptsUs.toDouble() / durationUs.toDouble()) * 99.0).toInt().coerceIn(0, 99)
                        if (pct > lastPct) {
                            lastPct = pct
                            onProgressPercent(pct)
                        }
                    } else if (contentLength > 0L) {
                        val pct = ((extractorInput.position.toDouble() / contentLength.toDouble()) * 98.0)
                            .toInt().coerceIn(0, 98)
                        if (pct > lastPct) {
                            lastPct = pct
                            onProgressPercent(pct)
                        }
                    }
                }

                while (!eof) {
                    when (matchedExtractor.read(extractorInput, positionHolder)) {
                        Extractor.RESULT_END_OF_INPUT -> eof = true
                        Extractor.RESULT_SEEK -> extractorInput = seekDataSource(positionHolder.position)
                    }
                }
                bos.flush()
            }

            if (bytesWritten == 0L || !outFile.exists() || outFile.length() == 0L) {
                outFile.delete()
                throw IllegalStateException("Audio stream extraction produced an empty file for $mime.")
            }

            onProgressPercent(100)
            val durationMs = if (durationUs > 0L) durationUs / 1000L else (lastPtsUs / 1000L).coerceAtLeast(0L)
            val avgKbps = if (durationMs > 0L) {
                (outFile.length().toDouble() * 8.0) / durationMs.toDouble()
            } else {
                null
            }

            return ExtractedAudioResult(
                outputFile = outFile,
                outputFilename = outputName,
                mimeType = outMime,
                codecLabel = codecLabel,
                sampleRateHz = sampleRate,
                channels = channels,
                durationMs = durationMs,
                averageBitrateKbps = avgKbps
            )
        } finally {
            try {
                extractor?.release()
            } catch (_: Exception) {
            }
            releaseDataSource()
        }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    private fun mapElementaryStreamSpec(mime: String): Triple<String, String, String> = when (mime.lowercase()) {
        MimeTypes.AUDIO_AC3 -> Triple("ac3", "audio/ac3", "Dolby Digital AC-3 (Lossless Copy)")
        MimeTypes.AUDIO_E_AC3 -> Triple("eac3", "audio/eac3", "Dolby Digital Plus E-AC-3 (Lossless Copy)")
        MimeTypes.AUDIO_E_AC3_JOC -> Triple("eac3", "audio/eac3", "Dolby Digital Plus Atmos (Lossless Copy)")
        MimeTypes.AUDIO_AC4 -> Triple("ac4", "audio/ac4", "Dolby AC-4 (Lossless Copy)")
        MimeTypes.AUDIO_TRUEHD -> Triple("thd", "audio/true-hd", "Dolby TrueHD (Lossless Copy)")
        MimeTypes.AUDIO_DTS -> Triple("dts", "audio/vnd.dts", "DTS (Lossless Copy)")
        MimeTypes.AUDIO_DTS_HD, MimeTypes.AUDIO_DTS_EXPRESS -> Triple("dts", "audio/vnd.dts.hd", "DTS-HD (Lossless Copy)")
        MimeTypes.AUDIO_DTS_X -> Triple("dts", "audio/vnd.dts.uhd", "DTS:X (Lossless Copy)")
        MimeTypes.AUDIO_FLAC -> Triple("flac", "audio/flac", "FLAC (Lossless Copy)")
        MimeTypes.AUDIO_MPEG -> Triple("mp3", "audio/mpeg", "MP3 (Lossless Copy)")
        MimeTypes.AUDIO_AAC -> Triple("aac", "audio/aac", "AAC ADTS (Lossless Copy)")
        MimeTypes.AUDIO_OPUS -> Triple("opus", "audio/ogg", "Opus (Lossless Copy)")
        MimeTypes.AUDIO_VORBIS -> Triple("ogg", "audio/ogg", "Vorbis (Lossless Copy)")
        else -> Triple("audio", mime, "$mime (Lossless Copy)")
    }

    private fun startsWithAdtsSync(data: ByteArray): Boolean =
        data.size >= 7 && (data[0].toInt() and 0xFF) == 0xFF && (data[1].toInt() and 0xF0) == 0xF0

    private fun fillAdtsHeader(
        out: ByteArray,
        payloadSize: Int,
        sampleRateHz: Int,
        channels: Int,
        asc: ByteArray?
    ) {
        val frameLen = payloadSize + 7
        var profile = 2 // AAC-LC default
        var freqIdx = sampleRateToAdtsIndex(sampleRateHz)
        var chanCfg = channels.coerceIn(1, 7)

        if (asc != null && asc.size >= 2) {
            val b0 = asc[0].toInt() and 0xFF
            val b1 = asc[1].toInt() and 0xFF
            val objType = (b0 ushr 3) and 0x1F
            if (objType in 1..4) profile = objType
            val parsedFreq = ((b0 and 0x07) shl 1) or ((b1 ushr 7) and 0x01)
            if (parsedFreq in 0..12) freqIdx = parsedFreq
            val parsedCh = (b1 ushr 3) and 0x0F
            if (parsedCh in 1..7) chanCfg = parsedCh
        }

        out[0] = 0xFF.toByte()
        out[1] = 0xF1.toByte()
        out[2] = (((profile - 1) shl 6) or (freqIdx shl 2) or (chanCfg ushr 2)).toByte()
        out[3] = (((chanCfg and 0x03) shl 6) or (frameLen ushr 11)).toByte()
        out[4] = ((frameLen and 0x7FF) ushr 3).toByte()
        out[5] = (((frameLen and 0x07) shl 5) or 0x1F).toByte()
        out[6] = 0xFC.toByte()
    }

    private fun sampleRateToAdtsIndex(sr: Int): Int = when (sr) {
        96000 -> 0
        88200 -> 1
        64000 -> 2
        48000 -> 3
        44100 -> 4
        32000 -> 5
        24000 -> 6
        22050 -> 7
        16000 -> 8
        12000 -> 9
        11025 -> 10
        8000 -> 11
        7350 -> 12
        else -> 3
    }
}
