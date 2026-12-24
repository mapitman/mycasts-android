package com.bugzapperlabs.mycasts.wear.sync

import com.bugzapperlabs.mycasts.data.local.Feed
import com.bugzapperlabs.mycasts.data.local.FeedItem
import com.bugzapperlabs.mycasts.data.local.QueueEntry
import com.bugzapperlabs.mycasts.data.repository.FeedRepository
import com.bugzapperlabs.mycasts.data.repository.QueueRepository
import com.bugzapperlabs.mycasts.sync.SyncQueueItem
import javax.inject.Inject

/**
 * Applies an incoming Next Up snapshot from the phone to the watch's own local database (issue
 * #276) -- the watch's [QueueRepository]/[FeedRepository] are a projection of the phone's, kept
 * current only by this, never by independent feed refresh or user edits.
 */
class WearQueueSyncApplier @Inject constructor(
    private val feedRepository: FeedRepository,
    private val queueRepository: QueueRepository,
) {
    suspend fun apply(queue: List<SyncQueueItem>) {
        // issue #324: both upserts below use REPLACE, which deletes and re-creates the row (and a
        // feed's deletion cascades to its items), so the watch's own download record has to be
        // read before either and written back.
        val existing = queue.mapNotNull { feedRepository.getItem(it.itemId) }.associateBy { it.id }
        // Each referenced feed's row must exist first -- feed_items.feedId is a FOREIGN KEY onto
        // feeds.id, so inserting a FeedItem before its parent Feed row exists would fail.
        queue.distinctBy { it.feedId }.forEach { syncItem ->
            feedRepository.upsertSyncedFeed(
                Feed(id = syncItem.feedId, title = syncItem.feedTitle, imageUrl = syncItem.artworkUrl),
            )
        }
        feedRepository.insertItems(
            queue.map { syncItem ->
                val previous = existing[syncItem.itemId]
                syncItem.toFeedItem().copy(
                    downloadedFilePath = previous?.downloadedFilePath,
                    autoDownloaded = previous?.autoDownloaded ?: false,
                )
            },
        )
        val entries = queue.sortedBy { it.orderIndex }.map { syncItem ->
            QueueEntry(itemId = syncItem.itemId, position = syncItem.orderIndex, addedAt = System.currentTimeMillis())
        }
        queueRepository.replaceQueueFromSync(entries)
    }
}

private fun SyncQueueItem.toFeedItem(): FeedItem = FeedItem(
    id = itemId,
    feedId = feedId,
    title = title,
    imageUrl = artworkUrl,
    enclosureUrl = enclosureUrl,
    // A non-null audio/* enclosureType is what FeedItem.isPodcastEpisode checks for -- every
    // synced item is by definition a playable episode already, streaming directly from
    // enclosureUrl on the watch's own connection.
    enclosureType = enclosureUrl?.let { "audio/*" },
    enclosureDurationMs = durationMs,
    enclosurePosition = positionMs?.let { it / 1000.0 },
)
