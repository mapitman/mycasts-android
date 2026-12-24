package com.bugzapperlabs.mycasts.wear.di

import com.bugzapperlabs.mycasts.data.local.FeedItem
import com.bugzapperlabs.mycasts.data.repository.QueueDownloadTrigger
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Inject

/** [QueueRepository]'s download-on-add trigger does nothing on the watch: the watch never adds to
 *  Next Up itself, and its downloads go through `WearDownloadRepository` (issue #324). */
class NoOpQueueDownloadTrigger @Inject constructor() : QueueDownloadTrigger {
    override suspend fun ensureDownloaded(item: FeedItem) = Unit
}

@Module
@InstallIn(SingletonComponent::class)
abstract class WearQueueModule {
    @Binds
    abstract fun bindQueueDownloadTrigger(impl: NoOpQueueDownloadTrigger): QueueDownloadTrigger
}
