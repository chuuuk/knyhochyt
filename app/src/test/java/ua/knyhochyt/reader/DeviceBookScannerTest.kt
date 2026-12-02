package ua.knyhochyt.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ua.knyhochyt.reader.data.local.BookFormat
import ua.knyhochyt.reader.data.repository.DeviceBookScanner
import java.io.File

class DeviceBookScannerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun shouldSkipAndroidAndHiddenDirectories() {
        assertTrue(DeviceBookScanner.shouldSkipDirectory("Android"))
        assertTrue(DeviceBookScanner.shouldSkipDirectory("android"))
        assertTrue(DeviceBookScanner.shouldSkipDirectory(".thumbnails"))
        assertTrue(DeviceBookScanner.shouldSkipDirectory(".git"))
        assertTrue(DeviceBookScanner.shouldSkipDirectory(""))
        assertFalse(DeviceBookScanner.shouldSkipDirectory("Books"))
        assertFalse(DeviceBookScanner.shouldSkipDirectory("Download"))
    }

    @Test
    fun shouldAcceptSupportedBooksAndRejectSmallTxtOrHiddenFiles() {
        // Supported formats
        assertEquals(BookFormat.EPUB, DeviceBookScanner.shouldAcceptBookFile("dune.epub", 4_096))
        assertEquals(BookFormat.FB2, DeviceBookScanner.shouldAcceptBookFile("misto.fb2", 2_048))
        assertEquals(BookFormat.FB2, DeviceBookScanner.shouldAcceptBookFile("book.fb2.zip", 5_000))
        assertEquals(BookFormat.PDF, DeviceBookScanner.shouldAcceptBookFile("manual.pdf", 8_192))

        // TXT requires >= 10 KB to avoid system logs
        assertNull(DeviceBookScanner.shouldAcceptBookFile("crash_log.txt", 1_500))
        assertNull(
            DeviceBookScanner.shouldAcceptBookFile(
                "almost.txt",
                DeviceBookScanner.MIN_TXT_FILE_SIZE_BYTES - 1,
            ),
        )
        assertEquals(
            BookFormat.TXT,
            DeviceBookScanner.shouldAcceptBookFile(
                "novel.txt",
                DeviceBookScanner.MIN_TXT_FILE_SIZE_BYTES,
            ),
        )

        // Hidden, empty, and non-book files rejected
        assertNull(DeviceBookScanner.shouldAcceptBookFile(".hidden.epub", 50_000))
        assertNull(DeviceBookScanner.shouldAcceptBookFile("empty.fb2", 0))
        assertNull(DeviceBookScanner.shouldAcceptBookFile("app.apk", 3_000_000))
        assertNull(DeviceBookScanner.shouldAcceptBookFile("notes.json", 20_000))
    }

    @Test
    fun collectBookFilesRecursivelyAppliesSmartFilter() {
        val root = tempFolder.newFolder("storage")
        val booksDir = File(root, "Books").apply { mkdirs() }
        val androidDir = File(root, "Android/data/com.example").apply { mkdirs() }
        val hiddenDir = File(root, ".cache").apply { mkdirs() }

        // Valid books
        val epubFile = File(booksDir, "witcher.epub").apply { writeBytes(ByteArray(2048) { 1 }) }
        val largeTxtFile = File(booksDir, "classic.txt").apply {
            writeBytes(ByteArray(DeviceBookScanner.MIN_TXT_FILE_SIZE_BYTES.toInt() + 128) { 65 })
        }

        // Filtered-out files
        File(booksDir, "small_log.txt").writeBytes(ByteArray(512) { 65 })
        File(booksDir, ".secret.fb2").writeBytes(ByteArray(4096) { 1 })
        File(androidDir, "ignored_in_android.epub").writeBytes(ByteArray(4096) { 1 })
        File(hiddenDir, "ignored_in_hidden.pdf").writeBytes(ByteArray(4096) { 1 })

        val found = DeviceBookScanner.collectBookFiles(root)
        val foundNames = found.map { it.first.name }.toSet()

        assertEquals(setOf(epubFile.name, largeTxtFile.name), foundNames)
    }

    @Test
    fun collectBookFilesExcludesIgnoredPathsAndMatchesCrossSchemeUris() {
        val root = tempFolder.newFolder("storage_ignored")
        val booksDir = File(root, "Books").apply { mkdirs() }

        val keptBook = File(booksDir, "kept.epub").apply { writeBytes(ByteArray(2048) { 1 }) }
        val ignoredByPath = File(booksDir, "removed_local.fb2").apply { writeBytes(ByteArray(2048) { 1 }) }
        val ignoredBySaf = File(booksDir, "removed_saf.epub").apply { writeBytes(ByteArray(2048) { 1 }) }

        val safUri = "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2Fremoved_saf.epub"
        val ignoredSet = setOf(
            ignoredByPath.absolutePath,
            safUri,
        )

        val found = DeviceBookScanner.collectBookFiles(root, ignoredPaths = ignoredSet)
        assertEquals(listOf(keptBook.name), found.map { it.first.name })

        // Direct isPathIgnored checks (exact, file:// vs raw path, SAF <-> local cross-scheme)
        assertTrue(
            DeviceBookScanner.isPathIgnored(
                uriString = safUri,
                filePath = null,
                ignoredPaths = ignoredSet,
            ),
        )
        assertTrue(
            DeviceBookScanner.isPathIgnored(
                uriString = "file:///storage/emulated/0/Books/removed_saf.epub",
                filePath = "/storage/emulated/0/Books/removed_saf.epub",
                ignoredPaths = ignoredSet,
            ),
        )
        assertFalse(
            DeviceBookScanner.isPathIgnored(
                uriString = "file://${keptBook.absolutePath}",
                filePath = keptBook.absolutePath,
                ignoredPaths = ignoredSet,
            ),
        )

        // Once removed from ignore list (e.g. manual re-import), file is eligible again
        val afterManualUnignore = ignoredSet - ignoredByPath.absolutePath
        val foundAfter = DeviceBookScanner.collectBookFiles(root, ignoredPaths = afterManualUnignore)
        assertEquals(setOf(keptBook.name, ignoredByPath.name), foundAfter.map { it.first.name }.toSet())
    }
}
