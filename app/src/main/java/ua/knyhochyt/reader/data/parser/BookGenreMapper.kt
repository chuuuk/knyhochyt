package ua.knyhochyt.reader.data.parser

/**
 * Maps FB2 genre codes and EPUB subjects into clean human-readable Ukrainian / English labels,
 * extracts 4-digit publication years, and cleans HTML/XML descriptions into readable paragraphs.
 */
object BookGenreMapper {

    private data class GenreEntry(
        val uk: String,
        val en: String,
    )

    private val CODE_MAP: Map<String, GenreEntry> = mapOf(
        // Sci-Fi & Fantasy
        "sf" to GenreEntry("Наукова фантастика", "Sci-Fi"),
        "sf_fantasy" to GenreEntry("Фентезі", "Fantasy"),
        "sf_action" to GenreEntry("Бойова фантастика", "Action Sci-Fi"),
        "sf_epic" to GenreEntry("Епічна фантастика", "Epic Sci-Fi"),
        "sf_heroic" to GenreEntry("Героїчна фантастика", "Heroic Fantasy"),
        "sf_detective" to GenreEntry("Фантастичний детектив", "Sci-Fi Detective"),
        "sf_cyberpunk" to GenreEntry("Кіберпанк", "Cyberpunk"),
        "sf_space" to GenreEntry("Космічна фантастика", "Space Opera"),
        "sf_social" to GenreEntry("Соціальна фантастика", "Social Sci-Fi"),
        "sf_horror" to GenreEntry("Жахи та містика", "Horror & Mystic"),
        "sf_humor" to GenreEntry("Гумористична фантастика", "Comic Fantasy"),
        "sf_history" to GenreEntry("Альтернативна історія", "Alternate History"),
        "sf_postapocalyptic" to GenreEntry("Постапокаліпсис", "Post-Apocalyptic"),
        "sf_urban_fantasy" to GenreEntry("Міське фентезі", "Urban Fantasy"),
        "sf_mystic" to GenreEntry("Містика", "Mystic"),
        "sf_litrpg" to GenreEntry("ЛітРПГ", "LitRPG"),
        "sf_etc" to GenreEntry("Фантастика", "Sci-Fi & Fantasy"),
        "fantasy" to GenreEntry("Фентезі", "Fantasy"),
        "fantasy_alt_hist" to GenreEntry("Альтернативна історія", "Alternate History"),
        "gothic_novel" to GenreEntry("Готичний роман", "Gothic"),
        "horror" to GenreEntry("Жахи", "Horror"),

        // Detective & Thriller
        "detective" to GenreEntry("Детектив", "Detective"),
        "det_classic" to GenreEntry("Класичний детектив", "Classic Detective"),
        "det_police" to GenreEntry("Поліцейський детектив", "Police Procedural"),
        "det_action" to GenreEntry("Бойовик", "Action"),
        "det_irony" to GenreEntry("Іронічний детектив", "Cozy Mystery"),
        "det_history" to GenreEntry("Історичний детектив", "Historical Mystery"),
        "det_espionage" to GenreEntry("Шпигунський детектив", "Espionage"),
        "det_crime" to GenreEntry("Кримінальний детектив", "Crime"),
        "det_political" to GenreEntry("Політичний детектив", "Political Thriller"),
        "det_maniac" to GenreEntry("Трилер", "Thriller"),
        "det_hard" to GenreEntry("Крутий детектив", "Hardboiled"),
        "det_su" to GenreEntry("Детектив", "Detective"),
        "thriller" to GenreEntry("Трилер", "Thriller"),
        "mystery" to GenreEntry("Детектив", "Mystery"),

        // Prose & Classics
        "prose" to GenreEntry("Проза", "Fiction"),
        "prose_classic" to GenreEntry("Класична проза", "Classic Literature"),
        "prose_history" to GenreEntry("Історична проза", "Historical Fiction"),
        "prose_contemporary" to GenreEntry("Сучасна проза", "Contemporary Fiction"),
        "prose_counter" to GenreEntry("Контркультура", "Counterculture"),
        "prose_rus_classic" to GenreEntry("Класична проза", "Classic Literature"),
        "prose_su_classics" to GenreEntry("Класика XX ст.", "20th Century Classics"),
        "prose_military" to GenreEntry("Воєнна проза", "War Fiction"),
        "foreign_prose" to GenreEntry("Зарубіжна проза", "World Fiction"),
        "foreign_contemporary" to GenreEntry("Сучасна проза", "Contemporary Fiction"),
        "literature_18" to GenreEntry("Класика XVIII ст.", "18th Century Literature"),
        "literature_19" to GenreEntry("Класика XIX ст.", "19th Century Literature"),
        "literature_20" to GenreEntry("Класика XX ст.", "20th Century Literature"),
        "drama" to GenreEntry("Драма", "Drama"),
        "tragedy" to GenreEntry("Трагедія", "Tragedy"),
        "comedy" to GenreEntry("Комедія", "Comedy"),
        "story" to GenreEntry("Оповідання", "Short Story"),
        "short_story" to GenreEntry("Оповідання", "Short Story"),
        "essay" to GenreEntry("Есеїстика", "Essays"),
        "fiction" to GenreEntry("Художня література", "Fiction"),

        // Romance
        "love" to GenreEntry("Любовний роман", "Romance"),
        "love_contemporary" to GenreEntry("Сучасний роман", "Contemporary Romance"),
        "love_history" to GenreEntry("Історичний роман", "Historical Romance"),
        "love_detective" to GenreEntry("Гостросюжетний роман", "Romantic Suspense"),
        "love_short" to GenreEntry("Короткий роман", "Short Romance"),
        "love_erotica" to GenreEntry("Еротика", "Erotica"),
        "love_sf" to GenreEntry("Романтичне фентезі", "Romantasy"),
        "love_hard" to GenreEntry("Любовний роман", "Romance"),
        "romance" to GenreEntry("Любовний роман", "Romance"),

        // Adventure
        "adventure" to GenreEntry("Пригоди", "Adventure"),
        "adv_western" to GenreEntry("Вестерн", "Western"),
        "adv_history" to GenreEntry("Історичні пригоди", "Historical Adventure"),
        "adv_indian" to GenreEntry("Пригоди", "Adventure"),
        "adv_maritime" to GenreEntry("Морські пригоди", "Sea Adventure"),
        "adv_geo" to GenreEntry("Подорожі", "Travel & Exploration"),
        "adv_animal" to GenreEntry("Про природу", "Nature & Animals"),
        "adv_modern" to GenreEntry("Пригоди", "Adventure"),

        // Children & Young Adult
        "children" to GenreEntry("Дитяча література", "Children's"),
        "child_tale" to GenreEntry("Казки", "Fairy Tales"),
        "child_verse" to GenreEntry("Дитячі вірші", "Children's Poetry"),
        "child_prose" to GenreEntry("Дитяча проза", "Children's Fiction"),
        "child_sf" to GenreEntry("Дитяча фантастика", "Children's Fantasy"),
        "child_det" to GenreEntry("Дитячий детектив", "Children's Mystery"),
        "child_adv" to GenreEntry("Дитячі пригоди", "Children's Adventure"),
        "child_education" to GenreEntry("Пізнавальна", "Educational"),
        "young_adult" to GenreEntry("Підліткова проза", "Young Adult"),
        "ya" to GenreEntry("Підліткова проза", "Young Adult"),

        // Poetry & Humor
        "poetry" to GenreEntry("Поезія", "Poetry"),
        "lyrics" to GenreEntry("Лірика", "Lyrics"),
        "humor" to GenreEntry("Гумор", "Humor"),
        "humor_anecdote" to GenreEntry("Гумор", "Humor"),
        "humor_prose" to GenreEntry("Гумористична проза", "Humorous Fiction"),
        "humor_verse" to GenreEntry("Гумористична поезія", "Light Verse"),
        "satire" to GenreEntry("Сатира", "Satire"),

        // Non-Fiction, Science, History, Business
        "nonfiction" to GenreEntry("Нон-фікшн", "Non-Fiction"),
        "nonf_biography" to GenreEntry("Біографія", "Biography"),
        "nonf_publicism" to GenreEntry("Публіцистика", "Journalism"),
        "nonf_criticism" to GenreEntry("Критика", "Criticism"),
        "nonf_military" to GenreEntry("Військова історія", "Military History"),
        "biography" to GenreEntry("Біографія", "Biography"),
        "memoir" to GenreEntry("Мемуари", "Memoir"),
        "sci_history" to GenreEntry("Історія", "History"),
        "history" to GenreEntry("Історія", "History"),
        "sci_psychology" to GenreEntry("Психологія", "Psychology"),
        "psychology" to GenreEntry("Психологія", "Psychology"),
        "sci_philosophy" to GenreEntry("Філософія", "Philosophy"),
        "philosophy" to GenreEntry("Філософія", "Philosophy"),
        "sci_politics" to GenreEntry("Політологія", "Politics"),
        "sci_business" to GenreEntry("Бізнес", "Business"),
        "business" to GenreEntry("Бізнес", "Business"),
        "sci_economy" to GenreEntry("Економіка", "Economics"),
        "sci_biology" to GenreEntry("Біологія", "Biology"),
        "sci_phys" to GenreEntry("Фізика", "Physics"),
        "sci_math" to GenreEntry("Математика", "Mathematics"),
        "sci_tech" to GenreEntry("Техніка", "Technology"),
        "sci_medicine" to GenreEntry("Медицина", "Medicine"),
        "sci_religion" to GenreEntry("Релігієзнавство", "Religion"),
        "sci_culture" to GenreEntry("Культурологія", "Culture"),
        "sci_linguistic" to GenreEntry("Мовознавство", "Linguistics"),
        "sci_pop" to GenreEntry("Наукпоп", "Popular Science"),
        "pop_science" to GenreEntry("Наукпоп", "Popular Science"),
        "sci_social" to GenreEntry("Соціологія", "Sociology"),
        "comp_programming" to GenreEntry("Програмування", "Programming"),
        "computers" to GenreEntry("Комп’ютери", "Computing"),
        "design" to GenreEntry("Дизайн", "Design"),
        "art" to GenreEntry("Мистецтво", "Art"),
        "music" to GenreEntry("Музика", "Music"),
        "cinema" to GenreEntry("Кіно", "Cinema"),
        "home_cooking" to GenreEntry("Кулінарія", "Cooking"),
        "home_health" to GenreEntry("Здоров’я", "Health"),
        "home_sport" to GenreEntry("Спорт", "Sports"),
        "travel_notes" to GenreEntry("Подорожі", "Travel"),
        "religion" to GenreEntry("Релігія", "Religion"),
        "religion_esoterics" to GenreEntry("Езотерика", "Esoterics"),
        "reference" to GenreEntry("Довідник", "Reference"),
        "self_help" to GenreEntry("Саморозвиток", "Self-Help"),
    )

    // Preserve the primary (first) canonical mapping for each localized genre label
    private val UK_TO_EN: Map<String, String> = buildMap {
        for (entry in CODE_MAP.values) {
            putIfAbsent(entry.uk.lowercase(), entry.en)
        }
    }

    private val EN_TO_UK: Map<String, String> = buildMap {
        for (entry in CODE_MAP.values) {
            putIfAbsent(entry.en.lowercase(), entry.uk)
        }
    }

    private val YEAR_REGEX = Regex("(?<!\\d)(1[4-9]\\d{2}|20\\d{2}|2100)(?!\\d)")

    fun mapGenreLabel(raw: String, isEnglish: Boolean = false): String? {
        val cleaned = raw
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim(',', ';', '.', '/', '-')
        if (cleaned.isEmpty()) return null

        val normalizedKey = cleaned
            .lowercase()
            .replace('-', '_')
            .replace(' ', '_')

        CODE_MAP[normalizedKey]?.let { entry ->
            return if (isEnglish) entry.en else entry.uk
        }

        // Cross-language lookup for already-stored Ukrainian or English canonical labels
        if (isEnglish) {
            UK_TO_EN[cleaned.lowercase()]?.let { return it }
        } else {
            EN_TO_UK[cleaned.lowercase()]?.let { return it }
        }

        // Fallback for unrecognized FB2 underscore codes like "some_subgenre"
        if (cleaned.contains('_') && cleaned.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' }) {
            val readable = cleaned.replace('_', ' ').replace(Regex("\\s+"), " ").trim()
            return readable.replaceFirstChar { it.uppercase() }.takeIf { it.isNotEmpty() }
        }

        return cleaned.replaceFirstChar { it.uppercase() }
    }

    /**
     * Normalizes a list of raw genre codes or EPUB subjects into a concise stored string
     * (at most [maxCount] distinct readable labels separated by ", ").
     */
    fun formatGenresForStorage(rawTags: List<String>, maxCount: Int = 2): String? {
        val unique = LinkedHashMap<String, String>()
        for (raw in rawTags) {
            val parts = raw.split(';', ',')
            for (part in parts) {
                val mapped = mapGenreLabel(part, isEnglish = false) ?: continue
                if (mapped.length > 42) continue
                val key = mapped.lowercase()
                if (!unique.containsKey(key)) {
                    unique[key] = mapped
                    if (unique.size >= maxCount) break
                }
            }
            if (unique.size >= maxCount) break
        }
        return unique.values.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }

    /**
     * Splits a stored genre string and localizes known labels to Ukrainian or English for UI chips.
     */
    fun displayGenres(storedGenre: String?, isEnglish: Boolean): List<String> {
        if (storedGenre.isNullOrBlank()) return emptyList()
        val unique = LinkedHashMap<String, String>()
        for (part in storedGenre.split(',', ';')) {
            val label = mapGenreLabel(part, isEnglish = isEnglish) ?: continue
            val key = label.lowercase()
            if (!unique.containsKey(key)) {
                unique[key] = label
            }
        }
        return unique.values.take(2)
    }

    fun extractPublishYear(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return YEAR_REGEX.find(raw)?.groupValues?.getOrNull(1)
    }

    /**
     * Strips HTML/XML tags and decodes entities while preserving clean paragraph breaks.
     */
    fun cleanHtmlToParagraphs(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val withBreaks = raw
            .replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(Regex("</?(?:p|div|li|blockquote|h[1-6])[^>]*>", RegexOption.IGNORE_CASE), "\n\n")
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<empty-line\\s*/?>", RegexOption.IGNORE_CASE), "\n\n")
            .replace(Regex("<[^>]+>"), "")

        val decoded = decodeHtmlEntities(withBreaks)
        val paragraphs = decoded
            .split(Regex("\\n\\s*\\n+"))
            .map { para ->
                para.lines()
                    .map { it.replace(Regex("[ \\t\\u00A0]+"), " ").trim() }
                    .filter { it.isNotEmpty() }
                    .joinToString("\n")
            }
            .filter { it.isNotEmpty() }

        return paragraphs.takeIf { it.isNotEmpty() }?.joinToString("\n\n")
    }

    fun decodeHtmlEntities(input: String): String {
        var result = input
            .replace("&nbsp;", " ")
            .replace("&mdash;", "—")
            .replace("&ndash;", "–")
            .replace("&hellip;", "…")
            .replace("&laquo;", "«")
            .replace("&raquo;", "»")
            .replace("&ldquo;", "“")
            .replace("&rdquo;", "”")
            .replace("&lsquo;", "‘")
            .replace("&rsquo;", "’")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")

        // Decode decimal numeric entities like &#160; or &#8212;
        result = Regex("&#(\\d+);").replace(result) { match ->
            val code = match.groupValues[1].toIntOrNull()
            if (code != null && code in 32..0x10FFFF) {
                String(Character.toChars(code))
            } else {
                ""
            }
        }
        // Decode hex numeric entities like &#x2014;
        result = Regex("&#[xX]([0-9a-fA-F]+);").replace(result) { match ->
            val code = match.groupValues[1].toIntOrNull(16)
            if (code != null && code in 32..0x10FFFF) {
                String(Character.toChars(code))
            } else {
                ""
            }
        }
        return result
    }
}
