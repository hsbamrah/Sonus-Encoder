package com.sonususac.app.audio

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Handles:
 * 1. Multi-track audio stream discovery for video containers (MP4, MKV, MOV, WebM, TS)
 * 2. Reading existing metadata tags & embedded cover art from source audio/video URIs
 * 3. Writing/preserving metadata tags (Title, Artist, Album, Year, Genre, Cover Art) into .m4a/.mp4 & .flac outputs
 */
object AudioMetadataHelper {

    fun probeAudioTracks(context: Context, uri: Uri): List<AudioTrackInfo> {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            val result = mutableListOf<AudioTrackInfo>()
            var order = 0
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith("audio/", ignoreCase = true)) continue
                val lang = if (fmt.containsKey(MediaFormat.KEY_LANGUAGE)) {
                    fmt.getString(MediaFormat.KEY_LANGUAGE).orEmpty()
                } else {
                    ""
                }
                val ch = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                } else {
                    2
                }
                val sr = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE).coerceAtLeast(8000)
                } else {
                    48000
                }
                result.add(
                    AudioTrackInfo(
                        streamOrder = order++,
                        extractorTrackIndex = i,
                        mimeType = mime,
                        codecLabel = shortCodecLabel(mime),
                        language = lang.ifBlank { "Track $order" },
                        channels = ch,
                        sampleRateHz = sr
                    )
                )
            }
            result
        } catch (_: Throwable) {
            emptyList()
        } finally {
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    fun hasVideoTrack(context: Context, uri: Uri): Boolean {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("video/", ignoreCase = true)) return true
            }
            false
        } catch (_: Throwable) {
            false
        } finally {
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    fun readTagsAndArt(context: Context, uri: Uri): Pair<AudioMetadataTags, ByteArray?> {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty().trim()
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty().trim()
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty().trim()
            val year = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR).orEmpty().trim()
            val genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE).orEmpty().trim()
            val art = try {
                retriever.embeddedPicture
            } catch (_: Throwable) {
                null
            }
            AudioMetadataTags(
                title = title,
                artist = artist,
                album = album,
                year = year,
                genre = genre,
                hasCoverArt = art != null && art.isNotEmpty()
            ) to art
        } catch (_: Throwable) {
            AudioMetadataTags() to null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    /**
     * Injects metadata tags into an output file when supported (.m4a/.mp4 or .flac).
     * Never throws or corrupts the encoded audio stream if a container layout is unexpected.
     */
    fun applyMetadataIfSupported(
        outputFile: File,
        tags: AudioMetadataTags,
        coverArtBytes: ByteArray?
    ) {
        if (!tags.hasAnyTag && (coverArtBytes == null || coverArtBytes.isEmpty())) return
        val ext = outputFile.extension.lowercase()
        try {
            when (ext) {
                "m4a", "mp4" -> appendMp4UdtaAtom(outputFile, tags, coverArtBytes)
                "flac" -> injectFlacVorbisComment(outputFile, tags)
            }
        } catch (_: Throwable) {
            // Keep original encoded output untouched if tag patching fails
        }
    }

    private fun shortCodecLabel(mime: String): String = when (mime.lowercase()) {
        "audio/eac3-joc" -> "Dolby Atmos E-AC-3"
        "audio/eac3" -> "Dolby E-AC-3"
        "audio/ac3" -> "Dolby AC-3"
        "audio/ac4" -> "Dolby AC-4"
        "audio/true-hd" -> "Dolby TrueHD"
        "audio/vnd.dts" -> "DTS"
        "audio/vnd.dts.hd" -> "DTS-HD"
        "audio/vnd.dts.uhd" -> "DTS:X"
        "audio/mp4a-latm" -> "AAC"
        "audio/opus" -> "Opus"
        "audio/flac" -> "FLAC"
        "audio/alac" -> "ALAC"
        "audio/mpeg" -> "MP3"
        "audio/vorbis" -> "Vorbis"
        else -> mime.substringAfter('/').uppercase()
    }

    private fun mp4Box(type: String, payload: ByteArray): ByteArray {
        val bb = ByteBuffer.allocate(8 + payload.size).order(ByteOrder.BIG_ENDIAN)
        bb.putInt(8 + payload.size)
        bb.put(type.toByteArray(Charsets.ISO_8859_1), 0, 4)
        bb.put(payload)
        return bb.array()
    }

    private fun mp4IlstTextAtom(fourcc: String, value: String): ByteArray {
        val utf8 = value.toByteArray(Charsets.UTF_8)
        val dataPayload = ByteBuffer.allocate(8 + utf8.size).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(1) // UTF-8 text type
            putInt(0) // locale
            put(utf8)
        }.array()
        return mp4Box(fourcc, mp4Box("data", dataPayload))
    }

    /**
     * Inserts a clean `udta/meta/hdlr+ilst` atom at the end of `moov` inside an ISO BMFF .m4a/.mp4 file,
     * adjusting `stco` chunk offsets when `moov` precedes `mdat`.
     */
    private fun appendMp4UdtaAtom(file: File, tags: AudioMetadataTags, coverArt: ByteArray?) {
        if (file.length() > 80L * 1024L * 1024L) return // safety guard for huge files
        val all = file.readBytes()
        if (all.size < 32) return

        // Find top-level moov & mdat offsets
        var pos = 0
        var moovStart = -1
        var moovSize = -1
        var mdatStart = -1
        while (pos + 8 <= all.size) {
            val size = ByteBuffer.wrap(all, pos, 4).order(ByteOrder.BIG_ENDIAN).int
            if (size < 8 || pos + size > all.size) break
            val tag = String(all, pos + 4, 4, Charsets.ISO_8859_1)
            if (tag == "moov") {
                moovStart = pos
                moovSize = size
            } else if (tag == "mdat") {
                mdatStart = pos
            }
            pos += size
        }
        if (moovStart < 0 || moovSize <= 8) return

        val items = ByteArrayOutputStream()
        if (tags.title.isNotBlank()) items.write(mp4IlstTextAtom("\u00A9nam", tags.title))
        if (tags.artist.isNotBlank()) items.write(mp4IlstTextAtom("\u00A9ART", tags.artist))
        if (tags.album.isNotBlank()) items.write(mp4IlstTextAtom("\u00A9alb", tags.album))
        if (tags.year.isNotBlank()) items.write(mp4IlstTextAtom("\u00A9day", tags.year))
        if (tags.genre.isNotBlank()) items.write(mp4IlstTextAtom("\u00A9gen", tags.genre))
        items.write(mp4IlstTextAtom("\u00A9too", "Sonus Encoder"))
        if (coverArt != null && coverArt.isNotEmpty() && coverArt.size < 2 * 1024 * 1024) {
            val isPng = coverArt.size >= 4 && coverArt[0] == 0x89.toByte() && coverArt[1] == 0x50.toByte()
            val artData = ByteBuffer.allocate(8 + coverArt.size).order(ByteOrder.BIG_ENDIAN).apply {
                putInt(if (isPng) 14 else 13) // 13=JPEG, 14=PNG
                putInt(0)
                put(coverArt)
            }.array()
            items.write(mp4Box("covr", mp4Box("data", artData)))
        }
        val ilstBytes = items.toByteArray()
        if (ilstBytes.isEmpty()) return

        val hdlrPayload = ByteBuffer.allocate(25).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(0); putInt(0)
            put("mdir".toByteArray(Charsets.US_ASCII))
            put("appl".toByteArray(Charsets.US_ASCII))
            putInt(0); putInt(0); put(0)
        }.array()
        val metaPayload = ByteArrayOutputStream().apply {
            write(ByteArray(4)) // FullBox version/flags
            write(mp4Box("hdlr", hdlrPayload))
            write(mp4Box("ilst", ilstBytes))
        }.toByteArray()
        val udtaBox = mp4Box("udta", mp4Box("meta", metaPayload))

        val delta = udtaBox.size
        val moovEnd = moovStart + moovSize
        val moovBeforeMdat = mdatStart >= 0 && moovStart < mdatStart

        // Copy file with udta appended right before moovEnd, update moov size, and shift stco offsets if needed
        val out = ByteArray(all.size + delta)
        System.arraycopy(all, 0, out, 0, moovEnd)
        System.arraycopy(udtaBox, 0, out, moovEnd, delta)
        System.arraycopy(all, moovEnd, out, moovEnd + delta, all.size - moovEnd)

        ByteBuffer.wrap(out, moovStart, 4).order(ByteOrder.BIG_ENDIAN).putInt(moovSize + delta)
        if (moovBeforeMdat) {
            shiftStcoOffsets(out, moovStart + 8, moovEnd, delta)
        }

        val tmp = File(file.parentFile, "tag_${file.name}")
        FileOutputStream(tmp).use { it.write(out) }
        if (file.exists()) file.delete()
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }

    private fun shiftStcoOffsets(buf: ByteArray, start: Int, end: Int, delta: Int) {
        var p = start
        while (p + 8 <= end) {
            val sz = ByteBuffer.wrap(buf, p, 4).order(ByteOrder.BIG_ENDIAN).int
            if (sz < 8 || p + sz > end) break
            val tag = String(buf, p + 4, 4, Charsets.ISO_8859_1)
            when (tag) {
                "trak", "mdia", "minf", "stbl" -> shiftStcoOffsets(buf, p + 8, p + sz, delta)
                "stco" -> {
                    if (sz >= 16) {
                        val count = ByteBuffer.wrap(buf, p + 12, 4).order(ByteOrder.BIG_ENDIAN).int
                        val bb = ByteBuffer.wrap(buf).order(ByteOrder.BIG_ENDIAN)
                        for (i in 0 until count) {
                            val offPos = p + 16 + i * 4
                            if (offPos + 4 <= p + sz) {
                                val oldOff = bb.getInt(offPos)
                                bb.putInt(offPos, oldOff + delta)
                            }
                        }
                    }
                }
            }
            p += sz
        }
    }

    private fun injectFlacVorbisComment(file: File, tags: AudioMetadataTags) {
        if (file.length() < 42L) return
        val comments = mutableListOf<String>()
        if (tags.title.isNotBlank()) comments.add("TITLE=${tags.title}")
        if (tags.artist.isNotBlank()) comments.add("ARTIST=${tags.artist}")
        if (tags.album.isNotBlank()) comments.add("ALBUM=${tags.album}")
        if (tags.year.isNotBlank()) comments.add("DATE=${tags.year}")
        if (tags.genre.isNotBlank()) comments.add("GENRE=${tags.genre}")
        if (comments.isEmpty()) return

        val vcBody = ByteArrayOutputStream().apply {
            val vendor = "Sonus Encoder".toByteArray(Charsets.UTF_8)
            write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(vendor.size).array())
            write(vendor)
            write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(comments.size).array())
            for (c in comments) {
                val cb = c.toByteArray(Charsets.UTF_8)
                write(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(cb.size).array())
                write(cb)
            }
        }.toByteArray()

        val tmp = File(file.parentFile, "tag_${file.name}")
        FileInputStream(file).use { fis ->
            val head = ByteArray(42)
            if (fis.read(head) < 42) return
            if (String(head, 0, 4, Charsets.US_ASCII) != "fLaC") return
            val streamInfoWasLast = (head[4].toInt() and 0x80) != 0
            // Clear LAST flag on STREAMINFO
            head[4] = (head[4].toInt() and 0x7F).toByte()

            val vcHeader = ByteArray(4)
            vcHeader[0] = ((if (streamInfoWasLast) 0x80 else 0x00) or 0x04).toByte() // VORBIS_COMMENT = 4
            vcHeader[1] = ((vcBody.size ushr 16) and 0xFF).toByte()
            vcHeader[2] = ((vcBody.size ushr 8) and 0xFF).toByte()
            vcHeader[3] = (vcBody.size and 0xFF).toByte()

            FileOutputStream(tmp).use { fos ->
                fos.write(head)
                fos.write(vcHeader)
                fos.write(vcBody)
                val buf = ByteArray(131072)
                while (true) {
                    val n = fis.read(buf)
                    if (n <= 0) break
                    fos.write(buf, 0, n)
                }
                fos.flush()
            }
        }
        if (file.exists()) file.delete()
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }
}
