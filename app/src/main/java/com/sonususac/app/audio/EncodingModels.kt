package com.sonususac.app.audio

import androidx.compose.runtime.Immutable
import kotlin.math.abs
import kotlin.math.roundToInt

enum class TargetFormat(val label: String, val shortLabel: String, val standard: String, val description: String) {
    XHE_AAC(
        label = "xHE-AAC (eSBR)",
        shortLabel = "xHE-AAC",
        standard = "ISO/IEC 23003-3 eSBR",
        description = "Extended HE-AAC with enhanced Spectral Band Replication for low-to-mid bitrates."
    ),
    USAC(
        label = "MPEG-D USAC",
        shortLabel = "USAC",
        standard = "ISO/IEC 23003-3 USAC Core",
        description = "Full-bandwidth unified speech and audio coding without SBR for transparent archival."
    ),
    OPUS(
        label = "Opus 1.6.1",
        shortLabel = "Opus",
        standard = "RFC 6716 / 7845 libopus 1.6.1",
        description = "Open royalty-free hybrid SILK + CELT codec (libopus 1.6.1 VBR, complexity 10, 6–510 kbps)."
    ),
    EXTRACT(
        label = "Extract Audio (No Re-encode)",
        shortLabel = "Extract",
        standard = "Lossless Stream Copy · Zero Re-encode",
        description = "Extracts the original audio stream bit-for-bit out of MP4, MKV, MOV, WebM, or TS video containers with zero quality loss."
    )
}

enum class XheAacEngine(val label: String, val shortLabel: String) {
    EXHALE(
        label = "exhale v1.2.2 (C++ NDK)",
        shortLabel = "exhale v1.2.2"
    ),
    ANDROID_MEDIACODEC(
        label = "Android MediaCodec (Native)",
        shortLabel = "Android Native"
    )
}

enum class SampleRateOption(val label: String, val hz: Int?) {
    AUTO("Auto", null),
    HZ_48000("48 kHz", 48000),
    HZ_44100("44.1 kHz", 44100),
    HZ_32000("32 kHz", 32000),
    HZ_24000("24 kHz", 24000)
}

enum class ChannelOption(val label: String, val count: Int?) {
    AUTO("Auto (Match Source)", null),
    MONO("Mono (1.0)", 1),
    STEREO("Stereo (2.0)", 2),
    SURROUND_5_1("5.1 Surround", 6)
}

enum class ContainerFormat(val extension: String, val mimeType: String) {
    M4A("m4a", "audio/mp4"),
    MP4("mp4", "audio/mp4"),
    OPUS("opus", "audio/ogg"),
    OGG("ogg", "audio/ogg")
}

enum class ConversionPhase {
    IDLE,
    DECODING,
    ENCODING,
    INSPECTING,
    COMPLETED,
    ERROR
}

data class ConversionProgressUpdate(
    val phase: ConversionPhase,
    val stageLabel: String,
    val decodePercent: Int,
    val encodePercent: Int
)

@Immutable
data class ExhalePreset(
    val code: String,
    val stereoKbps: Int,
    val label: String,
    val profileNote: String,
    val usesEsbr: Boolean = false
)

@Immutable
data class EncodingSettings(
    val format: TargetFormat = TargetFormat.XHE_AAC,
    val xheAacEngine: XheAacEngine = XheAacEngine.EXHALE,
    val presetCode: String = "c",
    val customBitrateKbps: Int? = null,
    val sampleRate: SampleRateOption = SampleRateOption.AUTO,
    val channels: ChannelOption = ChannelOption.AUTO,
    val container: ContainerFormat = ContainerFormat.M4A
)

@Immutable
data class ExhaleStats(
    val averageBitrateKbps: Double? = null,
    val integratedLoudnessLufs: Double? = null,
    val samplePeakDbfs: Double? = null,
    val rawLog: String = ""
)

@Immutable
data class Mp4InspectionSummary(
    val majorBrand: String,
    val codecString: String,
    val audioObjectType: Int?,
    val isUsacVerified: Boolean,
    val isOpusVerified: Boolean = false,
    val opusVendor: String? = null,
    val opusPreSkip: Int? = null,
    val atoms: List<String>
)

object EncodingCatalog {
    const val OPUS_MIN_KBPS = 6
    const val OPUS_MAX_KBPS = 510

    // Per Android Developers Guide for native xHE-AAC encoder (c2.android.xheaac.encoder, AOT 42):
    // Supports 12–400 kbps, 44.1 / 48 kHz, and Mono (1.0) / Stereo (2.0) channels.
    const val ANDROID_XHE_MIN_KBPS = 12
    const val ANDROID_XHE_MAX_KBPS = 400

    val xheAacPresets = listOf(
        ExhalePreset("a", 36, "36k", "Ultra-low bitrate speech & podcasts (eSBR)", usesEsbr = true),
        ExhalePreset("b", 48, "48k", "Mobile streaming & mixed speech/music (eSBR)", usesEsbr = true),
        ExhalePreset("c", 60, "60k", "Balanced xHE-AAC streaming quality (eSBR)", usesEsbr = true),
        ExhalePreset("d", 72, "72k", "High-efficiency music streaming (eSBR)", usesEsbr = true),
        ExhalePreset("e", 84, "84k", "Near-transparent xHE-AAC music (eSBR)", usesEsbr = true),
        ExhalePreset("f", 96, "96k", "Broadcast & adaptive streaming high tier (eSBR)", usesEsbr = true),
        ExhalePreset("g", 108, "108k", "Maximum eSBR fidelity tier", usesEsbr = true)
    )

    val androidXheAacPresets = listOf(
        ExhalePreset("ax16", 16, "16k", "Ultra-low bitrate voice & messaging (Android xHE-AAC)", usesEsbr = true),
        ExhalePreset("ax24", 24, "24k", "Compact speech, podcasts & mobile radio (Android xHE-AAC)", usesEsbr = true),
        ExhalePreset("ax48", 48, "48k", "Efficient mobile speech & music streaming (Android xHE-AAC)", usesEsbr = true),
        ExhalePreset("ax64", 64, "64k", "Balanced stereo streaming (Android Developers recommended)", usesEsbr = true),
        ExhalePreset("ax96", 96, "96k", "High-efficiency stereo music streaming (Android xHE-AAC)", usesEsbr = true),
        ExhalePreset("ax128", 128, "128k", "Broadcast & near-transparent stereo music (Android xHE-AAC)", usesEsbr = true),
        ExhalePreset("ax256", 256, "256k", "High-headroom mastering & complex transients (Android xHE-AAC)", usesEsbr = true),
        ExhalePreset("ax400", 400, "400k", "Maximum Android MediaCodec xHE-AAC bitrate (400 kbps)", usesEsbr = true)
    )

    val usacPresets = listOf(
        ExhalePreset("0", 48, "48k", "Compact USAC core (32 kHz internal bandwidth)"),
        ExhalePreset("1", 64, "64k", "Efficient full-bandwidth USAC core"),
        ExhalePreset("2", 80, "80k", "Standard USAC music & speech encoding"),
        ExhalePreset("3", 96, "96k", "High-quality USAC general purpose"),
        ExhalePreset("4", 112, "112k", "Transparent USAC stereo music"),
        ExhalePreset("5", 128, "128k", "Reference stereo USAC mastering tier"),
        ExhalePreset("6", 144, "144k", "High-headroom USAC distribution"),
        ExhalePreset("7", 160, "160k", "Studio archival USAC encoding"),
        ExhalePreset("8", 176, "176k", "Ultra-high fidelity USAC profile"),
        ExhalePreset("9", 192, "192k", "Maximum USAC core bitrate")
    )

    val opusPresets = listOf(
        ExhalePreset("o24", 24, "24k", "Voice, podcasts & ultra-low-bitrate streaming (SILK/Hybrid)"),
        ExhalePreset("o32", 32, "32k", "Compact stereo voice & mobile radio"),
        ExhalePreset("o48", 48, "48k", "Efficient fullband music & speech streaming"),
        ExhalePreset("o64", 64, "64k", "Balanced Opus 1.6.1 music streaming tier"),
        ExhalePreset("o96", 96, "96k", "High-fidelity streaming (YouTube / Web default tier)"),
        ExhalePreset("o128", 128, "128k", "Perceptually transparent stereo music (CELT fullband)"),
        ExhalePreset("o192", 192, "192k", "High-headroom archival & complex transient music"),
        ExhalePreset("o256", 256, "256k", "Studio-reference Opus mastering tier")
    )

    fun isAndroidNativeXheAac(settings: EncodingSettings): Boolean =
        settings.format == TargetFormat.XHE_AAC && settings.xheAacEngine == XheAacEngine.ANDROID_MEDIACODEC

    fun presetsFor(settings: EncodingSettings): List<ExhalePreset> = when {
        isAndroidNativeXheAac(settings) -> androidXheAacPresets
        settings.format == TargetFormat.XHE_AAC -> xheAacPresets
        settings.format == TargetFormat.USAC -> usacPresets
        else -> opusPresets
    }

    fun presetsFor(format: TargetFormat, xheAacEngine: XheAacEngine = XheAacEngine.EXHALE): List<ExhalePreset> =
        when {
            format == TargetFormat.XHE_AAC && xheAacEngine == XheAacEngine.ANDROID_MEDIACODEC -> androidXheAacPresets
            format == TargetFormat.XHE_AAC -> xheAacPresets
            format == TargetFormat.USAC -> usacPresets
            else -> opusPresets
        }

    fun defaultPresetCodeFor(format: TargetFormat, xheAacEngine: XheAacEngine = XheAacEngine.EXHALE): String =
        when {
            format == TargetFormat.XHE_AAC && xheAacEngine == XheAacEngine.ANDROID_MEDIACODEC -> "ax64"
            format == TargetFormat.XHE_AAC -> "c"
            format == TargetFormat.USAC -> "5"
            else -> "o96"
        }

    fun containersFor(format: TargetFormat): List<ContainerFormat> =
        if (format == TargetFormat.OPUS) {
            listOf(ContainerFormat.OPUS, ContainerFormat.OGG)
        } else {
            listOf(ContainerFormat.M4A, ContainerFormat.MP4)
        }

    fun defaultContainerFor(format: TargetFormat): ContainerFormat =
        if (format == TargetFormat.OPUS) ContainerFormat.OPUS else ContainerFormat.M4A

    fun sampleRatesFor(settings: EncodingSettings): List<SampleRateOption> = when {
        settings.format == TargetFormat.OPUS ->
            listOf(SampleRateOption.AUTO, SampleRateOption.HZ_48000, SampleRateOption.HZ_24000)

        isAndroidNativeXheAac(settings) ->
            listOf(SampleRateOption.AUTO, SampleRateOption.HZ_48000, SampleRateOption.HZ_44100)

        else ->
            SampleRateOption.entries
    }

    fun channelsFor(settings: EncodingSettings): List<ChannelOption> =
        if (isAndroidNativeXheAac(settings)) {
            // Android MediaCodec xHE-AAC encoder supports Mono (1ch) and Stereo (2ch) only
            listOf(ChannelOption.AUTO, ChannelOption.MONO, ChannelOption.STEREO)
        } else {
            ChannelOption.entries
        }

    fun presetForCode(
        format: TargetFormat,
        code: String,
        xheAacEngine: XheAacEngine = XheAacEngine.EXHALE
    ): ExhalePreset {
        val list = presetsFor(format, xheAacEngine)
        return list.firstOrNull { it.code == code } ?: list[minOf(2, list.lastIndex)]
    }

    fun presetForCode(settings: EncodingSettings): ExhalePreset =
        presetForCode(settings.format, settings.presetCode, settings.xheAacEngine)

    fun effectiveBitrateKbps(
        stereoKbps: Int,
        channels: Int,
        format: TargetFormat = TargetFormat.XHE_AAC,
        xheAacEngine: XheAacEngine = XheAacEngine.EXHALE
    ): Int {
        if (format == TargetFormat.XHE_AAC && xheAacEngine == XheAacEngine.ANDROID_MEDIACODEC) {
            val factor = if (channels <= 1) 0.5 else 1.0
            return (stereoKbps * factor).roundToInt().coerceIn(ANDROID_XHE_MIN_KBPS, ANDROID_XHE_MAX_KBPS)
        }
        val factor = when (channels) {
            1 -> 0.5
            6 -> 2.5
            else -> 1.0
        }
        val scaled = (stereoKbps * factor).roundToInt()
        return if (format == TargetFormat.OPUS) {
            scaled.coerceIn(OPUS_MIN_KBPS, OPUS_MAX_KBPS)
        } else {
            scaled
        }
    }

    fun supportsCustomBitrate(settings: EncodingSettings): Boolean =
        settings.format == TargetFormat.OPUS || isAndroidNativeXheAac(settings)

    fun resolveTargetBitrateKbps(settings: EncodingSettings, channels: Int): Int {
        if (settings.format == TargetFormat.OPUS && settings.customBitrateKbps != null) {
            return settings.customBitrateKbps.coerceIn(OPUS_MIN_KBPS, OPUS_MAX_KBPS)
        }
        if (isAndroidNativeXheAac(settings) && settings.customBitrateKbps != null) {
            return settings.customBitrateKbps.coerceIn(ANDROID_XHE_MIN_KBPS, ANDROID_XHE_MAX_KBPS)
        }
        val preset = presetForCode(settings)
        return effectiveBitrateKbps(preset.stereoKbps, channels, settings.format, settings.xheAacEngine)
    }

    fun nearestPresetForBitrate(
        format: TargetFormat,
        targetKbps: Int,
        channels: Int,
        xheAacEngine: XheAacEngine = XheAacEngine.EXHALE
    ): ExhalePreset {
        val list = presetsFor(format, xheAacEngine)
        return list.minByOrNull { preset ->
            abs(effectiveBitrateKbps(preset.stereoKbps, channels, format, xheAacEngine) - targetKbps)
        } ?: list.first()
    }

    fun explainBitrate(settings: EncodingSettings, channels: Int): String {
        if (settings.format == TargetFormat.OPUS && settings.customBitrateKbps != null) {
            val kbps = settings.customBitrateKbps.coerceIn(OPUS_MIN_KBPS, OPUS_MAX_KBPS)
            val perStereo = when (channels) {
                1 -> kbps * 2
                6 -> (kbps / 2.5).roundToInt()
                else -> kbps
            }
            return when {
                perStereo < 24 -> "Custom $kbps kbps VBR · Ultra-low-bitrate speech & voice notes (SILK mode)"
                perStereo < 40 -> "Custom $kbps kbps VBR · Compact voice, podcasts & low-bandwidth radio (SILK/Hybrid)"
                perStereo < 64 -> "Custom $kbps kbps VBR · Efficient fullband speech & mobile music streaming"
                perStereo < 96 -> "Custom $kbps kbps VBR · Balanced Opus 1.6.1 music streaming tier"
                perStereo < 128 -> "Custom $kbps kbps VBR · High-fidelity streaming (YouTube / Web quality tier)"
                perStereo < 192 -> "Custom $kbps kbps VBR · Perceptually transparent music (CELT fullband)"
                perStereo < 256 -> "Custom $kbps kbps VBR · High-headroom archival & complex transient music"
                else -> "Custom $kbps kbps VBR · Studio-reference mastering & surround headroom"
            }
        }
        if (isAndroidNativeXheAac(settings) && settings.customBitrateKbps != null) {
            val kbps = settings.customBitrateKbps.coerceIn(ANDROID_XHE_MIN_KBPS, ANDROID_XHE_MAX_KBPS)
            val perStereo = if (channels <= 1) kbps * 2 else kbps
            return when {
                perStereo < 24 -> "Android MediaCodec $kbps kbps · Ultra-low-bitrate voice & messaging (xHE-AAC)"
                perStereo < 48 -> "Android MediaCodec $kbps kbps · Compact speech, podcasts & radio (xHE-AAC)"
                perStereo < 80 -> "Android MediaCodec $kbps kbps · Balanced stereo streaming (Android xHE-AAC)"
                perStereo < 128 -> "Android MediaCodec $kbps kbps · High-efficiency music & broadcast (xHE-AAC)"
                perStereo < 256 -> "Android MediaCodec $kbps kbps · Transparent stereo music (Android xHE-AAC)"
                else -> "Android MediaCodec $kbps kbps · High-headroom mastering tier (up to 400 kbps)"
            }
        }
        val preset = presetForCode(settings)
        return preset.profileNote
    }

    fun snapSampleRate(
        sourceHz: Int,
        option: SampleRateOption,
        format: TargetFormat = TargetFormat.XHE_AAC,
        xheAacEngine: XheAacEngine = XheAacEngine.EXHALE
    ): Int {
        if (format == TargetFormat.OPUS) {
            return when (option) {
                SampleRateOption.HZ_24000 -> 24000
                SampleRateOption.HZ_48000 -> 48000
                SampleRateOption.AUTO -> if (sourceHz in 1..24000) 24000 else 48000
                else -> 48000
            }
        }
        if (format == TargetFormat.XHE_AAC && xheAacEngine == XheAacEngine.ANDROID_MEDIACODEC) {
            return when (option) {
                SampleRateOption.HZ_44100 -> 44100
                SampleRateOption.HZ_48000 -> 48000
                SampleRateOption.AUTO -> if (sourceHz == 44100 || sourceHz == 88200 || sourceHz == 22050) 44100 else 48000
                else -> 48000
            }
        }
        option.hz?.let { return it }
        val valid = listOf(24000, 32000, 44100, 48000)
        return valid.minByOrNull { abs(it - sourceHz) } ?: 48000
    }

    fun resolveChannels(
        sourceChannels: Int,
        option: ChannelOption,
        format: TargetFormat = TargetFormat.XHE_AAC,
        xheAacEngine: XheAacEngine = XheAacEngine.EXHALE
    ): Int {
        if (format == TargetFormat.XHE_AAC && xheAacEngine == XheAacEngine.ANDROID_MEDIACODEC) {
            return when (option) {
                ChannelOption.MONO -> 1
                ChannelOption.STEREO -> 2
                ChannelOption.SURROUND_5_1 -> 2
                ChannelOption.AUTO -> if (sourceChannels <= 1) 1 else 2
            }
        }
        option.count?.let { return it }
        return when {
            sourceChannels <= 1 -> 1
            // Preserve 5ch (5.0 FLAC / 5.0 Dolby), 5.1, 6.1, and 7.1 surround as 5.1 (6ch)
            sourceChannels >= 5 -> 6
            else -> 2
        }
    }

    fun parseExhaleLog(raw: String): ExhaleStats {
        val clean = raw.replace(Regex("\\u001B\\[[0-9;]*m"), "")
        val avgRegex = Regex(
            "actual average(?:\\s+incl\\.\\s+SBR\\s+data)?\\s+([0-9]+(?:\\.[0-9]+)?)\\s*(?:kbit/s|kbps)",
            RegexOption.IGNORE_CASE
        )
        val lufsRegex = Regex("(-?[0-9]+(?:\\.[0-9]+)?)\\s*LUFS", RegexOption.IGNORE_CASE)
        val peakRegex = Regex("(-?[0-9]+(?:\\.[0-9]+)?)\\s*dBFS", RegexOption.IGNORE_CASE)

        return ExhaleStats(
            averageBitrateKbps = avgRegex.find(clean)?.groupValues?.getOrNull(1)?.toDoubleOrNull(),
            integratedLoudnessLufs = lufsRegex.find(clean)?.groupValues?.getOrNull(1)?.toDoubleOrNull(),
            samplePeakDbfs = peakRegex.find(clean)?.groupValues?.getOrNull(1)?.toDoubleOrNull(),
            rawLog = clean.trim()
        )
    }

    fun buildOutputName(originalName: String, format: TargetFormat, container: ContainerFormat): String {
        val base = originalName.substringBeforeLast('.').ifBlank { "sonus_track" }
            .replace(Regex("[^a-zA-Z0-9._ -]"), "_")
            .trim()
        val tag = when (format) {
            TargetFormat.XHE_AAC -> "xheaac"
            TargetFormat.USAC -> "usac"
            TargetFormat.OPUS -> "opus"
            TargetFormat.EXTRACT -> "extracted"
        }
        return "${base}_${tag}.${container.extension}"
    }
}
