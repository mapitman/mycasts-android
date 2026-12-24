package com.bugzapperlabs.mycasts.wear.download

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class EpisodeFileDownloaderTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val server = MockWebServer()

    private fun download(response: MockResponse, maxBytes: Long = 100): File {
        server.enqueue(response)
        val target = File(tempFolder.root, "episode")
        runBlocking { EpisodeFileDownloader(maxBytes = maxBytes).download(server.url("/1.mp3").toString(), target) }
        return target
    }

    @Test
    fun download_writesTheWholeFile() {
        assertEquals("audio", download(MockResponse().setBody("audio")).readText())
    }

    @Test
    fun download_httpError_leavesNoFile() {
        assertThrows(IOException::class.java) { download(MockResponse().setResponseCode(404)) }

        assertEquals(emptyList<String>(), tempFolder.root.list()?.toList())
    }

    @Test
    fun download_overTheSizeCap_leavesNoFile() {
        assertThrows(IOException::class.java) { download(MockResponse().setBody("audio"), maxBytes = 3) }

        assertEquals(emptyList<String>(), tempFolder.root.list()?.toList())
    }
}
