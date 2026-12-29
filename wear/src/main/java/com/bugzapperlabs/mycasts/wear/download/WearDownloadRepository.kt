package com.bugzapperlabs.mycasts.wear.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.bugzapperlabs.mycasts.data.local.FeedItem
import com.bugzapperlabs.mycasts.data.repository.FeedRepository
import com.bugzapperlabs.mycasts.data.repository.QueueRepository
import com.bugzapperlabs.mycasts.data.settings.SettingsDataStore
import com.bugzapperlabs.mycasts.wear.playback.NowPlayingItem
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG_DOWNLOAD = "episode-download"
private const val TAG_AUTO = "automatic"
private const val TAG_ITEM_PREFIX = "item:"
private const val PREFERENCES = "downloads"
private const val KEY_DECLINED = "declinedItemIds"
private const val ABANDONED_PART_AGE_MS = 24 * 60 * 60 * 1000L

/** How many episodes at the front of Next Up are downloaded automatically (issue #325). */
internal const val AUTO_DOWNLOAD_COUNT = 5

/** Queues and removes episode downloads on the watch (issues #324, #325). */
@Singleton
class WearDownloadRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val feedRepository: FeedRepository,
    private val queueRepository: QueueRepository,
    private val settingsDataStore: SettingsDataStore,
    private val nowPlaying: NowPlayingItem,
) {
    private val workManager get() = WorkManager.getInstance(context)
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val mutex = Mutex()

    /** Downloads [itemId] as soon as the network allows, without waiting for the charger. */
    suspend fun download(itemId: String) {
        setDeclined(declinedIds() - itemId)
        // REPLACE, so a tap overrides an automatic download still waiting for the charger.
        workManager.enqueueUniqueWork(TAG_ITEM_PREFIX + itemId, ExistingWorkPolicy.REPLACE, request(itemId, automatic = false))
    }

    /** Deletes [itemId]'s download, and stops it being downloaded automatically again: on the
     *  user's request, or once the episode is finished. */
    suspend fun delete(itemId: String) {
        setDeclined(declinedIds() + itemId)
        remove(itemId)
    }

    /**
     * Brings the downloads in line with Next Up (issue #325): the first [AUTO_DOWNLOAD_COUNT]
     * episodes are queued for download, automatic downloads outside them are removed, and so is
     * any file for an episode that has left Next Up, since the watch can no longer play it. The
     * loaded episode is never removed.
     */
    suspend fun sync() = mutex.withLock {
        val queue = queueRepository.observeQueue().first().map { it.item }
        val queuedIds = queue.map { it.id }.toSet()
        val wanted = queue.take(AUTO_DOWNLOAD_COUNT)
        val wantedIds = wanted.map { it.id }.toSet()
        val playing = nowPlaying.itemId
        setDeclined(declinedIds().intersect(queuedIds))

        feedRepository.downloadRecords().forEach { record ->
            val path = record.downloadedFilePath ?: return@forEach
            if (!File(path).isFile) {
                feedRepository.clearDownloadRecord(record.id)
            } else if (record.id != playing) {
                val automatic = feedRepository.getItem(record.id)?.autoDownloaded == true
                if (record.id !in queuedIds || (automatic && record.id !in wantedIds)) remove(record.id)
            }
        }
        deleteUnreferencedFiles(queuedIds + listOfNotNull(playing))

        val pending = pendingWork()
        pending.forEach { info ->
            val id = info.itemId() ?: return@forEach
            val unwanted = if (TAG_AUTO in info.tags) id !in wantedIds else id !in queuedIds
            if (unwanted && id != playing) workManager.cancelUniqueWork(TAG_ITEM_PREFIX + id)
        }

        val manual = pending.filterNot { TAG_AUTO in it.tags }.mapNotNull { it.itemId() }.toSet()
        val declined = declinedIds()
        wanted.filter { it.needsDownload() && it.id !in manual && it.id !in declined }.forEach { item ->
            val request = request(item.id, automatic = true)
            val queued = pending.firstOrNull { it.itemId() == item.id }
            // Replaced only when the cellular setting has changed the network it needs, so that a
            // running download isn't restarted by every sync.
            val outdated = queued != null &&
                queued.constraints.requiredNetworkType != requiredNetwork()
            val policy = if (outdated) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
            workManager.enqueueUniqueWork(TAG_ITEM_PREFIX + item.id, policy, request)
        }
    }

    /** Ids the download button is busy for: running, or asked for and waiting for the network. An
     *  automatic download still waiting for the charger isn't one, so a tap can override it. */
    fun observePendingIds(): Flow<Set<String>> =
        workManager.getWorkInfosByTagFlow(TAG_DOWNLOAD).map { infos ->
            infos.filter { !it.state.isFinished && (TAG_AUTO !in it.tags || it.state == WorkInfo.State.RUNNING) }
                .mapNotNull { it.itemId() }
                .toSet()
        }

    private suspend fun pendingWork() =
        workManager.getWorkInfosByTagFlow(TAG_DOWNLOAD).first().filterNot { it.state.isFinished }

    private fun WorkInfo.itemId() = tags.firstOrNull { it.startsWith(TAG_ITEM_PREFIX) }?.removePrefix(TAG_ITEM_PREFIX)

    private fun FeedItem.needsDownload() =
        enclosureUrl != null && downloadedFilePath?.let { File(it).isFile } != true

    private suspend fun requiredNetwork(): NetworkType =
        if (settingsDataStore.settings.first().allowPodcastDownloadOnMobileData) NetworkType.CONNECTED else NetworkType.UNMETERED

    private suspend fun request(itemId: String, automatic: Boolean): OneTimeWorkRequest {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(requiredNetwork())
            .setRequiresCharging(automatic)
            .build()
        val builder = OneTimeWorkRequestBuilder<WearDownloadWorker>()
            .setInputData(
                workDataOf(WearDownloadWorker.KEY_ITEM_ID to itemId, WearDownloadWorker.KEY_AUTOMATIC to automatic),
            )
            .setConstraints(constraints)
            .addTag(TAG_DOWNLOAD)
            .addTag(TAG_ITEM_PREFIX + itemId)
        if (automatic) builder.addTag(TAG_AUTO)
        return builder.build()
    }

    private suspend fun remove(itemId: String) {
        workManager.cancelUniqueWork(TAG_ITEM_PREFIX + itemId)
        fileFor(context, itemId).delete()
        feedRepository.clearDownloadRecord(itemId)
    }

    /** A sync deletes the rows of episodes no longer in Next Up, and their download records with
     *  them, so their files have to be found on disk. */
    private fun deleteUnreferencedFiles(keptIds: Set<String>) {
        val kept = keptIds.map { fileFor(context, it).name }.toSet()
        val abandonedBefore = System.currentTimeMillis() - ABANDONED_PART_AGE_MS
        downloadDirectory(context).listFiles()?.forEach { file ->
            val partial = file.name.endsWith(".part")
            if (if (partial) file.lastModified() < abandonedBefore else file.name !in kept) file.delete()
        }
    }

    private fun declinedIds(): Set<String> = preferences.getStringSet(KEY_DECLINED, null).orEmpty()

    private fun setDeclined(ids: Set<String>) = preferences.edit().putStringSet(KEY_DECLINED, ids).apply()

    companion object {
        private fun downloadDirectory(context: Context) = File(context.filesDir, "downloads")

        /** The id comes from the phone, so it's hashed rather than used as a file name directly. */
        fun fileFor(context: Context, itemId: String): File =
            File(downloadDirectory(context), UUID.nameUUIDFromBytes(itemId.toByteArray()).toString())
    }
}
