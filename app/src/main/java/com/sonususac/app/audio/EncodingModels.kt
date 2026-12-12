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
    HE_AAC_V2(
        label = "HE-AAC v2",
        shortLabel = "HE-AAC v2",
        standard = "ISO/IEC 14496-3 HE-AAC v2 (SBR+PS)",
        description = "High-Efficiency AAC with SBR & Parametric Stereo for ultra-compact streaming (16–96 kbps stereo, up to 256 kbps 5.1)."
    ),
    OPUS(
        label = "Opus 1.6.1",
        shortLabel = "Opus",
        standard = "RFC 6716 / 7845 libopus 1.6.1",
        description = "Open royalty-free hybrid SILK + CELT codec (libopus 1.6.1 VBR, complexity 10, 6–510 kbps)."
    ),
    MP3(
        label = "MP3 (LAME 4.0)",
        shortLabel = "MP3",
        standard = "ISO/IEC 11172-3 MPEG Layer III",
        description = "Universal CBR MP3 via LAME 4.0 (32–320 kbps) with ID3v2 tags for older devices, car stereos, and legacy players."
    ),
    FLAC(
        label = "FLAC (Lossless)",
        shortLabel = "FLAC",
        standard = "RFC 9639 Lossless Audio",
        description = "Bit-exact lossless audio compression (.flac) ideal for converting Dolby TrueHD, DTS-HD MA, or WAV masters."
    );

    val isLossless: Boolean
        get() = this == FLAC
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

enum class ContainerFormat(
    val extension: String,
    val mimeType: String,
    val supportsMetadata: Boolean,
    val supportsCoverArt: Boolean = false
) {
    M4A("m4a", "audio/mp4", supportsMetadata = true, supportsCoverArt = true),
    MP4("mp4", "audio/mp4", supportsMetadata = true, supportsCoverArt = true),
    OPUS("opus", "audio/ogg", supportsMetadata = true, supportsCoverArt = true),
    OGG("ogg", "audio/ogg", supportsMetadata = true, supportsCoverArt = true),
    MP3("mp3", "audio/mpeg", supportsMetadata = true, supportsCoverArt = true),
    FLAC("flac", "audio/flac", supportsMetadata = true, supportsCoverArt = false)
}

enum class OpusRateMode(val label: String, val nativeCode: Int) {
    VBR("VBR", 0),
    CVBR("CVBR", 1),
    CBR("CBR", 2)
}

enum class OpusApplication(val label: String, val nativeCode: Int) {
    AUDIO("Audio", 0),
    VOIP("VoIP", 1),
    LOW_DELAY("Low-Delay", 2)
}

enum class OpusSignalHint(val label: String, val nativeCode: Int) {
    AUTO("Auto", 0),
    MUSIC("Music", 1),
    VOICE("Voice", 2)
}

enum class OpusFrameDuration(val label: String, val tenthsMs: Int) {
    MS_2_5("2.5 ms", 25),
    MS_5("5 ms", 50),
    MS_10("10 ms", 100),
    MS_20("20 ms", 200),
    MS_40("40 ms", 400),
    MS_60("60 ms", 600)
}

enum class OpusBandwidth(val label: String, val shortLabel: String, val nativeCode: Int) {
    AUTO("Auto", "Auto", 0),
    FULLBAND("Fullband (20 kHz)", "20 kHz", 1),
    SUPERWIDE("Superwide (12 kHz)", "12 kHz", 2),
    WIDEBAND("Wideband (8 kHz)", "8 kHz", 3),
    MEDIUM("Medium (6 kHz)", "6 kHz", 4),
    NARROW("Narrow (4 kHz)", "4 kHz", 5)
}

enum class Mp3RateMode(val label: String, val nativeCode: Int) {
    CBR("CBR", 0),
    VBR("VBR (V0–V9)", 1),
    ABR("ABR", 2)
}

enum class Mp3StereoMode(val label: String, val nativeCode: Int) {
    JOINT_STEREO("Joint Stereo", 0),
    TRUE_STEREO("True Stereo", 1),
    FORCED_MS("Forced M/S", 2)
}

enum class Mp3LowpassOption(val label: String, val hz: Int) {
    AUTO("Auto", 0),
    HZ_19500("19.5 kHz", 19500),
    HZ_18000("18 kHz", 18000),
    HZ_16000("16 kHz", 16000)
}

enum class ExhaleIndepPeriod(val label: String, val periodValue: Int) {
    AUTO("Auto", 0),
    P_10("10", 10),
    P_25("25", 25),
    P_45("45", 45)
}

enum class MediaCodecBitrateMode(val label: String, val nativeCode: Int) {
    AUTO("Auto", 0),
    VBR("VBR", 1),
    CBR("CBR", 2),
    CQ("CQ", 3)
}

enum class HeAacProfileOption(val label: String, val nativeCode: Int) {
    AUTO("Auto", 0),
    HE_V2("HE-AAC v2", 1),
    HE_V1("HE-AAC v1", 2),
    AAC_LC("AAC-LC", 3)
}

@Immutable
data class AdvancedCodecOptions(
    // Opus (libopus 1.6.1)
    val opusRateMode: OpusRateMode = OpusRateMode.VBR,
    val opusApplication: OpusApplication = OpusApplication.AUDIO,
    val opusSignalHint: OpusSignalHint = OpusSignalHint.AUTO,
    val opusComplexity: Int = 10,
    val opusFrameDuration: OpusFrameDuration = OpusFrameDuration.MS_20,
    val opusMaxBandwidth: OpusBandwidth = OpusBandwidth.AUTO,
    val opusDtxEnabled: Boolean = false,
    // MP3 (LAME 4.0)
    val mp3RateMode: Mp3RateMode = Mp3RateMode.CBR,
    val mp3VbrQuality: Int = 2,
    val mp3StereoMode: Mp3StereoMode = Mp3StereoMode.JOINT_STEREO,
    val mp3AlgorithmQuality: Int = 2,
    val mp3Lowpass: Mp3LowpassOption = Mp3LowpassOption.AUTO,
    // exhale 1.2.2 (xHE-AAC / USAC)
    val exhaleNoiseFilling: Boolean = true,
    val exhaleIndepPeriod: ExhaleIndepPeriod = ExhaleIndepPeriod.AUTO,
    // Android Native xHE-AAC (MediaCodec)
    val androidXheBitrateMode: MediaCodecBitrateMode = MediaCodecBitrateMode.AUTO,
    val androidXhePreserveLoudness: Boolean = false,
    // HE-AAC v2 (MediaCodec)
    val heAacProfile: HeAacProfileOption = HeAacProfileOption.AUTO,
    val heAacCbrMode: Boolean = false,
    // FLAC (Lossless)
    val flacCompressionLevel: Int = 5
) {
    fun summaryFor(format: TargetFormat, xheAacEngine: XheAacEngine): String = when {
        format == TargetFormat.OPUS -> {
            val frame = if (opusApplication == OpusApplication.LOW_DELAY && opusFrameDuration.tenthsMs > 200) {
                "20 ms"
            } else {
                opusFrameDuration.label
            }
            val dtxPart = if (opusDtxEnabled) " · DTX" else ""
            "${opusRateMode.label} · C$opusComplexity · $frame · ${opusApplication.label}$dtxPart"
        }
        format == TargetFormat.MP3 -> {
            val mode = when (mp3RateMode) {
                Mp3RateMode.CBR -> "CBR"
                Mp3RateMode.VBR -> "VBR V$mp3VbrQuality"
                Mp3RateMode.ABR -> "ABR"
            }
            "$mode · ${mp3StereoMode.label} · Q$mp3AlgorithmQuality · ${mp3Lowpass.label}"
        }
        format == TargetFormat.XHE_AAC && xheAacEngine == XheAacEngine.ANDROID_MEDIACODEC -> {
            val loud = if (androidXhePreserveLoudness) "Keep ludt" else "Original Vol"
            "Mode ${androidXheBitrateMode.label} · $loud"
        }
        format == TargetFormat.XHE_AAC || format == TargetFormat.USAC -> {
            val nf = if (exhaleNoiseFilling) "Noise Fill On" else "Noise Fill Off"
            val per = if (exhaleIndepPeriod == ExhaleIndepPeriod.AUTO) "Auto Sync" else "Sync ${exhaleIndepPeriod.label}"
            "$nf · $per"
        }
        format == TargetFormat.HE_AAC_V2 -> {
            val rate = if (heAacCbrMode) "CBR" else "Auto/VBR"
            "${heAacProfile.label} · $rate"
        }
        format == TargetFormat.FLAC -> "Compression Level $flacCompressionLevel (0–8)"
        else -> "Default"
    }

    fun isDefaultFor(format: TargetFormat, xheAacEngine: XheAacEngine): Boolean {
        val d = AdvancedCodecOptions()
        return when {
            format == TargetFormat.OPUS ->
                opusRateMode == d.opusRateMode &&
                    opusApplication == d.opusApplication &&
                    opusSignalHint == d.opusSignalHint &&
                    opusComplexity == d.opusComplexity &&
                    opusFrameDuration == d.opusFrameDuration &&
                    opusMaxBandwidth == d.opusMaxBandwidth &&
                    opusDtxEnabled == d.opusDtxEnabled
            format == TargetFormat.MP3 ->
                mp3RateMode == d.mp3RateMode &&
                    mp3VbrQuality == d.mp3VbrQuality &&
                    mp3StereoMode == d.mp3StereoMode &&
                    mp3AlgorithmQuality == d.mp3AlgorithmQuality &&
                    mp3Lowpass == d.mp3Lowpass
            format == TargetFormat.XHE_AAC && xheAacEngine == XheAacEngine.ANDROID_MEDIACODEC ->
                androidXheBitrateMode == d.androidXheBitrateMode &&
                    androidXhePreserveLoudness == d.androidXhePreserveLoudness
            format == TargetFormat.XHE_AAC || format == TargetFormat.USAC ->
                exhaleNoiseFilling == d.exhaleNoiseFilling &&
                    exhaleIndepPeriod == d.exhaleIndepPeriod
            format == TargetFormat.HE_AAC_V2 ->
                heAacProfile == d.heAacProfile &&
                    heAacCbrMode == d.heAacCbrMode
            format == TargetFormat.FLAC ->
                flacCompressionLevel == d.flacCompressionLevel
            else -> true
        }
    }

    fun resetFor(format: TargetFormat, xheAacEngine: XheAacEngine): AdvancedCodecOptions {
        val d = AdvancedCodecOptions()
        return when {
            format == TargetFormat.OPUS -> copy(
                opusRateMode = d.opusRateMode,
                opusApplication = d.opusApplication,
                opusSignalHint = d.opusSignalHint,
                opusComplexity = d.opusComplexity,
                opusFrameDuration = d.opusFrameDuration,
                opusMaxBandwidth = d.opusMaxBandwidth,
                opusDtxEnabled = d.opusDtxEnabled
            )
            format == TargetFormat.MP3 -> copy(
                mp3RateMode = d.mp3RateMode,
                mp3VbrQuality = d.mp3VbrQuality,
                mp3StereoMode = d.mp3StereoMode,
                mp3AlgorithmQuality = d.mp3AlgorithmQuality,
                mp3Lowpass = d.mp3Lowpass
            )
            format == TargetFormat.XHE_AAC && xheAacEngine == XheAacEngine.ANDROID_MEDIACODEC -> copy(
                androidXheBitrateMode = d.androidXheBitrateMode,
                androidXhePreserveLoudness = d.androidXhePreserveLoudness
            )
            format == TargetFormat.XHE_AAC || format == TargetFormat.USAC -> copy(
                exhaleNoiseFilling = d.exhaleNoiseFilling,
                exhaleIndepPeriod = d.exhaleIndepPeriod
            )
            format == TargetFormat.HE_AAC_V2 -> copy(
                heAacProfile = d.heAacProfile,
                heAacCbrMode = d.heAacCbrMode
            )
            format == TargetFormat.FLAC -> copy(
                flacCompressionLevel = d.flacCompressionLevel
            )
            else -> this
        }
    }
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
    val encodePercent: Int,
    val verifyPercent: Int = 0
)

@Immutable
data class AudioTrackInfo(
    val streamOrder: Int,
    val extractorTrackIndex: Int,
    val mimeType: String,
    val codecLabel: String,
    val language: String,
    val channels: Int,
    val sampleRateHz: Int,
    val title: String? = null
) {
    val displayLabel: String
        get() {
            val ch = when (channels) {
                1 -> "1.0"
                2 -> "2.0"
                5 -> "5.0"
                6 -> "5.1"
                8 -> "7.1"
                else -> "${channels}ch"
            }
            val lang = if (language.isBlank() || language == "und") "Track ${streamOrder + 1}" else language.uppercase()
            val extra = if (!title.isNullOrBlank()) " · $title" else ""
            return "$lang · $codecLabel ($ch)$extra"
        }
}

@Immutable
data class AudioMetadataTags(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val year: String = "",
    val genre: String = "",
    val hasCoverArt: Boolean = false
) {
    val hasAnyTag: Boolean
        get() = title.isNotBlank() || artist.isNotBlank() || album.isNotBlank() ||
            year.isNotBlank() || genre.isNotBlank() || hasCoverArt
}

@Immutable
data class ItemProcessingOptions(
    val selectedAudioStreamOrder: Int = 0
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
    val container: ContainerFormat = ContainerFormat.M4A,
    val preserveMetadata: Boolean = true,
    val advanced: AdvancedCodecOptions = AdvancedCodecOptions()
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

    const val ANDROID_XHE_MIN_KBPS = 12
    const val ANDROID_XHE_MAX_KBPS = 400

    const val HE_AAC_V2_MIN_KBPS = 16
    const val HE_AAC_V2_MAX_KBPS = 256

    const val MP3_MIN_KBPS = 32
    const val MP3_MAX_KBPS = 320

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

    val heAacV2Presets = listOf(
        ExhalePreset("he24", 24, "24k", "Ultra-compact Parametric Stereo + SBR (HE-AAC v2)", usesEsbr = true),
        ExhalePreset("he32", 32, "32k", "Low-bandwidth radio & podcast streaming (HE-AAC v2)", usesEsbr = true),
        ExhalePreset("he48", 48, "48k", "Sweet-spot HE-AAC v2 (SBR + Parametric Stereo)", usesEsbr = true),
        ExhalePreset("he64", 64, "64k", "High-efficiency mobile music streaming (HE-AAC v2)", usesEsbr = true),
        ExhalePreset("he80", 80, "80k", "Broadcast-grade HE-AAC v1 SBR stereo", usesEsbr = true),
        ExhalePreset("he96", 96, "96k", "Near-transparent HE-AAC SBR tier", usesEsbr = true)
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

    val mp3Presets = listOf(
        ExhalePreset("mp64", 64, "64k", "Compact voice & audiobooks (LAME MP3 CBR)"),
        ExhalePreset("mp96", 96, "96k", "Space-saving mobile music for legacy players (MP3)"),
        ExhalePreset("mp128", 128, "128k", "Classic universal MP3 compatibility (LAME 128k CBR)"),
        ExhalePreset("mp160", 160, "160k", "Balanced portable & car stereo MP3"),
        ExhalePreset("mp192", 192, "192k", "High-quality stereo MP3 (LAME 192k CBR)"),
        ExhalePreset("mp256", 256, "256k", "Near-transparent high-bitrate MP3"),
        ExhalePreset("mp320", 320, "320k", "Maximum MP3 specification fidelity (320 kbps CBR)")
    )

    fun isAndroidNativeXheAac(settings: EncodingSettings): Boolean =
        settings.format == TargetFormat.XHE_AAC && settings.xheAacEngine == XheAacEngine.ANDROID_MEDIACODEC

    fun presetsFor(settings: EncodingSettings): List<ExhalePreset> =
        presetsFor(settings.format, settings.xheAacEngine)

    fun presetsFor(format: TargetFormat, xheAacEngine: XheAacEngine = XheAacEngine.EXHALE): List<ExhalePreset> =
        when {
            format == TargetFormat.XHE_AAC && xheAacEngine == XheAacEngine.ANDROID_MEDIACODEC -> androidXheAacPresets
            format == TargetFormat.XHE_AAC -> xheAacPresets
            format == TargetFormat.USAC -> usacPresets
            format == TargetFormat.HE_AAC_V2 -> heAacV2Presets
            format == TargetFormat.MP3 -> mp3Presets
            else -> opusPresets
        }

    fun defaultPresetCodeFor(format: TargetFormat, xheAacEngine: XheAacEngine = XheAacEngine.EXHALE): String =
        when {
            format == TargetFormat.XHE_AAC && xheAacEngine == XheAacEngine.ANDROID_MEDIACODEC -> "ax64"
            format == TargetFormat.XHE_AAC -> "c"
            format == TargetFormat.USAC -> "5"
            format == TargetFormat.HE_AAC_V2 -> "he48"
            format == TargetFormat.MP3 -> "mp192"
            format == TargetFormat.FLAC -> "lossless"
            else -> "o96"
        }

    fun containersFor(format: TargetFormat): List<ContainerFormat> = when (format) {
        TargetFormat.OPUS -> listOf(ContainerFormat.OPUS, ContainerFormat.OGG)
        TargetFormat.MP3 -> listOf(ContainerFormat.MP3)
        TargetFormat.FLAC -> listOf(ContainerFormat.FLAC)
        else -> listOf(ContainerFormat.M4A, ContainerFormat.MP4)
    }

    fun defaultContainerFor(format: TargetFormat): ContainerFormat = when (format) {
        TargetFormat.OPUS -> ContainerFormat.OPUS
        TargetFormat.MP3 -> ContainerFormat.MP3
        TargetFormat.FLAC -> ContainerFormat.FLAC
        else -> ContainerFormat.M4A
    }

    fun sampleRatesFor(settings: EncodingSettings): List<SampleRateOption> = when (settings.format) {
        TargetFormat.OPUS ->
            listOf(SampleRateOption.AUTO, SampleRateOption.HZ_48000, SampleRateOption.HZ_24000)

        TargetFormat.XHE_AAC, TargetFormat.USAC, TargetFormat.HE_AAC_V2 ->
            listOf(SampleRateOption.AUTO, SampleRateOption.HZ_48000, SampleRateOption.HZ_44100)

        else ->
            SampleRateOption.entries
    }

    fun channelsFor(settings: EncodingSettings): List<ChannelOption> =
        if (settings.format == TargetFormat.XHE_AAC || settings.format == TargetFormat.MP3) {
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

    fun bitrateRangeFor(
        format: TargetFormat,
        channels: Int,
        xheAacEngine: XheAacEngine = XheAacEngine.EXHALE,
        heAacProfile: HeAacProfileOption = HeAacProfileOption.AUTO
    ): IntRange = when {
        format == TargetFormat.FLAC -> 0..0
        format == TargetFormat.XHE_AAC && xheAacEngine == XheAacEngine.ANDROID_MEDIACODEC ->
            if (channels <= 1) 12..200 else 16..ANDROID_XHE_MAX_KBPS
        format == TargetFormat.XHE_AAC ->
            if (channels <= 1) 18..54 else 36..108
        format == TargetFormat.USAC -> when {
            channels <= 1 -> 24..96
            channels >= 6 -> 120..480
            else -> 48..192
        }
        format == TargetFormat.HE_AAC_V2 -> if (heAacProfile == HeAacProfileOption.AAC_LC) {
            when {
                channels <= 1 -> 16..160
                channels >= 6 -> 96..320
                else -> 32..320
            }
        } else {
            when {
                channels <= 1 -> 16..64
                channels >= 6 -> 96..256
                else -> 24..96
            }
        }
        format == TargetFormat.MP3 ->
            if (channels <= 1) 32..160 else 64..MP3_MAX_KBPS
        format == TargetFormat.OPUS -> when {
            channels <= 1 -> OPUS_MIN_KBPS..256
            channels >= 6 -> 48..OPUS_MAX_KBPS
            else -> 12..OPUS_MAX_KBPS
        }
        else -> 16..512
    }

    fun effectiveBitrateKbps(
        stereoKbps: Int,
        channels: Int,
        format: TargetFormat = TargetFormat.XHE_AAC,
        xheAacEngine: XheAacEngine = XheAacEngine.EXHALE
    ): Int {
        if (format.isLossless) return 0
        if (format == TargetFormat.XHE_AAC && xheAacEngine == XheAacEngine.ANDROID_MEDIACODEC) {
            val factor = if (channels <= 1) 0.5 else 1.0
            val range = bitrateRangeFor(format, channels, xheAacEngine)
            return (stereoKbps * factor).roundToInt().coerceIn(range.first, range.last)
        }
        if (format == TargetFormat.MP3) {
            val factor = if (channels <= 1) 0.5 else 1.0
            val range = bitrateRangeFor(format, channels, xheAacEngine)
            return (stereoKbps * factor).roundToInt().coerceIn(range.first, range.last)
        }
        val factor = when (channels) {
            1 -> 0.5
            6 -> 2.5
            else -> 1.0
        }
        val scaled = (stereoKbps * factor).roundToInt()
        return when (format) {
            TargetFormat.OPUS, TargetFormat.HE_AAC_V2 -> {
                val range = bitrateRangeFor(format, channels, xheAacEngine)
                scaled.coerceIn(range.first, range.last)
            }
            else -> scaled
        }
    }

    fun supportsCustomBitrate(settings: EncodingSettings): Boolean =
        settings.format == TargetFormat.OPUS ||
            settings.format == TargetFormat.HE_AAC_V2 ||
            (settings.format == TargetFormat.MP3 && settings.advanced.mp3RateMode != Mp3RateMode.VBR) ||
            isAndroidNativeXheAac(settings)

    fun resolveTargetBitrateKbps(settings: EncodingSettings, channels: Int): Int {
        if (settings.format.isLossless) return 0
        val custom = settings.customBitrateKbps
        if (custom != null && supportsCustomBitrate(settings)) {
            val range = bitrateRangeFor(settings.format, channels, settings.xheAacEngine, settings.advanced.heAacProfile)
            return custom.coerceIn(range.first, range.last)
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
        if (settings.format == TargetFormat.FLAC) {
            return "Bit-exact lossless FLAC (Level ${settings.advanced.flacCompressionLevel}) · Zero perceptual loss, preserves full 16-bit PCM fidelity"
        }
        if (settings.format == TargetFormat.OPUS && settings.customBitrateKbps != null) {
            val range = bitrateRangeFor(TargetFormat.OPUS, channels)
            val kbps = settings.customBitrateKbps.coerceIn(range.first, range.last)
            val modeLbl = settings.advanced.opusRateMode.label
            val perStereo = when (channels) {
                1 -> kbps * 2
                6 -> (kbps / 2.5).roundToInt()
                else -> kbps
            }
            return when {
                perStereo < 24 -> "Custom $kbps kbps $modeLbl · Ultra-low-bitrate speech & voice notes (SILK mode)"
                perStereo < 40 -> "Custom $kbps kbps $modeLbl · Compact voice, podcasts & low-bandwidth radio (SILK/Hybrid)"
                perStereo < 64 -> "Custom $kbps kbps $modeLbl · Efficient fullband speech & mobile music streaming"
                perStereo < 96 -> "Custom $kbps kbps $modeLbl · Balanced Opus 1.6.1 music streaming tier"
                perStereo < 128 -> "Custom $kbps kbps $modeLbl · High-fidelity streaming (YouTube / Web quality tier)"
                perStereo < 192 -> "Custom $kbps kbps $modeLbl · Perceptually transparent music (CELT fullband)"
                perStereo < 256 -> "Custom $kbps kbps $modeLbl · High-headroom archival & complex transient music"
                else -> "Custom $kbps kbps $modeLbl · Studio-reference mastering & surround headroom"
            }
        }
        if (settings.format == TargetFormat.HE_AAC_V2) {
            val kbps = resolveTargetBitrateKbps(settings, channels)
            val profile = when (settings.advanced.heAacProfile) {
                HeAacProfileOption.HE_V2 -> "HE-AAC v2 (SBR + Parametric Stereo)"
                HeAacProfileOption.HE_V1 -> "HE-AAC v1 (SBR)"
                HeAacProfileOption.AAC_LC -> "AAC-LC (Full Bandwidth)"
                HeAacProfileOption.AUTO -> if (channels == 2 && kbps <= 64) "HE-AAC v2 (SBR + Parametric Stereo)" else "HE-AAC v1 (SBR)"
            }
            return "$profile $kbps kbps · High-efficiency MPEG-4 audio for wide device playback"
        }
        if (settings.format == TargetFormat.MP3) {
            val chNote = if (channels <= 1) "Mono" else settings.advanced.mp3StereoMode.label
            return when (settings.advanced.mp3RateMode) {
                Mp3RateMode.VBR -> "LAME 4.0 MP3 VBR V${settings.advanced.mp3VbrQuality} ($chNote) · Adaptive variable bitrate with Xing seek table"
                Mp3RateMode.ABR -> "LAME 4.0 MP3 ${resolveTargetBitrateKbps(settings, channels)} kbps ABR ($chNote) · Average bitrate targeting"
                Mp3RateMode.CBR -> "LAME 4.0 MP3 ${resolveTargetBitrateKbps(settings, channels)} kbps CBR ($chNote) · Universal car stereo & legacy compatibility"
            }
        }
        if (isAndroidNativeXheAac(settings) && settings.customBitrateKbps != null) {
            val range = bitrateRangeFor(TargetFormat.XHE_AAC, channels, XheAacEngine.ANDROID_MEDIACODEC)
            val kbps = settings.customBitrateKbps.coerceIn(range.first, range.last)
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
        return presetForCode(settings).profileNote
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
        if (format == TargetFormat.XHE_AAC || format == TargetFormat.USAC || format == TargetFormat.HE_AAC_V2) {
            return when (option) {
                SampleRateOption.HZ_44100 -> 44100
                SampleRateOption.HZ_48000 -> 48000
                SampleRateOption.AUTO -> if (sourceHz == 44100 || sourceHz == 88200 || sourceHz == 22050) 44100 else 48000
                else -> 48000
            }
        }
        option.hz?.let { return it }
        if (format == TargetFormat.FLAC) {
            return sourceHz.coerceIn(8000, 192000)
        }
        val valid = listOf(24000, 32000, 44100, 48000)
        return valid.minByOrNull { abs(it - sourceHz) } ?: 48000
    }

    fun resolveChannels(
        sourceChannels: Int,
        option: ChannelOption,
        format: TargetFormat = TargetFormat.XHE_AAC,
        @Suppress("UNUSED_PARAMETER") xheAacEngine: XheAacEngine = XheAacEngine.EXHALE
    ): Int {
        if (format == TargetFormat.XHE_AAC || format == TargetFormat.MP3) {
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
            TargetFormat.HE_AAC_V2 -> "heaacv2"
            TargetFormat.OPUS -> "opus"
            TargetFormat.MP3 -> "mp3"
            TargetFormat.FLAC -> "flac"
        }
        return "${base}_${tag}.${container.extension}"
    }
}
