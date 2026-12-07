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

    external fun nativeEncodeWav(
        presetCode: String,
        inputWavPath: String,
        outputMp4Path: String,
        progressListener: NativeProgressListener? = null
    ): NativeEncodeResult

    external fun nativeEncodeOpusWav(
        bitrateKbps: Int,
        inputWavPath: String,
        outputOpusPath: String,
        progressListener: NativeProgressListener? = null
    ): NativeEncodeResult

    external fun nativeEncodeMp3Wav(
        bitrateKbps: Int,
        inputWavPath: String,
        outputMp3Path: String,
        title: String,
        artist: String,
        album: String,
        year: String,
        genre: String,
        progressListener: NativeProgressListener? = null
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
