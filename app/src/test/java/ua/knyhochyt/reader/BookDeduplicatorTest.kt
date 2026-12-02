package ua.knyhochyt.reader

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.knyhochyt.reader.data.local.BookEntity
import ua.knyhochyt.reader.data.local.BookFormat
import ua.knyhochyt.reader.data.local.BookStatus
import ua.knyhochyt.reader.data.repository.BookDeduplicator

class BookDeduplicatorTest {

    private fun book(
        id: Long,
        title: String,
        author: String,
        format: BookFormat,
        uriString: String = "file:///books/$id.${format.name.lowercase()}",
        coverPath: String? = null,
        description: String? = null,
        currentPage: Int = 0,
        totalPages: Int = 100,
        lastReadTimestamp: Long = 0L,
    ): BookEntity = BookEntity(
        id = id,
        title = title,
        author = author,
        uriString = uriString,
        format = format,
        coverPath = coverPath,
        description = description,
        status = if (currentPage > 0) BookStatus.READING else BookStatus.NEW,
        currentPage = currentPage,
        totalPages = totalPages,
        lastReadTimestamp = lastReadTimestamp,
    )

    @Test
    fun deduplicatorFollowsStrictFormatPriorityEpubFb2TxtPdf() {
        val allFour = listOf(
            book(1, "Місто", "Валер’ян Підмогильний", BookFormat.PDF),
            book(2, "Місто", "Валер’ян Підмогильний", BookFormat.TXT),
            book(3, "Місто", "Валер’ян Підмогильний", BookFormat.FB2),
            book(4, "Місто", "Валер’ян Підмогильний", BookFormat.EPUB),
        )
        val winnerAll = BookDeduplicator.deduplicate(allFour)
        assertEquals(1, winnerAll.size)
        assertEquals(BookFormat.EPUB, winnerAll.first().format)

        val fb2TxtPdf = listOf(
            book(1, "Місто", "Валер’ян Підмогильний", BookFormat.PDF),
            book(2, "Місто", "Валер’ян Підмогильний", BookFormat.TXT),
            book(3, "Місто", "Валер’ян Підмогильний", BookFormat.FB2),
        )
        val winnerFb2 = BookDeduplicator.deduplicate(fb2TxtPdf)
        assertEquals(1, winnerFb2.size)
        assertEquals(BookFormat.FB2, winnerFb2.first().format)

        val txtPdf = listOf(
            book(1, "Місто", "Валер’ян Підмогильний", BookFormat.PDF),
            book(2, "Місто", "Валер’ян Підмогильний", BookFormat.TXT),
        )
        val winnerTxt = BookDeduplicator.deduplicate(txtPdf)
        assertEquals(1, winnerTxt.size)
        assertEquals(BookFormat.TXT, winnerTxt.first().format)
    }

    @Test
    fun deduplicatorMergesSwappedAuthorNameOrder() {
        val books = listOf(
            book(1, "Бог завжди подорожує інкогніто", "Гунель Лоран", BookFormat.FB2),
            book(2, "Бог завжди подорожує інкогніто", "Лоран Гунель", BookFormat.EPUB),
            book(3, "Бог завжди подорожує інкогніто", "Гунель, Лоран", BookFormat.PDF),
        )
        val deduped = BookDeduplicator.deduplicate(books)
        assertEquals(1, deduped.size)
        assertEquals(2L, deduped.first().id)
        assertEquals(BookFormat.EPUB, deduped.first().format)
    }

    @Test
    fun deduplicatorMergesUnknownAndEmptyAuthorWithRealAuthor() {
        val books = listOf(
            book(1, "Дюна", "Невідомий автор", BookFormat.PDF),
            book(2, "Дюна", "", BookFormat.TXT),
            book(3, "Дюна", "—", BookFormat.FB2),
            book(4, "Дюна", "Френк Герберт", BookFormat.EPUB),
        )
        val deduped = BookDeduplicator.deduplicate(books)
        assertEquals(1, deduped.size)
        assertEquals(4L, deduped.first().id)
        assertEquals("Френк Герберт", deduped.first().author)
    }

    @Test
    fun deduplicatorMergesSameBookAcrossFoldersAndCopySuffixes() {
        val books = listOf(
            book(
                id = 1,
                title = "«Тіні забутих предків» (1)",
                author = "Михайло Коцюбинський",
                format = BookFormat.FB2,
                uriString = "file:///storage/emulated/0/Download/shadows_1.fb2",
            ),
            book(
                id = 2,
                title = "Тіні забутих предків_2",
                author = "Коцюбинський Михайло",
                format = BookFormat.EPUB,
                uriString = "file:///storage/emulated/0/Books/shadows.epub",
                coverPath = "/covers/shadows.jpg",
                description = "Класична повість про кохання в Карпатах.",
            ),
            book(
                id = 3,
                title = "Тіні забутих предків (2)",
                author = "Unknown author",
                format = BookFormat.EPUB,
                uriString = "file:///storage/emulated/0/Telegram/shadows_copy.epub",
            ),
        )
        val deduped = BookDeduplicator.deduplicate(books)
        assertEquals(1, deduped.size)
        // Tie between two EPUBs is broken in favor of richer metadata (real author + cover + description)
        assertEquals(2L, deduped.first().id)
    }

    @Test
    fun deduplicatorMergesCoAuthorSubsetAndKeepsDistinctAuthorsSeparate() {
        val books = listOf(
            book(1, "Добрі передвісники", "Ніл Гейман", BookFormat.FB2),
            book(2, "Добрі передвісники", "Ніл Гейман, Террі Пратчетт", BookFormat.EPUB),
            // Two genuinely different authors with the same title must stay separate
            book(3, "Сповідь", "Аврелій Августин", BookFormat.EPUB),
            book(4, "Сповідь", "Жан-Жак Руссо", BookFormat.EPUB),
        )
        val deduped = BookDeduplicator.deduplicate(books)
        assertEquals(3, deduped.size)
        assertEquals(2L, deduped[0].id)
        assertEquals(3L, deduped[1].id)
        assertEquals(4L, deduped[2].id)
    }

    @Test
    fun deduplicatorPreservesCopyWithReadingProgressOverHigherFormat() {
        val books = listOf(
            book(1, "Дюна", "Френк Герберт", BookFormat.EPUB, currentPage = 0, lastReadTimestamp = 0L),
            book(2, "Дюна (1)", "Невідомий автор", BookFormat.PDF, currentPage = 42, totalPages = 200, lastReadTimestamp = 1_700_000_000L),
            book(3, "Дюна", "Герберт Френк", BookFormat.FB2, currentPage = 0, lastReadTimestamp = 0L),
        )
        val deduped = BookDeduplicator.deduplicate(books)
        assertEquals(1, deduped.size)
        assertEquals(2L, deduped.first().id)
        assertEquals(BookFormat.PDF, deduped.first().format)
        assertEquals(42, deduped.first().currentPage)
    }

    @Test
    fun deduplicatorPrefersRecentlyOpenedCopyWhenTimestampExists() {
        val books = listOf(
            book(10, "Меч призначення", "Анджей Сапковський", BookFormat.EPUB, currentPage = 0, lastReadTimestamp = 0L),
            book(11, "Меч призначення", "Сапковський Анджей", BookFormat.FB2, currentPage = 0, lastReadTimestamp = 5_000L),
        )
        val deduped = BookDeduplicator.deduplicate(books)
        assertEquals(1, deduped.size)
        assertEquals(11L, deduped.first().id)
        assertEquals(BookFormat.FB2, deduped.first().format)
    }

    @Test
    fun shelfStatusTransitionsMarkFinishedAndResetToNotStarted() {
        val unread = book(
            id = 1,
            title = "Місто",
            author = "Валер’ян Підмогильний",
            format = BookFormat.EPUB,
            currentPage = 0,
            totalPages = 312,
            lastReadTimestamp = 0L,
        )
        assertEquals(BookStatus.NEW, unread.status)
        assertEquals(0, unread.progressPercent)

        // Move "Не розпочаті" -> "Прочитані"
        val finished = unread.markedAsFinished(timestamp = 1_750_000_000L)
        assertEquals(BookStatus.FINISHED, finished.status)
        assertEquals(312, finished.currentPage)
        assertEquals(312, finished.totalPages)
        assertEquals(100, finished.progressPercent)
        assertEquals(1_750_000_000L, finished.lastReadTimestamp)

        // Move "Прочитані" -> "Не розпочаті"
        val resetFromFinished = finished.resetToNotStarted()
        assertEquals(BookStatus.NEW, resetFromFinished.status)
        assertEquals(0, resetFromFinished.currentChapterIndex)
        assertEquals(0, resetFromFinished.currentPage)
        assertEquals(0, resetFromFinished.progressPercent)
        assertEquals(0L, resetFromFinished.lastReadTimestamp)

        // Move "Читаю" -> "Не розпочаті" and "Читаю" -> "Прочитані"
        val reading = unread.copy(
            status = BookStatus.READING,
            currentChapterIndex = 4,
            currentPage = 120,
            lastReadTimestamp = 1_740_000_000L,
        )
        val resetFromReading = reading.resetToNotStarted()
        assertEquals(BookStatus.NEW, resetFromReading.status)
        assertEquals(0, resetFromReading.currentChapterIndex)
        assertEquals(0, resetFromReading.currentPage)
        assertEquals(0L, resetFromReading.lastReadTimestamp)

        val finishedFromReading = reading.markedAsFinished(timestamp = 1_760_000_000L)
        assertEquals(BookStatus.FINISHED, finishedFromReading.status)
        assertEquals(312, finishedFromReading.currentPage)
        assertEquals(100, finishedFromReading.progressPercent)
    }

    @Test
    fun normalizeTitleStripsYearsBracketedFormatTagsAndStandaloneFormatWords() {
        assertEquals(
            "лесь подервянський африка сни",
            BookDeduplicator.normalizeTitle("Лесь Подерв'янський. Африка, сни (2015)"),
        )
        assertEquals(
            "макс кідрук нові темні віки колонія",
            BookDeduplicator.normalizeTitle("Макс Кідрук. Нові Темні Віки. Колонія (2024) [pdf, epub]"),
        )
        assertEquals(
            "lys v stolittja jakova",
            BookDeduplicator.normalizeTitle("Lys V Stolittja Jakova 2010 pdf"),
        )
        // Must preserve purely numeric titles such as "1984"
        assertEquals("1984", BookDeduplicator.normalizeTitle("1984"))
    }

    @Test
    fun deduplicatorMergesPdfWithAuthorYearAndFormatTagsViaWordContainment() {
        val books = listOf(
            book(
                id = 1,
                title = "Африка, сни",
                author = "Лесь Подерв’янський",
                format = BookFormat.FB2,
            ),
            book(
                id = 2,
                title = "Лесь Подерв'янський. Африка, сни (2015)",
                author = "PDF • 184 стор.",
                format = BookFormat.PDF,
            ),
            book(
                id = 3,
                title = "Нові Темні Віки. Колонія",
                author = "Макс Кідрук",
                format = BookFormat.EPUB,
            ),
            book(
                id = 4,
                title = "Макс Кідрук. Нові Темні Віки. Колонія (2024) [pdf, epub]",
                author = "PDF-документ",
                format = BookFormat.PDF,
            ),
        )

        val deduped = BookDeduplicator.deduplicate(books)
        assertEquals(2, deduped.size)
        assertEquals(1L, deduped[0].id)
        assertEquals(BookFormat.FB2, deduped[0].format)
        assertEquals(3L, deduped[1].id)
        assertEquals(BookFormat.EPUB, deduped[1].format)
    }

    @Test
    fun deduplicatorMergesCyrillicBookWithTransliteratedLatinFilenamePdf() {
        val cleanEpub = book(
            id = 10,
            title = "Століття Якова",
            author = "Володимир Лис",
            format = BookFormat.EPUB,
        )
        val transliteratedPdf = book(
            id = 11,
            title = "Lys V Stolittja Jakova 2010",
            author = "PDF • 240 стор.",
            format = BookFormat.PDF,
        )

        assertTrue(BookDeduplicator.areSameBook(cleanEpub, transliteratedPdf))

        val deduped = BookDeduplicator.deduplicate(listOf(transliteratedPdf, cleanEpub))
        assertEquals(1, deduped.size)
        assertEquals(10L, deduped.first().id)
        assertEquals(BookFormat.EPUB, deduped.first().format)
    }

    @Test
    fun deduplicatorPreservesReadingProgressOnTransliteratedPdfOverUnreadEpub() {
        val unreadEpub = book(
            id = 20,
            title = "Століття Якова",
            author = "Володимир Лис",
            format = BookFormat.EPUB,
            currentPage = 0,
            lastReadTimestamp = 0L,
        )
        val inProgressPdf = book(
            id = 21,
            title = "Lys V Stolittja Jakova 2010",
            author = "PDF • 240 стор.",
            format = BookFormat.PDF,
            currentPage = 65,
            totalPages = 240,
            lastReadTimestamp = 1_750_000_000L,
        )

        val deduped = BookDeduplicator.deduplicate(listOf(unreadEpub, inProgressPdf))
        assertEquals(1, deduped.size)
        assertEquals(21L, deduped.first().id)
        assertEquals(BookFormat.PDF, deduped.first().format)
    }

    @Test
    fun deduplicatorDoesNotFalselyMergeShortSingleWordTitleWithSequel() {
        val dune = book(
            id = 30,
            title = "Дюна",
            author = "Френк Герберт",
            format = BookFormat.EPUB,
        )
        val duneMessiahPdf = book(
            id = 31,
            title = "Дюна Месія (2020)",
            author = "PDF • 310 стор.",
            format = BookFormat.PDF,
        )
        val duneSameBookPdf = book(
            id = 32,
            title = "Френк Герберт - Дюна (2020) [pdf]",
            author = "PDF • 680 стор.",
            format = BookFormat.PDF,
        )

        assertFalse(BookDeduplicator.areSameBook(dune, duneMessiahPdf))
        assertTrue(BookDeduplicator.areSameBook(dune, duneSameBookPdf))

        val deduped = BookDeduplicator.deduplicate(listOf(dune, duneMessiahPdf, duneSameBookPdf))
        assertEquals(2, deduped.size)
        assertEquals(setOf(30L, 31L), deduped.map { it.id }.toSet())
    }
}
