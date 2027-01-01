package org.openfy.app.ui.screens

import androidx.compose.ui.res.stringResource
import org.openfy.app.R

import androidx.compose.foundation.*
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
import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.lazy.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import org.openfy.app.LibraryModel
import org.openfy.app.item
import org.openfy.app.rememberHome
import androidx.compose.ui.text.font.FontWeight
import org.openfy.app.ui.components.*

private enum class Tab(val label: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Home(R.string.home, Icons.Default.Home),
    Sources(R.string.sources, Icons.Default.Explore),
    Library(R.string.library, Icons.Default.LibraryMusic),
    Settings(R.string.settings, Icons.Default.Settings)
}

@Composable
fun LibraryScreen(model: LibraryModel, player: Player?) {
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) model.choose() else model.message = R.string.allow_audio_access_to_scan_folders
    }
    val scan = {
        permission.launch(if (Build.VERSION.SDK_INT >= 33)
            Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var segment by rememberSaveable { mutableStateOf(R.string.titles) }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val tabState = rememberSaveableStateHolder()
    val home = rememberHome(model.tracks)
    val tracks = remember(model.tracks, query, searching) {
        if (searching && query.isNotBlank()) model.tracks.filter {
                it.title.contains(query, true) || it.artist.contains(query, true) || it.album.contains(query, true)
        } else model.tracks
    }
    val current = rememberCurrent(player, model.allTracks)
    var expanded by rememberSaveable { mutableStateOf(false) }

    val offline = org.openfy.app.ui.theme.LocalDisplay.current.offline
    val visit: (String) -> Unit = {
        expanded = false
        searching = false
        tab = Tab.Library
        segment = R.string.artists
        detail = it
    }
    CompositionLocalProvider(LocalArtist provides visit, LocalArtworkRevision provides model.artworkRevision) {
        UpdateAction(false)
        BackHandler(searching || tab != Tab.Home) {
            if (searching) searching = false else tab = Tab.Home
        }
        Box(Modifier.fillMaxSize()) {
            Scaffold(bottomBar = {
                Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
                    Playback(player, current, model, false) { expanded = true }
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, windowInsets = WindowInsets(0), tonalElevation = 0.dp) {
                        Tab.entries.forEach { destination ->
                            NavigationBarItem(tab == destination, {
                                searching = false
                                if (tab == destination) detail = null
                                tab = destination
                            }, { Icon(destination.icon, null, tint = if (tab == destination) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant) }, label = { Text(stringResource(destination.label), maxLines = 1, style = MaterialTheme.typography.labelSmall) })
                        }
                    }
                }
            }) { padding ->
                Crossfade(tab, Modifier.padding(padding).consumeWindowInsets(padding).imePadding(),
                    animationSpec = androidx.compose.animation.core.tween(240)) { page ->
                    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            val search = searching && page == tab
                            Text(stringResource(if (search) R.string.search else page.label), Modifier.weight(1f),
                                fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall)
                            if (page == Tab.Home || page == Tab.Library) {
                                IconButton({ searching = !search }) {
                                    Icon(if (search) Icons.Default.Close else Icons.Default.Search,
                                        stringResource(if (search) R.string.close else R.string.search))
                                }
                            }
                            if (offline) SuggestionChip(onClick = { tab = Tab.Settings; searching = false },
                                label = { Text(stringResource(R.string.offline_chip)) })
                            else UpdateAction(true)
                            Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) {
                                if (model.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                            }
                            if (page == Tab.Library) {
                                IconButton(onClick = scan, enabled = !model.busy) {
                                    Icon(Icons.Default.FolderOpen, stringResource(R.string.scan_a_folder))
                                }
                            }
                        }
                        if (model.message != 0 && model.folders.isEmpty() && model.downloadSize == 0L) {
                            Text(stringResource(model.message, *model.arguments), style = MaterialTheme.typography.bodySmall)
                        }
                        when {
                            page == Tab.Settings -> tabState.SaveableStateProvider(page.name) {
                                SettingsScreen(scan, model)
                            }
                            page == Tab.Sources -> tabState.SaveableStateProvider(page.name) {
                                Sources(model, player) { tab = Tab.Home }
                            }
                            !searching && page == Tab.Home -> {

                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    FilledTonalButton({
                                        segment = R.string.favorites
                                        detail = null
                                        tab = Tab.Library
                                    }, Modifier.weight(1f)) {
                                        Icon(Icons.Default.Favorite, null)
                                        Text(stringResource(R.string.favorites), Modifier.padding(start = 4.dp))
                                    }
                                    FilledTonalButton(scan, Modifier.weight(1f), enabled = !model.busy) {
                                        Icon(Icons.Default.FolderOpen, null)
                                        Text(stringResource(R.string.scan), Modifier.padding(start = 4.dp))
                                    }
                                }
                            }
                            !searching -> {
                                CollectionBrowser(model, player, current, segment, detail,
                                    { segment = it; detail = null }, { detail = it }, home)
                                return@Column
                            }
                            else -> OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(bottom = 12.dp),
                                placeholder = { Text(stringResource(R.string.title_artist_or_album)) }, singleLine = true,
                                shape = MaterialTheme.shapes.large,
                                leadingIcon = { Icon(Icons.Default.Search, null) },
                                trailingIcon = {
                                    if (query.isNotEmpty()) IconButton({ query = "" }) {
                                        Icon(Icons.Default.Close, stringResource(R.string.clear))
                                    }
                                })
                        }
                        if (page == Tab.Settings || page == Tab.Sources) return@Column
                        val onHome = page == Tab.Home && !searching
                        val empty = if (onHome) home.monthly.isEmpty() && home.recent.isEmpty() && home.most.isEmpty()
                            else tracks.isEmpty()
                        if (empty && !model.busy) Text(when {
                            model.tracks.isEmpty() -> stringResource(R.string.scan_a_folder_to_add_tracks)
                            onHome -> stringResource(R.string.play_a_track_from_library_to_start_your_history)
                            else -> stringResource(R.string.no_results)
                        }, Modifier.padding(vertical = 16.dp))
                        val monthlyTitle = stringResource(R.string.top_songs)
                        val recentlyPlayed = stringResource(R.string.recently_played)
                        val mostPlayed = stringResource(R.string.most_played)
                        key(page, query, searching) {
                            TrackList(tracks, false, showRail = searching) {
                                if (onHome) item {
                                    Text(stringResource(R.string.trends), style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold)
                                    home.leader?.let { artist ->
                                        Text(stringResource(R.string.month_artist, artist.ifBlank { stringResource(R.string.unknown_artist) }),
                                            Modifier.clickable { visit(artist) }, color = MaterialTheme.colorScheme.primary)
                                    }
                                    Text(stringResource(R.string.month_time, home.minutes / 60, home.minutes % 60))
                                }
                                val sections = if (onHome) {
                                    listOf(monthlyTitle to home.monthly, recentlyPlayed to home.recent, mostPlayed to home.most)
                                } else listOf("" to tracks)
                                sections.forEach { (heading, songs) ->
                                    if (heading.isNotEmpty() && songs.isNotEmpty()) item {
                                        Text(heading, Modifier.padding(top = 12.dp, bottom = 4.dp),
                                            style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    }
                                    itemsIndexed(songs, key = { _, track -> "$heading/${track.id}" }) { index, track ->
                                        if (heading == monthlyTitle) Text(stringResource(R.string.plays_count,
                                            home.plays[track.id.toString()] ?: 0L), style = MaterialTheme.typography.labelSmall)
                                        TrackRow(track, current?.id == track.id, player, {
                                            player?.apply {
                                                setMediaItems(songs.map { it.item() }, index, 0L)
                                                prepare()
                                                play()
                                            }
                                        }, !model.busy, model::toggleFavorite)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            AnimatedVisibility(expanded && current != null,
                enter = slideInVertically { it } + fadeIn(), exit = slideOutVertically { it } + fadeOut()) {
                BackHandler { expanded = false }
                Playback(player, current, model, true) { expanded = false }
            }
            }
    }
    if (model.folders.isNotEmpty()) {
        val dismiss = { model.folders = emptyList<java.io.File>() }
        AlertDialog(onDismissRequest = dismiss, title = { Text(stringResource(R.string.music_folders)) },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items((model.folders.map { it.path } + model.selected).distinct()) { path ->
                        Row(Modifier.fillMaxWidth().clickable(enabled = !model.busy) {
                            model.selectFolder(path)
                        }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(path in model.selected, null)
                            Text(if (path in model.folders.take(2).map { it.path }) java.io.File(path).name else path, Modifier.padding(8.dp))
                        }
                    }
                    item {
                        if (model.busy) LinearProgressIndicator({ model.progress }, Modifier.fillMaxWidth())
                        if (model.message != 0) Text(stringResource(model.message, *model.arguments))
                    }
                }
            }, confirmButton = {
                TextButton(model::scanAll, enabled = !model.busy && model.selected.isNotEmpty()) {
                    Text(stringResource(R.string.rescan_all))
                }
            }, dismissButton = { TextButton(dismiss) { Text(stringResource(R.string.close)) } })
    }
}
