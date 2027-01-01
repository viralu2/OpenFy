package org.openfy.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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

@Composable
internal fun CollectionBrowser(
    model: LibraryModel, player: Player?, current: Track?, segment: Int, detail: String?,
    select: (Int) -> Unit, open: (String?) -> Unit, history: org.openfy.app.HomeTracks
) {
    val albums = segment == R.string.albums
    val artists = segment == R.string.artists
    val playlists = segment == R.string.playlists
    val groups = remember(model.tracks, model.playlists, segment) {
        when (segment) {
            R.string.albums -> model.tracks.groupBy { it.album + "\u0000" + it.albumArtist }
            R.string.artists -> model.tracks.groupBy { it.artist }
            R.string.playlists -> {
                val byId = model.tracks.associateBy { it.id }
                model.playlists.associate { it.name to it.trackIds.mapNotNull(byId::get) }
            }
            else -> emptyMap()
        }.toSortedMap()
    }
    val songs = remember(groups, detail, model.tracks, segment) {
        when {
            detail != null -> groups[detail].orEmpty()
            segment == R.string.favorites -> model.tracks.filter { it.favorite }
            else -> model.tracks
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        listOf(R.string.titles, R.string.albums, R.string.artists, R.string.playlists, R.string.favorites).forEach { label ->
            FilterChip(segment == label, { select(label) }, { Text(stringResource(label)) },
                shape = CircleShape, colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = androidx.compose.ui.graphics.Color.Black))
        }
    }
    val fallback = stringResource(if (artists) R.string.unknown_artist else R.string.unknown_album)
    BackHandler(detail != null) { open(null) }
    key(segment, detail) {
        if (detail == null && (albums || artists || playlists)) {
            if (groups.isEmpty() && !model.busy) Text(stringResource(
                if (playlists) R.string.empty_lists else R.string.scan_a_folder_to_add_tracks))
            LazyVerticalGrid(if (playlists) GridCells.Fixed(1) else GridCells.Adaptive(136.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(vertical = 12.dp)) {
                items(groups.keys.toList()) { name ->
                    val entries = groups.getValue(name)
                    val art = entries.firstOrNull { it.cover != null } ?: entries.firstOrNull()
                    Column(Modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surface)
                        .clickable { open(name) }.padding(10.dp),
                        horizontalAlignment = if (artists) Alignment.CenterHorizontally else Alignment.Start) {
                        if (!playlists && art != null) Cover(art, Modifier.fillMaxWidth().aspectRatio(1f)
                            .clip(if (artists) CircleShape else RoundedCornerShape(16.dp)))
                        Text((if (albums) name.substringBefore('\u0000') else name).ifBlank { fallback }, Modifier.padding(top = 8.dp), fontWeight = FontWeight.Bold, maxLines = 2)
                        val subtitle = if (albums) {
                            art?.albumArtist.orEmpty().ifBlank {
                                entries.map { it.artist }.filter { it.isNotBlank() }.distinct().joinToString()
                                    .ifBlank { stringResource(R.string.unknown_artist) }
                            }
                        } else stringResource(R.string.song_count, entries.size)
                        Text(subtitle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                    }
                }
            }
        } else {
            fun start(index: Int, shuffle: Boolean) {
                player?.apply {
                    shuffleModeEnabled = shuffle
                    setMediaItems(songs.map { it.item() }, index, 0L)
                    prepare()
                    play()
                }
            }
            if (artists && detail != null && songs.isNotEmpty()) {
                ArtistProfileScreen(detail.ifBlank { fallback }, songs, history, model, player, current,
                    { open(null) }, { select(R.string.albums); open(it) }, ::start)
            } else LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (detail != null) item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ open(null) }) { Icon(Icons.Default.ChevronLeft, stringResource(R.string.back)) }
                        Text((if (albums) detail.substringBefore('\u0000') else detail).ifBlank { fallback }, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    }
                    val art = songs.firstOrNull { it.cover != null } ?: songs.firstOrNull()
                    if (art != null) Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        Cover(art, Modifier.padding(vertical = 12.dp).size(208.dp)
                            .clip(if (artists) CircleShape else RoundedCornerShape(16.dp)))
                        Text(stringResource(R.string.summary_tracks, songs.size, clockTime(songs.sumOf { it.durationMs ?: 0L })))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button({ start(0, false) }, enabled = player != null) {
                                Icon(Icons.Default.PlayArrow, null)
                                Text(stringResource(R.string.play))
                            }
                            OutlinedButton({ start(songs.indices.random(), true) }, enabled = player != null) {
                                Icon(Icons.Default.Shuffle, null)
                                Text(stringResource(R.string.shuffle_tracks))
                            }
                        }
                    }
                }
                if (songs.isEmpty() && !model.busy) item {
                    Text(stringResource(when {
                        segment == R.string.favorites -> R.string.no_favorites
                        playlists -> R.string.no_results
                        else -> R.string.scan_a_folder_to_add_tracks
                    }))
                }
                itemsIndexed(songs) { index, track ->
                    TrackRow(track, current?.id == track.id, player, {
                        start(index, player?.shuffleModeEnabled == true)
                    }, !model.busy, model::toggleFavorite)
                }
            }
        }
    }
}
