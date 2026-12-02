package ua.knyhochyt.reader.data.parser

import ua.knyhochyt.reader.data.local.BookFormat
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Clean TXT metadata & preview extractor with UTF-8 / Windows-1251 auto-detection.
 */
object TxtMetadataParser {

    fun parse(inputStream: InputStream, fallbackFileName: String): BookMetadata {
        val bytes = inputStream.readBytes()
        val text = decodeText(bytes)
        val estimatedPages = (text.length / 1600).coerceAtLeast(1)

        // Optional heuristic: "Author - Title.txt"
        val cleanBase = cleanTitleFromFilename(fallbackFileName)
        val parts = cleanBase.split(" - ", limit = 2)
        val (author, title) = if (parts.size == 2 && parts[0].length in 3..45 && parts[1].length >= 2) {
            parts[0].trim() to parts[1].trim()
        } else {
            "Невідомий автор" to cleanBase
        }

        return BookMetadata(
            title = title,
            author = author,
            format = BookFormat.TXT,
            estimatedTotalPages = estimatedPages,
        )
    }

    fun extractPreview(inputStream: InputStream, maxParagraphs: Int = 5): ReaderPreviewContent? {
        return try {
            val sampleBytes = readUpTo(inputStream, 24 * 1024)
            if (sampleBytes.isEmpty()) return null
            val text = decodeText(sampleBytes)
            val paragraphs = text
                .replace("\r\n", "\n")
                .split(Regex("\n\\s*\n|\n"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(maxParagraphs)

            if (paragraphs.isEmpty()) null else ReaderPreviewContent(
                chapterTitle = "Текст документа",
                paragraphs = paragraphs,
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun readUpTo(inputStream: InputStream, maxBytes: Int): ByteArray {
        val buffer = ByteArray(maxBytes)
        var total = 0
        while (total < maxBytes) {
            val read = inputStream.read(buffer, total, maxBytes - total)
            if (read <= 0) break
            total += read
        }
        return if (total == maxBytes) buffer else buffer.copyOf(total)
    }

    fun decodeText(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        // Strip UTF-8 BOM if present
        val offset = if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() &&
            bytes[1] == 0xBB.toByte() &&
            bytes[2] == 0xBF.toByte()
        ) 3 else 0

        return try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
        } catch (_: Exception) {
            try {
                String(bytes, Charset.forName("windows-1251"))
            } catch (_: Exception) {
                String(bytes, Charsets.UTF_8)
            }
        }
    }
}
