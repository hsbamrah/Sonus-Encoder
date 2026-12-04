package com.sonususac.app.audio

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Binary container inspector verifying both ISO BMFF (M4A / MP4) Audio Object Type 42
 * (mp4a.40.42 — USAC / xHE-AAC) and RFC 7845 Ogg Opus (OpusHead + OpusTags libopus 1.6.1).
 */
object Mp4AtomInspector {

    fun inspect(file: File): Mp4InspectionSummary {
        val bytes = file.readBytes()
        if (bytes.size >= 4 && String(bytes, 0, 4, Charsets.ISO_8859_1) == "OggS") {
            return inspectOggOpus(bytes)
        }
        return inspectMp4(bytes)
    }

    private fun inspectOggOpus(bytes: ByteArray): Mp4InspectionSummary {
        val pages = mutableListOf<String>()
        var opusVersion = 0
        var preSkip: Int? = null
        var vendor: String? = null
        var cursor = 0

        while (cursor + 27 <= bytes.size) {
            if (String(bytes, cursor, 4, Charsets.ISO_8859_1) != "OggS") break
            val segCount = bytes[cursor + 26].toInt() and 0xFF
            val headerEnd = cursor + 27 + segCount
            if (headerEnd > bytes.size) break

            var bodySize = 0
            for (i in 0 until segCount) {
                bodySize += bytes[cursor + 27 + i].toInt() and 0xFF
            }
            val pageEnd = headerEnd + bodySize
            if (pageEnd > bytes.size) break

            if (bodySize >= 19 && String(bytes, headerEnd, 8, Charsets.ISO_8859_1) == "OpusHead") {
                pages.add("OpusHead")
                opusVersion = bytes[headerEnd + 8].toInt() and 0xFF
                preSkip = ByteBuffer.wrap(bytes, headerEnd + 10, 2)
                    .order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
            } else if (bodySize >= 12 && String(bytes, headerEnd, 8, Charsets.ISO_8859_1) == "OpusTags") {
                pages.add("OpusTags")
                val vendorLen = ByteBuffer.wrap(bytes, headerEnd + 8, 4)
                    .order(ByteOrder.LITTLE_ENDIAN).int
                if (vendorLen > 0 && headerEnd + 12 + vendorLen <= pageEnd) {
                    vendor = String(bytes, headerEnd + 12, vendorLen, Charsets.UTF_8)
                }
            } else if (pages.size < 16) {
                pages.add("OggData")
            }

            cursor = pageEnd
        }

        return Mp4InspectionSummary(
            majorBrand = "OggS",
            codecString = "opus",
            audioObjectType = null,
            isUsacVerified = false,
            isOpusVerified = opusVersion == 1,
            opusVendor = vendor,
            opusPreSkip = preSkip,
            atoms = pages
        )
    }

    private fun inspectMp4(bytes: ByteArray): Mp4InspectionSummary {
        val atoms = mutableListOf<String>()
        var majorBrand = "unknown"
        var audioObjectType: Int? = null

        fun readU32(offset: Int): Long {
            if (offset + 4 > bytes.size) return 0L
            return ByteBuffer.wrap(bytes, offset, 4).order(ByteOrder.BIG_ENDIAN).int.toLong() and 0xFFFFFFFFL
        }

        fun readType(offset: Int): String {
            if (offset + 4 > bytes.size) return ""
            return String(bytes, offset, 4, Charsets.ISO_8859_1)
        }

        fun parseEsds(start: Int, end: Int): Int? {
            var p = start + 4
            while (p + 2 < end) {
                val tag = bytes[p].toInt() and 0xFF
                p++
                var len = 0
                var count = 0
                while (p < end && count < 4) {
                    val b = bytes[p].toInt() and 0xFF
                    p++
                    count++
                    len = (len shl 7) or (b and 0x7F)
                    if ((b and 0x80) == 0) break
                }

                when (tag) {
                    0x03 -> {
                        if (p + 3 > end) return null
                        val flags = bytes[p + 2].toInt() and 0xFF
                        p += 3
                        if ((flags and 0x80) != 0) p += 2
                        if ((flags and 0x40) != 0 && p < end) {
                            val urlLen = bytes[p].toInt() and 0xFF
                            p += 1 + urlLen
                        }
                        if ((flags and 0x20) != 0) p += 2
                    }

                    0x04 -> {
                        if (p + 13 > end) return null
                        p += 13
                    }

                    0x05 -> {
                        if (p >= end) return null
                        val firstByte = bytes[p].toInt() and 0xFF
                        val aot5 = (firstByte ushr 3) and 0x1F
                        return if (aot5 == 31 && p + 1 < end) {
                            val secondByte = bytes[p + 1].toInt() and 0xFF
                            val ext = ((firstByte and 0x07) shl 3) or ((secondByte ushr 5) and 0x07)
                            32 + ext
                        } else {
                            aot5
                        }
                    }

                    else -> {
                        p += len
                    }
                }
            }
            return null
        }

        fun walk(start: Int, end: Int, depth: Int) {
            var pos = start
            while (pos + 8 <= end) {
                val rawSize = readU32(pos)
                val type = readType(pos + 4)
                val boxSize = when {
                    rawSize == 0L -> (end - pos).toLong()
                    rawSize == 1L && pos + 16 <= end -> {
                        val hi = readU32(pos + 8)
                        val lo = readU32(pos + 12)
                        (hi shl 32) or lo
                    }
                    else -> rawSize
                }
                if (boxSize < 8L || pos + boxSize > end) break

                val headerSize = if (rawSize == 1L) 16 else 8
                val bodyStart = pos + headerSize
                val boxEnd = (pos + boxSize).toInt()

                if (depth == 0) {
                    atoms.add(type)
                }

                when (type) {
                    "ftyp" -> {
                        if (bodyStart + 4 <= boxEnd) {
                            majorBrand = readType(bodyStart).trim()
                        }
                    }

                    "moov", "trak", "mdia", "minf", "stbl" -> {
                        walk(bodyStart, boxEnd, depth + 1)
                    }

                    "stsd" -> {
                        if (bodyStart + 8 < boxEnd) {
                            walk(bodyStart + 8, boxEnd, depth + 1)
                        }
                    }

                    "mp4a" -> {
                        if (bodyStart + 28 < boxEnd) {
                            walk(bodyStart + 28, boxEnd, depth + 1)
                        }
                    }

                    "esds" -> {
                        audioObjectType = parseEsds(bodyStart, boxEnd)
                    }
                }

                pos = boxEnd
            }
        }

        walk(0, bytes.size, 0)

        val codecString = when (audioObjectType) {
            42 -> "mp4a.40.42"
            null -> "mp4a"
            else -> "mp4a.40.$audioObjectType"
        }

        return Mp4InspectionSummary(
            majorBrand = majorBrand,
            codecString = codecString,
            audioObjectType = audioObjectType,
            isUsacVerified = audioObjectType == 42,
            isOpusVerified = false,
            atoms = atoms
        )
    }
}
