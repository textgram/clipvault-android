package com.clipvault.manager.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface ClipDao {
    @Query("SELECT * FROM clips ORDER BY isPinned DESC, timestamp DESC")
    fun getAllClips(): Flow<List<ClipItem>>

    @Query("SELECT * FROM clips WHERE content LIKE '%' || :query || '%' ORDER BY isPinned DESC, timestamp DESC")
    fun searchClips(query: String): Flow<List<ClipItem>>

    @Query("SELECT * FROM clips WHERE category = :category ORDER BY isPinned DESC, timestamp DESC")
    fun getClipsByCategory(category: String): Flow<List<ClipItem>>

    @Query("SELECT * FROM clips WHERE isPinned = 1 ORDER BY timestamp DESC")
    fun getPinnedClips(): Flow<List<ClipItem>>

    @Query("SELECT * FROM clips ORDER BY timestamp DESC LIMIT 1")
    suspend fun getLatest(): ClipItem?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(clip: ClipItem): Long

    @Update
    suspend fun update(clip: ClipItem)

    @Query("UPDATE clips SET timestamp = :timestamp WHERE id = :id")
    suspend fun updateTimestamp(id: Long, timestamp: Long)

    @Query("UPDATE clips SET isPinned = :pinned WHERE id = :id")
    suspend fun setPinned(id: Long, pinned: Boolean)

    @Delete
    suspend fun delete(clip: ClipItem)

    @Query("DELETE FROM clips WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM clips WHERE isPinned = 0")
    suspend fun deleteAllUnpinned()

    @Query("DELETE FROM clips")
    suspend fun deleteAll()

    @Query("DELETE FROM clips WHERE timestamp < :cutoff AND isPinned = 0")
    suspend fun deleteOlderThan(cutoff: Long)

    @Query("SELECT COUNT(*) FROM clips")
    fun getCount(): Flow<Int>

    @Query("SELECT * FROM clips WHERE content = :content LIMIT 1")
    suspend fun findByContent(content: String): ClipItem?
}
