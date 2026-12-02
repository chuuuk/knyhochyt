package ua.knyhochyt.reader.data.repository

import ua.knyhochyt.reader.data.local.BookFormat
import ua.knyhochyt.reader.data.parser.BookMetadataExtractor
import java.io.File
import java.net.URLDecoder

/**
 * Pure filesystem filter, ignore-list matcher, and recursive collector for Full Device Book Scan
 * ("Сканувати весь пристрій") and SAF folder refreshes.
 *
 * Smart filter rules:
 * - Skips the `Android/` directory (app data, obb, cache)
 * - Skips hidden directories and hidden files starting with `.`
 * - Accepts strictly supported book extensions (`.epub`, `.fb2`, `.fb2.zip`, `.txt`, `.pdf`)
 * - Skips small `.txt` files (< 10 KB) to avoid system logs, notes, and readme files
 * - Skips empty (0-byte) files
 * - Skips any file whose URI or path matches the user's persisted ignore list
 */
object DeviceBookScanner {

    const val MIN_TXT_FILE_SIZE_BYTES: Long = 10L * 1024L
    const val DEFAULT_MAX_DEPTH: Int = 8

    fun shouldSkipDirectory(dirName: String): Boolean {
        val trimmed = dirName.trim()
        if (trimmed.isEmpty()) return true
        if (trimmed.startsWith(".")) return true
        if (trimmed.equals("Android", ignoreCase = true)) return true
        return false
    }

    fun shouldAcceptBookFile(fileName: String, fileSizeBytes: Long): BookFormat? {
        val trimmed = fileName.trim()
        if (trimmed.isEmpty() || trimmed.startsWith(".")) return null
        if (fileSizeBytes <= 0L) return null

        val format = BookMetadataExtractor.detectFormatByExtension(trimmed) ?: return null
        if (format == BookFormat.TXT && fileSizeBytes < MIN_TXT_FILE_SIZE_BYTES) {
            return null
        }
        return format
    }

    /**
     * Checks whether a candidate book URI/path is present in [ignoredPaths], handling:
     * - Exact URI or filesystem path match
     * - Normalized `file://` URI vs raw filesystem path match
     * - Cross-scheme SAF (`content://.../primary%3ABooks%2Fbook.epub`) vs local `/storage/.../Books/book.epub`
     */
    fun isPathIgnored(
        uriString: String,
        filePath: String? = null,
        ignoredPaths: Set<String>,
    ): Boolean {
        if (ignoredPaths.isEmpty()) return false
        if (uriString in ignoredPaths) return true
        if (filePath != null && filePath in ignoredPaths) return true

        val candidateNormalizedPath = normalizeLocalPath(filePath ?: uriString)
        val candidateSafRel = extractPrimaryRelativePath(uriString)

        for (ignored in ignoredPaths) {
            val ignoredNormalizedPath = normalizeLocalPath(ignored)
            if (candidateNormalizedPath != null &&
                ignoredNormalizedPath != null &&
                candidateNormalizedPath.equals(ignoredNormalizedPath, ignoreCase = true)
            ) {
                return true
            }

            val ignoredSafRel = extractPrimaryRelativePath(ignored)
            if (candidateSafRel != null &&
                ignoredSafRel != null &&
                candidateSafRel.equals(ignoredSafRel, ignoreCase = true)
            ) {
                return true
            }

            if (candidateNormalizedPath != null &&
                ignoredSafRel != null &&
                candidateNormalizedPath.endsWith("/$ignoredSafRel", ignoreCase = true)
            ) {
                return true
            }

            if (ignoredNormalizedPath != null &&
                candidateSafRel != null &&
                ignoredNormalizedPath.endsWith("/$candidateSafRel", ignoreCase = true)
            ) {
                return true
            }
        }
        return false
    }

    fun collectBookFiles(
        rootDir: File,
        maxDepth: Int = DEFAULT_MAX_DEPTH,
        ignoredPaths: Set<String> = emptySet(),
    ): List<Pair<File, BookFormat>> {
        if (!rootDir.exists() || !rootDir.isDirectory) return emptyList()

        val results = mutableListOf<Pair<File, BookFormat>>()
        val visitedDirs = HashSet<String>()

        fun walk(dir: File, depth: Int) {
            if (depth > maxDepth) return
            val canonical = try {
                dir.canonicalPath
            } catch (_: Exception) {
                dir.absolutePath
            }
            if (!visitedDirs.add(canonical)) return

            val children = try {
                dir.listFiles()
            } catch (_: Exception) {
                null
            } ?: return

            for (child in children) {
                val name = child.name.orEmpty()
                if (child.isDirectory) {
                    if (!shouldSkipDirectory(name)) {
                        walk(child, depth + 1)
                    }
                } else if (child.isFile) {
                    val format = shouldAcceptBookFile(name, child.length()) ?: continue
                    val normalizedUri = buildFileUriString(child)
                    if (isPathIgnored(normalizedUri, child.absolutePath, ignoredPaths)) {
                        continue
                    }
                    results.add(child to format)
                }
            }
        }

        walk(rootDir, 0)
        return results
    }

    private fun buildFileUriString(file: File): String {
        val path = file.absolutePath.replace('\\', '/')
        return if (path.startsWith("/")) "file://$path" else "file:///$path"
    }

    private fun normalizeLocalPath(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("content://", ignoreCase = true)) return null
        val withoutScheme = if (trimmed.startsWith("file://", ignoreCase = true)) {
            decodeSafe(trimmed.removePrefix("file://"))
        } else {
            trimmed
        }
        return withoutScheme.replace('\\', '/').trimEnd('/')
    }

    private fun extractPrimaryRelativePath(uriString: String): String? {
        if (!uriString.startsWith("content://", ignoreCase = true)) return null
        val decoded = decodeSafe(uriString)
        val afterDoc = decoded.substringAfter("/document/", missingDelimiterValue = "")
        val segment = afterDoc.ifEmpty { decoded }
        val markerIdx = segment.lastIndexOf("primary:", ignoreCase = true)
        if (markerIdx < 0) return null
        val rel = segment.substring(markerIdx + "primary:".length)
            .replace('\\', '/')
            .trim('/')
        return rel.takeIf { it.isNotEmpty() }
    }

    private fun decodeSafe(value: String): String = try {
        URLDecoder.decode(value, "UTF-8")
    } catch (_: Exception) {
        value
    }
}
