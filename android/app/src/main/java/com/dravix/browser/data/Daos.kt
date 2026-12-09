package com.dravix.browser.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<Bookmark>>

    @Query("SELECT * FROM bookmarks")
    suspend fun all(): List<Bookmark>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bookmark: Bookmark)

    @Query("DELETE FROM bookmarks WHERE url = :url")
    suspend fun deleteByUrl(url: String)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY visitedAt DESC LIMIT 500")
    fun observeRecent(): Flow<List<HistoryEntry>>

    @Insert
    suspend fun insert(entry: HistoryEntry)

    /** Keeps the table bounded: only the newest 5000 visits are stored. */
    @Query("DELETE FROM history WHERE id NOT IN (SELECT id FROM history ORDER BY visitedAt DESC LIMIT 5000)")
    suspend fun trim()

    @Query("DELETE FROM history WHERE visitedAt >= :since")
    suspend fun deleteSince(since: Long)

    @Query("DELETE FROM history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM history")
    suspend fun clearAll()
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<DownloadItem>>

    @Insert
    suspend fun insert(item: DownloadItem)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM downloads")
    suspend fun clearAll()
}

@Dao
interface FilterListDao {
    @Query("SELECT * FROM filter_lists ORDER BY isBuiltIn DESC, id ASC")
    fun observeAll(): Flow<List<FilterList>>

    @Query("SELECT * FROM filter_lists WHERE enabled = 1")
    suspend fun enabled(): List<FilterList>

    @Query("SELECT * FROM filter_lists")
    suspend fun all(): List<FilterList>

    @Query("SELECT COUNT(*) FROM filter_lists")
    suspend fun count(): Int

    @Insert
    suspend fun insert(list: FilterList): Long

    @Query("UPDATE filter_lists SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: Long, enabled: Boolean)

    @Query("UPDATE filter_lists SET lastUpdated = :time WHERE id = :id")
    suspend fun setUpdated(id: Long, time: Long)

    @Query("UPDATE filter_lists SET ruleCount = :count WHERE id = :id")
    suspend fun setRuleCount(id: Long, count: Int)

    @Query("DELETE FROM filter_lists WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteCustom(id: Long)
}

@Dao
interface SitePermissionDao {
    @Query("SELECT * FROM site_permissions ORDER BY origin ASC, feature ASC")
    fun observeAll(): Flow<List<SitePermission>>

    @Query("SELECT * FROM site_permissions")
    suspend fun all(): List<SitePermission>

    @Query("SELECT * FROM site_permissions WHERE origin = :origin AND feature = :feature LIMIT 1")
    suspend fun find(origin: String, feature: String): SitePermission?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(permission: SitePermission)

    @Query("DELETE FROM site_permissions WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM site_permissions")
    suspend fun clearAll()
}
