package ua.knyhochyt.reader.data.parser

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import ua.knyhochyt.reader.data.local.BookFormat
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

object BookMetadataExtractor {

    fun detectFormat(fileName: String?, mimeType: String?): BookFormat? {
        val lowerName = fileName?.lowercase().orEmpty()
        val lowerMime = mimeType?.lowercase().orEmpty()

        // Extension match always takes priority
        detectFormatByExtension(lowerName)?.let { return it }

        // Only fall back to MIME type if filename has no conflicting non-book extension
        if (lowerName.contains('.')) return null

        return when {
            lowerMime == "application/epub+zip" -> BookFormat.EPUB
            lowerMime.contains("fictionbook") ||
                lowerMime == "application/fb2" ||
                lowerMime == "application/fb2+xml" -> BookFormat.FB2

            lowerMime == "application/pdf" -> BookFormat.PDF
            lowerMime == "text/plain" -> BookFormat.TXT
            else -> null
        }
    }

    /**
     * Strict extension-only book check used by SAF directory auto-scanning so
     * non-book files (.apk, .json, .xml, hidden files, etc.) are always ignored.
     */
    fun detectFormatByExtension(fileName: String?): BookFormat? {
        val trimmed = fileName?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.startsWith(".")) return null
        val lower = trimmed.lowercase()
        return when {
            lower.endsWith(".epub") -> BookFormat.EPUB
            lower.endsWith(".fb2") || lower.endsWith(".fb2.zip") -> BookFormat.FB2
            lower.endsWith(".pdf") -> BookFormat.PDF
            lower.endsWith(".txt") -> BookFormat.TXT
            else -> null
        }
    }

    fun resolveDisplayName(context: Context, uri: Uri): String {
        if (uri.scheme == "file") {
            return File(uri.path ?: "").name.ifBlank { "book" }
        }
        try {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        } catch (_: Exception) {
            // Fall back to lastPathSegment
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { "book" } ?: "book"
    }

    fun extract(
        context: Context,
        uri: Uri,
        format: BookFormat,
        displayName: String,
    ): BookMetadata {
        return when (format) {
            BookFormat.PDF -> PdfMetadataParser.parse(context, uri, displayName)
            BookFormat.FB2 -> openStream(context, uri)?.use {
                Fb2MetadataParser.parse(it, displayName)
            } ?: BookMetadata(cleanTitleFromFilename(displayName), "Невідомий автор", format = format)

            BookFormat.EPUB -> {
                if (uri.scheme == "file" && uri.path != null) {
                    EpubMetadataParser.parse(File(uri.path!!), displayName)
                } else {
                    openStream(context, uri)?.use {
                        EpubMetadataParser.parse(it, displayName)
                    } ?: BookMetadata(cleanTitleFromFilename(displayName), "Невідомий автор", format = format)
                }
            }

            BookFormat.TXT -> openStream(context, uri)?.use {
                TxtMetadataParser.parse(it, displayName)
            } ?: BookMetadata(cleanTitleFromFilename(displayName), "Невідомий автор", format = format)
        }
    }

    fun extractPreview(context: Context, uri: Uri, format: BookFormat): ReaderPreviewContent? {
        return when (format) {
            BookFormat.FB2 -> openStream(context, uri)?.use { Fb2MetadataParser.extractPreview(it) }
            BookFormat.EPUB -> openStream(context, uri)?.use { EpubMetadataParser.extractPreview(it) }
            BookFormat.TXT -> openStream(context, uri)?.use { TxtMetadataParser.extractPreview(it) }
            BookFormat.PDF -> null
        }
    }

    fun openStream(context: Context, uri: Uri): InputStream? {
        return try {
            if (uri.scheme == "file") {
                FileInputStream(File(uri.path ?: return null))
            } else {
                context.contentResolver.openInputStream(uri)
            }
        } catch (_: Exception) {
            null
        }
    }
}
