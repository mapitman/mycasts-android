package com.bugzapperlabs.mycasts.wear.playback

import com.bugzapperlabs.mycasts.data.local.FeedItem
import java.io.File

/** The watch's own downloaded file when it is present (issue #324), otherwise [FeedItem.enclosureUrl]
 *  streamed over the watch's connection (issue #276). */
object WearPlaybackUrlResolver {
    fun resolve(item: FeedItem): String? =
        item.downloadedFilePath?.takeIf { File(it).isFile } ?: item.enclosureUrl
}
