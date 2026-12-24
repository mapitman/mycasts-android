package com.bugzapperlabs.mycasts.wear.playback

import com.bugzapperlabs.mycasts.data.local.FeedItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The watch plays its own downloaded file when it has one, and streams otherwise (issue #324). */
class WearPlaybackUrlResolverTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun resolve_returnsEnclosureUrl() {
        val item = FeedItem(id = "ep-1", feedId = 1L, enclosureUrl = "https://example.com/1.mp3")

        assertEquals("https://example.com/1.mp3", WearPlaybackUrlResolver.resolve(item))
    }

    @Test
    fun resolve_noEnclosureUrl_returnsNull() {
        val item = FeedItem(id = "ep-1", feedId = 1L, enclosureUrl = null)

        assertNull(WearPlaybackUrlResolver.resolve(item))
    }

    @Test
    fun resolve_prefersDownloadedFile() {
        val file = tempFolder.newFile("ep-1.mp3")
        val item = FeedItem(id = "ep-1", feedId = 1L, enclosureUrl = "https://example.com/1.mp3", downloadedFilePath = file.path)

        assertEquals(file.path, WearPlaybackUrlResolver.resolve(item))
    }

    @Test
    fun resolve_missingDownloadedFile_streams() {
        val item = FeedItem(
            id = "ep-1", feedId = 1L,
            enclosureUrl = "https://example.com/1.mp3",
            downloadedFilePath = "/local/deleted.mp3",
        )

        assertEquals("https://example.com/1.mp3", WearPlaybackUrlResolver.resolve(item))
    }
}
