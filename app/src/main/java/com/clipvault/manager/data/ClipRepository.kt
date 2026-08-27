package com.clipvault.manager.data

import kotlinx.coroutines.flow.Flow

class ClipRepository(private val dao: ClipDao) {
    fun getAllClips(): Flow<List<ClipItem>> = dao.getAllClips()
    fun searchClips(query: String): Flow<List<ClipItem>> = dao.searchClips(query)
    fun getClipsByCategory(category: String): Flow<List<ClipItem>> = dao.getClipsByCategory(category)
    fun getPinnedClips(): Flow<List<ClipItem>> = dao.getPinnedClips()
    fun getCount(): Flow<Int> = dao.getCount()

    suspend fun insert(content: String): Long {
        val trimmed = content.trim()
        if (trimmed.isEmpty()) return -1
        if (trimmed.length > 50000) return -1
        val existing = dao.findByContent(trimmed)
        if (existing != null) {
            dao.updateTimestamp(existing.id, System.currentTimeMillis())
            return existing.id
        }
        val category = ClipCategory.detect(trimmed).name
        val item = ClipItem(
            content = trimmed,
            category = category,
            charCount = trimmed.length,
            wordCount = trimmed.split("\\s+".toRegex()).filter { it.isNotBlank() }.size,
            timestamp = System.currentTimeMillis()
        )
        return dao.insert(item)
    }

    suspend fun update(item: ClipItem) = dao.update(item)
    suspend fun delete(item: ClipItem) = dao.delete(item)
    suspend fun deleteById(id: Long) = dao.deleteById(id)
    suspend fun setPinned(id: Long, pinned: Boolean) = dao.setPinned(id, pinned)
    suspend fun deleteAllUnpinned() = dao.deleteAllUnpinned()
    suspend fun deleteAll() = dao.deleteAll()
    suspend fun deleteOlderThan(cutoff: Long) = dao.deleteOlderThan(cutoff)
}
