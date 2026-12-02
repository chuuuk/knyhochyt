package ua.knyhochyt.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.knyhochyt.reader.data.local.BookCustomTabCrossRef
import ua.knyhochyt.reader.data.local.BookEntity
import ua.knyhochyt.reader.data.local.BookFormat
import ua.knyhochyt.reader.data.local.BookStatus
import ua.knyhochyt.reader.data.local.CustomTabEntity
import ua.knyhochyt.reader.data.repository.BookFileInfoResolver
import ua.knyhochyt.reader.data.repository.DefaultLibraryTab
import ua.knyhochyt.reader.data.repository.LibraryShelfManager
import ua.knyhochyt.reader.data.repository.LibraryShelfTab
import ua.knyhochyt.reader.ui.reader.ReaderPageCounterPolicy
import java.util.Locale

class CustomTabsAndLibraryTest {

    private fun sampleBook(
        id: Long,
        title: String,
        author: String,
        status: BookStatus,
        format: BookFormat = BookFormat.EPUB,
    ): BookEntity = BookEntity(
        id = id,
        title = title,
        author = author,
        uriString = "file:///storage/emulated/0/Books/$id.epub",
        format = format,
        status = status,
    )

    @Test
    fun orderedTabsAlwaysStartWithThreeDefaultTabsFollowedBySortedCustomTabs() {
        val customTabs = listOf(
            CustomTabEntity(id = 2L, name = "Фантастика", sortOrder = 1),
            CustomTabEntity(id = 1L, name = "Улюблені", sortOrder = 0),
        )
        val ordered = LibraryShelfManager.buildOrderedTabs(customTabs)
        assertEquals(5, ordered.size)
        assertEquals(LibraryShelfTab.Default(DefaultLibraryTab.READING), ordered[0])
        assertEquals(LibraryShelfTab.Default(DefaultLibraryTab.NEW), ordered[1])
        assertEquals(LibraryShelfTab.Default(DefaultLibraryTab.FINISHED), ordered[2])
        assertEquals(LibraryShelfTab.Custom(1L, "Улюблені"), ordered[3])
        assertEquals(LibraryShelfTab.Custom(2L, "Фантастика"), ordered[4])
    }

    @Test
    fun customTabFilteringIsIndependentOfReadingStatusAndRespectsSearchQuery() {
        val readingBook = sampleBook(1L, "Місто", "Валер’ян Підмогильний", BookStatus.READING)
        val newBook = sampleBook(2L, "Колонія", "Макс Кідрук", BookStatus.NEW)
        val finishedBook = sampleBook(3L, "Тигролови", "Іван Багряний", BookStatus.FINISHED)
        val books = listOf(readingBook, newBook, finishedBook)

        val favoritesTab = LibraryShelfTab.Custom(id = 10L, name = "Улюблені")
        val sciFiTab = LibraryShelfTab.Custom(id = 11L, name = "Фантастика")

        val memberships = listOf(
            BookCustomTabCrossRef(bookId = 1L, tabId = 10L),
            BookCustomTabCrossRef(bookId = 2L, tabId = 10L),
            BookCustomTabCrossRef(bookId = 2L, tabId = 11L),
            BookCustomTabCrossRef(bookId = 3L, tabId = 10L),
        )
        val byTab = LibraryShelfManager.groupMembershipsByTab(memberships)
        val byBook = LibraryShelfManager.groupMembershipsByBook(memberships)

        // Book 2 belongs to both custom tabs while staying in "Не розпочаті"
        assertEquals(setOf(10L, 11L), byBook[2L])
        assertEquals(
            listOf(newBook),
            LibraryShelfManager.filterBooksForTab(
                books = books,
                tab = LibraryShelfTab.Default(DefaultLibraryTab.NEW),
                searchQuery = "",
                bookIdsByCustomTab = byTab,
            ),
        )

        // Favorites custom tab contains books across all 3 statuses
        assertEquals(
            listOf(readingBook, newBook, finishedBook),
            LibraryShelfManager.filterBooksForTab(
                books = books,
                tab = favoritesTab,
                searchQuery = "",
                bookIdsByCustomTab = byTab,
            ),
        )

        // Search query filters within custom tab
        assertEquals(
            listOf(newBook),
            LibraryShelfManager.filterBooksForTab(
                books = books,
                tab = favoritesTab,
                searchQuery = "кідрук",
                bookIdsByCustomTab = byTab,
            ),
        )

        assertEquals(
            listOf(newBook),
            LibraryShelfManager.filterBooksForTab(
                books = books,
                tab = sciFiTab,
                searchQuery = "",
                bookIdsByCustomTab = byTab,
            ),
        )
    }

    @Test
    fun tabNameSanitizationAndDuplicateDetectionAndFallbackKeyWork() {
        val existing = listOf(
            CustomTabEntity(id = 1L, name = "Класика", sortOrder = 0),
            CustomTabEntity(id = 2L, name = "На відпустку", sortOrder = 1),
        )

        assertEquals("Нова полиця", LibraryShelfManager.sanitizeTabName("  Нова   полиця  "))
        assertEquals(
            LibraryShelfManager.MAX_TAB_NAME_LENGTH,
            LibraryShelfManager.sanitizeTabName("A".repeat(60)).length,
        )

        // Case-insensitive duplicate check
        assertTrue(LibraryShelfManager.isDuplicateTabName("класика", existing))
        // Renaming the same tab to itself with different casing is allowed
        assertFalse(LibraryShelfManager.isDuplicateTabName("класика", existing, excludeTabId = 1L))
        assertFalse(LibraryShelfManager.isDuplicateTabName("Детективи", existing))

        // Deleting a selected custom tab falls back cleanly to READING tab
        val tabsAfterDelete = LibraryShelfManager.buildOrderedTabs(listOf(existing.first()))
        assertEquals(
            DefaultLibraryTab.READING.key,
            LibraryShelfManager.resolveValidTabKey(LibraryShelfTab.customTabKey(2L), tabsAfterDelete),
        )
        assertEquals(
            LibraryShelfTab.customTabKey(1L),
            LibraryShelfManager.resolveValidTabKey(LibraryShelfTab.customTabKey(1L), tabsAfterDelete),
        )
    }

    @Test
    fun readerPageCounterPolicyDistinguishesChapteredAndNonChapteredFormats() {
        // Chaptered EPUB & FB2 -> show "Стор. 1/44 · 290"
        assertTrue(
            ReaderPageCounterPolicy.shouldShowChapterAndTotal(
                format = BookFormat.EPUB,
                chapterCount = 12,
                totalPagesInChapter = 44,
                totalPages = 290,
            ),
        )
        assertTrue(
            ReaderPageCounterPolicy.shouldShowChapterAndTotal(
                format = BookFormat.FB2,
                chapterCount = 8,
                totalPagesInChapter = 25,
                totalPages = 180,
            ),
        )

        // PDF -> always simple "Стор. 1 / 290"
        assertFalse(
            ReaderPageCounterPolicy.shouldShowChapterAndTotal(
                format = BookFormat.PDF,
                chapterCount = 8,
                totalPagesInChapter = 40,
                totalPages = 290,
            ),
        )

        // Single-block TXT -> simple "Стор. 1 / 290"
        assertFalse(
            ReaderPageCounterPolicy.shouldShowChapterAndTotal(
                format = BookFormat.TXT,
                chapterCount = 1,
                totalPagesInChapter = 290,
                totalPages = 290,
            ),
        )

        // Multi-chapter TXT -> chapter + total
        assertTrue(
            ReaderPageCounterPolicy.shouldShowChapterAndTotal(
                format = BookFormat.TXT,
                chapterCount = 5,
                totalPagesInChapter = 30,
                totalPages = 200,
            ),
        )
    }

    @Test
    fun fileInfoResolverFormatsReadableDirectoriesAndSizes() {
        assertEquals(
            "Download / Books / Фантастика",
            BookFileInfoResolver.formatReadableDirectory(
                uriString = "file:///storage/emulated/0/Download/Books/%D0%A4%D0%B0%D0%BD%D1%82%D0%B0%D1%81%D1%82%D0%B8%D0%BA%D0%B0/misto.epub",
                internalBooksDirPath = "/data/user/0/ua.knyhochyt.reader/files/books",
                internalStorageLabel = "Внутрішнє сховище застосунку",
            ),
        )
        assertEquals(
            "Внутрішнє сховище застосунку",
            BookFileInfoResolver.formatReadableDirectory(
                uriString = "file:///data/user/0/ua.knyhochyt.reader/files/books/abc_misto.epub",
                internalBooksDirPath = "/data/user/0/ua.knyhochyt.reader/files/books",
                internalStorageLabel = "Внутрішнє сховище застосунку",
            ),
        )
        assertEquals(
            "Documents / Ebooks",
            BookFileInfoResolver.formatReadableDirectory(
                uriString = "content://com.android.externalstorage.documents/tree/primary%3ADocuments/document/primary%3ADocuments%2FEbooks%2Fdune.fb2",
                internalBooksDirPath = null,
                internalStorageLabel = "App internal storage",
            ),
        )

        // Settings folder paths: full relative path vs last 2 segments for collapsed subtitle
        val safTreeUri =
            "content://com.android.externalstorage.documents/tree/primary%3ADownload%2FBooks%2F%D0%A4%D0%B0%D0%BD%D1%82%D0%B0%D1%81%D1%82%D0%B8%D0%BA%D0%B0"
        assertEquals(
            "Download / Books / Фантастика",
            BookFileInfoResolver.formatRelativeFolderPath(safTreeUri, rootFallbackLabel = "Внутрішня пам’ять"),
        )
        assertEquals(
            "Books / Фантастика",
            BookFileInfoResolver.formatShortFolderPath(safTreeUri, maxSegments = 2, rootFallbackLabel = "Внутрішня пам’ять"),
        )
        assertEquals(
            "Download / Books",
            BookFileInfoResolver.formatShortFolderPath(
                "/storage/emulated/0/Download/Books",
                maxSegments = 2,
                rootFallbackLabel = "Внутрішня пам’ять",
            ),
        )
        assertEquals(
            "Download / Books / Фантастика",
            BookFileInfoResolver.formatRelativeFolderPath(
                "Download › Books › Фантастика",
                rootFallbackLabel = "Внутрішня пам’ять",
            ),
        )
        assertEquals(
            "Внутрішня пам’ять",
            BookFileInfoResolver.formatRelativeFolderPath(
                "content://com.android.externalstorage.documents/tree/primary%3A",
                rootFallbackLabel = "Внутрішня пам’ять",
            ),
        )

        val en = Locale.ENGLISH
        assertEquals("512 KB", BookFileInfoResolver.formatFileSize(512L * 1024L, en, isEnglish = true))
        assertEquals("2.5 MB", BookFileInfoResolver.formatFileSize((2.5 * 1024 * 1024).toLong(), en, isEnglish = true))
    }

    @Test
    fun librarySearchIsGlobalAcrossAllTabsRegardlessOfActiveTab() {
        val readingBook = sampleBook(1L, "Місто", "Валер’ян Підмогильний", BookStatus.READING)
        val newBook = sampleBook(2L, "Колонія", "Макс Кідрук", BookStatus.NEW)
        val finishedBook = sampleBook(3L, "Тигролови", "Іван Багряний", BookStatus.FINISHED)
        val books = listOf(readingBook, newBook, finishedBook)

        val sciFiTab = LibraryShelfTab.Custom(id = 11L, name = "Фантастика")
        val byTab = mapOf(11L to setOf(2L))

        // Searching from READING tab finds a FINISHED book
        assertEquals(
            listOf(finishedBook),
            LibraryShelfManager.filterBooksForTab(
                books = books,
                tab = LibraryShelfTab.Default(DefaultLibraryTab.READING),
                searchQuery = "Тигролови",
                bookIdsByCustomTab = byTab,
            ),
        )

        // Searching from a Custom tab finds a READING book that is NOT in that custom tab
        assertEquals(
            listOf(readingBook),
            LibraryShelfManager.filterBooksForTab(
                books = books,
                tab = sciFiTab,
                searchQuery = "підмогильний",
                bookIdsByCustomTab = byTab,
            ),
        )

        // Searching from FINISHED tab finds a NEW book by author
        assertEquals(
            listOf(newBook),
            LibraryShelfManager.filterBooksForTab(
                books = books,
                tab = LibraryShelfTab.Default(DefaultLibraryTab.FINISHED),
                searchQuery = "Кідрук",
                bookIdsByCustomTab = byTab,
            ),
        )
    }

    @Test
    fun newBadgeHidesAutomaticallyAfterThreeAppLaunchesOrWhenOpened() {
        val unopenedBook = BookEntity(
            id = 1L,
            title = "Колонія",
            author = "Макс Кідрук",
            uriString = "file:///storage/emulated/0/Books/kolonia.epub",
            format = BookFormat.EPUB,
            status = BookStatus.NEW,
            currentPage = 0,
            addedAtLaunchCount = 5,
        )

        // Visible during the launch it was added (diff 0), launch +1 (diff 1), launch +2 (diff 2)
        assertTrue(unopenedBook.shouldShowNewBadge(currentAppLaunchCount = 5))
        assertTrue(unopenedBook.shouldShowNewBadge(currentAppLaunchCount = 6))
        assertTrue(unopenedBook.shouldShowNewBadge(currentAppLaunchCount = 7))

        // Automatically hidden once 3 launches have elapsed (diff >= 3)
        assertFalse(unopenedBook.shouldShowNewBadge(currentAppLaunchCount = 8))
        assertFalse(unopenedBook.shouldShowNewBadge(currentAppLaunchCount = 12))

        // Never shown if the book has already been opened or finished, regardless of launch count
        val readingBook = unopenedBook.copy(status = BookStatus.READING, currentPage = 1)
        val finishedBook = unopenedBook.copy(status = BookStatus.FINISHED, currentPage = 100)
        assertFalse(readingBook.shouldShowNewBadge(currentAppLaunchCount = 5))
        assertFalse(finishedBook.shouldShowNewBadge(currentAppLaunchCount = 5))
    }
}
