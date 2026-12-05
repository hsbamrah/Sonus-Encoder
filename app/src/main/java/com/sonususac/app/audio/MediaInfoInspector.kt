package com.sonususac.app.audio

import android.content.Context
import android.net.Uri
import net.mediaarea.mediainfo.lib.MediaInfoUtil
import java.io.File

data class MediaInfoSection(
    val title: String,
    val fields: List<Pair<String, String>>
)

data class MediaInfoReport(
    val title: String,
    val sourceKind: String,
    val libraryVersion: String,
    val rawText: String,
    val sections: List<MediaInfoSection>
)

/**
 * Wrapper over official MediaArea MediaInfoLib (mediainfo-android 1.0.2 / MediaInfoLib v25.09)
 * for inspecting both Android content URIs (input audio/video) and encoded output files.
 */
object MediaInfoInspector {

    fun getLibraryVersion(): String {
        return try {
            val raw = MediaInfoUtil.getVersion().trim()
            if (raw.isNotEmpty()) {
                if (raw.startsWith("MediaInfoLib", ignoreCase = true)) raw else "MediaInfoLib v$raw"
            } else {
                "MediaInfoLib v25.09"
            }
        } catch (_: Throwable) {
            "MediaInfoLib v25.09"
        }
    }

    fun inspectUri(
        context: Context,
        uri: Uri,
        displayName: String,
        sizeBytes: Long = -1L
    ): MediaInfoReport {
        val version = getLibraryVersion()
        var text = ""

        // Primary path: zero-copy file descriptor (fast random access for MP4/MKV/FLAC/Dolby)
        val pfd = try {
            context.contentResolver.openFileDescriptor(uri, "r")
        } catch (_: Exception) {
            null
        }
        if (pfd != null) {
            try {
                val fd = pfd.detachFd()
                text = MediaInfoUtil.getMediaInfo(fd, displayName, "Text").trim()
            } catch (_: Throwable) {
                text = ""
            }
        }

        // Fallback path for non-seekable / virtual document providers
        if (text.isBlank()) {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                text = MediaInfoUtil.getMediaInfo(
                    inputStream = stream,
                    totalSize = if (sizeBytes > 0L) sizeBytes else -1L,
                    filename = displayName,
                    format = "Text"
                ).trim()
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
        if (!file.exists()) {
            throw IllegalStateException("Encoded file is no longer available on disk.")
        }
        val version = getLibraryVersion()
        val text = MediaInfoUtil.getMediaInfo(file.absolutePath, "Text").trim()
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
