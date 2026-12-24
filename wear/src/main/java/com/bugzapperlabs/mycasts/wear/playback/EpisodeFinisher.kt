package com.bugzapperlabs.mycasts.wear.playback

import com.bugzapperlabs.mycasts.data.repository.FeedRepository
import com.bugzapperlabs.mycasts.data.repository.QueueRepository
import com.bugzapperlabs.mycasts.wear.download.WearDownloadRepository
import javax.inject.Inject

/** What happens when an episode has played to its end on the watch (issues #276, #325). Separate
 *  from [WearPlaybackService] so that it can be tested without a player. */
class EpisodeFinisher @Inject constructor(
    private val feedRepository: FeedRepository,
    private val queueRepository: QueueRepository,
    private val downloadRepository: WearDownloadRepository,
) {
    suspend fun finish(itemId: String) {
        queueRepository.remove(itemId)
        feedRepository.setEnclosurePosition(itemId, null)
        downloadRepository.delete(itemId) // issue #325
        downloadRepository.sync()
    }
}
