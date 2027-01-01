package org.openfy.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QueueSheet(player: Player, revision: Int, close: () -> Unit) {
    val current = player.currentMediaItemIndex
    val count = player.mediaItemCount
    val titles = remember(player, revision) {
        List(count) { player.getMediaItemAt(it).mediaMetadata.title?.toString().orEmpty() }
    }
    ModalBottomSheet(onDismissRequest = close, contentColor = MaterialTheme.colorScheme.onSurface,
        containerColor = MaterialTheme.colorScheme.surface,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Queue", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            TextButton({
                player.removeMediaItems(player.currentMediaItemIndex + 1, player.mediaItemCount)
            }, enabled = current + 1 < count) { Text("Clear upcoming") }
        }
        if (player.shuffleModeEnabled) {
            TextButton({ player.shuffleModeEnabled = false }, Modifier.padding(horizontal = 8.dp)) {
                Text("Showing playlist order · Turn off shuffle")
            }
        }
        LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            items(titles.indices.toList()) { index ->
                Row(Modifier.fillMaxWidth().clickable {
                    player.seekToDefaultPosition(index)
                    player.play()
                    close()
                }.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(titles[index], Modifier.weight(1f).padding(vertical = 14.dp),
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = if (index == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    if (index != current) {
                        IconButton({ player.moveMediaItem(index, index - 1) }, enabled = index > 0) {
                            Icon(Icons.Default.KeyboardArrowUp, "Move up")
                        }
                        IconButton({ player.moveMediaItem(index, index + 1) }, enabled = index + 1 < count) {
                            Icon(Icons.Default.KeyboardArrowDown, "Move down")
                        }
                        IconButton({ player.removeMediaItem(index) }) {
                            Icon(Icons.Default.Close, "Remove from queue")
                        }
                    } else Icon(Icons.Default.Equalizer, "Now playing", Modifier.padding(12.dp))
                }
            }
        }
    }
}
