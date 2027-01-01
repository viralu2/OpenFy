package org.openfy.app.ui.components

import androidx.compose.ui.res.stringResource
import org.openfy.app.R

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import org.openfy.app.item
import uniffi.openfy_ffi.Track
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.SubcomposeAsyncImage
import org.openfy.app.ui.screens.artistId
import org.openfy.app.ui.screens.artistImages
import java.io.File

@Composable
internal fun Modifier.cardClick(action: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .97f else 1f, spring(stiffness = 550f))
    return graphicsLayer {
        scaleX = scale
        scaleY = scale
        shape = RoundedCornerShape(16.dp)
        shadowElevation = (if (pressed) 1.dp else 4.dp).toPx()
    }.clickable(interactionSource = interaction, indication = LocalIndication.current, onClick = action)
}

fun clockTime(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return "%02d:%02d".format(seconds / 60, seconds % 60)
}

@Composable
fun Cover(track: Track, modifier: Modifier) {
    key(org.openfy.app.ui.screens.LocalArtworkRevision.current) {
        Box(modifier.clip(RoundedCornerShape(16.dp)).background(Color(0xff303733)),
            contentAlignment = Alignment.Center) {
            SubcomposeAsyncImage(
                model = track.cover?.let { File(it) },
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                error = { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.MusicNote, null, Modifier.fillMaxSize(.5f))
                    val cache = androidx.compose.ui.platform.LocalContext.current.cacheDir
                    val portrait = androidx.compose.runtime.remember(track.artist) {
                        File(artistImages(cache), artistId(track.artist))
                    }
                    coil.compose.AsyncImage(portrait, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                } }
            )
        }
    }
}

@Composable
fun Favorite(track: Track, enabled: Boolean, toggle: (Track) -> Unit) {
    IconButton(onClick = { toggle(track) }, Modifier.size(48.dp), enabled = enabled) {
        Icon(if (track.favorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            if (track.favorite) stringResource(R.string.remove_from_favorites) else stringResource(R.string.add_to_favorites),
            tint = if (track.favorite) MaterialTheme.colorScheme.primary else LocalContentColor.current)
    }
}

@Composable
internal fun ArtistName(track: Track, style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyLarge) {
    val visit = org.openfy.app.ui.screens.LocalArtist.current
    Text(track.artist.ifBlank { stringResource(R.string.unknown_artist) },
        Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.view_artist)) { visit(track.artist) }
            .padding(vertical = 4.dp),
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = style)
}

@Composable
fun Details(track: Track, modifier: Modifier, active: Boolean, error: Boolean = false) {
    Column(modifier) {
        Text(track.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = if (active) MaterialTheme.colorScheme.primary else Color.White,
            style = MaterialTheme.typography.titleMedium)
        if (error) Text(stringResource(R.string.playback_failed),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        else ArtistName(track, MaterialTheme.typography.bodySmall)
    }
}

private fun Track.quality() = listOfNotNull(
    codec?.uppercase(),
    bitrateKbps?.let { "$it kbps" }
).joinToString(" • ")

@Composable
fun Quality(track: Track) {
    val label = track.quality()
    if (label.isNotEmpty()) {
        Text(label, Modifier.padding(top = 4.dp).background(Color(0xff303030), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun TrackRow(track: Track, active: Boolean, player: Player?, play: () -> Unit,
             editable: Boolean, toggle: (Track) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
        .background(if (active) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)
        .clickable(enabled = player != null, onClick = play).padding(start = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Cover(track, Modifier.size(52.dp))
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Details(track, Modifier.fillMaxWidth(), active)
            Quality(track)
        }
        Text(track.durationMs?.let(::clockTime) ?: "--:--", style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        TrackMenu(false, track, player, play, editable, toggle)
    }
}

@Composable
fun TrackMenu(nowPlaying: Boolean, track: Track, player: Player?, play: () -> Unit, editable: Boolean, toggle: (Track) -> Unit) {
    var open by remember(track.id) { mutableStateOf(false) }
    var details by remember(track.id) { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon(Icons.Default.MoreVert, stringResource(R.string.track_menu)) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val visit = org.openfy.app.ui.screens.LocalArtist.current
            DropdownMenuItem({ Text(stringResource(R.string.view_artist)) }, {
                open = false
                visit(track.artist)
            })
            if (nowPlaying) org.openfy.app.ui.screens.SleepTimer()
            DropdownMenuItem({ Text(stringResource(R.string.play_now)) }, { open = false
                play()
            }, enabled = player != null)
            DropdownMenuItem({ Text(stringResource(R.string.play_next)) }, {
                open = false
                player?.apply {
                    if (mediaItemCount == 0) play() else {
                        shuffleModeEnabled = false
                        addMediaItem(currentMediaItemIndex + 1, track.item())
                    }
                }
            }, enabled = player != null)
            DropdownMenuItem({ Text(stringResource(R.string.add_to_queue)) }, {
                open = false
                player?.apply {
                    if (mediaItemCount == 0) play() else addMediaItem(track.item())
                }
            }, enabled = player != null)
            DropdownMenuItem({ Text(if (track.favorite) stringResource(R.string.remove_from_favorites) else stringResource(R.string.add_to_favorites)) }, {
                open = false
                toggle(track)
            }, enabled = editable)
            DropdownMenuItem({ Text(stringResource(R.string.track_details)) }, {
                open = false
                details = true
            })
        }
    }
    if (details) {
        val close = { details = false }
        AlertDialog(onDismissRequest = close, title = { Text(track.title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ArtistName(track)
                    Text(track.album)
                    Text(track.quality().ifEmpty { stringResource(R.string.unknown_format) })
                    track.sampleRate?.let { Text("$it Hz") }
                    Text(File(track.path).normalize().path, style = MaterialTheme.typography.bodySmall)
                }
            }, confirmButton = { TextButton(close) { Text(stringResource(R.string.close)) } })
    }
}
