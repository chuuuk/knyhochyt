package ua.knyhochyt.reader.data.content

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Two-tier cache (in-memory LRU + compact binary disk cache) for parsed [BookDocument]s.
 * Makes reopening books, changing eye-care themes, and rotating orientation instantaneous.
 */
class BookContentCache(
    private val cacheDir: File,
    private val maxMemoryEntries: Int = 4,
) {
    private val memoryLock = Any()
    private val memoryCache = object : LinkedHashMap<String, BookDocument>(maxMemoryEntries + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, BookDocument>?): Boolean {
            return size > maxMemoryEntries
        }
    }

    init {
        cacheDir.mkdirs()
    }

    fun get(cacheKey: String): BookDocument? {
        synchronized(memoryLock) {
            memoryCache[cacheKey]?.let { return it }
        }

        val diskFile = fileForKey(cacheKey)
        if (!diskFile.exists()) return null

        val loaded = readFromDisk(diskFile) ?: return null
        synchronized(memoryLock) {
            memoryCache[cacheKey] = loaded
        }
        return loaded
    }

    fun put(cacheKey: String, document: BookDocument) {
        synchronized(memoryLock) {
            memoryCache[cacheKey] = document
        }
        writeToDisk(fileForKey(cacheKey), document)
    }

    fun invalidate(cacheKey: String) {
        synchronized(memoryLock) {
            memoryCache.remove(cacheKey)
        }
        fileForKey(cacheKey).delete()
    }

    private fun fileForKey(cacheKey: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(cacheKey.toByteArray(Charsets.UTF_8))
        val hex = digest.take(10).joinToString("") { "%02x".format(it) }
        return File(cacheDir, "doc_v${CACHE_FORMAT_VERSION}_$hex.bin")
    }

    private fun writeToDisk(file: File, doc: BookDocument) {
        try {
            val tmpFile = File(file.parentFile, "${file.name}.tmp")
            DataOutputStream(BufferedOutputStream(FileOutputStream(tmpFile))).use { out ->
                out.writeInt(CACHE_FORMAT_VERSION)
                out.writeInt(doc.totalChars)
                out.writeInt(doc.chapters.size)
                for (ch in doc.chapters) {
                    out.writeInt(ch.index)
                    writeLongString(out, ch.title)
                    out.writeInt(ch.paragraphs.size)
                    for (p in ch.paragraphs) {
                        writeLongString(out, p)
                    }
                }
                out.writeInt(doc.footnotes.size)
                for ((key, fn) in doc.footnotes) {
                    writeLongString(out, key)
                    writeLongString(out, fn.label)
                    writeLongString(out, fn.title)
                    writeLongString(out, fn.text)
                }
            }
            if (file.exists()) file.delete()
            tmpFile.renameTo(file)
        } catch (_: Exception) {
            // Best-effort disk cache
        }
    }

    private fun readFromDisk(file: File): BookDocument? {
        return try {
            DataInputStream(BufferedInputStream(FileInputStream(file))).use { inp ->
                val version = inp.readInt()
                if (version != CACHE_FORMAT_VERSION) return null
                val totalChars = inp.readInt()
                val chapterCount = inp.readInt()
                val chapters = ArrayList<BookChapter>(chapterCount)
                for (i in 0 until chapterCount) {
                    val index = inp.readInt()
                    val title = readLongString(inp)
                    val pCount = inp.readInt()
                    val paragraphs = ArrayList<String>(pCount)
                    for (j in 0 until pCount) {
                        paragraphs.add(readLongString(inp))
                    }
                    chapters.add(BookChapter(index, title, paragraphs))
                }
                val fnCount = inp.readInt()
                val footnotes = LinkedHashMap<String, FootnoteItem>(fnCount)
                for (i in 0 until fnCount) {
                    val key = readLongString(inp)
                    val label = readLongString(inp)
                    val title = readLongString(inp)
                    val text = readLongString(inp)
                    footnotes[key] = FootnoteItem(key, label, title, text)
                }
                BookDocument(chapters = chapters, footnotes = footnotes, totalChars = totalChars)
            }
        } catch (_: Exception) {
            file.delete()
            null
        }
    }

    // Standard DataOutputStream.writeUTF is limited to 64KB; length-prefixed UTF-8 has no limit.
    private fun writeLongString(out: DataOutputStream, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        out.writeInt(bytes.size)
        out.write(bytes)
    }

    private fun readLongString(inp: DataInputStream): String {
        val len = inp.readInt()
        if (len <= 0) return ""
        val bytes = ByteArray(len)
        inp.readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    companion object {
        private const val CACHE_FORMAT_VERSION = 3
    }
}
