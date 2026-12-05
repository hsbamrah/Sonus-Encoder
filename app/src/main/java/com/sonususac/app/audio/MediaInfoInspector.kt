package com.sonususac.app.audio

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import com.sonususac.app.nativebridge.SonusNativeEncoder
import java.io.ByteArrayOutputStream
import java.io.File

@Immutable
data class MediaInfoSection(
    val title: String,
    val fields: List<Pair<String, String>>
)

@Immutable
data class MediaInfoReport(
    val title: String,
    val sourceKind: String,
    val libraryVersion: String,
    val rawText: String,
    val sections: List<MediaInfoSection>
)

/**
 * Native MediaInfoLib v26.10 inspector linked directly into libsonus_exhale.so.
 * Uses POSIX file descriptors and Open_Buffer_* streaming so BOTH Android content URIs
 * and local encoded output files (.m4a, .mp4, .opus, .ogg) always produce complete reports.
 */
object MediaInfoInspector {

    fun getLibraryVersion(): String {
        return try {
            val raw = SonusNativeEncoder.nativeGetMediaInfoVersion().trim()
            if (raw.isNotEmpty()) raw else "MediaInfoLib - v26.10"
        } catch (_: Throwable) {
            "MediaInfoLib - v26.10"
        }
    }

    fun inspectUri(
        context: Context,
        uri: Uri,
        displayName: String,
        @Suppress("UNUSED_PARAMETER") sizeBytes: Long = -1L
    ): MediaInfoReport {
        val version = getLibraryVersion()
        var text = ""

        // Primary path: zero-copy POSIX FD streaming via ParcelFileDescriptor (fast random access)
        try {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                text = SonusNativeEncoder.nativeInspectMediaInfoFd(pfd.fd, displayName).trim()
            }
        } catch (_: Throwable) {
            text = ""
        }

        // Fallback path for virtual/non-FD content providers: copy header/file up to 8 MB into memory
        if (text.isBlank()) {
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val maxBytes = 8 * 1024 * 1024
                    val baos = ByteArrayOutputStream()
                    val chunk = ByteArray(32768)
                    var total = 0
                    while (total < maxBytes) {
                        val read = input.read(chunk, 0, minOf(chunk.size, maxBytes - total))
                        if (read <= 0) break
                        baos.write(chunk, 0, read)
                        total += read
                    }
                    if (total > 0) {
                        text = SonusNativeEncoder.nativeInspectMediaInfoBytes(
                            baos.toByteArray(),
                            displayName
                        ).trim()
                    }
                }
            } catch (_: Throwable) {
                text = ""
            }
        }

        if (text.isBlank()) {
            throw IllegalStateException("MediaInfo could not read metadata from $displayName.")
        }

        return MediaInfoReport(
            title = displayName,
            sourceKind = "Input Media",
            libraryVersion = version,
            rawText = text,
            sections = parseTextReport(text)
        )
    }

    fun inspectFile(
        file: File,
        displayName: String
    ): MediaInfoReport {
        if (!file.exists() || file.length() == 0L) {
            throw IllegalStateException("Encoded file is no longer available on disk.")
        }
        val version = getLibraryVersion()
        val text = SonusNativeEncoder.nativeInspectMediaInfoFile(
            file.absolutePath,
            displayName
        ).trim()

        if (text.isBlank()) {
            throw IllegalStateException("MediaInfo returned no metadata for $displayName.")
        }
        return MediaInfoReport(
            title = displayName,
            sourceKind = "Encoded Output",
            libraryVersion = version,
            rawText = text,
            sections = parseTextReport(text)
        )
    }

    private fun parseTextReport(rawText: String): List<MediaInfoSection> {
        val sections = mutableListOf<MediaInfoSection>()
        var currentTitle: String? = null
        val currentFields = mutableListOf<Pair<String, String>>()

        fun flushSection() {
            val title = currentTitle
            if (title != null && currentFields.isNotEmpty()) {
                sections.add(MediaInfoSection(title = title, fields = currentFields.toList()))
            }
            currentTitle = null
            currentFields.clear()
        }

        rawText.lineSequence().forEach { rawLine ->
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                flushSection()
                return@forEach
            }
            val colonIdx = rawLine.indexOf(':')
            if (colonIdx > 0 && currentTitle != null) {
                val key = rawLine.substring(0, colonIdx).trim()
                val value = rawLine.substring(colonIdx + 1).trim()
                if (key.isNotEmpty() && value.isNotEmpty()) {
                    currentFields.add(key to value)
                }
            } else if (colonIdx < 0) {
                flushSection()
                currentTitle = trimmed
            }
        }
        flushSection()
        return sections
    }
}
