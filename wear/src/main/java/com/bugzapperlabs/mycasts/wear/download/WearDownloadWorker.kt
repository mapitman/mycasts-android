package com.bugzapperlabs.mycasts.wear.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.bugzapperlabs.mycasts.data.repository.FeedRepository
import com.bugzapperlabs.mycasts.wear.R
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.io.IOException

private const val TAG = "WearDownloadWorker"
private const val CHANNEL_ID = "downloads"
private const val NOTIFICATION_ID = 1
private const val MAX_ATTEMPTS = 5

/** Downloads one episode to the watch and records its path (issue #324). */
@HiltWorker
class WearDownloadWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val feedRepository: FeedRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val itemId = inputData.getString(KEY_ITEM_ID) ?: return Result.failure()
        val item = feedRepository.getItem(itemId) ?: return Result.failure()
        val url = item.enclosureUrl ?: return Result.failure()

        // Lets a long download outlive WorkManager's ten-minute limit. Android can refuse this for
        // work started in the background, and the download is still worth attempting then.
        runCatching { setForeground(foregroundInfo(item.title)) }
            .onFailure { Log.w(TAG, "Downloading without a foreground service", it) }

        val target = WearDownloadRepository.fileFor(applicationContext, itemId)
        return try {
            EpisodeFileDownloader().download(url, target)
            feedRepository.setDownloadedFilePath(itemId, target.path)
            feedRepository.setAutoDownloaded(itemId, inputData.getBoolean(KEY_AUTOMATIC, false))
            Result.success()
        } catch (e: IOException) {
            Log.w(TAG, "Download failed", e)
            if (runAttemptCount + 1 < MAX_ATTEMPTS) Result.retry() else Result.failure()
        }
    }

    private fun foregroundInfo(title: String?): ForegroundInfo {
        val name = applicationContext.getString(R.string.download_channel_name)
        applicationContext.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL_ID, name, NotificationManager.IMPORTANCE_LOW))
        val notification = Notification.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(name)
            .setContentText(title)
            .setOngoing(true)
            .build()
        return ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    }

    companion object {
        const val KEY_ITEM_ID = "itemId"
        const val KEY_AUTOMATIC = "automatic"
    }
}
