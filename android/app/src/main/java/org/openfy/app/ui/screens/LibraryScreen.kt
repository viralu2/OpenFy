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
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import org.openfy.app.LibraryModel
import org.openfy.app.item
import org.openfy.app.rememberHome
import androidx.compose.ui.text.font.FontWeight
import org.openfy.app.ui.components.*

private enum class Tab(val label: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Home(R.string.home, Icons.Default.Home),
    Search(R.string.search, Icons.Default.Search),
    Library(R.string.library, Icons.Default.LibraryMusic)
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
    var sources by rememberSaveable { mutableStateOf(false) }
    val favorites = segment == R.string.favorites
    var query by rememberSaveable { mutableStateOf("") }
    val home = rememberHome(model.tracks)
    val tracks = remember(model.tracks, tab, query, favorites, home) {
        when (tab) {
            Tab.Home -> home.recent + home.most
            Tab.Library -> if (favorites) model.tracks.filter { it.favorite } else model.tracks
            Tab.Search -> model.tracks.filter {
                it.title.contains(query, true) || it.artist.contains(query, true) || it.album.contains(query, true)
            }
        }
    }
    val current = rememberCurrent(player, model.tracks)
    var expanded by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    val offline = org.openfy.app.ui.theme.LocalDisplay.current.offline
    val visit: (String) -> Unit = {
        expanded = false
        tab = Tab.Library
        segment = R.string.artists
        detail = it
    }
    CompositionLocalProvider(LocalArtist provides visit) {
        UpdateAction(false)
        if (sources) {
            Sources(model, player) { sources = false }
        } else if (settings) {
            SettingsScreen(scan) { settings = false }
        } else Box(Modifier.fillMaxSize()) {
            Scaffold(bottomBar = {
                Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(
                    WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
                    Playback(player, current, model, false) { expanded = true }
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, windowInsets = WindowInsets(0), tonalElevation = 0.dp) {
                        Tab.entries.forEach { destination ->
                            NavigationBarItem(tab == destination, {
                                tab = destination
                                segment = R.string.titles
                                detail = null
                            }, { Icon(destination.icon, null) }, label = { Text(stringResource(destination.label)) })
                        }
                    }
                }
            }) { padding ->
                Column(Modifier.padding(padding).consumeWindowInsets(padding).imePadding().padding(horizontal = 16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(tab.label), Modifier.weight(1f), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineMedium)
                        if (offline) SuggestionChip(onClick = { settings = true },
                            label = { Text(stringResource(R.string.offline_chip)) })
                        else UpdateAction(true)
                        if (tab != Tab.Search) {
                            IconButton({ sources = true }) {
                                Icon(Icons.Default.Extension, stringResource(R.string.sources))
                            }
                            IconButton({ settings = true }) {
                                Icon(Icons.Default.Settings, stringResource(R.string.settings))
                            }
                        }
                        if (model.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        if (tab == Tab.Library) {
                            IconButton(onClick = scan, enabled = !model.busy) {
                                Icon(Icons.Default.FolderOpen, stringResource(R.string.scan_a_folder))
                            }
                        }
                    }
                    if (model.message != 0) Text(stringResource(model.message, *model.arguments), style = MaterialTheme.typography.bodySmall)
                    when (tab) {
                        Tab.Home -> {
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
                        Tab.Library -> {
                            CollectionBrowser(model, player, current, segment, detail,
                                { segment = it; detail = null }, { detail = it }, home)
                            return@Column
                        }
                        Tab.Search -> OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(bottom = 12.dp),
                            placeholder = { Text(stringResource(R.string.title_artist_or_album)) }, singleLine = true,
                            shape = RoundedCornerShape(22.dp),
                            leadingIcon = { Icon(Icons.Default.Search, null) },
                            trailingIcon = {
                                if (query.isNotEmpty()) IconButton({ query = "" }) {
                                    Icon(Icons.Default.Close, stringResource(R.string.clear))
                                }
                            })
                    }
                    if (tracks.isEmpty() && !model.busy) Text(when {
                        model.tracks.isEmpty() -> stringResource(R.string.scan_a_folder_to_add_tracks)
                        tab == Tab.Home -> stringResource(R.string.play_a_track_from_library_to_start_your_history)
                        favorites -> stringResource(R.string.no_favorites)
                        else -> stringResource(R.string.no_results)
                    }, Modifier.padding(vertical = 16.dp))
                    val monthlyTitle = stringResource(R.string.top_songs)
                    val recentlyPlayed = stringResource(R.string.recently_played)
                    val mostPlayed = stringResource(R.string.most_played)
                    key(tab, query, favorites) {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(vertical = 8.dp)) {
                            if (tab == Tab.Home) item {
                                Text(stringResource(R.string.trends), style = MaterialTheme.typography.titleLarge)
                                home.leader?.let { artist ->
                                    Text(stringResource(R.string.month_artist, artist.ifBlank { stringResource(R.string.unknown_artist) }),
                                        Modifier.clickable { visit(artist) }, color = MaterialTheme.colorScheme.primary)
                                }
                                Text(stringResource(R.string.month_time, home.minutes / 60, home.minutes % 60))
                            }
                            val sections = if (tab == Tab.Home) {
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
            AnimatedVisibility(expanded && current != null,
                enter = slideInVertically { it }, exit = slideOutVertically { it }) {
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
