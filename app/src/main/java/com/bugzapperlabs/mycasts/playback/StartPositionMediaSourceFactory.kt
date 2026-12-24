package com.bugzapperlabs.mycasts.playback

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.source.ForwardingTimeline
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.WrappingMediaSource

/**
 * Makes each item's [START_POSITION_MS_EXTRA_KEY] its default start position (issue #319).
 * ExoPlayer starts a window at its default position when it advances to it on its own, so it
 * buffers the next episode from the saved position. Seeking after the transition instead (the
 * earlier issue #287 approach) let the episode's beginning play for a moment first.
 */
@OptIn(markerClass = [UnstableApi::class])
internal class StartPositionMediaSourceFactory(
    private val delegate: MediaSource.Factory,
) : MediaSource.Factory by delegate {

    override fun createMediaSource(mediaItem: MediaItem): MediaSource =
        StartPositionMediaSource(delegate.createMediaSource(mediaItem))
}

@OptIn(markerClass = [UnstableApi::class])
private class StartPositionMediaSource(source: MediaSource) : WrappingMediaSource(source) {

    override fun onChildSourceInfoRefreshed(newTimeline: Timeline) {
        refreshSourceInfo(
            object : ForwardingTimeline(newTimeline) {
                override fun getWindow(windowIndex: Int, window: Window, defaultPositionProjectionUs: Long): Window {
                    super.getWindow(windowIndex, window, defaultPositionProjectionUs)
                    // Read on each call: replaceMediaItems can update the item in place.
                    val startPositionMs = getMediaItem().mediaMetadata.extras?.getLong(START_POSITION_MS_EXTRA_KEY) ?: 0L
                    if (startPositionMs > 0L) window.defaultPositionUs = Util.msToUs(startPositionMs)
                    return window
                }
            },
        )
    }
}
