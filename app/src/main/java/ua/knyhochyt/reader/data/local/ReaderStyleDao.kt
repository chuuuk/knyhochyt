package ua.knyhochyt.reader.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ReaderStyleDao {
    @Query("SELECT * FROM global_reader_style WHERE id = ${GlobalReaderStyleEntity.SINGLETON_ID} LIMIT 1")
    fun observeStyle(): Flow<GlobalReaderStyleEntity?>

    @Query("SELECT * FROM global_reader_style WHERE id = ${GlobalReaderStyleEntity.SINGLETON_ID} LIMIT 1")
    suspend fun getStyle(): GlobalReaderStyleEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(style: GlobalReaderStyleEntity)
}
