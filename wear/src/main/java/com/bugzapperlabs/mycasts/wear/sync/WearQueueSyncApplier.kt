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
        // Each referenced feed's row must exist first -- feed_items.feedId is a FOREIGN KEY onto
        // feeds.id, so inserting a FeedItem before its parent Feed row exists would fail.
        // issue #328: an existing row is copied and only its synced fields changed, so that what
        // the watch records itself (its downloads) survives a sync.
        queue.distinctBy { it.feedId }.forEach { syncItem ->
            val feed = feedRepository.getFeed(syncItem.feedId) ?: Feed(id = syncItem.feedId)
            feedRepository.upsertSyncedFeed(feed.copy(title = syncItem.feedTitle, imageUrl = syncItem.artworkUrl))
        }
        feedRepository.replaceSyncedItems(
            queue.map { syncItem ->
                val synced = syncItem.toFeedItem()
                feedRepository.getItem(syncItem.itemId)?.copy(
                    feedId = synced.feedId,
                    title = synced.title,
                    imageUrl = synced.imageUrl,
                    enclosureUrl = synced.enclosureUrl,
                    enclosureType = synced.enclosureType,
                    enclosureDurationMs = synced.enclosureDurationMs,
                    enclosurePosition = synced.enclosurePosition,
                ) ?: synced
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
