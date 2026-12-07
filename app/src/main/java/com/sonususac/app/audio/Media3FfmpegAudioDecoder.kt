package com.sonususac.app.audio

import android.content.Context
import android.media.AudioFormat
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.DataReader
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.Clock
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer
import androidx.media3.decoder.ffmpeg.FfmpegLibrary
import androidx.media3.exoplayer.FormatHolder
import androidx.media3.exoplayer.RendererConfiguration
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SampleStream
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
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.util.ArrayDeque

/**
 * Fast, single-FD buffered random-access Media3 DataSource backed by ParcelFileDescriptor + FileChannel.
 * Uses a 1 MB read-ahead buffer to minimize syscalls when demuxing large multi-gigabyte MKV/MP4 video files.
 */
@OptIn(UnstableApi::class)
internal class BufferedFdDataSource(
    private val pfd: ParcelFileDescriptor,
    private val sourceUri: Uri
) : BaseDataSource(/* isNetwork= */ false) {

    private val fis = FileInputStream(pfd.fileDescriptor)
    private val channel: FileChannel = fis.channel
    private val totalSize: Long = try {
        channel.size().takeIf { it > 0L }
            ?: pfd.statSize.takeIf { it > 0L }
            ?: C.LENGTH_UNSET.toLong()
    } catch (_: Exception) {
        pfd.statSize.takeIf { it > 0L } ?: C.LENGTH_UNSET.toLong()
    }

    private val readBuffer = ByteArray(1024 * 1024) // 1 MB read-ahead for fast large-file throughput
    private var bufStartOffset = -1L
    private var bufLen = 0
    private var currentPos = 0L
    private var bytesRemaining = C.LENGTH_UNSET.toLong()
    private var opened = false

    fun seekTo(position: Long): Long {
        currentPos = position.coerceAtLeast(0L)
        bytesRemaining = if (totalSize >= 0L) (totalSize - currentPos).coerceAtLeast(0L) else C.LENGTH_UNSET.toLong()
        return bytesRemaining
    }

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        currentPos = dataSpec.position.coerceAtLeast(0L)
        bytesRemaining = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            dataSpec.length
        } else if (totalSize >= 0L) {
            (totalSize - currentPos).coerceAtLeast(0L)
        } else {
            C.LENGTH_UNSET.toLong()
        }
        opened = true
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT

        val maxToRead = if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
            minOf(length.toLong(), bytesRemaining).toInt()
        } else {
            length
        }

        // Serve from 1 MB read-ahead buffer whenever currentPos falls inside it
        if (bufStartOffset < 0L || currentPos < bufStartOffset || currentPos >= bufStartOffset + bufLen) {
            channel.position(currentPos)
            val bb = ByteBuffer.wrap(readBuffer)
            var filled = 0
            while (filled < readBuffer.size) {
                val r = channel.read(bb)
                if (r <= 0) break
                filled += r
            }
            if (filled <= 0) {
                return C.RESULT_END_OF_INPUT
            }
            bufStartOffset = currentPos
            bufLen = filled
        }

        val relOffset = (currentPos - bufStartOffset).toInt()
        val avail = bufLen - relOffset
        val toCopy = minOf(maxToRead, avail)
        System.arraycopy(readBuffer, relOffset, buffer, offset, toCopy)
        currentPos += toCopy
        if (bytesRemaining != C.LENGTH_UNSET.toLong()) {
            bytesRemaining -= toCopy
        }
        bytesTransferred(toCopy)
        return toCopy
    }

    override fun getUri(): Uri = sourceUri

    override fun close() {
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    fun release() {
        close()
        try {
            fis.close()
        } catch (_: Exception) {
        }
        try {
            pfd.close()
        } catch (_: Exception) {
        }
    }
}

/**
 * High-speed software audio demuxer & decoder powered by AndroidX Media3 1.9.0 + Jellyfin's
 * FFmpeg decoder extension (libffmpegJNI.so).
 *
 * Uses a clean 2-pass extractor (fresh pass-2 extractor from byte 0), strict trailing-offset
 * preservation for Matroska lacing / MPEG-TS, 1 MB read-ahead I/O, and zero-allocation
 * float/downmix PCM16 packing for fast decoding of large audio/video files.
 */
@OptIn(UnstableApi::class)
object Media3FfmpegAudioDecoder {

    private data class QueuedPacket(
        val data: ByteArray,
        val timeUs: Long,
        val flags: Int
    )

    internal fun openFastDataSource(context: Context, sourceUri: Uri): Pair<DataSource, (() -> Unit)> {
        val pfd = try {
            context.contentResolver.openFileDescriptor(sourceUri, "r")
        } catch (_: Exception) {
            null
        }
        if (pfd != null) {
            try {
                val fast = BufferedFdDataSource(pfd, sourceUri)
                // Verify the descriptor is genuinely seekable with known positive size (not a pipe/virtual stream)
                if (fast.seekTo(0L) > 0L) {
                    return fast to { fast.release() }
                }
                fast.release()
            } catch (_: Exception) {
                try {
                    pfd.close()
                } catch (_: Exception) {
                }
            }
        }
        val fallback = DefaultDataSource.Factory(context).createDataSource()
        return fallback to {
            try {
                fallback.close()
            } catch (_: Exception) {
            }
        }
    }

    private class BufferingTrackOutput(
        val trackId: Int,
        private val isSelectedTrack: (Int) -> Boolean,
        private val packetQueue: ArrayDeque<QueuedPacket>
    ) : TrackOutput {
        private var stagingBuf = ByteArray(32768)
        private var stagingLen = 0
        private val skipScratch = ByteArray(65536)

        private fun ensureStaging(extra: Int) {
            val needed = stagingLen + extra
            if (needed > stagingBuf.size) {
                var nextCap = stagingBuf.size * 2
                while (nextCap < needed) nextCap *= 2
                stagingBuf = stagingBuf.copyOf(nextCap)
            }
        }

        override fun format(format: Format) {}

        override fun sampleData(
            input: DataReader,
            length: Int,
            allowEndOfInput: Boolean,
            sampleDataPart: Int
        ): Int {
            if (!isSelectedTrack(trackId)) {
                if (input is ExtractorInput) {
                    val skipped = input.skip(length)
                    if (skipped == C.RESULT_END_OF_INPUT) {
                        if (allowEndOfInput) return C.RESULT_END_OF_INPUT
                        throw EOFException()
                    }
                    return skipped
                }
                val toDiscard = minOf(length, skipScratch.size)
                val discarded = input.read(skipScratch, 0, toDiscard)
                if (discarded == C.RESULT_END_OF_INPUT) {
                    if (allowEndOfInput) return C.RESULT_END_OF_INPUT
                    throw EOFException()
                }
                return discarded
            }

            ensureStaging(length)
            val bytesRead = input.read(stagingBuf, stagingLen, length)
            if (bytesRead == C.RESULT_END_OF_INPUT) {
                if (allowEndOfInput) return C.RESULT_END_OF_INPUT
                throw EOFException()
            }
            if (bytesRead > 0) {
                stagingLen += bytesRead
            }
            return bytesRead
        }

        override fun sampleData(data: ParsableByteArray, length: Int, sampleDataPart: Int) {
            if (isSelectedTrack(trackId) && length > 0) {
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
            if (!isSelectedTrack(trackId)) {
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
            if (end > start) {
                val payload = stagingBuf.copyOfRange(start, end)
                packetQueue.addLast(QueuedPacket(payload, timeUs, flags))
            }
            // Preserve trailing `offset` bytes belonging to the NEXT packet
            val tailLen = (total - end).coerceAtLeast(0)
            if (tailLen > 0) {
                System.arraycopy(stagingBuf, end, stagingBuf, 0, tailLen)
            }
            stagingLen = tailLen
        }
    }

    private class PcmCapturingAudioSink(
        private val onConfigure: (sampleRateHz: Int, channelCount: Int, pcmEncoding: Int) -> Unit,
        private val onPcmBuffer: (ByteBuffer, Long) -> Unit
    ) : AudioSink {
        private var listener: AudioSink.Listener? = null
        private var playbackParameters = PlaybackParameters.DEFAULT
        private var audioAttributes = AudioAttributes.DEFAULT
        private var skipSilence = false
        private var ended = false

        override fun setListener(listener: AudioSink.Listener) {
            this.listener = listener
        }

        override fun supportsFormat(format: Format): Boolean {
            return format.pcmEncoding == C.ENCODING_PCM_16BIT ||
                format.pcmEncoding == C.ENCODING_PCM_FLOAT ||
                format.pcmEncoding == C.ENCODING_PCM_24BIT ||
                format.pcmEncoding == C.ENCODING_PCM_32BIT
        }

        override fun getFormatSupport(format: Format): Int {
            return if (supportsFormat(format)) {
                AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
            } else {
                AudioSink.SINK_FORMAT_UNSUPPORTED
            }
        }

        override fun getCurrentPositionUs(sourceEnded: Boolean): Long = AudioSink.CURRENT_POSITION_NOT_SET

        override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
            ended = false
            onConfigure(
                inputFormat.sampleRate.coerceAtLeast(8000),
                inputFormat.channelCount.coerceAtLeast(1),
                inputFormat.pcmEncoding
            )
        }

        override fun play() {}
        override fun handleDiscontinuity() {}

        override fun handleBuffer(
            buffer: ByteBuffer,
            presentationTimeUs: Long,
            encodedAccessUnitCount: Int
        ): Boolean {
            if (buffer.hasRemaining()) {
                val slice = buffer.slice().order(ByteOrder.LITTLE_ENDIAN)
                onPcmBuffer(slice, presentationTimeUs)
                buffer.position(buffer.limit())
            }
            return true
        }

        override fun playToEndOfStream() {
            ended = true
        }

        override fun isEnded(): Boolean = ended
        override fun hasPendingData(): Boolean = false

        override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
            this.playbackParameters = playbackParameters
        }

        override fun getPlaybackParameters(): PlaybackParameters = playbackParameters

        override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) {
            skipSilence = skipSilenceEnabled
        }

        override fun getSkipSilenceEnabled(): Boolean = skipSilence

        override fun setAudioAttributes(audioAttributes: AudioAttributes) {
            this.audioAttributes = audioAttributes
        }

        override fun getAudioAttributes(): AudioAttributes = audioAttributes
        override fun setAudioSessionId(audioSessionId: Int) {}
        override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) {}
        override fun getAudioTrackBufferSizeUs(): Long = C.TIME_UNSET
        override fun enableTunnelingV21() {}
        override fun disableTunneling() {}
        override fun setVolume(volume: Float) {}
        override fun pause() {}

        override fun flush() {
            ended = false
        }

        override fun reset() {
            ended = false
        }
    }

    internal fun isRawDtsMagic(header: ByteArray, len: Int): Boolean {
        if (len < 6) return false
        val b0 = header[0].toInt() and 0xFF
        val b1 = header[1].toInt() and 0xFF
        val b2 = header[2].toInt() and 0xFF
        val b3 = header[3].toInt() and 0xFF
        return (b0 == 0x7F && b1 == 0xFE && b2 == 0x80 && b3 == 0x01) ||
            (b0 == 0xFE && b1 == 0x7F && b2 == 0x01 && b3 == 0x80) ||
            (b0 == 0x1F && b1 == 0xFF && b2 == 0xE8 && b3 == 0x00) ||
            (b0 == 0xFF && b1 == 0x1F && b2 == 0x00 && b3 == 0xE8) ||
            (b0 == 0x64 && b1 == 0x58 && b2 == 0x20 && b3 == 0x25)
    }

    fun tryDecodeToWav(
        context: Context,
        sourceUri: Uri,
        outputWavFile: File,
        sampleRateOption: SampleRateOption,
        channelOption: ChannelOption,
        targetFormat: TargetFormat,
        xheAacEngine: XheAacEngine,
        inputSizeBytes: Long,
        preferredAudioStreamOrder: Int = 0,
        onProgressPercent: (Int) -> Unit
    ): DecodedAudioMetadata? {
        if (!FfmpegLibrary.isAvailable()) {
            return null
        }

        val (dataSource, releaseDataSource) = openFastDataSource(context, sourceUri)
        var probeExtractor: Extractor? = null
        var decodeExtractor: Extractor? = null
        var renderer: FfmpegAudioRenderer? = null

        try {
            val contentLength = dataSource.open(DataSpec(sourceUri))
            val knownLength = if (contentLength != C.LENGTH_UNSET.toLong()) contentLength else inputSizeBytes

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
                val probeBuf = ByteArray(16)
                val peeked = try {
                    extractorInput.peek(probeBuf, 0, probeBuf.size)
                } catch (_: Exception) {
                    0
                }
                extractorInput.resetPeekPosition()
                if (peeked >= 6 && isRawDtsMagic(probeBuf, peeked)) {
                    releaseDataSource()
                    return decodeRawDtsElementaryStream(
                        context = context,
                        sourceUri = sourceUri,
                        outputWavFile = outputWavFile,
                        sampleRateOption = sampleRateOption,
                        channelOption = channelOption,
                        targetFormat = targetFormat,
                        xheAacEngine = xheAacEngine,
                        knownLength = knownLength,
                        onProgressPercent = onProgressPercent
                    )
                }
                return null
            }

            // PASS 1: Probe track table, codec format, and duration
            probeExtractor = candidates[matchedIndex]
            var hasVideoTrack = false
            var selectedTrackId = -1
            var selectedFormat: Format? = null
            val seenAudioTrackIds = linkedSetOf<Int>()
            var tracksEnded = false
            var durationUs = C.TIME_UNSET
            val probedFormats = linkedMapOf<Int, Format>()
            val probeDiscardBuf = ByteArray(65536)

            val probeOutput = object : ExtractorOutput {
                private val trackMap = linkedMapOf<Int, TrackOutput>()

                override fun track(id: Int, type: Int): TrackOutput {
                    if (type == C.TRACK_TYPE_VIDEO) hasVideoTrack = true
                    return trackMap.getOrPut(id) {
                        object : TrackOutput {
                            override fun format(format: Format) {
                                probedFormats[id] = format
                                val mime = format.sampleMimeType
                                if (mime != null && MimeTypes.isAudio(mime)) {
                                    seenAudioTrackIds.add(id)
                                    val order = seenAudioTrackIds.indexOf(id)
                                    if (FfmpegLibrary.supportsFormat(mime) &&
                                        (order == preferredAudioStreamOrder ||
                                            (selectedTrackId < 0 && preferredAudioStreamOrder <= 0))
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
            var probeEof = false
            var headerReads = 0
            while ((!tracksEnded || selectedFormat == null) && !probeEof && headerReads < 4000) {
                headerReads++
                when (probeExtractor.read(extractorInput, positionHolder)) {
                    Extractor.RESULT_END_OF_INPUT -> probeEof = true
                    Extractor.RESULT_SEEK -> extractorInput = seekDataSource(positionHolder.position)
                }
                if (tracksEnded && selectedFormat == null) {
                    for ((tid, fmt) in probedFormats) {
                        val mime = fmt.sampleMimeType ?: continue
                        if (MimeTypes.isAudio(mime) && FfmpegLibrary.supportsFormat(mime)) {
                            selectedTrackId = tid
                            selectedFormat = fmt
                            break
                        }
                    }
                    if (selectedFormat == null) return null
                }
            }
            probeExtractor.release()
            probeExtractor = null

            val audioFormat = selectedFormat ?: return null
            val targetTrackId = selectedTrackId
            val originalMime = audioFormat.sampleMimeType ?: "audio/unknown"
            if (!FfmpegLibrary.supportsFormat(originalMime)) {
                return null
            }

            // PASS 2: Fresh extractor instance from byte 0 for zero-truncation demuxing
            val packetQueue = ArrayDeque<QueuedPacket>(128)
            val decodeTracks = linkedMapOf<Int, BufferingTrackOutput>()
            extractorInput = seekDataSource(0L)
            val freshExtractor = factory.createExtractors(sourceUri, emptyMap())[matchedIndex]
            decodeExtractor = freshExtractor
            var extractorEof = false

            val decodeOutput = object : ExtractorOutput {
                override fun track(id: Int, type: Int): TrackOutput = decodeTracks.getOrPut(id) {
                    BufferingTrackOutput(
                        trackId = id,
                        isSelectedTrack = { tid -> tid == targetTrackId },
                        packetQueue = packetQueue
                    )
                }

                override fun endTracks() {}

                override fun seekMap(seekMap: SeekMap) {
                    if (durationUs <= 0L && seekMap.durationUs != C.TIME_UNSET && seekMap.durationUs > 0L) {
                        durationUs = seekMap.durationUs
                    }
                }
            }

            freshExtractor.init(decodeOutput)

            return runFfmpegDecodePipeline(
                audioFormat = audioFormat,
                originalMime = originalMime,
                hasVideoTrack = hasVideoTrack,
                durationUs = if (durationUs > 0L && durationUs != C.TIME_UNSET) durationUs else 0L,
                knownLength = knownLength,
                outputWavFile = outputWavFile,
                sampleRateOption = sampleRateOption,
                channelOption = channelOption,
                targetFormat = targetFormat,
                xheAacEngine = xheAacEngine,
                onProgressPercent = onProgressPercent,
                onRendererCreated = { renderer = it },
                readNextPacket = {
                    while (packetQueue.isEmpty() && !extractorEof) {
                        when (freshExtractor.read(extractorInput, positionHolder)) {
                            Extractor.RESULT_END_OF_INPUT -> extractorEof = true
                            Extractor.RESULT_SEEK -> extractorInput = seekDataSource(positionHolder.position)
                        }
                    }
                    if (packetQueue.isNotEmpty()) packetQueue.removeFirst() else null
                },
                currentInputBytePosition = { extractorInput.position }
            )
        } finally {
            try { renderer?.stop() } catch (_: Exception) {}
            try { renderer?.disable() } catch (_: Exception) {}
            try { renderer?.release() } catch (_: Exception) {}
            try { probeExtractor?.release() } catch (_: Exception) {}
            try { decodeExtractor?.release() } catch (_: Exception) {}
            releaseDataSource()
        }
    }

    private fun decodeRawDtsElementaryStream(
        context: Context,
        sourceUri: Uri,
        outputWavFile: File,
        sampleRateOption: SampleRateOption,
        channelOption: ChannelOption,
        targetFormat: TargetFormat,
        xheAacEngine: XheAacEngine,
        knownLength: Long,
        onProgressPercent: (Int) -> Unit
    ): DecodedAudioMetadata? {
        val inputStream = context.contentResolver.openInputStream(sourceUri) ?: return null
        var renderer: FfmpegAudioRenderer? = null
        var bytesReadTotal = 0L
        var packetIndex = 0L
        val chunkBuf = ByteArray(65536)

        val dtsFormat = Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_DTS)
            .setSampleRate(48000)
            .setChannelCount(6)
            .build()

        return try {
            inputStream.use { stream ->
                runFfmpegDecodePipeline(
                    audioFormat = dtsFormat,
                    originalMime = MimeTypes.AUDIO_DTS,
                    hasVideoTrack = false,
                    durationUs = 0L,
                    knownLength = knownLength,
                    outputWavFile = outputWavFile,
                    sampleRateOption = sampleRateOption,
                    channelOption = channelOption,
                    targetFormat = targetFormat,
                    xheAacEngine = xheAacEngine,
                    onProgressPercent = onProgressPercent,
                    onRendererCreated = { renderer = it },
                    readNextPacket = {
                        val n = stream.read(chunkBuf)
                        if (n <= 0) {
                            null
                        } else {
                            bytesReadTotal += n.toLong()
                            val pts = packetIndex * 10_667L
                            packetIndex++
                            QueuedPacket(chunkBuf.copyOf(n), pts, C.BUFFER_FLAG_KEY_FRAME)
                        }
                    },
                    currentInputBytePosition = { bytesReadTotal }
                )
            }
        } finally {
            try { renderer?.stop() } catch (_: Exception) {}
            try { renderer?.disable() } catch (_: Exception) {}
            try { renderer?.release() } catch (_: Exception) {}
        }
    }

    private fun runFfmpegDecodePipeline(
        audioFormat: Format,
        originalMime: String,
        hasVideoTrack: Boolean,
        durationUs: Long,
        knownLength: Long,
        outputWavFile: File,
        sampleRateOption: SampleRateOption,
        channelOption: ChannelOption,
        targetFormat: TargetFormat,
        xheAacEngine: XheAacEngine,
        onProgressPercent: (Int) -> Unit,
        onRendererCreated: (FfmpegAudioRenderer) -> Unit,
        readNextPacket: () -> QueuedPacket?,
        currentInputBytePosition: () -> Long
    ): DecodedAudioMetadata {
        var sourceSampleRate = if (audioFormat.sampleRate > 0) audioFormat.sampleRate else 48000
        var sourceChannels = if (audioFormat.channelCount > 0) audioFormat.channelCount else 2
        var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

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

        var totalDataBytes = 0L
        var lastReportedPct = 0
        var resamplerPhase = 0.0
        var previousFrame = FloatArray(targetChannels)
        var hasPreviousFrame = false
        val scratch = PcmFastScratch()

        fun reportPct(candidate: Int) {
            val clamped = candidate.coerceIn(0, 99)
            if (clamped > lastReportedPct) {
                lastReportedPct = clamped
                onProgressPercent(clamped)
            }
        }

        onProgressPercent(0)

        var madeProgress = false

        BufferedOutputStream(FileOutputStream(outputWavFile), 1024 * 1024).use { wavOut ->
            wavOut.write(ByteArray(44))

            val sink = PcmCapturingAudioSink(
                onConfigure = { sr, ch, enc ->
                    madeProgress = true
                    sourceSampleRate = sr
                    sourceChannels = ch
                    pcmEncoding = mapMedia3PcmEncoding(enc)
                    targetSampleRate = EncodingCatalog.snapSampleRate(
                        sourceHz = sourceSampleRate,
                        option = sampleRateOption,
                        format = targetFormat,
                        xheAacEngine = xheAacEngine
                    )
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
                },
                onPcmBuffer = { slice, ptsUs ->
                    val byteCount = slice.remaining()
                    if (byteCount > 0) {
                        madeProgress = true
                        if (sourceSampleRate == targetSampleRate) {
                            // Zero-allocation fast path for PCM16, Float32, 24-bit, 32-bit + fast channel remix
                            totalDataBytes += OnDeviceAudioDecoder.writeDecodedPcmSameRateFast(
                                buffer = slice,
                                byteCount = byteCount,
                                srcChannels = sourceChannels,
                                dstChannels = targetChannels,
                                pcmEncoding = pcmEncoding,
                                scratch = scratch,
                                out = wavOut
                            )
                        } else {
                            val floatFrames = OnDeviceAudioDecoder.decodePcmToNormalizedFloats(
                                slice,
                                byteCount,
                                sourceChannels,
                                pcmEncoding
                            )
                            val remixed = OnDeviceAudioDecoder.remixChannels(
                                floatFrames,
                                sourceChannels,
                                targetChannels
                            )
                            val step = sourceSampleRate.toDouble() / targetSampleRate.toDouble()
                            val res = OnDeviceAudioDecoder.resampleLinear(
                                remixed,
                                targetChannels,
                                step,
                                resamplerPhase,
                                if (hasPreviousFrame) previousFrame else null
                            )
                            resamplerPhase = res.nextPhase
                            if (res.lastFrame != null) {
                                previousFrame = res.lastFrame
                                hasPreviousFrame = true
                            }
                            val pcmBytes = OnDeviceAudioDecoder.floatsToPcm16Bytes(res.samples)
                            wavOut.write(pcmBytes)
                            totalDataBytes += pcmBytes.size.toLong()
                        }

                        if (durationUs > 0L) {
                            val bytesPerSec = targetSampleRate.toLong() * targetChannels.toLong() * 2L
                            val decodedUs = if (bytesPerSec > 0L) {
                                (totalDataBytes * 1_000_000L) / bytesPerSec
                            } else {
                                ptsUs
                            }
                            val pct = ((decodedUs.toDouble() / durationUs.toDouble()) * 99.0).toInt()
                            reportPct(pct)
                        } else if (knownLength > 0L) {
                            val pos = currentInputBytePosition()
                            val pct = ((pos.toDouble() / knownLength.toDouble()) * 98.0).toInt()
                            reportPct(pct)
                        }
                    }
                }
            )

            val ffmpegRenderer = FfmpegAudioRenderer(null, null, sink)
            onRendererCreated(ffmpegRenderer)

            var sentFormat = false
            var reachedEos = false

            val stream = object : SampleStream {
                override fun isReady(): Boolean = true
                override fun maybeThrowError() {}
                override fun skipData(positionUs: Long): Int = 0

                override fun readData(
                    formatHolder: FormatHolder,
                    buffer: DecoderInputBuffer,
                    readFlags: Int
                ): Int {
                    if (!sentFormat || (readFlags and SampleStream.FLAG_REQUIRE_FORMAT) != 0) {
                        formatHolder.format = audioFormat
                        sentFormat = true
                        madeProgress = true
                        return C.RESULT_FORMAT_READ
                    }
                    if (reachedEos) {
                        buffer.clear()
                        buffer.setFlags(C.BUFFER_FLAG_END_OF_STREAM)
                        return C.RESULT_BUFFER_READ
                    }
                    val pkt = readNextPacket()
                    if (pkt == null) {
                        reachedEos = true
                        madeProgress = true
                        buffer.clear()
                        buffer.setFlags(C.BUFFER_FLAG_END_OF_STREAM)
                        return C.RESULT_BUFFER_READ
                    }
                    madeProgress = true
                    if ((readFlags and SampleStream.FLAG_OMIT_SAMPLE_DATA) == 0) {
                        buffer.clear()
                        buffer.ensureSpaceForWrite(pkt.data.size)
                        buffer.data?.put(pkt.data)
                    }
                    buffer.timeUs = pkt.timeUs
                    buffer.setFlags(pkt.flags)
                    return C.RESULT_BUFFER_READ
                }
            }

            ffmpegRenderer.init(0, PlayerId.UNSET, Clock.DEFAULT)
            ffmpegRenderer.enable(
                RendererConfiguration.DEFAULT,
                arrayOf(audioFormat),
                stream,
                0L,
                false,
                true,
                0L,
                0L,
                MediaSource.MediaPeriodId(0)
            )
            ffmpegRenderer.setCurrentStreamFinal()
            ffmpegRenderer.start()

            // Progress-aware render loop: runs at full speed while packets/PCM are flowing,
            // and yields/sleeps only when SimpleDecoder's background thread is busy so it never
            // starves the decode mutex or exits prematurely mid-video.
            var idleSpins = 0
            while (!ffmpegRenderer.isEnded) {
                madeProgress = false
                ffmpegRenderer.render(0L, SystemClock.elapsedRealtime() * 1000L)
                if (madeProgress) {
                    idleSpins = 0
                } else {
                    idleSpins++
                    if (reachedEos && idleSpins > 15_000) {
                        break
                    }
                    if (!reachedEos && idleSpins > 60_000) {
                        break
                    }
                    if (idleSpins <= 4) {
                        Thread.yield()
                    } else {
                        Thread.sleep(1L)
                    }
                }
            }

            wavOut.flush()
        }

        if (totalDataBytes == 0L) {
            throw IllegalStateException("Software FFmpeg decoder produced zero PCM samples for $originalMime.")
        }

        OnDeviceAudioDecoder.writeWavHeader(outputWavFile, targetSampleRate, targetChannels, totalDataBytes)
        onProgressPercent(100)

        val bytesPerSec = targetSampleRate.toLong() * targetChannels.toLong() * 2L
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
            mimeType = originalMime,
            extractedFromVideo = hasVideoTrack
        )
    }

    private fun mapMedia3PcmEncoding(media3Encoding: Int): Int = when (media3Encoding) {
        C.ENCODING_PCM_FLOAT -> AudioFormat.ENCODING_PCM_FLOAT
        C.ENCODING_PCM_24BIT -> OnDeviceAudioDecoder.ENCODING_PCM_24BIT_PACKED
        C.ENCODING_PCM_32BIT -> OnDeviceAudioDecoder.ENCODING_PCM_32BIT
        C.ENCODING_PCM_8BIT -> AudioFormat.ENCODING_PCM_8BIT
        else -> AudioFormat.ENCODING_PCM_16BIT
    }
}
