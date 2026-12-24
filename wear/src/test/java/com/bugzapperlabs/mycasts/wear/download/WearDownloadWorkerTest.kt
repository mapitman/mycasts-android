package com.bugzapperlabs.mycasts.wear.download

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.bugzapperlabs.mycasts.data.local.AppDatabase
import com.bugzapperlabs.mycasts.data.local.Feed
import com.bugzapperlabs.mycasts.data.local.FeedItem
import com.bugzapperlabs.mycasts.data.repository.FeedRepository
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class WearDownloadWorkerTest {
    @get:Rule
    val server = MockWebServer()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var feedRepository: FeedRepository

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        feedRepository = FeedRepository(db.feedDao(), db.feedItemDao(), db.queueDao())
        runBlocking {
            feedRepository.upsertSyncedFeed(Feed(id = 1L, title = "A Feed"))
            feedRepository.insertItems(
                listOf(FeedItem(id = "ep-1", feedId = 1L, enclosureUrl = server.url("/1.mp3").toString())),
            )
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun run(itemId: String = "ep-1", attempt: Int = 0, automatic: Boolean = false): ListenableWorker.Result {
        val factory = object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters) =
                WearDownloadWorker(appContext, workerParameters, feedRepository)
        }
        val worker = TestListenableWorkerBuilder<WearDownloadWorker>(context)
            .setInputData(
                workDataOf(WearDownloadWorker.KEY_ITEM_ID to itemId, WearDownloadWorker.KEY_AUTOMATIC to automatic),
            )
            .setRunAttemptCount(attempt)
            .setWorkerFactory(factory)
            .build()
        return runBlocking { worker.doWork() }
    }

    private fun recordedPath() = runBlocking { feedRepository.getItem("ep-1")?.downloadedFilePath }

    @Test
    fun success_recordsTheDownloadedFile() {
        server.enqueue(MockResponse().setBody("audio"))

        assertEquals(ListenableWorker.Result.success(), run())
        assertEquals("audio", File(recordedPath()!!).readText())
    }

    @Test
    fun success_recordsWhetherTheDownloadWasAutomatic() {
        server.enqueue(MockResponse().setBody("audio"))

        run(automatic = true)

        assertEquals(true, runBlocking { feedRepository.getItem("ep-1")?.autoDownloaded })
    }

    @Test
    fun serverError_retriesWithoutRecordingAnything() {
        server.enqueue(MockResponse().setResponseCode(500))

        assertEquals(ListenableWorker.Result.retry(), run())
        assertNull(recordedPath())
    }

    @Test
    fun serverError_onTheLastAttempt_givesUp() {
        server.enqueue(MockResponse().setResponseCode(500))

        assertEquals(ListenableWorker.Result.failure(), run(attempt = 4))
    }

    @Test
    fun unknownEpisode_fails() {
        assertEquals(ListenableWorker.Result.failure(), run(itemId = "gone"))
    }
}
