package ua.knyhochyt.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.knyhochyt.reader.data.backup.BackupAppSettings
import ua.knyhochyt.reader.data.backup.BackupBook
import ua.knyhochyt.reader.data.backup.BackupCustomTab
import ua.knyhochyt.reader.data.backup.BackupManager
import ua.knyhochyt.reader.data.backup.BackupPayload
import ua.knyhochyt.reader.data.backup.BackupReaderStyle
import ua.knyhochyt.reader.data.backup.BackupRestorePlanner
import ua.knyhochyt.reader.data.backup.RestoredBookTarget
import ua.knyhochyt.reader.data.local.BookCustomTabCrossRef
import ua.knyhochyt.reader.data.local.BookEntity
import ua.knyhochyt.reader.data.local.BookFormat
import ua.knyhochyt.reader.data.local.BookStatus
import ua.knyhochyt.reader.data.local.CustomTabEntity
import ua.knyhochyt.reader.data.local.LibraryViewMode
import ua.knyhochyt.reader.data.local.ReaderFontFamily
import ua.knyhochyt.reader.data.repository.DefaultLibraryTab
import ua.knyhochyt.reader.data.repository.LibraryShelfManager
import ua.knyhochyt.reader.data.repository.LibraryShelfTab
import ua.knyhochyt.reader.data.update.GitHubReleaseParser
import ua.knyhochyt.reader.data.update.SemanticVersion
import java.util.Calendar

class BackupAndUpdaterTest {

    @Test
    fun semanticVersionParsesAndComparesCorrectly() {
        assertEquals(SemanticVersion(1, 0, 0), SemanticVersion.parse("1.0.0"))
        assertEquals(SemanticVersion(1, 2, 10), SemanticVersion.parse("v1.2.10"))
        assertEquals(SemanticVersion(2, 1, 0), SemanticVersion.parse("V2.1.0-rc1"))
        assertNull(SemanticVersion.parse("not-a-version"))

        assertTrue(SemanticVersion.isNewerThan("v1.0.1", "1.0.0"))
        assertTrue(SemanticVersion.isNewerThan("v1.1.0", "1.0.9"))
        assertTrue(SemanticVersion.isNewerThan("v2.0.0", "1.9.9"))

        assertFalse(SemanticVersion.isNewerThan("v1.0.0", "1.0.0"))
        assertFalse(SemanticVersion.isNewerThan("v0.9.9", "1.0.0"))
        assertFalse(SemanticVersion.isNewerThan("v1.0.0", "1.0.1"))
    }

    @Test
    fun gitHubReleaseParserFindsOfficialReleaseApkAsset() {
        val sampleJson = """
            {
              "tag_name": "v1.0.1",
              "name": "Книгочит v1.0.1",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/chuuuk/knyhochyt/releases/tag/v1.0.1",
              "body": "• Покращено швидкість відкриття книг\n• Дрібні виправлення інтерфейсу",
              "assets": [
                {
                  "name": "knyhochyt-1.0.1-migration-debug.apk",
                  "size": 5200000,
                  "browser_download_url": "https://github.com/chuuuk/knyhochyt/releases/download/v1.0.1/knyhochyt-1.0.1-migration-debug.apk"
                },
                {
                  "name": "knyhochyt-1.0.1.apk",
                  "size": 3145728,
                  "browser_download_url": "https://github.com/chuuuk/knyhochyt/releases/download/v1.0.1/knyhochyt-1.0.1.apk"
                }
              ]
            }
        """.trimIndent()

        val parsed = GitHubReleaseParser.parseLatestRelease(sampleJson)
        assertNotNull(parsed)
        assertEquals("v1.0.1", parsed!!.tagName)
        assertEquals("knyhochyt-1.0.1.apk", parsed.apkFileName)
        assertEquals(
            "https://github.com/chuuuk/knyhochyt/releases/download/v1.0.1/knyhochyt-1.0.1.apk",
            parsed.apkDownloadUrl,
        )
        assertEquals(3145728L, parsed.apkSizeBytes)
        assertTrue(parsed.releaseNotes.contains("Покращено швидкість"))

        // Draft release is ignored
        val draftJson = sampleJson.replace("\"draft\": false", "\"draft\": true")
        assertNull(GitHubReleaseParser.parseLatestRelease(draftJson))

        // Release with no APK asset returns null
        val noApkJson = """
            {
              "tag_name": "v1.0.2",
              "draft": false,
              "prerelease": false,
              "assets": [
                { "name": "notes.txt", "browser_download_url": "https://example.com/notes.txt" }
              ]
            }
        """.trimIndent()
        assertNull(GitHubReleaseParser.parseLatestRelease(noApkJson))
    }

    @Test
    fun backupPayloadRoundTripsThroughJsonWithAllSettingsBooksAndTabs() {
        val original = BackupPayload(
            schemaVersion = 1,
            exportedAtEpochMs = 1_733_140_000_000L,
            appVersionName = "1.0.0",
            readerStyle = BackupReaderStyle(
                themeId = "sepia",
                warmFilterPercent = 35,
                fontFamily = ReaderFontFamily.SANS_SERIF,
                fontSizeSp = 21,
                lineHeightMultiplier = 1.75f,
                sideMarginDp = 24,
                isLandscape = true,
            ),
            appSettings = BackupAppSettings(
                appUiTheme = "custom",
                customThemeColorArgb = 0xFF3E6B5C.toInt(),
                applyCustomColorEverywhere = true,
                libraryViewMode = LibraryViewMode.LIST,
                volumeButtonsTurnPage = true,
                tapToTurnEnabled = true,
                swipeToTurnEnabled = false,
                invertTapZones = true,
                tapDeadZonePercent = 14,
                showReaderProgressSlider = true,
                appLanguage = "en",
                autoAddBooksOnLaunch = false,
                ignoredBookPaths = listOf("/storage/emulated/0/Books/ignored.epub"),
            ),
            books = listOf(
                BackupBook(
                    title = "Місто \"Класика\"",
                    author = "Валер’ян Підмогильний",
                    seriesName = "Українська проза",
                    seriesIndex = 1,
                    uriString = "file:///storage/emulated/0/Books/misto.epub",
                    format = BookFormat.EPUB,
                    description = "Перший рядок\nДругий рядок із лапками \"тест\".",
                    publishYear = "1928",
                    genre = "prose_classic",
                    status = BookStatus.READING,
                    currentChapterIndex = 4,
                    currentPage = 112,
                    totalPages = 340,
                    lastReadTimestamp = 1_733_139_500_000L,
                    addedAtLaunchCount = 2,
                    isLastRead = true,
                ),
                BackupBook(
                    title = "Тигролови",
                    author = "Іван Багряний",
                    uriString = "file:///storage/emulated/0/Books/tyhrolovy.fb2",
                    format = BookFormat.FB2,
                    status = BookStatus.FINISHED,
                    currentChapterIndex = 12,
                    currentPage = 290,
                    totalPages = 290,
                    lastReadTimestamp = 1_733_100_000_000L,
                    addedAtLaunchCount = 1,
                    isLastRead = false,
                ),
            ),
            customTabs = listOf(
                BackupCustomTab(
                    name = "Улюблені",
                    sortOrder = 0,
                    bookUris = listOf(
                        "file:///storage/emulated/0/Books/misto.epub",
                        "file:///storage/emulated/0/Books/tyhrolovy.fb2",
                    ),
                ),
            ),
        )

        val json = BackupManager.serialize(original)
        val restored = BackupManager.deserialize(json)

        assertEquals(original.schemaVersion, restored.schemaVersion)
        assertEquals(original.exportedAtEpochMs, restored.exportedAtEpochMs)
        assertEquals(original.appVersionName, restored.appVersionName)
        assertEquals(original.readerStyle, restored.readerStyle)
        assertEquals(original.appSettings, restored.appSettings)
        assertEquals(original.books, restored.books)
        assertEquals(original.customTabs, restored.customTabs)

        // Verify suggested filename format
        val cal = Calendar.getInstance().apply { set(2026, Calendar.DECEMBER, 2, 12, 0, 0) }
        assertEquals("knyhochyt-backup-2026-12-02.json", BackupManager.buildSuggestedFileName(cal.time))
    }

    @Test(expected = IllegalArgumentException::class)
    fun backupDeserializeRejectsForeignJsonFormat() {
        BackupManager.deserialize("""{"format": "other_app", "schemaVersion": 1}""")
    }

    @Test
    fun backupRestoreAfterReinstallMatchesDifferentIdsAndSafUrisAndRestoresProgressAndShelves() {
        // Simulate books freshly scanned from the Books folder after uninstalling & reinstalling the app:
        // brand-new Room IDs (101..104), fresh SAF tree URIs, all initially BookStatus.NEW with 0 progress.
        val freshlyScannedBooks = listOf(
            BookEntity(
                id = 101L,
                title = "Місто",
                author = "Валер’ян Підмогильний",
                uriString = "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2Fmisto.epub",
                format = BookFormat.EPUB,
                coverPath = "/data/user/0/ua.knyhochyt.reader/files/covers/cover_101.jpg",
                status = BookStatus.NEW,
                currentChapterIndex = 0,
                currentPage = 0,
                totalPages = 210,
                lastReadTimestamp = 0L,
                addedAtLaunchCount = 1,
            ),
            BookEntity(
                id = 102L,
                title = "Дюна",
                author = "Френк Герберт",
                uriString = "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2FFantasy%2FMy%20Dune.fb2",
                format = BookFormat.FB2,
                coverPath = "/data/user/0/ua.knyhochyt.reader/files/covers/cover_102.jpg",
                status = BookStatus.NEW,
                currentChapterIndex = 0,
                currentPage = 0,
                totalPages = 500,
                lastReadTimestamp = 0L,
                addedAtLaunchCount = 1,
            ),
            BookEntity(
                id = 103L,
                title = "Тигролови",
                author = "Іван Багряний",
                uriString = "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2Frenamed_copy_2026.epub",
                format = BookFormat.EPUB,
                coverPath = "/data/user/0/ua.knyhochyt.reader/files/covers/cover_103.jpg",
                status = BookStatus.NEW,
                currentChapterIndex = 0,
                currentPage = 0,
                totalPages = 320,
                lastReadTimestamp = 0L,
                addedAtLaunchCount = 1,
            ),
        )

        // Backup JSON exported BEFORE reinstall (different old IDs, file:// + internal hash URI + old filename)
        val payload = BackupPayload(
            schemaVersion = 1,
            exportedAtEpochMs = 1_733_140_000_000L,
            appVersionName = "1.0.0",
            readerStyle = BackupReaderStyle(),
            appSettings = BackupAppSettings(),
            books = listOf(
                // 1) Matched via normalized relative path (file:// -> SAF content://)
                BackupBook(
                    id = 1L,
                    title = "Місто",
                    author = "Підмогильний",
                    uriString = "file:///storage/emulated/0/Books/misto.epub",
                    format = BookFormat.EPUB,
                    status = BookStatus.READING,
                    currentChapterIndex = 5,
                    currentPage = 134,
                    totalPages = 340,
                    lastReadTimestamp = 1_733_139_900_000L,
                    addedAtLaunchCount = 0,
                    isLastRead = true,
                ),
                // 2) Matched via normalized filename (internal 16-hex hash copy with underscores -> SAF filename with space)
                BackupBook(
                    id = 2L,
                    title = "Dune (old raw title)",
                    author = "Unknown",
                    uriString = "file:///data/user/0/ua.knyhochyt.reader/files/books/a1b2c3d4e5f60718_My_Dune.fb2",
                    format = BookFormat.FB2,
                    status = BookStatus.READING,
                    currentChapterIndex = 2,
                    currentPage = 64,
                    totalPages = 512,
                    lastReadTimestamp = 1_733_130_000_000L,
                    addedAtLaunchCount = 0,
                    isLastRead = false,
                ),
                // 3) Matched via normalized title + author fallback (file was renamed on disk)
                BackupBook(
                    id = 3L,
                    title = "Тигролови",
                    author = "Багряний Іван",
                    uriString = "content://com.android.externalstorage.documents/tree/primary%3ADownload/document/primary%3ADownload%2Fold_tyhrolovy.epub",
                    format = BookFormat.EPUB,
                    status = BookStatus.FINISHED,
                    currentChapterIndex = 14,
                    currentPage = 320,
                    totalPages = 320,
                    lastReadTimestamp = 1_733_120_000_000L,
                    addedAtLaunchCount = 0,
                    isLastRead = false,
                ),
            ),
            customTabs = listOf(
                BackupCustomTab(
                    name = "Улюблені",
                    sortOrder = 0,
                    bookUris = listOf(
                        "file:///storage/emulated/0/Books/misto.epub",
                        "content://com.android.externalstorage.documents/tree/primary%3ADownload/document/primary%3ADownload%2Fold_tyhrolovy.epub",
                    ),
                ),
                BackupCustomTab(
                    name = "Фантастика",
                    sortOrder = 1,
                    bookUris = listOf(
                        "file:///data/user/0/ua.knyhochyt.reader/files/books/a1b2c3d4e5f60718_My_Dune.fb2",
                    ),
                ),
            ),
        )

        // Round-trip through JSON first (just like real export/import)
        val decodedPayload = BackupManager.deserialize(BackupManager.serialize(payload))

        val plan = BackupRestorePlanner.plan(
            payload = decodedPayload,
            existingBooks = freshlyScannedBooks,
            existingTabs = emptyList(),
        )

        // All 3 scanned books must be updated in-place with zero ghost inserts
        assertEquals(3, plan.matchedExistingCount)
        assertEquals(3, plan.booksToUpdate.size)
        assertTrue(plan.booksToInsert.isEmpty())

        val updatedById = plan.booksToUpdate.associateBy { it.id }

        // Verify book 101 ("Місто"): keeps live SAF URI & cover, restores READING progress
        val misto = updatedById[101L]!!
        assertEquals(freshlyScannedBooks[0].uriString, misto.uriString)
        assertEquals(freshlyScannedBooks[0].coverPath, misto.coverPath)
        assertEquals(BookStatus.READING, misto.status)
        assertEquals(5, misto.currentChapterIndex)
        assertEquals(134, misto.currentPage)
        assertEquals(340, misto.totalPages)
        assertEquals(1_733_139_900_000L, misto.lastReadTimestamp)

        // Verify book 102 ("Дюна"): matched by normalized filename, restores READING progress
        val dune = updatedById[102L]!!
        assertEquals(freshlyScannedBooks[1].uriString, dune.uriString)
        assertEquals(BookStatus.READING, dune.status)
        assertEquals(2, dune.currentChapterIndex)
        assertEquals(64, dune.currentPage)
        assertEquals(512, dune.totalPages)

        // Verify book 103 ("Тигролови"): matched by normalized title+author, restores FINISHED status
        val tyhrolovy = updatedById[103L]!!
        assertEquals(freshlyScannedBooks[2].uriString, tyhrolovy.uriString)
        assertEquals(BookStatus.FINISHED, tyhrolovy.status)
        assertEquals(320, tyhrolovy.currentPage)

        // Verify lastReadTarget maps to new local ID 101L
        assertEquals(RestoredBookTarget.Existing(101L), plan.lastReadTarget)

        // Verify custom shelves map old URIs to new local Room IDs 101L, 102L, 103L
        assertEquals(2, plan.customTabs.size)
        val favoritesTab = plan.customTabs.first { it.name == "Улюблені" }
        assertEquals(
            setOf(RestoredBookTarget.Existing(101L), RestoredBookTarget.Existing(103L)),
            favoritesTab.bookTargets.toSet(),
        )
        val fantasyTab = plan.customTabs.first { it.name == "Фантастика" }
        assertEquals(
            listOf(RestoredBookTarget.Existing(102L)),
            fantasyTab.bookTargets,
        )

        // Verify LibraryShelfManager shows books in «Читаю» and custom shelves, with «Не розпочаті» empty
        val restoredBooks = plan.booksToUpdate
        val simulatedTabs = listOf(
            CustomTabEntity(id = 10L, name = "Улюблені", sortOrder = 0),
            CustomTabEntity(id = 11L, name = "Фантастика", sortOrder = 1),
        )
        val memberships = buildList {
            for (target in favoritesTab.bookTargets) {
                add(BookCustomTabCrossRef(bookId = (target as RestoredBookTarget.Existing).bookId, tabId = 10L))
            }
            for (target in fantasyTab.bookTargets) {
                add(BookCustomTabCrossRef(bookId = (target as RestoredBookTarget.Existing).bookId, tabId = 11L))
            }
        }
        val byTab = LibraryShelfManager.groupMembershipsByTab(memberships)

        val readingShelf = LibraryShelfManager.filterBooksForTab(
            books = restoredBooks,
            tab = LibraryShelfTab.Default(DefaultLibraryTab.READING),
            searchQuery = "",
            bookIdsByCustomTab = byTab,
        )
        val notStartedShelf = LibraryShelfManager.filterBooksForTab(
            books = restoredBooks,
            tab = LibraryShelfTab.Default(DefaultLibraryTab.NEW),
            searchQuery = "",
            bookIdsByCustomTab = byTab,
        )
        val favoritesShelf = LibraryShelfManager.filterBooksForTab(
            books = restoredBooks,
            tab = LibraryShelfTab.Custom(id = 10L, name = "Улюблені"),
            searchQuery = "",
            bookIdsByCustomTab = byTab,
        )

        assertEquals(setOf(101L, 102L), readingShelf.map { it.id }.toSet())
        assertTrue(notStartedShelf.isEmpty())
        assertEquals(setOf(101L, 103L), favoritesShelf.map { it.id }.toSet())
        assertEquals(2, simulatedTabs.size)
    }

    @Test
    fun backupRestoreDoesNotDowngradeReadingBookWhenBackupContainsDuplicateNewRow() {
        // Older Room DBs could contain two rows for the same book (e.g. EPUB READING + PDF NEW).
        // Exporting both and importing over a single freshly scanned book must NOT overwrite READING back to NEW.
        val scannedBook = BookEntity(
            id = 50L,
            title = "Кобзар",
            author = "Тарас Шевченко",
            uriString = "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2Fkobzar.epub",
            format = BookFormat.EPUB,
            status = BookStatus.NEW,
            currentPage = 0,
            totalPages = 400,
        )

        val payload = BackupPayload(
            schemaVersion = 1,
            exportedAtEpochMs = 1_733_140_000_000L,
            appVersionName = "1.0.0",
            readerStyle = BackupReaderStyle(),
            appSettings = BackupAppSettings(),
            books = listOf(
                BackupBook(
                    title = "Кобзар",
                    author = "Тарас Шевченко",
                    uriString = "file:///storage/emulated/0/Books/kobzar.epub",
                    format = BookFormat.EPUB,
                    status = BookStatus.READING,
                    currentChapterIndex = 7,
                    currentPage = 185,
                    totalPages = 400,
                    lastReadTimestamp = 1_733_135_000_000L,
                    isLastRead = true,
                ),
                BackupBook(
                    title = "Кобзар",
                    author = "Тарас Шевченко",
                    uriString = "file:///storage/emulated/0/Download/kobzar.pdf",
                    format = BookFormat.PDF,
                    status = BookStatus.NEW,
                    currentChapterIndex = 0,
                    currentPage = 0,
                    totalPages = 410,
                    lastReadTimestamp = 0L,
                    isLastRead = false,
                ),
            ),
            customTabs = emptyList(),
        )

        val plan = BackupRestorePlanner.plan(
            payload = payload,
            existingBooks = listOf(scannedBook),
            existingTabs = emptyList(),
        )

        assertEquals(1, plan.booksToUpdate.size)
        assertTrue(plan.booksToInsert.isEmpty())
        val restored = plan.booksToUpdate.single()
        assertEquals(50L, restored.id)
        assertEquals(BookStatus.READING, restored.status)
        assertEquals(7, restored.currentChapterIndex)
        assertEquals(185, restored.currentPage)
        assertEquals(1_733_135_000_000L, restored.lastReadTimestamp)
        assertEquals(RestoredBookTarget.Existing(50L), plan.lastReadTarget)
    }

    @Test
    fun backupDeserializeSupportsBomAndUnreadStatusAliasAndScanRebind() {
        val legacyJsonWithBom = "\uFEFF" + """
            {
              "format": "knyhochyt_backup",
              "schemaVersion": 1,
              "exportedAtEpochMs": 1733140000000,
              "appVersionName": "1.0.0",
              "readerStyle": { "themeId": "cream" },
              "appSettings": { "appUiTheme": "cream" },
              "books": [
                {
                  "title": "Захар Беркут",
                  "author": "Іван Франко",
                  "uriString": "file:///storage/emulated/0/Books/zahar.fb2",
                  "format": "FB2",
                  "status": "UNREAD",
                  "currentPage": 0,
                  "totalPages": 180
                }
              ],
              "customTabs": []
            }
        """.trimIndent()

        val parsed = BackupManager.deserialize(legacyJsonWithBom)
        assertEquals(1, parsed.books.size)
        assertEquals(BookStatus.NEW, parsed.books.single().status)

        // Verify scan rebinding when backup was imported BEFORE folder scanning
        val restoredInaccessible = BookEntity(
            id = 77L,
            title = "Захар Беркут",
            author = "Іван Франко",
            uriString = "file:///storage/emulated/0/Books/zahar.fb2",
            format = BookFormat.FB2,
            status = BookStatus.READING,
            currentChapterIndex = 3,
            currentPage = 92,
            totalPages = 180,
            lastReadTimestamp = 1_733_138_000_000L,
        )
        val newlyScannedSaf = BookEntity(
            id = 0L,
            title = "Захар Беркут",
            author = "Іван Франко",
            uriString = "content://com.android.externalstorage.documents/tree/primary%3ABooks/document/primary%3ABooks%2Fzahar.fb2",
            format = BookFormat.FB2,
            status = BookStatus.NEW,
            currentPage = 0,
            totalPages = 175,
        )

        val rebindTarget = BackupRestorePlanner.findBestMatchingBookForScanRebind(
            scannedUri = newlyScannedSaf.uriString,
            scannedDisplayName = "zahar.fb2",
            scannedCandidate = newlyScannedSaf,
            inaccessibleExistingBooks = listOf(restoredInaccessible),
        )
        assertNotNull(rebindTarget)
        assertEquals(77L, rebindTarget!!.id)
    }
}
