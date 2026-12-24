package com.bugzapperlabs.mycasts.wear.playback

import javax.inject.Inject
import javax.inject.Singleton

/** The episode [WearPlaybackService] has loaded, so that its file isn't deleted from under it
 *  (issue #325). */
@Singleton
class NowPlayingItem @Inject constructor() {
    @Volatile
    var itemId: String? = null
}
