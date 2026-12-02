package ua.knyhochyt.reader.data.repository

import android.content.Context
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import ua.knyhochyt.reader.data.local.BookEntity
import ua.knyhochyt.reader.data.parser.BookMetadataExtractor
import java.io.File
import java.net.URLDecoder
import java.text.DateFormat
import java.util.Date
import java.util.Locale

data class BookFileInfo(
    val fileName: String,
    val formatLabel: String,
    val fileSizeFormatted: String,
    val directoryPath: String,
    val lastModifiedFormatted: String,
)

/**
 * Resolves human-readable file metadata (filename, format, size, readable directory path,
 * last modified date) for both `file://` and SAF `content://` book URIs.
 */
object BookFileInfoResolver {

    fun resolve(
        context: Context,
        book: BookEntity,
        locale: Locale,
        internalStorageLabel: String,
    ): BookFileInfo {
        val uri = book.uriString.toUri()
        val isEnglish = locale.language.equals("en", ignoreCase = true)
        val internalDirPath = File(context.filesDir, "books").absolutePath

        var fileName: String? = null
        var fileSizeBytes: Long = -1L
        var lastModifiedMs: Long = 0L

        if (uri.scheme == "file" && !uri.path.isNullOrBlank()) {
            val file = File(uri.path!!)
            fileName = file.name.takeIf { it.isNotBlank() }
            if (file.exists()) {
                fileSizeBytes = file.length()
                lastModifiedMs = file.lastModified()
            }
        } else {
            fileName = BookMetadataExtractor.resolveDisplayName(context, uri)
            try {
                context.contentResolver.query(
                    uri,
                    arrayOf(
                        OpenableColumns.DISPLAY_NAME,
                        OpenableColumns.SIZE,
                        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
                    ),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                            val queriedName = cursor.getString(nameIdx)
                            if (!queriedName.isNullOrBlank()) fileName = queriedName
                        }
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            fileSizeBytes = cursor.getLong(sizeIdx)
                        }
                        val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                        if (modIdx >= 0 && !cursor.isNull(modIdx)) {
                            lastModifiedMs = cursor.getLong(modIdx)
                        }
                    }
                }
            } catch (_: Exception) {
                // Fallback to DocumentFile below
            }

            if (fileSizeBytes <= 0L || lastModifiedMs <= 0L) {
                try {
                    val doc = DocumentFile.fromSingleUri(context, uri)
                    if (doc != null) {
                        if (fileName.isNullOrBlank()) fileName = doc.name
                        if (fileSizeBytes <= 0L) fileSizeBytes = doc.length()
                        if (lastModifiedMs <= 0L) lastModifiedMs = doc.lastModified()
                    }
                } catch (_: Exception) {
                    // Best-effort metadata resolution
                }
            }
        }

        val resolvedName = fileName?.takeIf { it.isNotBlank() }
            ?: "${book.title}.${book.format.name.lowercase(Locale.ROOT)}"

        val directoryPath = formatReadableDirectory(
            uriString = book.uriString,
            internalBooksDirPath = internalDirPath,
            internalStorageLabel = internalStorageLabel,
        )

        val formattedSize = if (fileSizeBytes > 0L) {
            formatFileSize(fileSizeBytes, locale, isEnglish)
        } else {
            "—"
        }

        val formattedDate = if (lastModifiedMs > 0L) {
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
                .format(Date(lastModifiedMs))
        } else {
            "—"
        }

        return BookFileInfo(
            fileName = resolvedName,
            formatLabel = book.format.name,
            fileSizeFormatted = formattedSize,
            directoryPath = directoryPath,
            lastModifiedFormatted = formattedDate,
        )
    }

    fun formatFileSize(bytes: Long, locale: Locale, isEnglish: Boolean): String {
        if (bytes <= 0L) return "—"
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        return when {
            mb >= 1.0 -> {
                val unit = if (isEnglish) "MB" else "МБ"
                "${String.format(locale, "%.1f", mb)} $unit"
            }

            kb >= 1.0 -> {
                val unit = if (isEnglish) "KB" else "КБ"
                "${String.format(locale, "%.0f", kb)} $unit"
            }

            else -> {
                val unit = if (isEnglish) "B" else "Б"
                "$bytes $unit"
            }
        }
    }

    fun formatReadableDirectory(
        uriString: String,
        internalBooksDirPath: String?,
        internalStorageLabel: String,
    ): String {
        val decoded = decodePercentSafe(uriString)

        if (decoded.startsWith("file://", ignoreCase = true)) {
            val rawPath = decoded.removePrefix("file://").replace('\\', '/')
            if (!internalBooksDirPath.isNullOrBlank()) {
                val normInternal = internalBooksDirPath.replace('\\', '/').trimEnd('/')
                if (rawPath.startsWith(normInternal, ignoreCase = true)) {
                    return internalStorageLabel
                }
            }
            val parent = rawPath.substringBeforeLast('/', missingDelimiterValue = "")
            val stripped = stripStoragePrefix(parent)
            return formatSegments(stripped, rootFallbackLabel = "/")
        }

        if (decoded.startsWith("content://", ignoreCase = true)) {
            val docPart = decoded.substringAfter("/document/", missingDelimiterValue = "")
                .ifEmpty { decoded.substringAfter("/tree/", missingDelimiterValue = "") }
            val afterColon = docPart.substringAfter(':', missingDelimiterValue = "")
            if (afterColon.isNotBlank()) {
                val parent = afterColon.replace('\\', '/')
                    .trim('/')
                    .substringBeforeLast('/', missingDelimiterValue = "")
                return formatSegments(stripStoragePrefix(parent), rootFallbackLabel = "/")
            }
            return internalStorageLabel
        }

        val parent = decoded.substringBeforeLast('/', missingDelimiterValue = "")
        return formatSegments(stripStoragePrefix(parent), rootFallbackLabel = "/")
    }

    /**
     * Formats a folder path or SAF tree URI into clean relative directory segments joined by `" / "`
     * without `/storage/emulated/0/`, `sdcard/`, or SAF volume prefixes
     * (e.g., `"Download / Books / Фантастика"`).
     */
    fun formatRelativeFolderPath(
        rawPathOrUri: String,
        rootFallbackLabel: String = "/",
    ): String {
        val segments = extractRelativeFolderSegments(rawPathOrUri)
        return if (segments.isEmpty()) rootFallbackLabel else segments.joinToString(PATH_SEPARATOR)
    }

    /**
     * Formats at most the last [maxSegments] relative path segments joined by `" / "`
     * for compact subtitles (e.g., `"Download / Books"`).
     */
    fun formatShortFolderPath(
        rawPathOrUri: String,
        maxSegments: Int = 2,
        rootFallbackLabel: String = "/",
    ): String {
        val segments = extractRelativeFolderSegments(rawPathOrUri)
        if (segments.isEmpty()) return rootFallbackLabel
        val safeMax = maxSegments.coerceAtLeast(1)
        return segments.takeLast(safeMax).joinToString(PATH_SEPARATOR)
    }

    private fun extractRelativeFolderSegments(rawPathOrUri: String): List<String> {
        val decoded = decodePercentSafe(rawPathOrUri).trim()
        if (decoded.isEmpty()) return emptyList()

        val rawRelative = when {
            decoded.startsWith("content://", ignoreCase = true) -> {
                val treePart = decoded.substringAfter("/tree/", missingDelimiterValue = decoded)
                    .substringBefore("/document/")
                treePart.substringAfter(':', missingDelimiterValue = "")
            }

            decoded.startsWith("file://", ignoreCase = true) -> {
                decoded.removePrefix("file://")
            }

            else -> decoded
        }

        // Normalize legacy " › " breadcrumbs and backslashes to "/" before stripping storage prefixes
        val normalized = rawRelative
            .replace('\\', '/')
            .replace("›", "/")
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString("/")

        val stripped = stripStoragePrefix(normalized)
        if (stripped.isBlank()) return emptyList()
        return stripped.split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    private fun formatSegments(relativePath: String, rootFallbackLabel: String): String {
        val segments = relativePath.replace('\\', '/')
            .split('/')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        return if (segments.isEmpty()) rootFallbackLabel else segments.joinToString(PATH_SEPARATOR)
    }

    private fun decodePercentSafe(value: String): String = try {
        URLDecoder.decode(value.replace("+", "%2B"), "UTF-8")
    } catch (_: Exception) {
        value
    }

    private fun stripStoragePrefix(path: String): String {
        val cleaned = path.replace('\\', '/').trim('/')
        val prefixes = listOf(
            "storage/emulated/0/",
            "storage/emulated/0",
            "sdcard/",
            "sdcard",
        )
        for (prefix in prefixes) {
            if (cleaned.startsWith(prefix, ignoreCase = true)) {
                return cleaned.substring(prefix.length).trim('/')
            }
        }
        return cleaned
    }

    private const val PATH_SEPARATOR = " / "
}
