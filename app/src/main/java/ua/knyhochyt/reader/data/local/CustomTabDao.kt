package ua.knyhochyt.reader.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CustomTabDao {
    @Query("SELECT * FROM custom_tabs ORDER BY sortOrder ASC, id ASC")
    fun observeCustomTabs(): Flow<List<CustomTabEntity>>

    @Query("SELECT * FROM custom_tabs ORDER BY sortOrder ASC, id ASC")
    suspend fun getCustomTabsOnce(): List<CustomTabEntity>

    @Query("SELECT * FROM book_custom_tabs")
    fun observeAllMemberships(): Flow<List<BookCustomTabCrossRef>>

    @Query("SELECT * FROM book_custom_tabs")
    suspend fun getAllMembershipsOnce(): List<BookCustomTabCrossRef>

    @Query("SELECT MAX(sortOrder) FROM custom_tabs")
    suspend fun getMaxSortOrder(): Int?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTab(tab: CustomTabEntity): Long

    @Query("UPDATE custom_tabs SET name = :newName WHERE id = :tabId")
    suspend fun renameTab(tabId: Long, newName: String)

    @Query("DELETE FROM custom_tabs WHERE id = :tabId")
    suspend fun deleteTab(tabId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addBookToTab(crossRef: BookCustomTabCrossRef)

    @Query("DELETE FROM book_custom_tabs WHERE bookId = :bookId AND tabId = :tabId")
    suspend fun removeBookFromTab(bookId: Long, tabId: Long)

    @Query("SELECT EXISTS(SELECT 1 FROM book_custom_tabs WHERE bookId = :bookId AND tabId = :tabId)")
    suspend fun isBookInTab(bookId: Long, tabId: Long): Boolean
}
