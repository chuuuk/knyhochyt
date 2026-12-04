package ua.knyhochyt.reader.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class BookFormat {
    EPUB,
    FB2,
    TXT,
    PDF,
}

enum class BookStatus {
    NEW,
    READING,
    FINISHED,
}

@Entity(
    tableName = "books",
    indices = [
        Index(value = ["uriString"], unique = true),
        Index(value = ["seriesName"]),
        Index(value = ["status"]),
        Index(value = ["lastReadTimestamp"]),
    ],
)
data class BookEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val author: String,
    val seriesName: String? = null,
    val seriesIndex: Int? = null,
    val uriString: String,
    val format: BookFormat,
    val coverPath: String? = null,
    val description: String? = null,
    val publishYear: String? = null,
    val genre: String? = null,
    val status: BookStatus = BookStatus.NEW,
    val currentChapterIndex: Int = 0,
    val currentPage: Int = 0,
    val totalPages: Int = 1,
    val lastReadTimestamp: Long = 0L,
    val addedAtLaunchCount: Int = 0,
    val currentCharOffset: Int = NO_CHAR_OFFSET,
) {
    val progressPercent: Int
        get() = if (totalPages <= 0) {
            0
        } else {
            ((currentPage.coerceAtLeast(0).toFloat() / totalPages.toFloat()) * 100f)
                .toInt()
                .coerceIn(0, 100)
        }

    /**
     * Shows the "Нова" (New) badge only when the book has never been opened
     * and fewer than [NEW_BADGE_MAX_LAUNCHES] cold app launches have elapsed since it was added.
     */
    fun shouldShowNewBadge(currentAppLaunchCount: Int): Boolean {
        val isUnopened = currentPage <= 0 && status == BookStatus.NEW
        return isUnopened && (currentAppLaunchCount - addedAtLaunchCount) < NEW_BADGE_MAX_LAUNCHES
    }

    fun markedAsFinished(timestamp: Long = System.currentTimeMillis()): BookEntity {
        val safeTotal = totalPages.coerceAtLeast(1)
        return copy(
            status = BookStatus.FINISHED,
            currentPage = safeTotal,
            totalPages = safeTotal,
            lastReadTimestamp = timestamp,
        )
    }

    fun resetToNotStarted(): BookEntity = copy(
        status = BookStatus.NEW,
        currentChapterIndex = 0,
        currentPage = 0,
        lastReadTimestamp = 0L,
        currentCharOffset = NO_CHAR_OFFSET,
    )

    companion object {
        const val NEW_BADGE_MAX_LAUNCHES: Int = 3
        const val NO_CHAR_OFFSET: Int = -1
    }
}
