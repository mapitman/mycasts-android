package com.bugzapperlabs.mycasts.wear.download

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.bugzapperlabs.mycasts.data.local.AppDatabase
import com.bugzapperlabs.mycasts.data.local.Feed
import com.bugzapperlabs.mycasts.data.local.FeedItem
import com.bugzapperlabs.mycasts.data.local.QueueEntry
import com.bugzapperlabs.mycasts.data.repository.FeedRepository
import com.bugzapperlabs.mycasts.data.repository.QueueDownloadTrigger
import com.bugzapperlabs.mycasts.data.repository.QueueRepository
import com.bugzapperlabs.mycasts.data.settings.SettingsDataStore
import com.bugzapperlabs.mycasts.wear.playback.EpisodeFinisher
import com.bugzapperlabs.mycasts.wear.playback.NowPlayingItem
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WearDownloadRepositoryTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val nowPlaying = NowPlayingItem()
    private lateinit var db: AppDatabase
    private lateinit var feedRepository: FeedRepository
    private lateinit var settings: SettingsDataStore
    private lateinit var queueRepository: QueueRepository
    private lateinit var downloads: WearDownloadRepository

    @Before
    fun setUp() {
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        feedRepository = FeedRepository(db.feedDao(), db.feedItemDao(), db.queueDao())
        settings = SettingsDataStore(
            PreferenceDataStoreFactory.create(produceFile = { File(tempFolder.newFolder(), "test.preferences_pb") }),
        )
        val noTrigger = object : QueueDownloadTrigger {
            override suspend fun ensureDownloaded(item: FeedItem) = Unit
        }
        queueRepository = QueueRepository(db.queueDao(), feedRepository, noTrigger, settings)
        downloads = WearDownloadRepository(context, feedRepository, queueRepository, settings, nowPlaying)
        runBlocking {
            feedRepository.upsertSyncedFeed(Feed(id = 1L, title = "A Feed"))
            val ids = (1..7).map { "ep-$it" }
            feedRepository.insertItems(ids.map { FeedItem(id = it, feedId = 1L, enclosureUrl = "https://example.com/$it.mp3") })
            queueRepository.replaceQueueFromSync(ids.mapIndexed { index, id -> QueueEntry(id, index, 0L) })
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun work(id: String): WorkInfo? =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork("item:$id").get().lastOrNull { !it.state.isFinished }

    private suspend fun downloaded(id: String, automatic: Boolean): File {
        val file = WearDownloadRepository.fileFor(context, id)
        file.parentFile?.mkdirs()
        file.writeText("audio")
        feedRepository.setDownloadedFilePath(id, file.path)
        feedRepository.setAutoDownloaded(id, automatic)
        return file
    }

    @Test
    fun sync_queuesTheFirstFiveForWifiWhileCharging() = runBlocking {
        downloads.sync()

        (1..5).forEach {
            val constraints = work("ep-$it")!!.constraints
            assertEquals(NetworkType.UNMETERED, constraints.requiredNetworkType)
            assertTrue(constraints.requiresCharging())
        }
        assertNull(work("ep-6"))
    }

    @Test
    fun sync_afterAllowingCellular_updatesQueuedDownloads() = runBlocking {
        downloads.sync()
        settings.setAllowPodcastDownloadOnMobileData(true)

        downloads.sync()

        assertEquals(NetworkType.CONNECTED, work("ep-1")!!.constraints.requiredNetworkType)
    }

    @Test
    fun download_doesNotWaitForTheCharger_andSyncLeavesItThatWay() = runBlocking {
        downloads.sync()

        downloads.download("ep-1")
        downloads.sync()

        assertFalse(work("ep-1")!!.constraints.requiresCharging())
    }

    @Test
    fun sync_removesAutomaticDownloadsOutsideTheTopFive_keepingManualAndPlayingOnes() = runBlocking {
        val automatic = downloaded("ep-6", automatic = true)
        val manual = downloaded("ep-7", automatic = false)

        downloads.sync()

        assertFalse(automatic.exists())
        assertNull(feedRepository.getItem("ep-6")?.downloadedFilePath)
        assertTrue(manual.exists())

        val playing = downloaded("ep-6", automatic = true)
        nowPlaying.itemId = "ep-6"
        downloads.sync()

        assertTrue(playing.exists())
    }

    @Test
    fun sync_deletesFilesForEpisodesNoLongerInNextUp() = runBlocking {
        val orphan = WearDownloadRepository.fileFor(context, "gone").apply { parentFile?.mkdirs(); writeText("audio") }

        downloads.sync()

        assertFalse(orphan.exists())
    }

    @Test
    fun sync_clearsARecordWhoseFileIsMissing() = runBlocking {
        downloaded("ep-1", automatic = false).delete()

        downloads.sync()

        assertNull(feedRepository.getItem("ep-1")?.downloadedFilePath)
    }

    @Test
    fun delete_removesTheFileAndStopsAutomaticRedownload() = runBlocking {
        val file = downloaded("ep-1", automatic = true)

        downloads.delete("ep-1")
        downloads.sync()

        assertFalse(file.exists())
        assertNull(work("ep-1"))
    }

    @Test
    fun finishingAnEpisode_removesItsDownloadAndQueuesTheNextOne() = runBlocking {
        val file = downloaded("ep-1", automatic = false)
        feedRepository.setEnclosurePosition("ep-1", 12.0)

        EpisodeFinisher(feedRepository, queueRepository, downloads).finish("ep-1")

        assertFalse(file.exists())
        assertFalse(queueRepository.isQueued("ep-1"))
        assertNull(feedRepository.getItem("ep-1")?.enclosurePosition)
        assertNull(work("ep-1"))
        assertTrue(work("ep-6") != null)
    }
}
