package org.openfy.app.ui.screens

import androidx.compose.ui.res.stringResource
import org.openfy.app.R

import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.platform.LocalDensity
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
import uniffi.openfy_ffi.Track
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import kotlinx.coroutines.delay
import org.openfy.app.LibraryModel
import org.openfy.app.ui.components.*

@Composable
internal fun rememberCurrent(player: Player?, tracks: List<Track>): Track? {
    var id by remember(player) { mutableStateOf(player?.currentMediaItem?.mediaId) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                id = player.currentMediaItem?.mediaId
            }
        }
        player?.addListener(listener)
        onDispose { player?.removeListener(listener) }
    }
    return remember(id, tracks) { tracks.find { it.id.toString() == id } }
}

@Composable
private fun PlayButton(player: Player, playing: Boolean, large: Boolean = false) {
    val action = {
        if (playing) player.pause() else {
            if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
        }
    }
    val icon = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow
    val label = if (playing) stringResource(R.string.pause) else stringResource(R.string.play)
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .9f else 1f, spring(stiffness = 600f))
    val button = Modifier.graphicsLayer { scaleX = scale; scaleY = scale }
    if (large) FilledIconButton(action, button.size(68.dp), interactionSource = interaction, colors = IconButtonDefaults.filledIconButtonColors(
        containerColor = MaterialTheme.colorScheme.primary, contentColor = Color.Black)) {
        Icon(icon, label, Modifier.size(40.dp))
    } else IconButton(action, button.size(48.dp), interactionSource = interaction) { Icon(icon, label) }
}

@Composable
private fun Next(player: Player, enabled: Boolean) {
    IconButton({ player.seekToNextMediaItem() }, Modifier.size(48.dp), enabled = enabled) {
        Icon(Icons.Default.SkipNext, stringResource(R.string.next), Modifier.size(30.dp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Playback(player: Player?, track: Track?, model: LibraryModel, full: Boolean, changeView: () -> Unit) {

    if (player == null || track == null) return
    var revision by remember(player) { mutableIntStateOf(0) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                revision++
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    var position by remember(player, track.id) { mutableLongStateOf(player.currentPosition) }
    LaunchedEffect(player, track.id, revision) {
        do {
            position = player.currentPosition
            delay(300)
        } while (player.isPlaying)
    }
    val duration = player.duration.takeIf { it > 0 } ?: track.durationMs ?: 0L
    val fraction = (position.toFloat() / duration.coerceAtLeast(1)).coerceIn(0f, 1f)
    val playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED
    val next = player.hasNextMediaItem()
    if (!full) {
        var offset by remember(player) { mutableFloatStateOf(0f) }
        val threshold = with(LocalDensity.current) { 56.dp.toPx() }
        val slide by animateFloatAsState(offset, spring(stiffness = 750f))
        val swipe = rememberDraggableState { offset = (offset + it).coerceIn(-threshold * 2, threshold * 2) }
        Surface(Modifier.padding(horizontal = 8.dp).draggable(
            state = swipe, orientation = Orientation.Horizontal,
            onDragStarted = { offset = 0f },
            onDragStopped = { velocity ->
                if ((offset < -threshold || offset < 0 && velocity < -threshold * 12) && player.hasNextMediaItem()) player.seekToNextMediaItem()
                if ((offset > threshold || offset > 0 && velocity > threshold * 12) && player.hasPreviousMediaItem()) player.seekToPreviousMediaItem()
                offset = 0f
            }
        ).cardClick(changeView),
        color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(16.dp)) {
        Column {
            Row(Modifier.fillMaxWidth().graphicsLayer { translationX = slide }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(track, Modifier.size(46.dp))
                Details(track, Modifier.weight(1f).padding(start = 8.dp), false, player.playerError != null)
                Favorite(track, !model.busy, model::toggleFavorite)
                PlayButton(player, playing)
                Next(player, next)
            }
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().height(2.dp))
        }
    }
        return
    }
    var lyrics by remember { mutableStateOf(false) }
    var queue by remember { mutableStateOf(false) }
    if (queue) QueueSheet(player, revision) { queue = false }
    val scale by animateFloatAsState(if (playing) 1f else .93f, spring(stiffness = 240f))
    val limit = with(LocalDensity.current) { 108.dp.toPx() }
    var pull by remember { mutableFloatStateOf(0f) }
    val translation by animateFloatAsState(pull, spring(stiffness = 600f))
    val dismiss by rememberUpdatedState(changeView)
    val swipeDown = remember(limit) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (pull == 0f || available.y >= 0) return Offset.Zero
                val delta = available.y.coerceAtLeast(-pull)
                pull += delta
                return Offset(0f, delta)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.UserInput || available.y <= 0) return Offset.Zero
                pull += available.y
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (pull == 0f) return Velocity.Zero
                if (pull >= limit || available.y > limit * 8) dismiss()
                pull = 0f
                return available
            }
        }
    }
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Column(Modifier.fillMaxSize().nestedScroll(swipeDown).graphicsLayer {
            translationY = translation
            alpha = (1f - translation / (limit * 3)).coerceIn(0f, 1f)
        }.background(Brush.verticalGradient(
            listOf(artworkTint(track.cover), MaterialTheme.colorScheme.background)
        )).windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(changeView) { Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.collapse)) }
                Text(stringResource(R.string.now_playing), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                IconButton({ lyrics = !lyrics }) {
                    Icon(if (lyrics) Icons.Default.Album else Icons.Default.Lyrics,
                        stringResource(if (lyrics) R.string.show_cover else R.string.show_lyrics))
                }
                IconButton({ queue = true }) { Icon(Icons.Default.QueueMusic, stringResource(R.string.queue)) }
                TrackMenu(true, track, player, {
                    player.seekTo(0L)
                    player.play()
                }, !model.busy, model::toggleFavorite)
            }
            val panel = Modifier.padding(vertical = 18.dp).widthIn(max = 400.dp)
                .fillMaxWidth().aspectRatio(1f).graphicsLayer { scaleX = scale; scaleY = scale }.align(Alignment.CenterHorizontally)
            if (lyrics) Lyrics(track.path, position, panel) else Cover(track, panel)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(track.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall)
                    val visit = LocalArtist.current
                    ArtistName(track, Modifier.clickable(onClickLabel = stringResource(R.string.view_artist)) {
                        visit(track.artist)
                    })
                    Text(track.album.ifBlank { stringResource(R.string.unknown_album) }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Favorite(track, !model.busy, model::toggleFavorite)
            }
            Quality(track)
            var drag by remember(track.id) { mutableStateOf<Float?>(null) }
            Slider(value = drag ?: fraction, onValueChange = { drag = it },
                enabled = duration > 0 && player.isCurrentMediaItemSeekable,
                thumb = { Box(Modifier.size(12.dp).background(Color.White, CircleShape)) },
                track = { state ->
                    Box(Modifier.fillMaxWidth().height(3.dp).background(Color.White.copy(alpha = .24f), CircleShape)) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(state.value).background(Color.White, CircleShape))
                    }
                },
                onValueChangeFinished = {
                    drag?.let {
                        position = (it.toDouble() * duration).toLong()
                        player.seekTo(position)
                    }
                    drag = null
                })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(clockTime(drag?.let { (it * duration).toLong() } ?: position), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(clockTime(duration), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Controls(player, playing, next, player.repeatMode, player.shuffleModeEnabled)
        }
    }
}

@Composable
private fun Controls(player: Player, playing: Boolean, next: Boolean, repeat: Int, shuffle: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        IconButton({ player.shuffleModeEnabled = !shuffle }, Modifier.size(48.dp)) {
            ModeIcon(Icons.Default.Shuffle, if (shuffle) stringResource(R.string.disable_shuffle) else stringResource(R.string.enable_shuffle), shuffle)
        }
        IconButton({ player.seekToPrevious() }, Modifier.size(48.dp)) {
            Icon(Icons.Default.SkipPrevious, stringResource(R.string.previous), Modifier.size(30.dp))
        }
        PlayButton(player, playing, true)
        Next(player, next)
        IconButton({
            player.repeatMode = when (repeat) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }, Modifier.size(48.dp)) {
            ModeIcon(if (repeat == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                when (repeat) {
                    Player.REPEAT_MODE_OFF -> stringResource(R.string.repeat_all)
                    Player.REPEAT_MODE_ALL -> stringResource(R.string.repeat_one)
                    else -> stringResource(R.string.disable_repeat)
                }, repeat != Player.REPEAT_MODE_OFF)
        }
    }
}

@Composable
private fun ModeIcon(icon: ImageVector, label: String, active: Boolean) {
    Icon(icon, label, tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
}
