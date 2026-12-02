package ua.knyhochyt.reader

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.knyhochyt.reader.data.content.BookChapter
import ua.knyhochyt.reader.data.content.BookContentCache
import ua.knyhochyt.reader.data.content.BookDocument
import ua.knyhochyt.reader.data.content.EpubContentParser
import ua.knyhochyt.reader.data.content.Fb2ContentParser
import ua.knyhochyt.reader.data.content.FootnoteItem
import ua.knyhochyt.reader.data.content.TxtContentParser
import ua.knyhochyt.reader.data.local.AppSettingsState
import ua.knyhochyt.reader.data.local.BookFormat
import ua.knyhochyt.reader.data.local.GlobalReaderStyleEntity
import ua.knyhochyt.reader.data.local.LibraryViewMode
import ua.knyhochyt.reader.data.local.ReaderFontFamily
import ua.knyhochyt.reader.data.pagination.BookPaginator
import ua.knyhochyt.reader.data.pagination.PaginatedBook
import ua.knyhochyt.reader.data.pagination.PaginationConfig
import ua.knyhochyt.reader.data.parser.BookMetadataExtractor
import ua.knyhochyt.reader.data.search.BookSearchEngine
import ua.knyhochyt.reader.ui.settings.SettingsDraft
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BookEngineTest {

    @Test
    fun fb2ContentParserExtractsChaptersPoemEpigraphAndFootnotes() {
        val fb2 = """
            <?xml version="1.0" encoding="utf-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
              <description><title-info><book-title>Місто</book-title></title-info></description>
              <body>
                <section>
                  <title><p>Глава I. Пароплав на Дніпрі</p></title>
                  <epigraph><p>Шість прикмет має людина.</p><text-author>Талмуд</text-author></epigraph>
                  <p>Степан стояв на палубі та дивився на вечірній Хрещатик<a l:href="#n1" type="note">[1]</a>.</p>
                </section>
                <section>
                  <title><p>Глава II. Вечірня тиша</p></title>
                  <poem><stanza><v>Шумить трамвай у сутінках,</v><v>Горять ліхтарі на схилах.</v></stanza></poem>
                  <p>Місто відкривалося тому, хто вмів слухати<a l:href="#n2" type="note">*</a>.</p>
                </section>
              </body>
              <body name="notes">
                <section id="n1">
                  <title><p>1</p></title>
                  <p>Хрещатик — головна вулиця Києва у 1920-х роках.</p>
                </section>
                <section id="n2">
                  <title><p>*</p></title>
                  <p>Примітка редакції до академічного видання.</p>
                </section>
              </body>
            </FictionBook>
        """.trimIndent()

        val doc = Fb2ContentParser.parse(ByteArrayInputStream(fb2.toByteArray(Charsets.UTF_8)), "Місто")

        assertEquals(2, doc.chapters.size)
        assertEquals("Глава I. Пароплав на Дніпрі", doc.chapters[0].title)
        assertEquals("Глава II. Вечірня тиша", doc.chapters[1].title)
        assertTrue(doc.chapters[0].paragraphs.any { it.contains("[1]") })
        assertTrue(doc.chapters[1].paragraphs.any { it.contains("*") })
        assertEquals("Хрещатик — головна вулиця Києва у 1920-х роках.", doc.footnotes["1"]?.text)
        assertEquals("Примітка редакції до академічного видання.", doc.footnotes["*"]?.text)
    }

    @Test
    fun epubContentParserRespectsSpineStripsCssAndParsesFootnotes() {
        val container = """
            <?xml version="1.0"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
            </container>
        """.trimIndent()

        val opf = """
            <?xml version="1.0" encoding="utf-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
              <manifest>
                <item id="ch1" href="ch1.xhtml" media-type="application/xhtml+xml"/>
                <item id="ch2" href="ch2.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine>
                <itemref idref="ch1"/>
                <itemref idref="ch2"/>
              </spine>
            </package>
        """.trimIndent()

        val ch1 = """
            <html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops">
              <head><style>body { color: red; }</style></head>
              <body>
                <h1>Частина I. Полонина</h1>
                <p>В горах лунав звук трембіти<a epub:type="noteref" href="#fn1">1</a> над Черемошем.</p>
                <aside epub:type="footnote" id="fn1">Трембіта — традиційний гуцульський духовий інструмент.</aside>
              </body>
            </html>
        """.trimIndent()

        val ch2 = """
            <html xmlns="http://www.w3.org/1999/xhtml">
              <body>
                <h2>Частина II. Ватра</h2>
                <p>Над вечірнім Черемошем піднімався легкий туман і тихо шелестів ліс.</p>
              </body>
            </html>
        """.trimIndent()

        val zipBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                fun add(name: String, content: String) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
                add("META-INF/container.xml", container)
                add("OEBPS/content.opf", opf)
                add("OEBPS/ch1.xhtml", ch1)
                add("OEBPS/ch2.xhtml", ch2)
            }
        }.toByteArray()

        val doc = EpubContentParser.parse(ByteArrayInputStream(zipBytes), "Тіні забутих предків")

        assertEquals(2, doc.chapters.size)
        assertEquals("Частина I. Полонина", doc.chapters[0].title)
        assertEquals("Частина II. Ватра", doc.chapters[1].title)
        assertTrue(doc.chapters[0].paragraphs.first().contains("[1]"))
        assertTrue(doc.chapters[0].paragraphs.none { it.contains("color: red") })
        assertEquals(
            "Трембіта — традиційний гуцульський духовий інструмент.",
            doc.footnotes["1"]?.text,
        )
    }

    @Test
    fun txtContentParserDetectsChaptersAndFootnotes() {
        val rawTxt = """
            Глава I. Ранок

            Над Дніпром здіймався легкий туман [1].

            Глава II. Дорога

            Степан ішов неквапливо до центру міста.

            [1] Дніпро — найбільша річка України.
        """.trimIndent()

        val doc = TxtContentParser.parseText(rawTxt, "Книга")

        assertEquals(2, doc.chapters.size)
        assertEquals("Глава I. Ранок", doc.chapters[0].title)
        assertEquals("Глава II. Дорога", doc.chapters[1].title)
        assertEquals("Дніпро — найбільша річка України.", doc.footnotes["1"]?.text)
    }

    @Test
    fun paginatorAdjustsToFontSizeAndPreservesAnchorPosition() {
        val longParagraph = List(35) { i ->
            "Речення номер ${i + 1}: вечірнє місто світилося теплими ліхтарями вздовж Хрещатика."
        }.joinToString(" ")

        val doc = BookDocument.fromChapters(
            chapters = listOf(
                BookChapter(0, "Глава I", listOf(longParagraph, longParagraph)),
                BookChapter(1, "Глава II", listOf(longParagraph)),
            ),
            footnotes = mapOf(
                "1" to FootnoteItem("1", "[1]", "Примітка [1]", "Пояснення"),
            ),
        )

        val smallConfig = PaginationConfig(
            viewportWidthDp = 360f,
            viewportHeightDp = 640f,
            fontFamily = ReaderFontFamily.SERIF,
            fontSizeSp = 15,
            lineHeightMultiplier = 1.5f,
            sideMarginDp = 28,
            isLandscape = false,
        )
        val largeConfig = smallConfig.copy(fontSizeSp = 22, lineHeightMultiplier = 1.85f)

        val smallPaginated = BookPaginator.paginate(doc, smallConfig)
        val largePaginated = BookPaginator.paginate(doc, largeConfig)

        assertTrue("Larger font must produce more pages", largePaginated.totalPages > smallPaginated.totalPages)
        assertEquals(2, smallPaginated.chapters.size)
        assertEquals(1, smallPaginated.chapters[0].startPage)
        assertEquals(smallPaginated.totalPages, smallPaginated.chapters[1].endPage)

        // Anchor preservation when switching font size
        val midPage = smallPaginated.pageAt((smallPaginated.totalPages / 2).coerceAtLeast(1))!!
        val anchoredLargePage = largePaginated.findPageForCharOffset(midPage.startCharOffset)
        assertTrue(anchoredLargePage in 1..largePaginated.totalPages)
        val resolvedLargePage = largePaginated.pageAt(anchoredLargePage)!!
        assertEquals(midPage.chapterIndex, resolvedLargePage.chapterIndex)
    }

    @Test
    fun searchEngineFindsMatchesAcrossChaptersWithAccurateHighlights() {
        val doc = BookDocument.fromChapters(
            chapters = listOf(
                BookChapter(
                    0,
                    "Глава I. Набережна",
                    listOf("Степан стояв біля високого вікна і слухав вечірній трамвай."),
                ),
                BookChapter(
                    1,
                    "Глава II. Хрещатик",
                    listOf("Кожен ліхтар освітлював тиху вулицю, а Степан ішов вперед."),
                ),
            ),
        )

        val paginated = BookPaginator.paginate(
            doc,
            PaginationConfig(
                viewportWidthDp = 360f,
                viewportHeightDp = 640f,
                fontFamily = ReaderFontFamily.SERIF,
                fontSizeSp = 17,
                lineHeightMultiplier = 1.62f,
                sideMarginDp = 28,
                isLandscape = false,
            ),
        )

        val results = BookSearchEngine.search(paginated, "степан")

        assertEquals(2, results.size)
        assertEquals("Глава I. Набережна", results[0].chapterTitle)
        assertEquals("Глава II. Хрещатик", results[1].chapterTitle)
        results.forEach { res ->
            val matchedSlice = res.snippet.substring(res.matchStartInSnippet, res.matchEndInSnippet)
            assertEquals("степан", matchedSlice.lowercase())
            assertNotNull(paginated.pageAt(res.globalPageNumber))
        }
    }

    @Test
    fun bookContentCacheRoundTripsDocumentViaDisk() {
        val tempDir = Files.createTempDirectory("knyhochyt_cache_test").toFile()
        try {
            val doc = BookDocument.fromChapters(
                chapters = listOf(
                    BookChapter(0, "Глава I", listOf("Перший абзац [1].", "Другий абзац.")),
                ),
                footnotes = mapOf(
                    "1" to FootnoteItem("1", "[1]", "Примітка [1]", "Текст примітки українською."),
                ),
            )

            val writerCache = BookContentCache(tempDir)
            writerCache.put("book_42", doc)

            // Fresh instance forces disk deserialization
            val readerCache = BookContentCache(tempDir)
            val restored = readerCache.get("book_42")

            assertNotNull(restored)
            assertEquals(doc, restored)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun fb2NestedPartAndChapterSectionsSplitIntoSeparateChapters() {
        val nestedFb2 = """
            <?xml version="1.0" encoding="utf-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
              <description><title-info><book-title>Балада про співочих пташок і змій</book-title></title-info></description>
              <body>
                <section>
                  <title><p>Частина I. Наставник</p></title>
                  <section>
                    <title><p>Розділ 1</p></title>
                    <p>Коріолан прокинувся вдосвіта в день Жнив.</p>
                  </section>
                  <section>
                    <title><p>Розділ 2</p></title>
                    <p>Академія зустріла наставників тихим гомоном.</p>
                  </section>
                </section>
                <section>
                  <title><p>Частина II. Нагорода</p></title>
                  <section>
                    <title><p>1</p></title>
                    <p>Люсі Грей заспівала на площі.</p>
                  </section>
                </section>
              </body>
            </FictionBook>
        """.trimIndent()

        val doc = Fb2ContentParser.parse(
            ByteArrayInputStream(nestedFb2.toByteArray(Charsets.UTF_8)),
            "Балада про співочих пташок і змій",
        )

        assertEquals(3, doc.chapters.size)
        assertEquals("Розділ 1", doc.chapters[0].title)
        assertEquals("Розділ 2", doc.chapters[1].title)
        assertEquals("Частина II. Нагорода • 1", doc.chapters[2].title)
    }

    @Test
    fun epubSingleHtmlFileSplitsByNcxFragmentAnchors() {
        val container = """
            <?xml version="1.0"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles><rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/></rootfiles>
            </container>
        """.trimIndent()

        val opf = """
            <?xml version="1.0" encoding="utf-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
              <manifest>
                <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                <item id="book" href="book.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine toc="ncx">
                <itemref idref="book"/>
              </spine>
            </package>
        """.trimIndent()

        val ncx = """
            <?xml version="1.0" encoding="utf-8"?>
            <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/" version="2005-1">
              <navMap>
                <navPoint id="np1"><navLabel><text>Пролог</text></navLabel><content src="book.xhtml#ch_0"/></navPoint>
                <navPoint id="np2"><navLabel><text>Розділ 1. Початок</text></navLabel><content src="book.xhtml#ch_1"/></navPoint>
                <navPoint id="np3"><navLabel><text>Розділ 2. Дорога</text></navLabel><content src="book.xhtml#ch_2"/></navPoint>
              </navMap>
            </ncx>
        """.trimIndent()

        val singleXhtml = """
            <html xmlns="http://www.w3.org/1999/xhtml">
              <body>
                <h2 id="ch_0">Пролог</h2>
                <p>Текст прологу на початку книги.</p>
                <h2 id="ch_1">Розділ 1. Початок</h2>
                <p>Перший абзац першого розділу.</p>
                <h2 id="ch_2">Розділ 2. Дорога</h2>
                <p>Перший абзац другого розділу.</p>
              </body>
            </html>
        """.trimIndent()

        val zipBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                fun add(name: String, content: String) {
                    zos.putNextEntry(ZipEntry(name))
                    zos.write(content.toByteArray(Charsets.UTF_8))
                    zos.closeEntry()
                }
                add("META-INF/container.xml", container)
                add("OEBPS/content.opf", opf)
                add("OEBPS/toc.ncx", ncx)
                add("OEBPS/book.xhtml", singleXhtml)
            }
        }.toByteArray()

        val doc = EpubContentParser.parse(ByteArrayInputStream(zipBytes), "SingleFileEpub")

        assertEquals(3, doc.chapters.size)
        assertEquals("Пролог", doc.chapters[0].title)
        assertEquals("Розділ 1. Початок", doc.chapters[1].title)
        assertEquals("Розділ 2. Дорога", doc.chapters[2].title)
    }

    @Test
    fun paginatorSplitsLongParagraphCleanlyAcrossPagesWithContinuationFlag() {
        val hugeParagraph = List(60) { i ->
            "Довге речення номер ${i + 1} описує спокійний вечірній Хрещатик та теплі ліхтарі над Дніпром."
        }.joinToString(" ")

        val doc = BookDocument.fromChapters(
            listOf(BookChapter(0, "Розділ 1", listOf(hugeParagraph))),
        )
        val paginated = BookPaginator.paginate(
            doc,
            PaginationConfig(
                viewportWidthDp = 360f,
                viewportHeightDp = 620f,
                fontFamily = ReaderFontFamily.SERIF,
                fontSizeSp = 17,
                lineHeightMultiplier = 1.6f,
                sideMarginDp = 28,
                isLandscape = false,
            ),
        )

        assertTrue("Long paragraph should split across multiple pages", paginated.totalPages >= 2)
        val page1 = paginated.pageAt(1)!!
        val page2 = paginated.pageAt(2)!!
        assertEquals(false, page1.paragraphs.first().isContinuation)
        assertEquals(true, page2.paragraphs.first().isContinuation)
        assertEquals(paginated.totalPages, page1.totalPagesInChapter)
        assertEquals(1, page2.pageInChapter)
    }

    @Test
    fun strictExtensionFilterIgnoresNonBookAndHiddenFiles() {
        assertEquals(BookFormat.EPUB, BookMetadataExtractor.detectFormatByExtension("novel.epub"))
        assertEquals(BookFormat.FB2, BookMetadataExtractor.detectFormatByExtension("classic.fb2"))
        assertEquals(BookFormat.FB2, BookMetadataExtractor.detectFormatByExtension("classic.fb2.zip"))
        assertEquals(BookFormat.TXT, BookMetadataExtractor.detectFormatByExtension("notes.txt"))
        assertEquals(BookFormat.PDF, BookMetadataExtractor.detectFormatByExtension("paper.pdf"))

        assertNull(BookMetadataExtractor.detectFormatByExtension("knyhochyt-0.0.2.apk"))
        assertNull(BookMetadataExtractor.detectFormatByExtension("settings.json"))
        assertNull(BookMetadataExtractor.detectFormatByExtension("manifest.xml"))
        assertNull(BookMetadataExtractor.detectFormatByExtension("archive.zip"))
        assertNull(BookMetadataExtractor.detectFormatByExtension(".hidden.epub"))
    }

    @Test
    fun progressivePaginationEmitsPriorityChapterFirstThenCompletesAccurately() = runBlocking {
        val samplePara = List(18) { i ->
            "Спокійне речення номер ${i + 1} описує тепле світло ліхтарів над вечірнім містом."
        }.joinToString(" ")

        val chapters = List(8) { idx ->
            BookChapter(idx, "Розділ ${idx + 1}", listOf(samplePara, samplePara))
        }
        val doc = BookDocument.fromChapters(chapters)
        val config = PaginationConfig(
            viewportWidthDp = 360f,
            viewportHeightDp = 640f,
            fontFamily = ReaderFontFamily.SERIF,
            fontSizeSp = 17,
            lineHeightMultiplier = 1.62f,
            sideMarginDp = 18,
            isLandscape = false,
        )

        var partialSnapshot: PaginatedBook? = null
        val complete = BookPaginator.paginateProgressive(
            document = doc,
            config = config,
            priorityChapterIndex = 3,
            onPartialReady = { partialSnapshot = it },
        )

        assertNotNull("Partial progressive snapshot should emit immediately", partialSnapshot)
        assertFalse(partialSnapshot!!.isComplete)
        assertEquals(8, partialSnapshot!!.chapters.size)

        // Priority chapter (index 3) is already accurately paginated in partial snapshot
        val partialCh3 = partialSnapshot!!.chapters[3]
        val partialCh3FirstPage = partialSnapshot!!.pageAt(partialCh3.startPage)!!
        assertEquals(3, partialCh3FirstPage.chapterIndex)
        assertTrue(partialCh3FirstPage.paragraphs.isNotEmpty())

        // Final complete pagination matches full synchronous paginate()
        assertTrue(complete.isComplete)
        val reference = BookPaginator.paginate(doc, config)
        assertEquals(reference.totalPages, complete.totalPages)
        assertEquals(reference.chapters, complete.chapters)

        // Anchor preservation from partial snapshot to complete pagination
        val anchored = complete.findPageForCharOffset(partialCh3FirstPage.startCharOffset)
        assertEquals(3, complete.pageAt(anchored)!!.chapterIndex)
    }

    @Test
    fun reducedSideMarginsDefaultAndRangeWorkCorrectly() {
        val defaults = GlobalReaderStyleEntity()
        assertEquals(18, defaults.sideMarginDp)

        val longText = List(45) { "Вечірній Хрещатик світився теплими вогнями кав’ярень і трамваїв." }
            .joinToString(" ")
        val doc = BookDocument.fromChapters(listOf(BookChapter(0, "Глава I", listOf(longText))))

        val narrowMargin = BookPaginator.paginate(
            doc,
            PaginationConfig(360f, 620f, ReaderFontFamily.SERIF, 17, 1.62f, sideMarginDp = 12, isLandscape = false),
        )
        val wideMargin = BookPaginator.paginate(
            doc,
            PaginationConfig(360f, 620f, ReaderFontFamily.SERIF, 17, 1.62f, sideMarginDp = 36, isLandscape = false),
        )
        assertTrue("12dp margins must fit equal or fewer pages than 36dp margins", narrowMargin.totalPages <= wideMargin.totalPages)
    }

    @Test
    fun settingsDraftTracksDirtyStateAndRevertsCleanly() {
        val savedStyle = GlobalReaderStyleEntity()
        val savedApp = AppSettingsState()
        assertFalse(savedApp.showReaderProgressSlider)
        val cleanDraft = SettingsDraft(savedStyle, savedApp)

        assertFalse(cleanDraft.hasUnsavedChanges(savedStyle, savedApp))

        val dirtySliderDraft = cleanDraft.copy(
            appSettings = savedApp.copy(showReaderProgressSlider = true),
        )
        assertTrue(dirtySliderDraft.hasUnsavedChanges(savedStyle, savedApp))
        assertFalse(dirtySliderDraft.revertedTo(savedStyle, savedApp).hasUnsavedChanges(savedStyle, savedApp))

        val dirtyStyleDraft = cleanDraft.copy(style = savedStyle.copy(sideMarginDp = 14, themeId = "sepia"))
        assertTrue(dirtyStyleDraft.hasUnsavedChanges(savedStyle, savedApp))

        val dirtyAppDraft = cleanDraft.copy(
            appSettings = savedApp.copy(
                appUiTheme = "burgundy",
                libraryViewMode = LibraryViewMode.LIST,
                volumeButtonsTurnPage = true,
                appLanguage = "en",
            ),
        )
        assertTrue(dirtyAppDraft.hasUnsavedChanges(savedStyle, savedApp))

        val reverted = dirtyAppDraft.revertedTo(savedStyle, savedApp)
        assertFalse(reverted.hasUnsavedChanges(savedStyle, savedApp))
        assertEquals(savedStyle, reverted.style)
        assertEquals(savedApp, reverted.appSettings)
    }

    @Test
    fun expandedFontSizeRangeAndTopPaddingSyncWithPaginator() {
        assertEquals(28f, BookPaginator.TOP_PADDING_DP, 0.01f)
        val tinyCfg = PaginationConfig.fromStyle(GlobalReaderStyleEntity(fontSizeSp = 11), 360f, 640f)
        val hugeCfg = PaginationConfig.fromStyle(GlobalReaderStyleEntity(fontSizeSp = 32), 360f, 640f)
        assertEquals(11, tinyCfg.fontSizeSp)
        assertEquals(32, hugeCfg.fontSizeSp)

        val longText = List(40) { "Степан ішов вечірнім містом, вслухаючись у спокійний ритм вулиць." }
            .joinToString(" ")
        val doc = BookDocument.fromChapters(listOf(BookChapter(0, "Глава I", listOf(longText))))
        val smallPages = BookPaginator.paginate(doc, tinyCfg).totalPages
        val hugePages = BookPaginator.paginate(doc, hugeCfg).totalPages
        assertTrue("32sp must require significantly more pages than 11sp", hugePages > smallPages)
    }
}
