package com.bugzapperlabs.mycasts.data.settings

import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject

private const val TAG = "SettingsDataStore"

class SettingsDataStore @Inject constructor(private val dataStore: DataStore<Preferences>) {
    val settings: Flow<AppSettings> = dataStore.data.map { prefs ->
        AppSettings(
            updateIntervalMinutes = prefs[Keys.UPDATE_INTERVAL_MINUTES] ?: AppSettings().updateIntervalMinutes,
            fontSize = prefs[Keys.FONT_SIZE_SCALE] ?: AppSettings().fontSize,
            enableImageDisplay = prefs[Keys.ENABLE_IMAGE_DISPLAY] ?: AppSettings().enableImageDisplay,
            maxItemsPerFeed = prefs[Keys.MAX_ARTICLES] ?: AppSettings().maxItemsPerFeed,
            feedRefreshConcurrency = prefs[Keys.FEED_REFRESH_CONCURRENCY] ?: AppSettings().feedRefreshConcurrency,
            defaultToAllItemsView = prefs[Keys.DEFAULT_TO_ALL_ARTICLE_VIEW]
                ?: AppSettings().defaultToAllItemsView,
            allowPodcastDownloadOnBattery = prefs[Keys.ALLOW_PODCAST_DOWNLOAD_ON_BATTERY]
                ?: AppSettings().allowPodcastDownloadOnBattery,
            allowPodcastDownloadOnMobileData = prefs[Keys.ALLOW_PODCAST_DOWNLOAD_ON_MOBILE_DATA]
                ?: AppSettings().allowPodcastDownloadOnMobileData,
            downloadOnAddToNextUp = prefs[Keys.DOWNLOAD_ON_ADD_TO_NEXT_UP] ?: AppSettings().downloadOnAddToNextUp,
            // issue #222: a new key, not a reuse of the old ALLOW_PODCAST_STREAMING key -- the
            // semantics inverted (a persistent pre-emptive block became a "skip the warning"
            // opt-in), so carrying an old value over under the new meaning would misrepresent
            // what the user actually chose. An existing install just starts seeing the new
            // play-time warning instead, which is the whole point of this change.
            alwaysAllowPodcastStreamingOnMobileData = prefs[Keys.ALWAYS_ALLOW_PODCAST_STREAMING]
                ?: AppSettings().alwaysAllowPodcastStreamingOnMobileData,
            autoDeleteFinishedDownloads = prefs[Keys.AUTO_DELETE_FINISHED_DOWNLOADS]
                ?: AppSettings().autoDeleteFinishedDownloads,
            notifyOnNewItems = prefs[Keys.NOTIFY_ON_NEW_ITEMS] ?: AppSettings().notifyOnNewItems,
            lastImportUrl = prefs[Keys.LAST_IMPORT_URL],
            lastFeedUpdateEpochMillis = prefs[Keys.LAST_FEED_UPDATE_EPOCH_MILLIS],
            lastPlayingFeedId = prefs[Keys.LAST_PLAYING_FEED_ID],
            lastPlayingItemId = prefs[Keys.LAST_PLAYING_ITEM_ID],
            batteryOptimizationPromptShown = prefs[Keys.BATTERY_OPTIMIZATION_PROMPT_SHOWN]
                ?: AppSettings().batteryOptimizationPromptShown,
            notificationPermissionPromptShown = prefs[Keys.NOTIFICATION_PERMISSION_PROMPT_SHOWN]
                ?: AppSettings().notificationPermissionPromptShown,
            addDefaultFeedsPromptShown = prefs[Keys.ADD_DEFAULT_FEEDS_PROMPT_SHOWN]
                ?: AppSettings().addDefaultFeedsPromptShown,
            podcastIndexApiKey = prefs[Keys.PODCAST_INDEX_API_KEY],
            podcastIndexApiSecret = prefs[Keys.PODCAST_INDEX_API_SECRET],
            useDeviceThemeColors = prefs[Keys.USE_DEVICE_THEME_COLORS] ?: AppSettings().useDeviceThemeColors,
            pendingNewEpisodeIds = prefs[Keys.PENDING_NEW_EPISODE_IDS] ?: AppSettings().pendingNewEpisodeIds,
            newEpisodeIdsToShow = prefs[Keys.NEW_EPISODE_IDS_TO_SHOW] ?: AppSettings().newEpisodeIdsToShow,
        )
    }

    // issue #318: a full disk makes DataStore writes throw, which crashed the process from
    // whichever coroutine made the write. Losing one setting write is better than that. [restore]
    // is the exception: a failed backup restore has to reach its caller.
    private suspend fun editIgnoringWriteFailure(transform: (MutablePreferences) -> Unit) {
        try {
            dataStore.edit { transform(it) }
        } catch (e: IOException) {
            Log.w(TAG, "Could not write settings", e)
        }
    }

    suspend fun setUpdateIntervalMinutes(minutes: Long) {
        editIgnoringWriteFailure { it[Keys.UPDATE_INTERVAL_MINUTES] = minutes }
    }

    suspend fun setFontSize(scale: Float) {
        editIgnoringWriteFailure { it[Keys.FONT_SIZE_SCALE] = scale }
    }

    suspend fun setEnableImageDisplay(enabled: Boolean) {
        editIgnoringWriteFailure { it[Keys.ENABLE_IMAGE_DISPLAY] = enabled }
    }

    suspend fun setMaxItemsPerFeed(count: Int) {
        editIgnoringWriteFailure { it[Keys.MAX_ARTICLES] = count }
    }

    suspend fun setFeedRefreshConcurrency(count: Int) {
        editIgnoringWriteFailure { it[Keys.FEED_REFRESH_CONCURRENCY] = count }
    }

    suspend fun setDefaultToAllItemsView(value: Boolean) {
        editIgnoringWriteFailure { it[Keys.DEFAULT_TO_ALL_ARTICLE_VIEW] = value }
    }

    suspend fun setAllowPodcastDownloadOnBattery(value: Boolean) {
        editIgnoringWriteFailure { it[Keys.ALLOW_PODCAST_DOWNLOAD_ON_BATTERY] = value }
    }

    suspend fun setAllowPodcastDownloadOnMobileData(value: Boolean) {
        editIgnoringWriteFailure { it[Keys.ALLOW_PODCAST_DOWNLOAD_ON_MOBILE_DATA] = value }
    }

    suspend fun setDownloadOnAddToNextUp(value: Boolean) {
        editIgnoringWriteFailure { it[Keys.DOWNLOAD_ON_ADD_TO_NEXT_UP] = value }
    }

    suspend fun setAlwaysAllowPodcastStreamingOnMobileData(value: Boolean) {
        editIgnoringWriteFailure { it[Keys.ALWAYS_ALLOW_PODCAST_STREAMING] = value }
    }

    suspend fun setAutoDeleteFinishedDownloads(value: Boolean) {
        editIgnoringWriteFailure { it[Keys.AUTO_DELETE_FINISHED_DOWNLOADS] = value }
    }

    suspend fun setNotifyOnNewItems(value: Boolean) {
        editIgnoringWriteFailure { it[Keys.NOTIFY_ON_NEW_ITEMS] = value }
    }

    suspend fun setLastImportUrl(url: String?) {
        editIgnoringWriteFailure {
            if (url == null) it.remove(Keys.LAST_IMPORT_URL) else it[Keys.LAST_IMPORT_URL] = url
        }
    }

    suspend fun setLastFeedUpdateEpochMillis(epochMillis: Long) {
        editIgnoringWriteFailure { it[Keys.LAST_FEED_UPDATE_EPOCH_MILLIS] = epochMillis }
    }

    /** Tracks the episode loaded into the player so it can be restored on relaunch (issue #108). */
    suspend fun setLastPlayingItem(feedId: Long?, itemId: String?) {
        editIgnoringWriteFailure {
            if (feedId == null || itemId == null) {
                it.remove(Keys.LAST_PLAYING_FEED_ID)
                it.remove(Keys.LAST_PLAYING_ITEM_ID)
            } else {
                it[Keys.LAST_PLAYING_FEED_ID] = feedId
                it[Keys.LAST_PLAYING_ITEM_ID] = itemId
            }
        }
    }

    /** Mirrors the original SettingsViewModel.Reset(): clears all settings back to defaults. */
    suspend fun reset() {
        editIgnoringWriteFailure { it.clear() }
    }

    /** Overwrites every setting with [settings] wholesale (issue #157), for a full backup
     *  restore -- clears first rather than merging, so a setting absent from an older backup
     *  (a field added since) falls back to [AppSettings]'s own default instead of leaving
     *  whatever this device already had lying around underneath it. */
    suspend fun restore(settings: AppSettings) {
        dataStore.edit { prefs ->
            prefs.clear()
            prefs[Keys.UPDATE_INTERVAL_MINUTES] = settings.updateIntervalMinutes
            prefs[Keys.FONT_SIZE_SCALE] = settings.fontSize
            prefs[Keys.ENABLE_IMAGE_DISPLAY] = settings.enableImageDisplay
            prefs[Keys.MAX_ARTICLES] = settings.maxItemsPerFeed
            prefs[Keys.FEED_REFRESH_CONCURRENCY] = settings.feedRefreshConcurrency
            prefs[Keys.DEFAULT_TO_ALL_ARTICLE_VIEW] = settings.defaultToAllItemsView
            prefs[Keys.ALLOW_PODCAST_DOWNLOAD_ON_BATTERY] = settings.allowPodcastDownloadOnBattery
            prefs[Keys.ALLOW_PODCAST_DOWNLOAD_ON_MOBILE_DATA] = settings.allowPodcastDownloadOnMobileData
            prefs[Keys.DOWNLOAD_ON_ADD_TO_NEXT_UP] = settings.downloadOnAddToNextUp
            prefs[Keys.ALWAYS_ALLOW_PODCAST_STREAMING] = settings.alwaysAllowPodcastStreamingOnMobileData
            prefs[Keys.AUTO_DELETE_FINISHED_DOWNLOADS] = settings.autoDeleteFinishedDownloads
            prefs[Keys.NOTIFY_ON_NEW_ITEMS] = settings.notifyOnNewItems
            settings.lastImportUrl?.let { prefs[Keys.LAST_IMPORT_URL] = it }
            settings.lastFeedUpdateEpochMillis?.let { prefs[Keys.LAST_FEED_UPDATE_EPOCH_MILLIS] = it }
            settings.lastPlayingFeedId?.let { prefs[Keys.LAST_PLAYING_FEED_ID] = it }
            settings.lastPlayingItemId?.let { prefs[Keys.LAST_PLAYING_ITEM_ID] = it }
            prefs[Keys.BATTERY_OPTIMIZATION_PROMPT_SHOWN] = settings.batteryOptimizationPromptShown
            prefs[Keys.NOTIFICATION_PERMISSION_PROMPT_SHOWN] = settings.notificationPermissionPromptShown
            prefs[Keys.ADD_DEFAULT_FEEDS_PROMPT_SHOWN] = settings.addDefaultFeedsPromptShown
            settings.podcastIndexApiKey?.let { prefs[Keys.PODCAST_INDEX_API_KEY] = it }
            settings.podcastIndexApiSecret?.let { prefs[Keys.PODCAST_INDEX_API_SECRET] = it }
            prefs[Keys.USE_DEVICE_THEME_COLORS] = settings.useDeviceThemeColors
        }
    }

    suspend fun setBatteryOptimizationPromptShown(shown: Boolean) {
        editIgnoringWriteFailure { it[Keys.BATTERY_OPTIMIZATION_PROMPT_SHOWN] = shown }
    }

    suspend fun setNotificationPermissionPromptShown(shown: Boolean) {
        editIgnoringWriteFailure { it[Keys.NOTIFICATION_PERMISSION_PROMPT_SHOWN] = shown }
    }

    suspend fun setAddDefaultFeedsPromptShown(shown: Boolean) {
        editIgnoringWriteFailure { it[Keys.ADD_DEFAULT_FEEDS_PROMPT_SHOWN] = shown }
    }

    suspend fun setPodcastIndexApiKey(key: String?) {
        editIgnoringWriteFailure {
            if (key.isNullOrBlank()) it.remove(Keys.PODCAST_INDEX_API_KEY) else it[Keys.PODCAST_INDEX_API_KEY] = key
        }
    }

    suspend fun setPodcastIndexApiSecret(secret: String?) {
        editIgnoringWriteFailure {
            if (secret.isNullOrBlank()) it.remove(Keys.PODCAST_INDEX_API_SECRET) else it[Keys.PODCAST_INDEX_API_SECRET] = secret
        }
    }

    suspend fun setUseDeviceThemeColors(value: Boolean) {
        editIgnoringWriteFailure { it[Keys.USE_DEVICE_THEME_COLORS] = value }
    }

    /** Adds [ids] to the pool of episodes found since the app was last opened (issue #161),
     *  called by [com.bugzapperlabs.mycasts.refresh.FeedRefreshWorker] after every scheduled
     *  refresh that turns up new episodes -- a plain union rather than a replace, so several
     *  refreshes in a row without the app being opened keep accumulating instead of the count
     *  resetting to just the most recent run. */
    suspend fun addPendingNewEpisodeIds(ids: Collection<String>) {
        editIgnoringWriteFailure {
            val current = it[Keys.PENDING_NEW_EPISODE_IDS] ?: emptySet()
            it[Keys.PENDING_NEW_EPISODE_IDS] = current + ids
        }
    }

    /** Overwrites the pending pool outright (issue #166), for [com.bugzapperlabs.mycasts.refresh.FeedRefreshWorker]
     *  to prune ids that no longer correspond to a real episode -- e.g. a feed's first fetch can
     *  report hundreds of ids as newly inserted and then delete most of them again via
     *  `trimToItemsToKeep` within that same refresh, before this pool is ever read. */
    suspend fun setPendingNewEpisodeIds(ids: Set<String>) {
        editIgnoringWriteFailure { it[Keys.PENDING_NEW_EPISODE_IDS] = ids }
    }

    /** Marks the app as opened in the foreground (issue #161): freezes whatever's currently
     *  pending into [AppSettings.newEpisodeIdsToShow], which the podcast list uses to highlight
     *  feeds with an episode found since this open, then clears the pending pool so the next
     *  scheduled refresh starts a fresh count. Called
     *  from [com.bugzapperlabs.mycasts.MyCastsApp]'s `ProcessLifecycleOwner` observer, which only
     *  fires on a genuine foreground transition -- not when a background refresh runs with no
     *  Activity ever shown. */
    suspend fun markAppOpened() {
        editIgnoringWriteFailure {
            val pending = it[Keys.PENDING_NEW_EPISODE_IDS] ?: emptySet()
            it[Keys.NEW_EPISODE_IDS_TO_SHOW] = pending
            it[Keys.PENDING_NEW_EPISODE_IDS] = emptySet()
        }
    }

    // The string literals below are the on-disk DataStore key names, not the Kotlin API (issue
    // #11 renamed AppSettings/SettingsDataStore's article-flavored fields/functions to
    // episode/item wording) -- changing a literal here would silently reset that existing user's
    // saved value to default on upgrade, since DataStore looks up by the literal, not the
    // Kotlin identifier pointing at it.
    private object Keys {
        val UPDATE_INTERVAL_MINUTES = longPreferencesKey("update_interval_minutes")
        // issue #119: a fresh key, not a reuse of the three it replaced (list_font_size/
        // feed_list_font_size/article_font_size) -- those stay as unread dead keys on an existing
        // install rather than being repurposed, since this is a new (merged) setting, not a rename
        // of one of the old three.
        // issue #125: another fresh key (float, not the old int ordinal) rather than reusing
        // "font_size" -- DataStore's Preferences proto tags each entry with its type, so reading
        // an existing int-typed value back out as a float throws at runtime instead of migrating.
        val FONT_SIZE_SCALE = floatPreferencesKey("font_size_scale")
        val ENABLE_IMAGE_DISPLAY = booleanPreferencesKey("enable_image_display")
        val MAX_ARTICLES = intPreferencesKey("max_articles")
        val FEED_REFRESH_CONCURRENCY = intPreferencesKey("feed_refresh_concurrency")
        val DEFAULT_TO_ALL_ARTICLE_VIEW = booleanPreferencesKey("default_to_all_article_view")
        val ALLOW_PODCAST_DOWNLOAD_ON_BATTERY = booleanPreferencesKey("allow_podcast_download_on_battery")
        // issue #221: the stored key string is deliberately left as "...cellular", not renamed to
        // match this constant's own name -- an existing user's choice carries over as-is rather
        // than silently resetting to the default under a new, unread key.
        val ALLOW_PODCAST_DOWNLOAD_ON_MOBILE_DATA = booleanPreferencesKey("allow_podcast_download_on_cellular")
        val DOWNLOAD_ON_ADD_TO_NEXT_UP = booleanPreferencesKey("download_on_add_to_next_up")
        val ALWAYS_ALLOW_PODCAST_STREAMING = booleanPreferencesKey("always_allow_podcast_streaming")
        val AUTO_DELETE_FINISHED_DOWNLOADS = booleanPreferencesKey("auto_delete_finished_downloads")
        val NOTIFY_ON_NEW_ITEMS = booleanPreferencesKey("notify_on_new_items")
        val LAST_IMPORT_URL = stringPreferencesKey("last_import_url")
        val LAST_FEED_UPDATE_EPOCH_MILLIS = longPreferencesKey("last_feed_update_epoch_millis")
        val LAST_PLAYING_FEED_ID = longPreferencesKey("last_playing_feed_id")
        val LAST_PLAYING_ITEM_ID = stringPreferencesKey("last_playing_item_id")
        val BATTERY_OPTIMIZATION_PROMPT_SHOWN = booleanPreferencesKey("battery_optimization_prompt_shown")
        val NOTIFICATION_PERMISSION_PROMPT_SHOWN = booleanPreferencesKey("notification_permission_prompt_shown")
        val ADD_DEFAULT_FEEDS_PROMPT_SHOWN = booleanPreferencesKey("add_default_feeds_prompt_shown")
        val PODCAST_INDEX_API_KEY = stringPreferencesKey("podcast_index_api_key")
        val PODCAST_INDEX_API_SECRET = stringPreferencesKey("podcast_index_api_secret")
        val USE_DEVICE_THEME_COLORS = booleanPreferencesKey("use_device_theme_colors")
        val PENDING_NEW_EPISODE_IDS = stringSetPreferencesKey("pending_new_episode_ids")
        val NEW_EPISODE_IDS_TO_SHOW = stringSetPreferencesKey("new_episode_ids_to_show")
    }
}
