package ua.knyhochyt.reader.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface BookDao {
    @Query("SELECT * FROM books ORDER BY lastReadTimestamp DESC, id DESC")
    fun observeAllBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books")
    suspend fun getAllBooksOnce(): List<BookEntity>

    @Query("SELECT COUNT(*) FROM books WHERE status = 'READING'")
    suspend fun countReadingBooks(): Int

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    fun observeBookById(bookId: Long): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    suspend fun getBookById(bookId: Long): BookEntity?

    @Query("SELECT * FROM books WHERE uriString = :uriString LIMIT 1")
    suspend fun getBookByUri(uriString: String): BookEntity?

    @Query("SELECT * FROM books ORDER BY lastReadTimestamp DESC LIMIT 1")
    suspend fun getMostRecentBook(): BookEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(book: BookEntity): Long

    @Update
    suspend fun update(book: BookEntity)

    @Query(
        """
        UPDATE books
        SET currentChapterIndex = :chapterIndex,
            currentPage = :currentPage,
            totalPages = :totalPages,
            status = :status,
            lastReadTimestamp = :timestamp,
            currentCharOffset = :charOffset
        WHERE id = :bookId
        """,
    )
    suspend fun updateReadingProgress(
        bookId: Long,
        chapterIndex: Int,
        currentPage: Int,
        totalPages: Int,
        status: BookStatus,
        timestamp: Long,
        charOffset: Int,
    )

    @Query(
        """
        UPDATE books
        SET description = :description,
            publishYear = :publishYear,
            genre = :genre
        WHERE id = :bookId
        """,
    )
    suspend fun updateBookMetadataDetails(
        bookId: Long,
        description: String?,
        publishYear: String?,
        genre: String?,
    )

    @Query("UPDATE books SET coverPath = :coverPath WHERE id = :bookId")
    suspend fun updateBookCoverPath(bookId: Long, coverPath: String?)

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteById(bookId: Long)
}
