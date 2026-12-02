package ua.knyhochyt.reader.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class ReaderFontFamily {
    SERIF,
    SANS_SERIF,
}

/**
 * Singleton entity storing the global reading style and manual orientation lock.
 */
@Entity(tableName = "global_reader_style")
data class GlobalReaderStyleEntity(
    @PrimaryKey
    val id: Int = SINGLETON_ID,
    val themeId: String = "cream",
    val warmFilterPercent: Int = 10,
    val fontFamily: ReaderFontFamily = ReaderFontFamily.SERIF,
    val fontSizeSp: Int = 17,
    val lineHeightMultiplier: Float = 1.62f,
    val sideMarginDp: Int = 18,
    val isLandscape: Boolean = false,
) {
    companion object {
        const val SINGLETON_ID: Int = 1
    }
}
