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
import ua.knyhochyt.reader.data.local.BookFormat
import ua.knyhochyt.reader.data.local.BookStatus
import ua.knyhochyt.reader.data.local.LibraryViewMode
import ua.knyhochyt.reader.data.local.ReaderFontFamily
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
}
