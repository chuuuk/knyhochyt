package ua.knyhochyt.reader.data.parser

import ua.knyhochyt.reader.data.local.BookFormat

data class BookMetadata(
    val title: String,
    val author: String,
    val seriesName: String? = null,
    val seriesIndex: Int? = null,
    val description: String? = null,
    val publishYear: String? = null,
    val genre: String? = null,
    val format: BookFormat,
    val coverBytes: ByteArray? = null,
    val coverExtension: String = "jpg",
    val estimatedTotalPages: Int = 1,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is BookMetadata) return false
        return title == other.title &&
            author == other.author &&
            seriesName == other.seriesName &&
            seriesIndex == other.seriesIndex &&
            description == other.description &&
            publishYear == other.publishYear &&
            genre == other.genre &&
            format == other.format &&
            coverBytes.contentEquals(other.coverBytes) &&
            coverExtension == other.coverExtension &&
            estimatedTotalPages == other.estimatedTotalPages
    }

    override fun hashCode(): Int {
        var result = title.hashCode()
        result = 31 * result + author.hashCode()
        result = 31 * result + (seriesName?.hashCode() ?: 0)
        result = 31 * result + (seriesIndex ?: 0)
        result = 31 * result + (description?.hashCode() ?: 0)
        result = 31 * result + (publishYear?.hashCode() ?: 0)
        result = 31 * result + (genre?.hashCode() ?: 0)
        result = 31 * result + format.hashCode()
        result = 31 * result + (coverBytes?.contentHashCode() ?: 0)
        result = 31 * result + coverExtension.hashCode()
        result = 31 * result + estimatedTotalPages
        return result
    }
}

data class ReaderPreviewContent(
    val chapterTitle: String,
    val paragraphs: List<String>,
)

internal fun cleanTitleFromFilename(filename: String): String {
    val withoutExt = filename
        .removeSuffix(".fb2.zip")
        .removeSuffix(".FB2.ZIP")
        .substringBeforeLast('.')
        .replace('_', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()
    return withoutExt.ifBlank { "Без назви" }
}

internal fun guessImageExtension(nameOrMime: String?): String {
    val lower = nameOrMime?.lowercase().orEmpty()
    return when {
        lower.contains("png") -> "png"
        lower.contains("webp") -> "webp"
        else -> "jpg"
    }
}
