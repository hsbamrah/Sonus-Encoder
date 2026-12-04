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

    external fun nativeGetVersion(): String

    external fun nativeGetOpusVersion(): String
}
