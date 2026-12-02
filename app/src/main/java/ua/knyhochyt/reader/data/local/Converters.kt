package ua.knyhochyt.reader.data.local

import androidx.room.TypeConverter

class Converters {
    @TypeConverter
    fun fromBookFormat(value: BookFormat): String = value.name

    @TypeConverter
    fun toBookFormat(value: String): BookFormat =
        BookFormat.entries.firstOrNull { it.name == value } ?: BookFormat.TXT

    @TypeConverter
    fun fromBookStatus(value: BookStatus): String = value.name

    @TypeConverter
    fun toBookStatus(value: String): BookStatus =
        BookStatus.entries.firstOrNull { it.name == value } ?: BookStatus.NEW

    @TypeConverter
    fun fromReaderFontFamily(value: ReaderFontFamily): String = value.name

    @TypeConverter
    fun toReaderFontFamily(value: String): ReaderFontFamily =
        ReaderFontFamily.entries.firstOrNull { it.name == value } ?: ReaderFontFamily.SERIF
}
