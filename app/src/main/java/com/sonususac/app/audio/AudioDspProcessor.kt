package com.sonususac.app.audio

import java.io.File
import java.io.RandomAccessFile
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Lightweight audio preview helper for deterministic envelope generation.
 */
object AudioDspProcessor {

    fun generateWaveformPreview(file: File, barCount: Int = 40): List<Float> {
        val len = file.length()
        if (len <= 64L) return defaultWaveform(file.name, barCount)
        return try {
            val peaks = FloatArray(barCount)
            val probeSize = 512
            val buf = ByteArray(probeSize)
            RandomAccessFile(file, "r").use { raf ->
                val step = max(1L, (len - probeSize) / barCount)
                var maxPeak = 0.001f
                for (i in 0 until barCount) {
                    val pos = min(len - probeSize, i * step).coerceAtLeast(0L)
                    raf.seek(pos)
                    val n = raf.read(buf, 0, probeSize)
                    if (n > 2) {
                        var sum = 0.0
                        var j = 0
                        while (j + 1 < n) {
                            val s = ((buf[j + 1].toInt() shl 8) or (buf[j].toInt() and 0xFF)).toShort()
                            sum += abs(s.toInt()) / 32768.0
                            j += 2
                        }
                        val avg = (sum / (n / 2)).toFloat()
                        peaks[i] = avg
                        if (avg > maxPeak) maxPeak = avg
                    }
                }
                peaks.map { v -> (0.18f + (v / maxPeak) * 0.82f).coerceIn(0.16f, 1.0f) }
            }
        } catch (_: Exception) {
            defaultWaveform(file.name, barCount)
        }
    }

    fun defaultWaveform(seedText: String, barCount: Int = 40): List<Float> {
        var h = seedText.hashCode().toLong() and 0xFFFFFFFFL
        if (h == 0L) h = 2654435761L
        return List(barCount) { idx ->
            h = (h * 1664525L + 1013904223L) and 0xFFFFFFFFL
            val r = ((h ushr 16) and 0xFF).toFloat() / 255f
            val contour = 0.55f + 0.35f * kotlin.math.sin(idx * 0.32).toFloat()
            (0.22f + r * 0.52f * contour + 0.16f).coerceIn(0.18f, 1.0f)
        }
    }
}
