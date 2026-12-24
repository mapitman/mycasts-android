package com.bugzapperlabs.mycasts.playback

import android.content.Context
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(markerClass = [UnstableApi::class])
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StartPositionMediaSourceFactoryTest {

    private val factory = StartPositionMediaSourceFactory(DefaultMediaSourceFactory(ApplicationProvider.getApplicationContext<Context>()))

    private fun item(startPositionMs: Long) = MediaItem.Builder()
        .setUri("https://example.com/episode.mp3")
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setExtras(Bundle().apply { putLong(START_POSITION_MS_EXTRA_KEY, startPositionMs) })
                .build(),
        )
        .build()

    /** Prepares [source] and returns its timeline, which ProgressiveMediaSource publishes at once. */
    private fun timelineOf(source: MediaSource): Timeline {
        lateinit var timeline: Timeline
        val caller = MediaSource.MediaSourceCaller { _, t -> timeline = t }
        source.prepareSource(caller, null, PlayerId.UNSET)
        return timeline.also { source.releaseSource(caller) }
    }

    private fun Timeline.defaultPositionMs() = getWindow(0, Timeline.Window()).defaultPositionMs

    @Test
    fun `saved position becomes the default start position`() {
        assertEquals(90_000L, timelineOf(factory.createMediaSource(item(90_000L))).defaultPositionMs())
    }

    @Test
    fun `an unplayed episode starts at the beginning`() {
        assertEquals(0L, timelineOf(factory.createMediaSource(item(0L))).defaultPositionMs())
    }

    @Test
    fun `an in-place item update changes the default start position`() {
        val source = factory.createMediaSource(item(90_000L))
        val timeline = timelineOf(source)

        source.updateMediaItem(item(30_000L))

        assertEquals(30_000L, timeline.defaultPositionMs())
    }
}
