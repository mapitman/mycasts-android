package com.bugzapperlabs.mycasts.wear.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG_DOWNLOAD = "episode-download"
private const val TAG_ITEM_PREFIX = "item:"

/** Queues episode downloads on the watch and reports which are under way (issue #324). */
@Singleton
class WearDownloadRepository @Inject constructor(@ApplicationContext private val context: Context) {
    private val workManager get() = WorkManager.getInstance(context)

    /** Downloads [itemId] as soon as the watch is on Wi-Fi. */
    fun download(itemId: String) {
        val request = OneTimeWorkRequestBuilder<WearDownloadWorker>()
            .setInputData(workDataOf(WearDownloadWorker.KEY_ITEM_ID to itemId))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
            .addTag(TAG_DOWNLOAD)
            .addTag(TAG_ITEM_PREFIX + itemId)
            .build()
        workManager.enqueueUniqueWork(TAG_ITEM_PREFIX + itemId, ExistingWorkPolicy.KEEP, request)
    }

    /** Ids of the episodes that are downloading or waiting for Wi-Fi. */
    fun observePendingIds(): Flow<Set<String>> =
        workManager.getWorkInfosByTagFlow(TAG_DOWNLOAD).map { infos ->
            infos.filterNot { it.state.isFinished }
                .flatMap { it.tags }
                .filter { it.startsWith(TAG_ITEM_PREFIX) }
                .map { it.removePrefix(TAG_ITEM_PREFIX) }
                .toSet()
        }

    companion object {
        /** The id comes from the phone, so it's hashed rather than used as a file name directly. */
        fun fileFor(context: Context, itemId: String): File =
            File(File(context.filesDir, "downloads"), UUID.nameUUIDFromBytes(itemId.toByteArray()).toString())
    }
}
