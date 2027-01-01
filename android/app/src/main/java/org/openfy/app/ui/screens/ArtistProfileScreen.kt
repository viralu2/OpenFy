package org.openfy.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import org.openfy.app.LibraryModel
import org.openfy.app.R
import org.openfy.app.item
import org.openfy.app.ui.components.*
import uniffi.openfy_ffi.Track

import androidx.compose.foundation.lazy.itemsIndexed

internal val LocalArtist = staticCompositionLocalOf<(String) -> Unit> { {} }

@Composable
internal fun ArtistProfileScreen(
    name: String, songs: List<Track>, history: org.openfy.app.HomeTracks,
    model: LibraryModel, player: Player?, current: Track?, back: () -> Unit,
    album: (String) -> Unit, start: (Int, Boolean) -> Unit
) {
    val albums = remember(songs) { songs.groupBy { it.album + "\u0000" + it.albumArtist } }
    val minutes = songs.sumOf { history.listening[it.id.toString()] ?: 0L } / 60000
    val top = songs.indices.filter { history.lifetime.containsKey(songs[it].id.toString()) }
        .sortedByDescending { history.lifetime[songs[it].id.toString()] ?: 0L }.take(5)
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(back) { Icon(Icons.Default.ChevronLeft, stringResource(R.string.back)) }
                Text(name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Cover(songs.firstOrNull { it.cover != null } ?: songs.first(), Modifier.size(152.dp).clip(CircleShape))
                Text(stringResource(R.string.artist_stats, songs.size, albums.size, minutes / 60, minutes % 60),
                    Modifier.padding(vertical = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ start(0, false) }, enabled = player != null) { Text(stringResource(R.string.play)) }
                    OutlinedButton({ start(songs.indices.random(), true) }, enabled = player != null) {
                        Text(stringResource(R.string.shuffle_tracks))
                    }
                }
            }
        }
        if (top.isNotEmpty()) {
            item { Text(stringResource(R.string.top_songs), style = MaterialTheme.typography.titleLarge) }
            itemsIndexed(top) { _, index ->
                val track = songs[index]
                TrackRow(track, current?.id == track.id, player, { start(index, false) }, !model.busy, model::toggleFavorite)
            }
        }
        item {
            Text(stringResource(R.string.albums), style = MaterialTheme.typography.titleLarge)
            androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(albums.size) { index ->
                    val key = albums.keys.elementAt(index)
                    val entries = albums.getValue(key)
                    Column(Modifier.width(128.dp).clickable { album(key) }) {
                        Cover(entries.firstOrNull { it.cover != null } ?: entries.first(),
                            Modifier.size(128.dp).clip(RoundedCornerShape(14.dp)))
                        Text(entries.first().album.ifBlank { stringResource(R.string.unknown_album) }, maxLines = 2)
                    }
                }
            }
        }
        item { Text(stringResource(R.string.full_list), style = MaterialTheme.typography.titleLarge) }
        itemsIndexed(songs) { index, track ->
            TrackRow(track, current?.id == track.id, player, { start(index, false) }, !model.busy, model::toggleFavorite)
        }
    }
}
