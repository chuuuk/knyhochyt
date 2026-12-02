package ua.knyhochyt.reader

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import ua.knyhochyt.reader.data.local.BookFormat
import ua.knyhochyt.reader.data.local.KnyhochytDatabase
import ua.knyhochyt.reader.data.parser.BookGenreMapper
import ua.knyhochyt.reader.data.parser.EpubMetadataParser
import ua.knyhochyt.reader.data.parser.Fb2MetadataParser
import ua.knyhochyt.reader.data.parser.TxtMetadataParser
import ua.knyhochyt.reader.ui.theme.AppUiThemes
import ua.knyhochyt.reader.ui.theme.ReaderThemes
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MetadataParserTest {

    @Test
    fun fb2ParserExtractsTitleAuthorSeriesAndCover() {
        val fakeCover = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3)
        val b64Cover = Base64.getEncoder().encodeToString(fakeCover)

        val fb2Xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
              <description>
                <title-info>
                  <author>
                    <first-name>Валер’ян</first-name>
                    <last-name>Підмогильний</last-name>
                  </author>
                  <book-title>Місто</book-title>
                  <sequence name="Українська класика" number="1"/>
                  <coverpage>
                    <image l:href="#cover.jpg"/>
                  </coverpage>
                </title-info>
              </description>
              <body>
                <section>
                  <title><p>Глава I. Пароплав на Дніпрі</p></title>
                  <p>Степан зупинився на розі вулиці.</p>
                </section>
              </body>
              <binary id="cover.jpg" content-type="image/jpeg">$b64Cover</binary>
            </FictionBook>
        """.trimIndent()

        val meta = Fb2MetadataParser.parse(
            ByteArrayInputStream(fb2Xml.toByteArray(Charsets.UTF_8)),
            "misto.fb2",
        )

        assertEquals("Місто", meta.title)
        assertEquals("Валер’ян Підмогильний", meta.author)
        assertEquals("Українська класика", meta.seriesName)
        assertEquals(1, meta.seriesIndex)
        assertEquals(BookFormat.FB2, meta.format)
        assertNotNull(meta.coverBytes)
        assertArrayEquals(fakeCover, meta.coverBytes)
    }

    @Test
    fun epubParserExtractsOpfMetadataSeriesAndCover() {
        val fakeCover = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 10, 20, 30)
        val containerXml = """
            <?xml version="1.0"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """.trimIndent()

        val opfXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:title>Меч призначення</dc:title>
                <dc:creator>Анджей Сапковський</dc:creator>
                <meta name="calibre:series" content="Відьмак"/>
                <meta name="calibre:series_index" content="2"/>
                <meta name="cover" content="cover-img"/>
              </metadata>
              <manifest>
                <item id="cover-img" href="images/cover.png" media-type="image/png"/>
                <item id="ch1" href="text/ch1.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine>
                <itemref idref="ch1"/>
              </spine>
            </package>
        """.trimIndent()

        val ch1 = "<html><body><h1>Межа можливого</h1><p>Перший абзац тексту достатньої довжини для перевірки.</p></body></html>"

        val zipBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("META-INF/container.xml"))
                zos.write(containerXml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("OEBPS/content.opf"))
                zos.write(opfXml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("OEBPS/images/cover.png"))
                zos.write(fakeCover)
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("OEBPS/text/ch1.xhtml"))
                zos.write(ch1.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }.toByteArray()

        val meta = EpubMetadataParser.parse(ByteArrayInputStream(zipBytes), "witcher2.epub")

        assertEquals("Меч призначення", meta.title)
        assertEquals("Анджей Сапковський", meta.author)
        assertEquals("Відьмак", meta.seriesName)
        assertEquals(2, meta.seriesIndex)
        assertEquals(BookFormat.EPUB, meta.format)
        assertEquals("png", meta.coverExtension)
        assertArrayEquals(fakeCover, meta.coverBytes)
    }

    @Test
    fun txtParserSupportsWindows1251Cyrillic() {
        val sample = "Тіні забутих предків. Карпатські гори."
        val cp1251Bytes = sample.toByteArray(Charset.forName("windows-1251"))
        val decoded = TxtMetadataParser.decodeText(cp1251Bytes)
        assertEquals(sample, decoded)
    }

    @Test
    fun eyeCareThemesNeverContainPureWhite() {
        val pureWhite = Color(0xFFFFFFFF)
        val eyeCarePageThemes = listOf(
            ReaderThemes.Cream,
            ReaderThemes.Sepia,
            ReaderThemes.Dark,
            ReaderThemes.Oled,
        )
        eyeCarePageThemes.forEach { palette ->
            assertNotEquals(pureWhite, palette.bg)
            assertNotEquals(pureWhite, palette.surface)
            assertNotEquals(pureWhite, palette.surfaceElevated)
            assertNotEquals(pureWhite, palette.text)
            assertNotEquals(pureWhite, palette.muted)
            assertNotEquals(pureWhite, palette.accent)
            assertNotEquals(pureWhite, palette.pillBg)
            assertNotEquals(pureWhite, palette.pillText)
            assertNotEquals(pureWhite, palette.fabContent)
            assertNotEquals(pureWhite, palette.shelfTop)
            assertNotEquals(pureWhite, palette.shelfFront)
            assertNotEquals(pureWhite, palette.folderBg)
        }
    }

    @Test
    fun whitePageThemeAndSixAppUiThemesMatchSpec() {
        // Explicit White book page theme
        assertEquals(Color(0xFFFFFFFF), ReaderThemes.White.bg)
        assertEquals(Color(0xFF1A1A1A), ReaderThemes.White.text)
        assertEquals(5, ReaderThemes.all.size)

        // 6 separate App UI Themes
        assertEquals(6, AppUiThemes.allIds.size)
        assertEquals(Color(0xFFFFFFFF), AppUiThemes.resolve(AppUiThemes.SYSTEM_ID, systemDarkTheme = false).bg)
        assertEquals(Color(0xFF000000), AppUiThemes.resolve(AppUiThemes.SYSTEM_ID, systemDarkTheme = true).bg)
        assertEquals(Color(0xFFD8CCF0), AppUiThemes.Lavender.bg)
        assertEquals(Color(0xFF7E57C2), AppUiThemes.Lavender.accent)
        assertEquals(Color(0xFFBFE2FF), AppUiThemes.SkyBlue.bg)
        assertEquals(Color(0xFF2678D8), AppUiThemes.SkyBlue.accent)
        assertEquals(Color(0xFF3A5A80), AppUiThemes.Blue.bg)
        assertEquals(Color(0xFF2D6BE4), AppUiThemes.Blue.accent)
        assertEquals(Color(0xFF3B1822), AppUiThemes.Burgundy.bg)
        assertEquals(Color(0xFF6E3242), AppUiThemes.Burgundy.accent)
    }

    @Test
    fun fb2ParserExtractsAnnotationGenreAndYear() {
        val fb2Xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
              <description>
                <title-info>
                  <genre>sf_fantasy</genre>
                  <genre>detective</genre>
                  <author>
                    <first-name>Ольга</first-name>
                    <last-name>Кобилянська</last-name>
                  </author>
                  <book-title>Таємниця старого замку</book-title>
                  <annotation>
                    <p>Перший абзац з <emphasis>курсивом</emphasis> та <strong>виділенням</strong>.</p>
                    <empty-line/>
                    <p>Другий абзац опису книги.</p>
                  </annotation>
                  <date value="2023-09-15">2023</date>
                </title-info>
              </description>
              <body>
                <section><p>Текст розділу.</p></section>
              </body>
            </FictionBook>
        """.trimIndent()

        val meta = Fb2MetadataParser.parse(
            ByteArrayInputStream(fb2Xml.toByteArray(Charsets.UTF_8)),
            "castle.fb2",
        )

        assertEquals(
            "Перший абзац з курсивом та виділенням.\n\nДругий абзац опису книги.",
            meta.description,
        )
        assertEquals("2023", meta.publishYear)
        assertEquals("Фентезі, Детектив", meta.genre)

        // Verify fallback to <publish-info><year> when <title-info><date> is absent
        val fb2PublishInfoOnly = """
            <?xml version="1.0" encoding="utf-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0">
              <description>
                <title-info>
                  <genre>prose_contemporary</genre>
                  <book-title>Сучасна історія</book-title>
                </title-info>
                <publish-info>
                  <year>2019</year>
                </publish-info>
              </description>
              <body><section><p>Текст.</p></section></body>
            </FictionBook>
        """.trimIndent()

        val metaPublish = Fb2MetadataParser.parse(
            ByteArrayInputStream(fb2PublishInfoOnly.toByteArray(Charsets.UTF_8)),
            "modern.fb2",
        )
        assertEquals("2019", metaPublish.publishYear)
        assertEquals("Сучасна проза", metaPublish.genre)
    }

    @Test
    fun epubParserExtractsDescriptionSubjectAndYear() {
        val containerXml = """
            <?xml version="1.0"?>
            <container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container">
              <rootfiles>
                <rootfile full-path="OEBPS/content.opf" media-type="application/oebps-package+xml"/>
              </rootfiles>
            </container>
        """.trimIndent()

        val opfXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <package xmlns="http://www.idpf.org/2007/opf" version="2.0">
              <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                <dc:title>Дюна</dc:title>
                <dc:creator>Френк Герберт</dc:creator>
                <dc:description>&lt;p&gt;Пустельна планета &lt;b&gt;Арракіс&lt;/b&gt; зберігає найцінніший ресурс галактики.&lt;/p&gt;&lt;p&gt;Історія про владу &amp;amp; долю.&lt;/p&gt;</dc:description>
                <dc:subject>sf_space</dc:subject>
                <dc:subject>Пригоди</dc:subject>
                <dc:date>1965-08-01T00:00:00+00:00</dc:date>
              </metadata>
              <manifest>
                <item id="ch1" href="text/ch1.xhtml" media-type="application/xhtml+xml"/>
              </manifest>
              <spine>
                <itemref idref="ch1"/>
              </spine>
            </package>
        """.trimIndent()

        val ch1 = "<html><body><h1>Глава 1</h1><p>Початок роману про Арракіс.</p></body></html>"

        val zipBytes = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { zos ->
                zos.putNextEntry(ZipEntry("META-INF/container.xml"))
                zos.write(containerXml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("OEBPS/content.opf"))
                zos.write(opfXml.toByteArray(Charsets.UTF_8))
                zos.closeEntry()

                zos.putNextEntry(ZipEntry("OEBPS/text/ch1.xhtml"))
                zos.write(ch1.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }.toByteArray()

        val meta = EpubMetadataParser.parse(ByteArrayInputStream(zipBytes), "dune.epub")

        assertEquals(
            "Пустельна планета Арракіс зберігає найцінніший ресурс галактики.\n\nІсторія про владу & долю.",
            meta.description,
        )
        assertEquals("1965", meta.publishYear)
        assertEquals("Космічна фантастика, Пригоди", meta.genre)
    }

    @Test
    fun genreMapperLocalizesAndDatabaseMigrationIsVersion1To2() {
        assertEquals(
            listOf("Fantasy", "Detective"),
            BookGenreMapper.displayGenres("Фентезі, Детектив", isEnglish = true),
        )
        assertEquals(
            listOf("Фентезі", "Детектив"),
            BookGenreMapper.displayGenres("sf_fantasy, detective", isEnglish = false),
        )
        assertEquals(
            listOf("Contemporary Fiction"),
            BookGenreMapper.displayGenres("Сучасна проза", isEnglish = true),
        )
        assertEquals(1, KnyhochytDatabase.MIGRATION_1_2.startVersion)
        assertEquals(2, KnyhochytDatabase.MIGRATION_1_2.endVersion)
    }
}
