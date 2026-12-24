package com.bugzapperlabs.mycasts.wear.queue

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.wear.compose.material.ToggleChip
import androidx.wear.compose.material.Switch
import com.bugzapperlabs.mycasts.wear.R
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.CompactButton
import androidx.wear.compose.material.ButtonDefaults
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.ListHeader
import androidx.wear.compose.material.Text
import com.bugzapperlabs.mycasts.data.local.QueuedEpisode
import com.bugzapperlabs.mycasts.ui.haptics.HapticEvent
import com.bugzapperlabs.mycasts.wear.haptics.rememberHaptics

/** The watch's Next Up list (issue #276) -- read-only (no reorder/remove; those stay phone-side
 *  edits that sync down), tapping an episode starts playing it. */
@Composable
fun QueueScreen(onEpisodeStarted: () -> Unit, viewModel: QueueViewModel = hiltViewModel()) {
    val queue by viewModel.queue.collectAsState()
    val currentItemId by viewModel.currentItemId.collectAsState()

    val pendingIds by viewModel.pendingDownloadIds.collectAsState()

    val allowCellular by viewModel.allowCellularDownloads.collectAsState()

    ScalingLazyColumn(modifier = Modifier.fillMaxSize()) {
        item { ListHeader { Text("Next Up") } }
        if (queue.isEmpty()) {
            item { Text("Nothing queued") }
        }
        items(queue, key = { it.item.id }) { episode ->
            QueueRow(
                episode = episode,
                isCurrentlyPlaying = episode.item.id == currentItemId,
                isDownloadPending = episode.item.id in pendingIds,
                onClick = { viewModel.play(episode.item, onStarted = onEpisodeStarted) },
                onDownload = { viewModel.download(episode.item) },
                onDelete = { viewModel.deleteDownload(episode.item) },
            )
        }
        item {
            ToggleChip(
                checked = allowCellular,
                onCheckedChange = viewModel::setAllowCellularDownloads,
                label = { Text(stringResource(R.string.cellular_downloads)) },
                toggleControl = { Switch(checked = allowCellular) },
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun QueueRow(
    episode: QueuedEpisode,
    isCurrentlyPlaying: Boolean,
    isDownloadPending: Boolean,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    onDelete: () -> Unit,
) {
    val haptics = rememberHaptics()
    val isDownloaded = episode.item.downloadedFilePath != null
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Chip(
            onClick = { haptics.perform(HapticEvent.Click); onClick() }, // issue #294
            label = { Text(episode.item.title.orEmpty(), maxLines = 1) },
            secondaryLabel = {
                Text(if (isCurrentlyPlaying) "Now Playing" else episode.feedTitle.orEmpty(), maxLines = 1)
            },
            colors = if (isCurrentlyPlaying) ChipDefaults.primaryChipColors() else ChipDefaults.secondaryChipColors(),
            modifier = Modifier.weight(1f),
        )
        // issue #324
        CompactButton(
            onClick = { haptics.perform(HapticEvent.Click); if (isDownloaded) onDelete() else onDownload() },
            // The loaded episode's file is in use, so it can't be deleted (issue #325).
            enabled = !isDownloadPending && !(isDownloaded && isCurrentlyPlaying),
            colors = ButtonDefaults.secondaryButtonColors(),
        ) {
            when {
                isDownloaded -> Icon(Icons.Filled.DownloadDone, stringResource(R.string.cd_delete_download))
                isDownloadPending -> Icon(Icons.Filled.HourglassEmpty, stringResource(R.string.cd_downloading))
                else -> Icon(Icons.Filled.Download, stringResource(R.string.cd_download))
            }
        }
    }
}
