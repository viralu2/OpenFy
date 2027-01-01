package org.openfy.app.ui.screens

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

private enum class Tab(val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Home("Home", Icons.Default.Home),
    Search("Search", Icons.Default.Search),
    Library("Library", Icons.Default.LibraryMusic)
}

@Composable
fun LibraryScreen(model: LibraryModel, player: Player?) {
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) model.choose() else model.message = "Allow audio access to scan folders"
    }
    val scan = {
        permission.launch(if (Build.VERSION.SDK_INT >= 33)
            Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var favorites by rememberSaveable { mutableStateOf(false) }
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
    Box(Modifier.fillMaxSize()) {
        Scaffold(bottomBar = {
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(
                WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
                Playback(player, current, model, false) { expanded = true }
                NavigationBar(windowInsets = WindowInsets(0), tonalElevation = 0.dp) {
                    Tab.entries.forEach { destination ->
                        NavigationBarItem(tab == destination, {
                            tab = destination
                            favorites = false
                        }, { Icon(destination.icon, null) }, label = { Text(destination.label) })
                    }
                }
            }
        }) { padding ->
            Column(Modifier.padding(padding).consumeWindowInsets(padding).imePadding().padding(horizontal = 16.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(tab.label, Modifier.weight(1f), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineMedium)
                    UpdateAction(tab == Tab.Home || tab == Tab.Library)
                    if (model.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    if (tab == Tab.Library) {
                        IconButton(onClick = scan, enabled = !model.busy) {
                            Icon(Icons.Default.FolderOpen, "Scan a folder")
                        }
                    }
                }
                if (model.message.isNotBlank()) Text(model.message, style = MaterialTheme.typography.bodySmall)
                when (tab) {
                    Tab.Home -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            FilledTonalButton({
                                favorites = true
                                tab = Tab.Library
                            }, Modifier.weight(1f)) {
                                Icon(Icons.Default.Favorite, null)
                                Text(" Favorites")
                            }
                            FilledTonalButton(scan, Modifier.weight(1f), enabled = !model.busy) {
                                Icon(Icons.Default.FolderOpen, null)
                                Text(" Scan")
                            }
                        }
                    }
                    Tab.Library -> FilterChip(favorites, { favorites = !favorites }, { Text("Favorites") })
                    Tab.Search -> OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        placeholder = { Text("Title, artist or album") }, singleLine = true,
                        shape = RoundedCornerShape(22.dp),
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        trailingIcon = {
                            if (query.isNotEmpty()) IconButton({ query = "" }) {
                                Icon(Icons.Default.Close, "Clear")
                            }
                        })
                }
                if (tracks.isEmpty() && !model.busy) Text(when {
                    model.tracks.isEmpty() -> "Scan a folder to add tracks."
                    tab == Tab.Home -> "Play a track from Library to start your history."
                    favorites -> "No favorites"
                    else -> "No results"
                }, Modifier.padding(vertical = 16.dp))
                key(tab, query, favorites) {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 8.dp)) {
                        val sections = if (tab == Tab.Home) {
                            listOf("Recently Played" to home.recent, "Most Played" to home.most)
                        } else listOf("" to tracks)
                        sections.forEach { (heading, songs) ->
                            if (heading.isNotEmpty() && songs.isNotEmpty()) item {
                                Text(heading, Modifier.padding(top = 12.dp, bottom = 4.dp),
                                    style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            }
                            itemsIndexed(songs, key = { _, track -> "$heading/${track.id}" }) { index, track ->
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
    if (model.folders.isNotEmpty()) {
        val dismiss = { model.folders = emptyList<java.io.File>() }
        AlertDialog(onDismissRequest = dismiss, title = { Text("Choose a folder") },
            text = {
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(model.folders) { folder ->
                        Text(folder.path, Modifier.fillMaxWidth().clickable { model.scan(folder) }.padding(12.dp))
                    }
                }
            }, confirmButton = { TextButton(dismiss) { Text("Cancel") } })
    }
}
