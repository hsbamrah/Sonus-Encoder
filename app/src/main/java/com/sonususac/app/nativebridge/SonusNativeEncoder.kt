package com.sonususac.app.nativebridge

fun interface NativeProgressListener {
    fun onProgress(percent: Int)
}

data class NativeEncodeResult(
    val exitCode: Int,
    val log: String
)

object SonusNativeEncoder {
    init {
        System.loadLibrary("sonus_exhale")
    }

    external fun nativeRequestCancel()

    external fun nativeEncodeWav(
        presetCode: String,
        noiseFilling: Boolean,
        indepFramePeriod: Int,
        inputWavPath: String,
        outputMp4Path: String,
        progressListener: NativeProgressListener?
    ): NativeEncodeResult

    external fun nativeEncodeOpusWav(
        bitrateKbps: Int,
        inputWavPath: String,
        outputOpusPath: String,
        rateMode: Int,
        application: Int,
        signalHint: Int,
        complexity: Int,
        frameDurationTenthsMs: Int,
        maxBandwidth: Int,
        dtxEnabled: Boolean,
        title: String,
        artist: String,
        album: String,
        year: String,
        genre: String,
        coverArtBytes: ByteArray?,
        progressListener: NativeProgressListener?
    ): NativeEncodeResult

    external fun nativeEncodeMp3Wav(
        bitrateKbps: Int,
        inputWavPath: String,
        outputMp3Path: String,
        rateMode: Int,
        vbrQuality: Int,
        stereoMode: Int,
        algorithmQuality: Int,
        lowpassHz: Int,
        title: String,
        artist: String,
        album: String,
        year: String,
        genre: String,
        coverArtBytes: ByteArray?,
        progressListener: NativeProgressListener?
    ): NativeEncodeResult

    external fun nativeGetVersion(): String

    external fun nativeGetOpusVersion(): String

    external fun nativeGetLameVersion(): String

    external fun nativeGetMediaInfoVersion(): String

    external fun nativeInspectMediaInfoFile(
        filePath: String,
        displayName: String
    ): String

    external fun nativeInspectMediaInfoFd(
        fd: Int,
        displayName: String
    ): String

    external fun nativeInspectMediaInfoBytes(
        data: ByteArray,
        displayName: String
    ): String
}
