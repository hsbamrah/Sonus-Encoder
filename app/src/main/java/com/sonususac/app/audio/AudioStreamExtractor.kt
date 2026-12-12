package com.sonususac.app.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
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
 * High-speed lossless audio stream extractor that copies compressed audio packets directly out of
 * MP4, MKV, MOV, WebM, MPEG-TS, M2TS, or audio containers with ZERO re-encoding.
 *
 * v1.5 speed & timing architecture:
 * 1. Native C++ MediaExtractor fast-path for BOTH container remux (AAC -> .m4a, Opus -> .opus/.webm,
 *    Vorbis -> .webm) AND direct elementary stream copy (AC-3, E-AC-3, Atmos JOC, FLAC, MP3, DTS).
 *    Only the selected audio track is read in native C++ Stagefright (skipping 100% of video bytes on MP4).
 * 2. Strict codec frame-duration PTS synthesis for laced Matroska blocks (never writes +1us deltas,
 *    fixing fast-running playback seconds on extracted tracks).
 * 3. Universal Media3 lossless demuxer fallback for containers Stagefright does not parse (M2TS, TrueHD, AC-4).
 */
@OptIn(UnstableApi::class)
object AudioStreamExtractor {

    fun extractLossless(
        context: Context,
        sourceUri: Uri,
        originalName: String,
        workDir: File,
        jobId: String,
        inputSizeBytes: Long = 0L,
        preferredAudioStreamOrder: Int = 0,
        onProgressPercent: (Int) -> Unit
    ): ExtractedAudioResult {
        onProgressPercent(0)
        val baseName = originalName.substringBeforeLast('.')
            .replace(Regex("[^a-zA-Z0-9._ -]"), "_")
            .trim()
            .ifBlank { "extracted_audio" }

        // 1. Ultra-fast native C++ MediaExtractor path (container remux for AAC/Opus/Vorbis OR
        //    direct raw elementary copy for AC-3/E-AC-3/FLAC/MP3/DTS with zero Java video-skipping!)
        val nativeFast = tryNativeMediaExtractorFastPath(
            context = context,
            sourceUri = sourceUri,
            baseName = baseName,
            workDir = workDir,
            jobId = jobId,
            inputSizeBytes = inputSizeBytes,
            preferredAudioStreamOrder = preferredAudioStreamOrder,
            onProgressPercent = onProgressPercent
        )
        if (nativeFast != null) {
            return nativeFast
        }

        // 2. Universal Media3 lossless demuxer fallback (M2TS, TrueHD, AC-4, exotic MKV/TS)
        return extractViaMedia3ElementaryStream(
            context = context,
            sourceUri = sourceUri,
            baseName = baseName,
            workDir = workDir,
            jobId = jobId,
            inputSizeBytes = inputSizeBytes,
            preferredAudioStreamOrder = preferredAudioStreamOrder,
            onProgressPercent = onProgressPercent
        )
    }

    private fun probeContainerDurationUs(context: Context, uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (ms > 0L) ms * 1000L else 0L
        } catch (_: Exception) {
            0L
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    private fun probeFileDurationUs(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (ms > 0L) ms * 1000L else 0L
        } catch (_: Exception) {
            0L
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    private fun buildCleanMuxerAudioFormat(src: MediaFormat, mime: String, sampleRate: Int, channels: Int): MediaFormat {
        val clean = MediaFormat.createAudioFormat(mime, sampleRate, channels)
        val intKeys = arrayOf(
            MediaFormat.KEY_AAC_PROFILE,
            MediaFormat.KEY_CHANNEL_MASK,
            MediaFormat.KEY_IS_ADTS,
            MediaFormat.KEY_BIT_RATE,
            MediaFormat.KEY_MAX_INPUT_SIZE,
            MediaFormat.KEY_PCM_ENCODING
        )
        for (k in intKeys) {
            if (src.containsKey(k)) {
                try {
                    clean.setInteger(k, src.getInteger(k))
                } catch (_: Exception) {
                }
            }
        }
        for (csdKey in arrayOf("csd-0", "csd-1", "csd-2")) {
            if (src.containsKey(csdKey)) {
                try {
                    val buf = src.getByteBuffer(csdKey)
                    if (buf != null) {
                        val dup = buf.duplicate()
                        val bytes = ByteArray(dup.remaining())
                        dup.get(bytes)
                        clean.setByteBuffer(csdKey, ByteBuffer.wrap(bytes))
                    }
                } catch (_: Exception) {
                }
            }
        }
        return clean
    }

    /**
     * Single-open native C++ Stagefright MediaExtractor fast path:
     * - For AAC / Opus / Vorbis: remuxes cleanly into M4A / OGG / WebM with exact monotonic
     *   frame-duration PTS synthesis (preventing +1us laced MKV timestamp corruption).
     * - For AC-3 / E-AC-3 / Atmos JOC / FLAC / MP3 / DTS: streams raw packets directly from
     *   native C++ MediaExtractor into a 1 MB BufferedOutputStream (5x-20x faster than Java demux).
     */
    private fun tryNativeMediaExtractorFastPath(
        context: Context,
        sourceUri: Uri,
        baseName: String,
        workDir: File,
        jobId: String,
        inputSizeBytes: Long,
        preferredAudioStreamOrder: Int,
        onProgressPercent: (Int) -> Unit
    ): ExtractedAudioResult? {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, sourceUri, null)
            val audioCandidates = mutableListOf<Triple<Int, MediaFormat, String>>()
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/", ignoreCase = true)) {
                    audioCandidates.add(Triple(i, fmt, mime.lowercase()))
                }
            }
            if (audioCandidates.isEmpty()) return null
            val chosen = audioCandidates.getOrNull(preferredAudioStreamOrder) ?: audioCandidates.first()
            val audioTrackIndex = chosen.first
            val audioFormat = chosen.second
            val audioMime = chosen.third

            var durationUs = if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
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

            extractor.selectTrack(audioTrackIndex)

            return when (audioMime) {
                "audio/mp4a-latm", "audio/opus", "audio/vorbis" -> {
                    if (durationUs <= 0L) durationUs = probeContainerDurationUs(context, sourceUri)
                    remuxWithNativeMediaMuxer(
                        extractor = extractor,
                        audioFormat = audioFormat,
                        audioMime = audioMime,
                        sampleRate = sampleRate,
                        channels = channels,
                        durationUs = durationUs,
                        baseName = baseName,
                        workDir = workDir,
                        jobId = jobId,
                        inputSizeBytes = inputSizeBytes,
                        onProgressPercent = onProgressPercent
                    )
                }

                "audio/ac3",
                "audio/eac3",
                "audio/eac3-joc",
                "audio/mpeg",
                "audio/flac",
                "audio/vnd.dts",
                "audio/vnd.dts.hd" -> {
                    copyRawPacketsFromNativeExtractor(
                        extractor = extractor,
                        audioFormat = audioFormat,
                        audioMime = audioMime,
                        sampleRate = sampleRate,
                        channels = channels,
                        durationUs = durationUs,
                        baseName = baseName,
                        workDir = workDir,
                        jobId = jobId,
                        inputSizeBytes = inputSizeBytes,
                        onProgressPercent = onProgressPercent
                    )
                }

                else -> null
            }
        } catch (_: Throwable) {
            return null
        } finally {
            try { extractor.release() } catch (_: Exception) {}
        }
    }

    private fun remuxWithNativeMediaMuxer(
        extractor: MediaExtractor,
        audioFormat: MediaFormat,
        audioMime: String,
        sampleRate: Int,
        channels: Int,
        durationUs: Long,
        baseName: String,
        workDir: File,
        jobId: String,
        inputSizeBytes: Long,
        onProgressPercent: (Int) -> Unit
    ): ExtractedAudioResult? {
        var muxer: MediaMuxer? = null
        var outFile: File? = null
        try {
            val candidateConfigs: List<Quad<Int, String, String, String>> = when (audioMime) {
                "audio/mp4a-latm" -> listOf(
                    Quad(MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4, "m4a", "audio/mp4", "AAC / xHE-AAC (Lossless Copy)")
                )
                "audio/opus" -> buildList {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        add(Quad(MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG, "opus", "audio/ogg", "Opus (Lossless Copy)"))
                    }
                    add(Quad(MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM, "webm", "audio/webm", "Opus (Lossless Copy)"))
                }
                "audio/vorbis" -> listOf(
                    Quad(MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM, "webm", "audio/webm", "Vorbis (Lossless Copy)")
                )
                else -> return null
            }

            val muxerFormat = buildCleanMuxerAudioFormat(audioFormat, audioMime, sampleRate, channels)
            var chosenConfig: Quad<Int, String, String, String>? = null
            var muxTrackIdx = -1
            var targetFile: File? = null

            for (cfg in candidateConfigs) {
                val candidateFile = File(workDir, "${jobId}_${baseName}_extracted.${cfg.b}")
                var candidateMuxer: MediaMuxer? = null
                try {
                    candidateMuxer = MediaMuxer(candidateFile.absolutePath, cfg.a)
                    val trackIdx = try {
                        candidateMuxer.addTrack(muxerFormat)
                    } catch (_: Throwable) {
                        candidateMuxer.addTrack(audioFormat)
                    }
                    candidateMuxer.start()
                    muxer = candidateMuxer
                    muxTrackIdx = trackIdx
                    targetFile = candidateFile
                    outFile = candidateFile
                    chosenConfig = cfg
                    break
                } catch (_: Throwable) {
                    try { candidateMuxer?.release() } catch (_: Exception) {}
                    candidateFile.delete()
                }
            }

            val activeConfig = chosenConfig ?: return null
            val activeTargetFile = targetFile ?: return null
            val activeMuxer = muxer ?: return null
            val (_, ext, outMime, codecLabel) = activeConfig
            val outputName = "${baseName}_extracted.$ext"

            val maxInputSize = if (audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceIn(256 * 1024, 2 * 1024 * 1024)
            } else {
                512 * 1024
            }
            val buffer = ByteBuffer.allocateDirect(maxInputSize)
            val bufferInfo = MediaCodec.BufferInfo()

            // Exact nominal frame duration in microseconds for synthesizing clean PTS on laced MKV blocks
            // (never write +1us deltas, which caused playback seconds to race ahead!).
            val nominalFrameDurUs: Long = when (audioMime) {
                "audio/mp4a-latm" -> ((1024L * 1_000_000L) / sampleRate.coerceAtLeast(8000)).coerceIn(10_000L, 48_000L)
                "audio/opus" -> 20_000L
                else -> ((1024L * 1_000_000L) / sampleRate.coerceAtLeast(8000)).coerceIn(10_000L, 48_000L)
            }

            var firstPtsUs = C.TIME_UNSET
            var lastPtsUs = -1L
            var lastPct = 0
            var packetsWritten = 0L
            var bytesCopied = 0L

            while (true) {
                buffer.clear()
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break

                val rawSampleTime = extractor.sampleTime
                val safePts: Long = if (rawSampleTime < 0L) {
                    if (lastPtsUs < 0L) 0L else lastPtsUs + nominalFrameDurUs
                } else {
                    if (firstPtsUs == C.TIME_UNSET) {
                        firstPtsUs = rawSampleTime
                    }
                    val rebasedPts = (rawSampleTime - firstPtsUs).coerceAtLeast(0L)
                    if (lastPtsUs < 0L) {
                        rebasedPts
                    } else if (rebasedPts <= lastPtsUs) {
                        // Laced MKV block with repeated timestamp -> step by exact frame duration!
                        lastPtsUs + nominalFrameDurUs
                    } else {
                        rebasedPts
                    }
                }
                lastPtsUs = safePts

                buffer.position(0)
                buffer.limit(sampleSize)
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
                bytesCopied += sampleSize.toLong()
                extractor.advance()

                if ((packetsWritten and 0x3FL) == 0L) {
                    val pct = if (durationUs > 0L) {
                        ((safePts.toDouble() / durationUs.toDouble()) * 99.0).toInt().coerceIn(1, 99)
                    } else if (inputSizeBytes > 0L) {
                        ((bytesCopied.toDouble() / inputSizeBytes.toDouble()) * 98.0).toInt().coerceIn(1, 98)
                    } else {
                        lastPct
                    }
                    if (pct >= lastPct + 2) {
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

            // Guard against truncated output or corrupted duration from Stagefright
            val probedOutUs = probeFileDurationUs(activeTargetFile)
            val observedUs = if (probedOutUs > 0L) probedOutUs else (lastPtsUs + nominalFrameDurUs).coerceAtLeast(0L)
            if (durationUs > 5_000_000L && observedUs > 0L && observedUs < (durationUs * 88L) / 100L) {
                activeTargetFile.delete()
                return null
            }

            onProgressPercent(100)
            val durationMs = when {
                probedOutUs > 0L -> probedOutUs / 1000L
                lastPtsUs > 0L -> (lastPtsUs + nominalFrameDurUs) / 1000L
                durationUs > 0L -> durationUs / 1000L
                else -> 0L
            }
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
            try { muxer?.release() } catch (_: Exception) {}
            try { outFile?.delete() } catch (_: Exception) {}
            return null
        }
    }

    /**
     * Ultra-fast native C++ MediaExtractor -> BufferedOutputStream elementary copy for
     * Dolby AC-3, E-AC-3 / Atmos JOC, FLAC, MP3, and DTS.
     * On MP4/MOV this skips 100% of video gigabytes via native stco/stsz index; on MKV it runs
     * in native C++ Stagefright at full flash I/O bandwidth.
     */
    private fun copyRawPacketsFromNativeExtractor(
        extractor: MediaExtractor,
        audioFormat: MediaFormat,
        audioMime: String,
        sampleRate: Int,
        channels: Int,
        durationUs: Long,
        baseName: String,
        workDir: File,
        jobId: String,
        inputSizeBytes: Long,
        onProgressPercent: (Int) -> Unit
    ): ExtractedAudioResult? {
        val (ext, outMime, codecLabel) = mapElementaryStreamSpec(audioMime)
        val outputName = "${baseName}_extracted.$ext"
        val outFile = File(workDir, "${jobId}_$outputName")

        try {
            val isFlac = audioMime == "audio/flac"
            val isDolby = audioMime == "audio/ac3" || audioMime == "audio/eac3" || audioMime == "audio/eac3-joc"
            val maxInputSize = if (audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceIn(256 * 1024, 2 * 1024 * 1024)
            } else {
                512 * 1024
            }
            val byteArray = ByteArray(maxInputSize)
            val byteBuffer = ByteBuffer.wrap(byteArray)

            var bytesWritten = 0L
            var packetsWritten = 0L
            var firstPtsUs = C.TIME_UNSET
            var lastPtsUs = 0L
            var lastPct = 0

            BufferedOutputStream(FileOutputStream(outFile), 1024 * 1024).use { bos ->
                if (isFlac && audioFormat.containsKey("csd-0")) {
                    val csdBuf = audioFormat.getByteBuffer("csd-0")?.duplicate()
                    if (csdBuf != null) {
                        val csd0 = ByteArray(csdBuf.remaining())
                        csdBuf.get(csd0)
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
                            bos.write(byteArrayOf(0x80.toByte(), 0x00, 0x00, 0x22))
                            bos.write(csd0, 0, 34)
                            bytesWritten += 42
                        }
                    }
                }

                while (true) {
                    byteBuffer.clear()
                    val sampleSize = extractor.readSampleData(byteBuffer, 0)
                    if (sampleSize < 0) break

                    if (packetsWritten == 0L && isDolby && sampleSize >= 2) {
                        val b0 = byteArray[0].toInt() and 0xFF
                        val b1 = byteArray[1].toInt() and 0xFF
                        if (b0 != 0x0B || b1 != 0x77) {
                            // Container stores non-standard Dolby framing -> let Media3 handle it cleanly
                            outFile.delete()
                            return null
                        }
                    }

                    val pts = extractor.sampleTime
                    if (pts >= 0L) {
                        if (firstPtsUs == C.TIME_UNSET) firstPtsUs = pts
                        if (pts > lastPtsUs) lastPtsUs = pts
                    }

                    bos.write(byteArray, 0, sampleSize)
                    bytesWritten += sampleSize.toLong()
                    packetsWritten++
                    extractor.advance()

                    if ((packetsWritten and 0x3FL) == 0L) {
                        val pct = if (durationUs > 0L && lastPtsUs > 0L) {
                            val span = if (firstPtsUs != C.TIME_UNSET) (lastPtsUs - firstPtsUs).coerceAtLeast(0L) else lastPtsUs
                            ((span.toDouble() / durationUs.toDouble()) * 99.0).toInt().coerceIn(1, 99)
                        } else if (inputSizeBytes > 0L) {
                            ((bytesWritten.toDouble() / inputSizeBytes.toDouble()) * 98.0).toInt().coerceIn(1, 98)
                        } else {
                            lastPct
                        }
                        if (pct >= lastPct + 2) {
                            lastPct = pct
                            onProgressPercent(pct)
                        }
                    }
                }
                bos.flush()
            }

            if (packetsWritten == 0L || bytesWritten == 0L || !outFile.exists() || outFile.length() == 0L) {
                outFile.delete()
                return null
            }

            val spanUs = if (firstPtsUs != C.TIME_UNSET && lastPtsUs > firstPtsUs) {
                lastPtsUs - firstPtsUs
            } else {
                lastPtsUs
            }

            // Guard against Stagefright stopping early on edit lists
            if (durationUs > 5_000_000L && spanUs > 0L && spanUs < (durationUs * 88L) / 100L) {
                outFile.delete()
                return null
            }

            onProgressPercent(100)
            val durationMs = when {
                durationUs > 0L -> durationUs / 1000L
                spanUs > 0L -> spanUs / 1000L
                else -> 0L
            }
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
        } catch (_: Throwable) {
            try { outFile.delete() } catch (_: Exception) {}
            return null
        }
    }

    private fun extractViaMedia3ElementaryStream(
        context: Context,
        sourceUri: Uri,
        baseName: String,
        workDir: File,
        jobId: String,
        inputSizeBytes: Long,
        preferredAudioStreamOrder: Int,
        onProgressPercent: (Int) -> Unit
    ): ExtractedAudioResult {
        val (dataSource, releaseDataSource) = Media3FfmpegAudioDecoder.openFastDataSource(context, sourceUri)
        var probeExtractor: Extractor? = null
        var copyExtractor: Extractor? = null

        try {
            val contentLength = dataSource.open(DataSpec(sourceUri))
            val effectiveLength = if (contentLength > 0L) contentLength else inputSizeBytes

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
            val factory = DefaultExtractorsFactory()
            val candidates = factory.createExtractors(sourceUri, emptyMap())

            var matchedIndex = -1
            for (idx in candidates.indices) {
                try {
                    if (candidates[idx].sniff(extractorInput)) {
                        matchedIndex = idx
                        break
                    }
                } catch (_: EOFException) {
                } finally {
                    extractorInput.resetPeekPosition()
                }
            }

            if (matchedIndex < 0) {
                throw IllegalStateException("Unsupported container format for lossless audio extraction.")
            }

            // PASS 1: Fast header probe for tracks & duration
            probeExtractor = candidates[matchedIndex]
            var selectedTrackId = -1
            var selectedFormat: Format? = null
            val seenAudioTrackIds = linkedSetOf<Int>()
            var tracksEnded = false
            var durationUs = C.TIME_UNSET
            val probeDiscardBuf = ByteArray(65536)

            val probeOutput = object : ExtractorOutput {
                private val tracks = linkedMapOf<Int, TrackOutput>()

                override fun track(id: Int, type: Int): TrackOutput = tracks.getOrPut(id) {
                    object : TrackOutput {
                        override fun format(format: Format) {
                            val mime = format.sampleMimeType
                            if (mime != null && MimeTypes.isAudio(mime)) {
                                seenAudioTrackIds.add(id)
                                val order = seenAudioTrackIds.indexOf(id)
                                if (order == preferredAudioStreamOrder ||
                                    (selectedTrackId < 0 && preferredAudioStreamOrder <= 0)
                                ) {
                                    selectedTrackId = id
                                    selectedFormat = format
                                }
                            }
                        }

                        override fun sampleData(
                            input: DataReader,
                            length: Int,
                            allowEndOfInput: Boolean,
                            sampleDataPart: Int
                        ): Int {
                            if (input is ExtractorInput) {
                                val skipped = input.skip(length)
                                if (skipped == C.RESULT_END_OF_INPUT) {
                                    if (allowEndOfInput) return C.RESULT_END_OF_INPUT
                                    throw EOFException()
                                }
                                return skipped
                            }
                            val n = input.read(probeDiscardBuf, 0, minOf(length, probeDiscardBuf.size))
                            if (n == C.RESULT_END_OF_INPUT) {
                                if (allowEndOfInput) return C.RESULT_END_OF_INPUT
                                throw EOFException()
                            }
                            return n
                        }

                        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
                            data.skipBytes(length)
                        }

                        override fun sampleMetadata(
                            timeUs: Long,
                            flags: Int,
                            size: Int,
                            offset: Int,
                            cryptoData: TrackOutput.CryptoData?
                        ) {
                        }
                    }
                }

                override fun endTracks() {
                    tracksEnded = true
                }

                override fun seekMap(seekMap: SeekMap) {
                    if (seekMap.durationUs != C.TIME_UNSET && seekMap.durationUs > 0L) {
                        durationUs = seekMap.durationUs
                    }
                }
            }

            probeExtractor.init(probeOutput)
            val positionHolder = PositionHolder()
            var headerReads = 0
            var probeEof = false
            while ((!tracksEnded || selectedFormat == null) && !probeEof && headerReads < 4000) {
                headerReads++
                when (probeExtractor.read(extractorInput, positionHolder)) {
                    Extractor.RESULT_END_OF_INPUT -> probeEof = true
                    Extractor.RESULT_SEEK -> extractorInput = seekDataSource(positionHolder.position)
                }
            }
            probeExtractor.release()
            probeExtractor = null

            val audioFormat = selectedFormat
                ?: throw IllegalStateException("No audio stream found inside the selected container.")
            val targetTrackId = selectedTrackId
            val mime = audioFormat.sampleMimeType ?: "audio/unknown"
            val (ext, outMime, codecLabel) = mapElementaryStreamSpec(mime)
            val outputName = "${baseName}_extracted.$ext"
            val outFile = File(workDir, "${jobId}_$outputName")

            // PASS 2: Fresh extractor from byte 0 with targetTrackId locked in
            extractorInput = seekDataSource(0L)
            val freshCandidates = factory.createExtractors(sourceUri, emptyMap())
            val freshExtractor = freshCandidates[matchedIndex]
            copyExtractor = freshExtractor

            val sampleRate = if (audioFormat.sampleRate > 0) audioFormat.sampleRate else 48000
            val channels = if (audioFormat.channelCount > 0) audioFormat.channelCount else 2
            val isAac = mime.equals(MimeTypes.AUDIO_AAC, ignoreCase = true)
            val isFlac = mime.equals(MimeTypes.AUDIO_FLAC, ignoreCase = true)
            val aacAsc = if (isAac) audioFormat.initializationData.firstOrNull() else null
            val adtsHeader = ByteArray(7)

            var bytesWritten = 0L
            var packetsWritten = 0L
            var firstPtsUs = C.TIME_UNSET
            var lastPtsUs = 0L
            var lastPct = 0

            BufferedOutputStream(FileOutputStream(outFile), 1024 * 1024).use { bos ->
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
                        bos.write(byteArrayOf(0x80.toByte(), 0x00, 0x00, 0x22))
                        bos.write(csd0, 0, 34)
                        bytesWritten += 42
                    }
                }

                val copyTracks = linkedMapOf<Int, TrackOutput>()
                val skipScratch = ByteArray(65536)

                val copyOutput = object : ExtractorOutput {
                    override fun track(id: Int, type: Int): TrackOutput = copyTracks.getOrPut(id) {
                        var stagingBuf = ByteArray(32768)
                        var stagingLen = 0

                        fun ensureStaging(extra: Int) {
                            val needed = stagingLen + extra
                            if (needed > stagingBuf.size) {
                                var nextCap = stagingBuf.size * 2
                                while (nextCap < needed) nextCap *= 2
                                stagingBuf = stagingBuf.copyOf(nextCap)
                            }
                        }

                        object : TrackOutput {
                            override fun format(format: Format) {}

                            override fun sampleData(
                                input: DataReader,
                                length: Int,
                                allowEndOfInput: Boolean,
                                sampleDataPart: Int
                            ): Int {
                                if (id != targetTrackId) {
                                    if (input is ExtractorInput) {
                                        val skipped = input.skip(length)
                                        if (skipped == C.RESULT_END_OF_INPUT) {
                                            if (allowEndOfInput) return C.RESULT_END_OF_INPUT
                                            throw EOFException()
                                        }
                                        return skipped
                                    }
                                    val n = input.read(skipScratch, 0, minOf(length, skipScratch.size))
                                    if (n == C.RESULT_END_OF_INPUT) {
                                        if (allowEndOfInput) return C.RESULT_END_OF_INPUT
                                        throw EOFException()
                                    }
                                    return n
                                }
                                ensureStaging(length)
                                val read = input.read(stagingBuf, stagingLen, length)
                                if (read == C.RESULT_END_OF_INPUT) {
                                    if (allowEndOfInput) return C.RESULT_END_OF_INPUT
                                    throw EOFException()
                                }
                                if (read > 0) stagingLen += read
                                return read
                            }

                            override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
                                if (id == targetTrackId && length > 0) {
                                    ensureStaging(length)
                                    System.arraycopy(data.data, data.position, stagingBuf, stagingLen, length)
                                    stagingLen += length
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
                                if (id != targetTrackId) {
                                    stagingLen = 0
                                    return
                                }
                                val total = stagingLen
                                if (total <= 0 || size <= 0) {
                                    if (offset <= 0) stagingLen = 0
                                    return
                                }
                                val end = (total - offset).coerceIn(0, total)
                                val start = (end - size).coerceIn(0, end)
                                val payloadLen = end - start
                                if (payloadLen > 0) {
                                    if (timeUs != C.TIME_UNSET) {
                                        if (firstPtsUs == C.TIME_UNSET) {
                                            firstPtsUs = timeUs
                                        }
                                        if (timeUs > lastPtsUs) {
                                            lastPtsUs = timeUs
                                        }
                                    }
                                    var writeStart = start
                                    var writeLen = payloadLen
                                    if ((flags and C.BUFFER_FLAG_HAS_SUPPLEMENTAL_DATA) != 0 && payloadLen >= 4) {
                                        val mainSize = ((stagingBuf[start].toInt() and 0xFF) shl 24) or
                                            ((stagingBuf[start + 1].toInt() and 0xFF) shl 16) or
                                            ((stagingBuf[start + 2].toInt() and 0xFF) shl 8) or
                                            (stagingBuf[start + 3].toInt() and 0xFF)
                                        if (mainSize in 1..(payloadLen - 4)) {
                                            writeStart = start + 4
                                            writeLen = mainSize
                                        }
                                    }
                                    if (isAac && !startsWithAdtsSync(stagingBuf, writeStart, writeLen)) {
                                        fillAdtsHeader(adtsHeader, writeLen, sampleRate, channels, aacAsc)
                                        bos.write(adtsHeader)
                                        bytesWritten += 7
                                    }
                                    bos.write(stagingBuf, writeStart, writeLen)
                                    bytesWritten += writeLen
                                    packetsWritten++
                                }

                                val tailLen = (total - end).coerceAtLeast(0)
                                if (tailLen > 0) {
                                    System.arraycopy(stagingBuf, end, stagingBuf, 0, tailLen)
                                }
                                stagingLen = tailLen

                                if ((packetsWritten and 0x3FL) == 0L) {
                                    val pct = if (durationUs > 0L && timeUs != C.TIME_UNSET && timeUs > 0L) {
                                        ((timeUs.toDouble() / durationUs.toDouble()) * 99.0).toInt().coerceIn(1, 99)
                                    } else if (effectiveLength > 0L) {
                                        ((extractorInput.position.toDouble() / effectiveLength.toDouble()) * 98.0)
                                            .toInt().coerceIn(1, 98)
                                    } else {
                                        lastPct
                                    }
                                    if (pct >= lastPct + 2) {
                                        lastPct = pct
                                        onProgressPercent(pct)
                                    }
                                }
                            }
                        }
                    }

                    override fun endTracks() {}

                    override fun seekMap(seekMap: SeekMap) {
                        if (durationUs <= 0L && seekMap.durationUs != C.TIME_UNSET && seekMap.durationUs > 0L) {
                            durationUs = seekMap.durationUs
                        }
                    }
                }

                freshExtractor.init(copyOutput)
                var eof = false
                while (!eof) {
                    when (freshExtractor.read(extractorInput, positionHolder)) {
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
            val spanUs = if (firstPtsUs != C.TIME_UNSET && lastPtsUs > firstPtsUs) {
                lastPtsUs - firstPtsUs
            } else {
                lastPtsUs
            }
            val durationMs = when {
                spanUs > 0L -> spanUs / 1000L
                durationUs > 0L && durationUs != C.TIME_UNSET -> durationUs / 1000L
                else -> 0L
            }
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
            try { probeExtractor?.release() } catch (_: Exception) {}
            try { copyExtractor?.release() } catch (_: Exception) {}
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

    private fun startsWithAdtsSync(data: ByteArray, offset: Int, len: Int): Boolean =
        len >= 7 &&
            (data[offset].toInt() and 0xFF) == 0xFF &&
            (data[offset + 1].toInt() and 0xF0) == 0xF0

    private fun fillAdtsHeader(
        out: ByteArray,
        payloadSize: Int,
        sampleRateHz: Int,
        channels: Int,
        asc: ByteArray?
    ) {
        val frameLen = payloadSize + 7
        var profile = 2 // AAC-LC core in ADTS
        var freqIdx = sampleRateToAdtsIndex(sampleRateHz)
        var chanCfg = channels.coerceIn(1, 7)

        if (asc != null && asc.size >= 2) {
            val b0 = asc[0].toInt() and 0xFF
            val b1 = asc[1].toInt() and 0xFF
            val objType = (b0 ushr 3) and 0x1F
            val parsedFreq = ((b0 and 0x07) shl 1) or ((b1 ushr 7) and 0x01)
            val parsedCh = (b1 ushr 3) and 0x0F
            if (objType in 1..4) profile = objType
            if (parsedFreq in 0..12) freqIdx = parsedFreq
            if (parsedCh in 1..7) chanCfg = parsedCh
            // For HE-AAC (AOT 5) / HE-AAC v2 (AOT 29), ADTS must advertise the base AAC-LC core rate
            // (half of SBR output rate if parsedFreq was missing/48k) so playback never runs at 2x speed.
            if ((objType == 5 || objType == 29) && parsedFreq == 3 && sampleRateHz == 48000) {
                freqIdx = 6 // 24000 Hz core
            }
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
