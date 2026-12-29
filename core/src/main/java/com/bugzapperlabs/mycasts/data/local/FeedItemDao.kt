package com.bugzapperlabs.mycasts.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface FeedItemDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: FeedItem)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<FeedItem>)

    // issue #328: for the Wear OS sync, which must update existing rows in place.
    @Upsert
    suspend fun upsertAll(items: List<FeedItem>)

    @Query("DELETE FROM feed_items WHERE id NOT IN (:keptIds)")
    suspend fun deleteAllExcept(keptIds: List<String>)

    /** A one-shot snapshot of every item across every feed (issue #157), for a full backup
     *  export. */
    @Query("SELECT * FROM feed_items")
    suspend fun getAll(): List<FeedItem>

    @Update
    suspend fun update(item: FeedItem)

    /** Several in-place updates as one transaction (issue #302), for FeedUpdateEngine.persist. */
    @Update
    suspend fun updateAll(items: List<FeedItem>)

    @Delete
    suspend fun delete(item: FeedItem)

    @Delete
    suspend fun deleteAll(items: List<FeedItem>)

    @Query("SELECT * FROM feed_items WHERE feedId = :feedId ORDER BY publishDate DESC")
    fun observeByFeed(feedId: Long): Flow<List<FeedItem>>

    // Same query as observeByFeed, as a plain one-shot suspend read rather than a live Flow
    // subscription (issue #106) -- for callers that just need a snapshot (deduplicateItems,
    // trimToItemsToKeep), going through observeByFeed(...).first() means registering and then
    // immediately tearing down a Room InvalidationTracker observer for every single call, adding
    // needless overhead under FeedUpdateEngine.persist()'s heavy per-feed write load and removing
    // any dependency on that Flow's own emission timing for what's really just a direct query.
    @Query("SELECT * FROM feed_items WHERE feedId = :feedId ORDER BY publishDate DESC")
    suspend fun getByFeed(feedId: Long): List<FeedItem>

    @Query("SELECT * FROM feed_items WHERE feedId = :feedId AND isRead = 0 ORDER BY publishDate DESC")
    fun observeUnreadByFeed(feedId: Long): Flow<List<FeedItem>>

    @Query("SELECT * FROM feed_items WHERE feedId IN (:feedIds) ORDER BY publishDate DESC")
    fun observeByFeeds(feedIds: List<Long>): Flow<List<FeedItem>>

    @Query("SELECT * FROM feed_items WHERE feedId IN (:feedIds) AND isRead = 0 ORDER BY publishDate DESC")
    fun observeUnreadByFeeds(feedIds: List<Long>): Flow<List<FeedItem>>

    @Query("SELECT * FROM feed_items WHERE feedId = :feedId AND itemGuid = :itemGuid LIMIT 1")
    suspend fun findByItemGuid(feedId: Long, itemGuid: String): FeedItem?

    // Fallback lookup for FeedUpdateEngine.persist when a feed has changed an already-known
    // episode's itemGuid (issue #244) -- the enclosure url (the actual audio file) is a far more
    // stable identifier in practice than a guid, which some feeds regenerate wholesale after a
    // host/platform migration.
    @Query("SELECT * FROM feed_items WHERE feedId = :feedId AND enclosureUrl = :enclosureUrl LIMIT 1")
    suspend fun findByEnclosureUrl(feedId: Long, enclosureUrl: String): FeedItem?

    // Newest publishDate already known for this feed, queried before a refresh inserts anything
    // new (issue #238) -- lets the caller rank a genuinely new release against what the feed
    // already had, not just against the rest of this refresh's own new-item batch.
    @Query("SELECT MAX(publishDate) FROM feed_items WHERE feedId = :feedId")
    suspend fun getMaxPublishDate(feedId: Long): Long?

    @Query("SELECT * FROM feed_items WHERE id = :id")
    suspend fun getById(id: String): FeedItem?

    @Query("UPDATE feed_items SET enclosurePosition = :position WHERE id = :id")
    suspend fun setEnclosurePosition(id: String, position: Double?)

    @Query("UPDATE feed_items SET isRead = :isRead WHERE id = :id")
    suspend fun setRead(id: String, isRead: Boolean)

    @Query("UPDATE feed_items SET isRead = 1 WHERE feedId = :feedId")
    suspend fun markAllReadForFeed(feedId: Long)

    @Query("SELECT COUNT(*) FROM feed_items WHERE feedId = :feedId AND isRead = 0")
    fun observeUnreadCountForFeed(feedId: Long): Flow<Int>

    @Query("SELECT COUNT(*) FROM feed_items WHERE feedId IN (:feedIds) AND isRead = 0")
    fun observeUnreadCountForFeeds(feedIds: List<Long>): Flow<Int>

    @Query("SELECT COUNT(*) FROM feed_items WHERE isRead = 0")
    fun observeTotalUnreadCount(): Flow<Int>

    @Query("SELECT feedId, COUNT(*) as count FROM feed_items WHERE isRead = 0 GROUP BY feedId")
    fun observeUnreadCountsByFeed(): Flow<List<FeedUnreadCount>>

    @Query("UPDATE feed_items SET downloadedBytes = :bytes WHERE id = :id")
    suspend fun setDownloadedBytes(id: String, bytes: Long?)

    @Query("UPDATE feed_items SET downloadedFilePath = :path, downloadedBytes = NULL WHERE id = :id")
    suspend fun setDownloadedFilePath(id: String, path: String?)

    // issue #316: every item that claims a finished or in-progress download, so a launch-time
    // check can compare those claims with the files and jobs that actually exist.
    @Query("SELECT id, downloadedFilePath, downloadedBytes FROM feed_items WHERE downloadedFilePath IS NOT NULL OR downloadedBytes IS NOT NULL")
    suspend fun downloadRecords(): List<DownloadRecordRef>

    @Query("UPDATE feed_items SET downloadedFilePath = NULL, downloadedBytes = NULL WHERE id = :id")
    suspend fun clearDownloadRecord(id: String)

    @Query("UPDATE feed_items SET autoDownloaded = :autoDownloaded WHERE id = :id")
    suspend fun setAutoDownloaded(id: String, autoDownloaded: Boolean)

    // Only this feed's auto-downloaded, completed downloads, newest first, as eviction candidates
    // for Feed.maxDownloadsToKeep (issue #250) -- manually-downloaded episodes are never
    // candidates, see FeedItem.autoDownloaded. In-progress downloads (downloadedFilePath still
    // null) aren't candidates either, matching how observeDownloadedItems tells the two apart.
    @Query(
        """
        SELECT * FROM feed_items
        WHERE feedId = :feedId AND autoDownloaded = 1 AND downloadedFilePath IS NOT NULL
        ORDER BY publishDate DESC
        """,
    )
    suspend fun autoDownloadedItemsForFeed(feedId: Long): List<FeedItem>

    // A download in progress has downloadedBytes set (cleared to NULL once downloadedFilePath is
    // set, see setDownloadedFilePath) -- either one present means "has a download" (issue #69).
    @Query(
        """
        SELECT feed_items.*, COALESCE(feeds.userTitle, feeds.title) AS feedTitle, feeds.imageUrl AS feedImageUrl
        FROM feed_items
        INNER JOIN feeds ON feeds.id = feed_items.feedId
        WHERE feed_items.downloadedFilePath IS NOT NULL OR feed_items.downloadedBytes IS NOT NULL
        ORDER BY feed_items.publishDate DESC
        """,
    )
    fun observeDownloadedItems(): Flow<List<DownloadedEpisode>>

    // Callers guard against an empty [ids] themselves (issue #161) -- an empty Room `IN ()` list
    // still matches nothing, but skipping the query entirely avoids registering a live observer
    // for a result that's already known to be empty.
    @Query("SELECT DISTINCT feedId FROM feed_items WHERE id IN (:ids)")
    fun observeFeedIdsForItemIds(ids: List<String>): Flow<List<Long>>

    // Which of [ids] still correspond to a real row (issue #166) -- FeedUpdateEngine.persist can
    // report an id as newly inserted and then delete it again via trimToItemsToKeep within that
    // same call (e.g. a feed's first fetch pulling in its whole back catalog before trimming back
    // down to itemsToKeep), so a caller tracking "new" ids across refreshes needs to periodically
    // re-check which of them are still real before trusting a raw count of that set.
    @Query("SELECT id FROM feed_items WHERE id IN (:ids)")
    suspend fun existingIds(ids: List<String>): List<String>

    // Candidates for EnclosureDownloadRepository.recoverOrphanedDownloads (issue #234): every item
    // not currently tracked as downloaded/downloading, checked against files actually present on
    // disk -- deliberately not scoped to autoDownloaded=true/false, since #234 could have wiped
    // either kind's bookkeeping.
    // Selects just the columns the callers use (issue #302) -- a full row also carries the
    // item's description, which can run to hundreds of KB, for every episode in the database.
    @Query("SELECT id, enclosureUrl, enclosureType FROM feed_items WHERE enclosureUrl IS NOT NULL AND downloadedFilePath IS NULL AND downloadedBytes IS NULL")
    suspend fun itemsMissingDownloadWithEnclosure(): List<EnclosureRef>

    // Every episode a downloaded file could legitimately belong to (issue #234), regardless of
    // its own current download state -- EnclosureDownloadRepository.cleanUpOrphanedDownloadFiles
    // computes each one's expected on-disk filename from this set to find files matching no known
    // episode at all (as opposed to itemsMissingDownloadWithEnclosure's narrower "known episode,
    // lost its own download record" case).
    @Query("SELECT id, enclosureUrl, enclosureType FROM feed_items WHERE enclosureUrl IS NOT NULL")
    suspend fun itemsWithEnclosure(): List<EnclosureRef>
}
